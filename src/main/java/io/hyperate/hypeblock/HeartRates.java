package io.hyperate.hypeblock;

import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side store of the heart rates players share. Values only live in memory and are dropped
 * when the player leaves; nothing is written to disk.
 */
public final class HeartRates {
	/** The client sends once a second; a value older than this counts as "no heart rate". */
	public static final long MAX_AGE_MILLIS = 5_000;
	/** Ignore packets that arrive faster than this (a modified client could flood the server). */
	private static final long MIN_INTERVAL_MILLIS = 250;
	public static final int MAX_BPM = 250;

	private record Entry(int bpm, long receivedAt) {}

	private static final Map<UUID, Entry> VALUES = new ConcurrentHashMap<>();

	private HeartRates() {}

	/** bpm 0 means the player shares but has no current value (sensor off, not connected). */
	public static void update(UUID player, int bpm) {
		long now = System.currentTimeMillis();
		Entry previous = VALUES.get(player);
		if (previous != null && now - previous.receivedAt < MIN_INTERVAL_MILLIS) return;
		if (bpm <= 0 || bpm > MAX_BPM) {
			VALUES.remove(player);
			return;
		}
		VALUES.put(player, new Entry(bpm, now));
	}

	public static void remove(UUID player) {
		VALUES.remove(player);
	}

	public static OptionalInt get(UUID player) {
		Entry entry = VALUES.get(player);
		if (entry == null || System.currentTimeMillis() - entry.receivedAt > MAX_AGE_MILLIS) return OptionalInt.empty();
		return OptionalInt.of(entry.bpm);
	}
}
