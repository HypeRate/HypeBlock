package io.hyperate.hypeblock.client;

import io.hyperate.hypeblock.HypeBlock;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Receives the local player's heart rate straight from the HypeRate backend
 * (wss://app.hyperate.io/ws/&lt;deviceId&gt;, channel hr:&lt;deviceId&gt;), no HypeRate Desktop needed.
 * Same protocol as SusRate: join hr:&lt;id&gt;, read hr_update (payload.hr), ping every 15 s.
 * Runs on its own daemon thread and reconnects with backoff.
 */
public final class HypeRateClient {
	public enum State { NO_DEVICE_ID, NO_API_KEY, CONNECTING, CONNECTED, REJECTED, RECONNECTING }

	private static final String HOST = "wss://app.hyperate.io/ws/";
	/** HypeRate may only send when the value changes, so a value stays valid for a while. */
	private static final long MAX_AGE_MILLIS = 60_000;
	private static final long HEARTBEAT_SECONDS = 15;

	private static final Pattern HR = Pattern.compile("\"hr\"\\s*:\\s*(\\d+)");
	private static final Pattern EVENT = Pattern.compile("\"event\"\\s*:\\s*\"([^\"]+)\"");
	private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"([^\"]+)\"");
	public static final Pattern DEVICE_ID = Pattern.compile("^[A-Za-z0-9_-]{2,32}$");

	private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "HypeBlock-HypeRate");
		t.setDaemon(true);
		return t;
	});
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private static volatile State state = State.NO_DEVICE_ID;
	private static volatile int bpm;
	private static volatile long updatedAt;
	/** Bumped on every restart; callbacks from an older connection compare and drop out. */
	private static volatile int generation;
	private static WebSocket socket;
	private static ScheduledFuture<?> heartbeat;
	private static long backoffSeconds = 2;

	private HypeRateClient() {}

	public static State state() {
		return state;
	}

	/** Current heart rate, or 0 if there is no fresh value. */
	public static int current() {
		int value = bpm;
		return value > 0 && state == State.CONNECTED && System.currentTimeMillis() - updatedAt <= MAX_AGE_MILLIS ? value : 0;
	}

	/** (Re)connects with the device ID from the config. */
	public static void restart() {
		EXECUTOR.execute(() -> {
			int gen = ++generation;
			closeSocket();
			bpm = 0;
			backoffSeconds = 2;
			String deviceId = HypeBlockConfig.get().deviceId.trim();
			String key = apiKey();
			if (deviceId.isEmpty()) { state = State.NO_DEVICE_ID; return; }
			if (key.isEmpty()) { state = State.NO_API_KEY; return; }
			state = State.CONNECTING;
			connect(gen, deviceId, key);
		});
	}

	public static void stop() {
		EXECUTOR.execute(() -> {
			generation++;
			closeSocket();
			bpm = 0;
			state = State.NO_DEVICE_ID;
		});
	}

	private static void connect(int gen, String deviceId, String key) {
		URI uri = URI.create(HOST + URLEncoder.encode(deviceId, StandardCharsets.UTF_8)
				+ "?token=" + URLEncoder.encode(key, StandardCharsets.UTF_8));
		HTTP.newWebSocketBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.buildAsync(uri, new Listener(gen))
				.whenCompleteAsync((ws, error) -> {
					if (gen != generation) {
						if (ws != null) ws.abort();
						return;
					}
					if (error != null) {
						onConnectionLost(gen, deviceId, key, error);
						return;
					}
					socket = ws;
					send(ws, "{\"topic\":\"hr:" + deviceId + "\",\"event\":\"phx_join\",\"payload\":{},\"ref\":\"1\"}");
					// The backend checks the key on the upgrade (401 otherwise) and may not confirm the join,
					// so an open socket counts as connected; values follow when the device sends.
					state = State.CONNECTED;
					backoffSeconds = 2;
					HypeBlock.LOGGER.info("Connected to HypeRate, device {}", deviceId);
					heartbeat = EXECUTOR.scheduleAtFixedRate(() -> {
						if (gen == generation && socket != null) {
							send(socket, "{\"event\":\"ping\",\"payload\":{\"timestamp\":" + System.currentTimeMillis() + "}}");
						}
					}, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
				}, EXECUTOR);
	}

	private static void onConnectionLost(int gen, String deviceId, String key, Throwable error) {
		if (gen != generation) return;
		closeSocket();
		Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
		if (cause instanceof WebSocketHandshakeException handshake && handshake.getResponse().statusCode() == 401) {
			state = State.REJECTED;
			HypeBlock.LOGGER.warn("HypeRate rejected the API key (401)");
			return; // retrying with the same key will not help
		}
		// Never log the URL: it contains the API key.
		HypeBlock.LOGGER.warn("HypeRate connection lost: {}: {}", cause.getClass().getSimpleName(), cause.getMessage());
		state = State.RECONNECTING;
		long delay = backoffSeconds;
		backoffSeconds = Math.min(backoffSeconds * 2, 30);
		EXECUTOR.schedule(() -> {
			if (gen == generation) connect(gen, deviceId, key);
		}, delay, TimeUnit.SECONDS);
	}

	private static void closeSocket() {
		if (heartbeat != null) {
			heartbeat.cancel(false);
			heartbeat = null;
		}
		if (socket != null) {
			socket.abort();
			socket = null;
		}
	}

	private static void send(WebSocket ws, String text) {
		// java.net.http.WebSocket allows one outstanding send; all sends run on EXECUTOR, so join here.
		try {
			ws.sendText(text, true).get(10, TimeUnit.SECONDS);
		} catch (Exception e) {
			HypeBlock.LOGGER.debug("HypeRate send failed", e);
		}
	}

	private static void handle(String json) {
		Matcher event = EVENT.matcher(json);
		if (!event.find()) return;
		switch (event.group(1)) {
			case "phx_reply" -> {
				Matcher status = STATUS.matcher(json);
				if (status.find() && status.group(1).equals("error")) {
					state = State.REJECTED;
					HypeBlock.LOGGER.warn("HypeRate rejected the device ID or key: {}", json);
				}
			}
			case "hr_update" -> {
				Matcher hr = HR.matcher(json);
				if (hr.find()) {
					try {
						int value = Integer.parseInt(hr.group(1));
						if (value > 0 && value <= 250) {
							bpm = value;
							updatedAt = System.currentTimeMillis();
							state = State.CONNECTED;
						}
					} catch (NumberFormatException ignored) {
					}
				}
			}
			default -> {
			}
		}
	}

	private static String apiKey() {
		String override = HypeBlockConfig.get().apiKey.trim();
		if (!override.isEmpty()) return override;
		try (InputStream in = HypeRateClient.class.getResourceAsStream("/hypeblock/hyperate.key")) {
			return in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
		} catch (IOException e) {
			return "";
		}
	}

	private static final class Listener implements WebSocket.Listener {
		private final int gen;
		private final StringBuilder message = new StringBuilder();

		Listener(int gen) {
			this.gen = gen;
		}

		@Override
		public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
			message.append(data);
			if (last) {
				String json = message.toString();
				message.setLength(0);
				if (gen == generation) handle(json);
			}
			ws.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
			EXECUTOR.execute(() -> reconnectAfter(new IOException("closed by server (" + statusCode + ")")));
			return null;
		}

		@Override
		public void onError(WebSocket ws, Throwable error) {
			EXECUTOR.execute(() -> reconnectAfter(error));
		}

		private void reconnectAfter(Throwable error) {
			if (gen != generation) return;
			String deviceId = HypeBlockConfig.get().deviceId.trim();
			String key = apiKey();
			onConnectionLost(gen, deviceId, key, error);
		}
	}
}
