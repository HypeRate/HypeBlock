package io.hyperate.hypeblock.gametest;

import io.hyperate.hypeblock.HeartRates;
import io.hyperate.hypeblock.block.HypeBlockEntity;
import io.hyperate.hypeblock.block.HypeBlockSettings;
import io.hyperate.hypeblock.client.HeartSource;
import io.hyperate.hypeblock.client.HypeBlockScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Records the camera flights for the trailer from the sample world, frame by frame at 30 fps.
 * Only runs with HYPEBLOCK_TRAILER=1 (optionally HYPEBLOCK_TRAILER_SHOTS=name,name to redo single shots):
 *
 *   HYPEBLOCK_TRAILER=1 ./gradlew runClientGameTest
 *
 * The camera is placed on the client every tick (old and new position), frames between two ticks are
 * rendered with the matching partial tick, so the motion is smooth at 30 fps while the world runs at
 * its normal 20 ticks per second. Each shot is encoded to build/run/trailer/shots/<name>.mp4 right
 * away and its PNG frames are deleted (they are big).
 */
public class TrailerRecorder implements FabricClientGameTest {
	private static final int FPS = 30;
	/** HYPEBLOCK_TRAILER_VERTICAL=1 records 1080x1920 for Shorts into shots-vertical/, with a wider FOV. */
	private static final boolean VERTICAL = "1".equals(System.getenv("HYPEBLOCK_TRAILER_VERTICAL"));
	private static final int W = VERTICAL ? 1080 : 1920, H = VERTICAL ? 1920 : 1080;
	private static final int[] SX = SampleWorldBuilder.STATION_X;

	private final SampleWorldBuilder world = new SampleWorldBuilder();
	private int y;
	private UUID player;
	private Path out;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"1".equals(System.getenv("HYPEBLOCK_TRAILER"))) return;
		String only = System.getenv("HYPEBLOCK_TRAILER_SHOTS");
		Set<String> wanted = only == null || only.isBlank() ? null
				: Arrays.stream(only.split(",")).map(String::trim).collect(Collectors.toSet());
		out = Path.of(System.getProperty("user.dir")).resolve(VERTICAL ? "../trailer/shots-vertical" : "../trailer/shots").normalize();
		try {
			Files.createDirectories(out);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}

		context.getInput().resizeWindow(W, H);
		context.runOnClient(mc -> {
			mc.options.chatVisibility().set(ChatVisiblity.HIDDEN);
			mc.options.fov().set(VERTICAL ? 80 : 60);
			if (VERTICAL) mc.options.guiScale().set(4);
			mc.options.bobView().set(false);
		});

		try (TestSingleplayerContext sp = context.worldBuilder()
				.setUseConsistentSettings(false)
				.adjustSettings(world::flatCreative)
				.create()) {
			sp.getConnection().waitForChunksRender();
			TestServerContext server = sp.getServer();
			player = context.computeOnClient(mc -> mc.player.getUUID());
			server.runOnServer(s -> {
				world.build(s);
				extras(s);
			});
			y = world.y;
			context.runOnClient(mc -> {
				mc.options.renderDistance().set(10);
				mc.options.cloudStatus().set(CloudStatus.FANCY);
			});
			context.waitTicks(60);
			server.runOnServer(s -> {
				run(s, "gamemode spectator @a");
				run(s, "scoreboard objectives setdisplay sidebar");
			});
			context.waitTicks(40);

			for (Shot shot : shots()) {
				if (wanted != null && !wanted.contains(shot.name)) continue;
				record(context, server, shot);
			}
			context.runOnClient(mc -> HeartSource.setFake(0));
		}
		context.runOnClient(mc -> mc.options.chatVisibility().set(ChatVisiblity.FULL));
	}

	/** A pedestal with an extra HypeBlock and a lamp for the close-up of the four states. */
	private void extras(MinecraftServer s) {
		ServerLevel level = s.overworld();
		int y = world.y;
		SampleWorldBuilder.set(level, -3, y, -6, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
		SampleWorldBuilder.hypeBlock(level, -3, y + 1, -6, st -> st.withThreshold(100).withDelaySeconds(3));
		SampleWorldBuilder.set(level, -3, y + 2, -6, Blocks.REDSTONE_LAMP.defaultBlockState());
	}

	private BlockPos pedestal() { return new BlockPos(-3, y + 1, -6); }

	// ---------------------------------------------------------------- shot list

	private List<Shot> shots() {
		List<Shot> list = new ArrayList<>();
		int s1 = SX[0], s2 = SX[1], s3 = SX[2], s4 = SX[3], s5 = SX[4];

		// Opening: sunset, flying west along the walkway towards the sun
		list.add(new Shot("overview", 14, 12450, false, path(
				k(86, y + 16, -12, 62, y, 6),
				k(62, y + 9, -10, 38, y, 6),
				k(38, y + 6, -8, 16, y + 1, 6),
				k(18, y + 4, -6, 0, y + 1, 4)))
				.setup(c -> { joinAll(c); bpm(c, 118); }));

		// HUD: the heart tile in the corner, pulse rising
		list.add(new Shot("hud", 11, 6000, true, path(
				k(s1 - 6.5, y + 1.62, -1.2, s1 + 0.5, y + 0.2, 6.5),
				k(s1 - 3.5, y + 1.62, -1.0, s1 + 0.5, y + 0.2, 6.5)))
				.setup(c -> bpm(c, 74))
				.at(2.5, c -> fake(c, 82))
				.at(5.0, c -> fake(c, 93))
				.at(7.5, c -> fake(c, 107))
				.creative());

		// The four states on the pedestal block: offline, idle, counting, active
		BlockPos p = pedestal();
		list.add(new Shot("states", 15, 6000, false,
				orbit(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3.2, 0.9, -40, 50, 15))
				.setup(c -> { leave(c, p); bpm(c, 90); })
				.at(3.0, c -> c.server.runOnServer(s -> block(s, p).join(s.getPlayerList().getPlayer(player))))
				.at(6.5, c -> fake(c, 122)));

		// Heartbeat heart at night, slow orbit from above
		list.add(new Shot("heartbeat", 14, 18000, false,
				orbit(s1 + 0.5, y, 6.5, 7, 5.5, 205, 280, 14))
				.setup(c -> { joinAll(c); bpm(c, 92); })
				.at(6.0, c -> fake(c, 128)));

		// Signal strength: dolly along the lamp bar while the pulse climbs 60 -> 160
		Shot strength = new Shot("strength", 15, 7000, false, path(
				k(s2 + 7.5, y + 4.5, 2.5, s2 + 0.5, y, 9.5),
				k(s2 + 8.0, y + 5.5, 7.0, s2 + 0.5, y, 10),
				k(s2 + 8.5, y + 7.0, 12.5, s2 + 0.5, y, 10.5)))
				.setup(c -> { joinAll(c); bpm(c, 60); });
		for (int i = 1; i <= 20; i++) {
			int v = 60 + i * 5;
			strength.at(1.0 + i * 0.55, c -> fake(c, v));
		}
		list.add(strength);

		// Calm door: crosshair on the block, pulse drops, countdown, door opens, push in
		BlockPos doorBlock = new BlockPos(s3 + 1, y, 4);
		list.add(new Shot("calmdoor", 15, 9000, true, path(
				k(s3 + 1.5, y + 1.62, -3.0, s3 + 1.5, y + 0.5, 4.5),
				k(s3 + 1.4, y + 1.62, -1.8, s3 + 1.5, y + 0.5, 4.5),
				k(s3 + 1.3, y + 1.62, -1.0, s3 + 1.5, y + 0.5, 4.5),
				k(s3 + 0.5, y + 1.62, 2.5, s3 + 0.5, y + 1.0, 7.5),
				k(s3 + 0.5, y + 1.5, 4.6, s3 + 0.5, y + 0.6, 7.5)).holdUntil(0.62))
				.setup(c -> { joinAll(c); bpm(c, 97); })
				.at(2.5, c -> fake(c, 88))
				.at(3.5, c -> fake(c, 76))
				.at(4.5, c -> fake(c, 71))
				.creative());

		// HypeBridge at dusk: warning lamp, countdown, bridge opens over the lava, crane up
		list.add(new Shot("bridge", 17, 12900, true, path(
				k(s4 + 4.5, y + 2.4, 0.2, s4 + 1.5, y + 0.5, 4.5),
				k(s4 + 4.0, y + 2.4, 0.6, s4 + 1.5, y + 0.5, 4.5),
				k(s4 + 3.6, y + 2.4, 1.0, s4 + 1.5, y + 0.5, 4.5),
				k(s4 + 4.5, y + 7, 4, s4 + 0.5, y - 1, 9),
				k(s4 + 0.5, y + 9, 2.5, s4 + 0.5, y - 1, 9.5)).holdUntil(0.6))
				.setup(c -> { joinAll(c); bpm(c, 95); })
				.at(3.0, c -> fake(c, 112))
				.at(4.0, c -> fake(c, 124))
				.creative());

		// Settings screen: cycle through the modes
		BlockPos trigger = new BlockPos(s4 + 1, y, 4);
		list.add(new Shot("settings", 11, 9000, true, path(
				k(s4 + 3.5, y + 1.62, 0.5, s4 + 1.5, y + 0.5, 4.5),
				k(s4 + 3.3, y + 1.62, 0.8, s4 + 1.5, y + 0.5, 4.5)))
				.setup(c -> {
					joinAll(c);
					bpm(c, 104);
					c.context.setScreen(() -> new HypeBlockScreen(trigger));
				})
				.at(2.5, c -> settings(c, trigger, st -> st.withOutput(HypeBlockSettings.Output.STRENGTH)))
				.at(5.0, c -> settings(c, trigger, st -> st.withOutput(HypeBlockSettings.Output.HEARTBEAT)))
				.at(7.5, c -> settings(c, trigger, st -> st.withOutput(HypeBlockSettings.Output.THRESHOLD)
						.withAggregate(HypeBlockSettings.Aggregate.MAX)))
				.after(c -> {
					c.context.setScreen(() -> null);
					settings(c, trigger, st -> st.withAggregate(HypeBlockSettings.Aggregate.AVERAGE));
				}));

		// Command block and the scoreboard sidebar
		list.add(new Shot("command", 11, 6000, true, path(
				k(s5 - 2.5, y + 2.6, -4.0, s5 + 0.5, y + 0.5, 3.5),
				k(s5 + 0.5, y + 2.0, -1.8, s5 + 0.5, y + 0.5, 3.5)))
				.setup(c -> {
					bpm(c, 96);
					c.server.runOnServer(s -> run(s, "scoreboard objectives setdisplay sidebar bpm"));
				})
				.at(5.0, c -> fake(c, 104))
				.after(c -> c.server.runOnServer(s -> run(s, "scoreboard objectives setdisplay sidebar"))));

		// Finale: night, everything running, big pull back over the whole walkway
		list.add(new Shot("finale", 16, 18000, false, path(
				k(s4 + 6, y + 3, -3, s4 + 0.5, y, 8),
				k(s3 + 4, y + 14, -12, s3, y, 6),
				k(s3 - 6, y + 30, -30, s3 - 4, y, 6)))
				.setup(c -> { joinAll(c); bpm(c, 126); }));
		return list;
	}

	// ---------------------------------------------------------------- recording

	private void record(ClientGameTestContext context, TestServerContext server, Shot shot) {
		Ctx c = new Ctx(context, server);
		double[] start = shot.cam.at(0);
		server.runOnServer(s -> {
			run(s, "kill @e[type=!player]");
			run(s, "time set " + shot.time);
			run(s, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f", start[0], start[1] - 1.62, start[2]));
		});
		server.runOnServer(s -> {
			if (shot.creative) {
				run(s, "gamemode creative @a");
				run(s, "clear @a");
				String[] items = {"hypeblock:hypeblock", "redstone", "redstone_lamp", "repeater", "comparator", "sticky_piston", "iron_door", "lever", "redstone_torch"};
				for (int i = 0; i < items.length; i++) run(s, "item replace entity @a hotbar." + i + " with " + items[i]);
			} else {
				run(s, "gamemode spectator @a");
			}
		});
		context.waitTicks(2);
		context.runOnClient(mc -> {
			if (mc.gui.hud.isHidden() == shot.gui) mc.gui.hud.toggle();
			if (shot.creative) {
				mc.player.getAbilities().flying = true;
				mc.player.onUpdateAbilities();
			}
		});
		if (shot.setup != null) shot.setup.accept(c);
		place(context, shot.cam, 0, 0);
		context.waitTicks(30);
		place(context, shot.cam, 0, 0);
		context.waitTicks(10);
		// From here the server only advances one tick per recorded tick, so countdowns and pulses
		// run at real speed in the video however slow the recording is.
		server.runOnServer(s -> run(s, "tick freeze"));
		context.waitTicks(2);

		Path dir = out.resolve(shot.name + "_frames");
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		Process ffmpeg = startEncoder(out.resolve(shot.name + ".mp4"));
		java.io.OutputStream pipe = ffmpeg.getOutputStream();
		int frames = (int) Math.round(shot.seconds * FPS);
		int event = 0;
		int f = 0;
		long started = System.currentTimeMillis();
		for (int tick = 0; f < frames; tick++) {
			double t0 = tick / 20.0, t1 = (tick + 1) / 20.0;
			while (event < shot.events.size() && shot.events.get(event).time < t1) {
				shot.events.get(event).action.accept(c);
				event++;
			}
			place(context, shot.cam, t0, t1);
			while (f < frames && f / (double) FPS < t1) {
				float delta = (float) (f / (double) FPS * 20.0 - tick);
				Path png = context.takeScreenshot(TestScreenshotOptions.of(String.format("f_%05d", f))
						.disableCounterPrefix().withDeltaTicks(delta).withSize(W, H).withDestinationDir(dir));
				try {
					pipe.write(Files.readAllBytes(png));
					Files.delete(png);
				} catch (IOException e) {
					throw new RuntimeException(e);
				}
				f++;
			}
			server.runOnServer(s -> {
				// keep the value fresh: HeartRates ages by wall clock, the client only sends every 20 ticks
				HeartRates.remove(player);
				HeartRates.update(player, serverBpm);
				run(s, "tick step 1");
			});
			context.waitTick();
		}
		server.runOnServer(s -> run(s, "tick unfreeze"));
		if (shot.after != null) shot.after.accept(c);
		System.out.printf("[trailer] %s: %d frames in %.1f s%n", shot.name, frames, (System.currentTimeMillis() - started) / 1000.0);
		try {
			pipe.close();
			if (ffmpeg.waitFor() != 0) throw new RuntimeException("ffmpeg failed for " + shot.name);
		} catch (IOException | InterruptedException e) {
			throw new RuntimeException(e);
		}
		dir.toFile().delete();
	}

	private double lastYaw = Double.NaN;

	/** Old position = camera at t0, new position = camera at t1; frames in between use the partial tick. */
	private void place(ClientGameTestContext context, Cam cam, double t0, double t1) {
		double[] a = cam.at(t0), b = cam.at(t1);
		context.runOnClient(mc -> {
			LocalPlayer p = mc.player;
			float[] ra = rot(a), rb = rot(b);
			double ya = Double.isNaN(lastYaw) || t0 == 0 ? ra[0] : lastYaw + Mth.wrapDegrees(ra[0] - lastYaw);
			double yb = ya + Mth.wrapDegrees(rb[0] - ya);
			lastYaw = yb;
			double eye = p.getEyeHeight();
			p.setDeltaMovement(Vec3.ZERO);
			p.snapTo(b[0], b[1] - eye, b[2], (float) yb, rb[1]);
			p.setOldPosAndRot(new Vec3(a[0], a[1] - eye, a[2]), (float) ya, ra[1]);
		});
	}

	private static float[] rot(double[] k) {
		double dx = k[3] - k[0], dy = k[4] - k[1], dz = k[5] - k[2];
		double h = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, h));
		return new float[]{yaw, pitch};
	}

	/** ffmpeg reads the PNG frames from stdin, so only one frame is on disk at a time. */
	private static Process startEncoder(Path mp4) {
		try {
			return new ProcessBuilder("/opt/homebrew/bin/ffmpeg", "-y", "-loglevel", "error",
					"-f", "image2pipe", "-framerate", String.valueOf(FPS), "-i", "-",
					"-c:v", "libx264", "-preset", "medium", "-crf", "13", "-pix_fmt", "yuv420p", mp4.toString())
					.redirectOutput(ProcessBuilder.Redirect.INHERIT)
					.redirectError(ProcessBuilder.Redirect.INHERIT)
					.start();
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	// ---------------------------------------------------------------- shot helpers

	private void joinAll(Ctx c) {
		c.server.runOnServer(s -> {
			for (BlockPos pos : world.hypeBlocks()) block(s, pos).join(s.getPlayerList().getPlayer(player));
			block(s, pedestal()).join(s.getPlayerList().getPlayer(player));
		});
	}

	private void leave(Ctx c, BlockPos pos) {
		c.server.runOnServer(s -> block(s, pos).removeParticipant(player));
	}

	/** Sets the fake BPM and waits until the server has it (not recorded: use in setup only). */
	private int serverBpm;

	private void bpm(Ctx c, int bpm) {
		serverBpm = bpm;
		c.context.runOnClient(mc -> HeartSource.setFake(bpm, false));
		c.server.waitFor(s -> HeartRates.get(player).orElse(0) == bpm, 100);
		c.context.waitTicks(30);
	}

	/** Sets the fake BPM during a shot; the client sends it within a second. */
	private void fake(Ctx c, int bpm) {
		serverBpm = bpm;
		c.context.runOnClient(mc -> HeartSource.setFake(bpm, false));
	}

	private static void settings(Ctx c, BlockPos pos, UnaryOperator<HypeBlockSettings> change) {
		c.server.runOnServer(s -> block(s, pos).applySettings(change.apply(block(s, pos).settings())));
	}

	private static HypeBlockEntity block(MinecraftServer server, BlockPos pos) {
		return (HypeBlockEntity) server.overworld().getBlockEntity(pos);
	}

	private static void run(MinecraftServer server, String command) {
		SampleWorldBuilder.run(server, command);
	}

	// ---------------------------------------------------------------- camera paths

	interface Cam {
		/** Eye position and look-at target at time t (seconds): {x, y, z, tx, ty, tz}. */
		double[] at(double t);
	}

	static double[] k(double x, double y, double z, double tx, double ty, double tz) {
		return new double[]{x, y, z, tx, ty, tz};
	}

	/** Smooth path through the keys (Catmull-Rom), eased in and out over the whole shot. */
	static PathCam path(double[]... keys) {
		return new PathCam(keys);
	}

	static final class PathCam implements Cam {
		final double[][] keys;
		double seconds = -1;
		double hold = -1; // if set: ease to key 2 by this fraction, then ease through the rest

		PathCam(double[][] keys) { this.keys = keys; }

		PathCam holdUntil(double fraction) {
			this.hold = fraction;
			return this;
		}

		@Override
		public double[] at(double t) {
			double u = Mth.clamp(t / seconds, 0, 1);
			int n = keys.length - 1;
			double s;
			if (hold > 0 && n >= 3) {
				// keys 0..2 slowly during [0, hold], keys 2..n eased during [hold, 1]
				if (u < hold) s = (u / hold) * 2;
				else s = 2 + ease((u - hold) / (1 - hold)) * (n - 2);
			} else {
				s = ease(u) * n;
			}
			int i = Math.min((int) Math.floor(s), n - 1);
			double f = s - i;
			double[] p0 = keys[Math.max(i - 1, 0)], p1 = keys[i], p2 = keys[i + 1], p3 = keys[Math.min(i + 2, n)];
			double[] r = new double[6];
			for (int j = 0; j < 6; j++) r[j] = catmull(p0[j], p1[j], p2[j], p3[j], f);
			return r;
		}
	}

	static Cam orbit(double cx, double cy, double cz, double radius, double height, double deg0, double deg1, double seconds) {
		return t -> {
			double u = Mth.clamp(t / seconds, 0, 1);
			double a = Math.toRadians(deg0 + (deg1 - deg0) * (0.15 * ease(u) + 0.85 * u));
			return new double[]{cx + Math.sin(a) * radius, cy + height, cz - Math.cos(a) * radius, cx, cy, cz};
		};
	}

	static double ease(double u) {
		return u * u * u * (u * (u * 6 - 15) + 10);
	}

	static double catmull(double p0, double p1, double p2, double p3, double t) {
		double t2 = t * t, t3 = t2 * t;
		return 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
	}

	// ---------------------------------------------------------------- shots

	record Ctx(ClientGameTestContext context, TestServerContext server) {}

	record Event(double time, Consumer<Ctx> action) {}

	static final class Shot {
		final String name;
		final double seconds;
		final int time;
		final boolean gui;
		final Cam cam;
		final List<Event> events = new ArrayList<>();
		Consumer<Ctx> setup, after;
		boolean creative;

		/** Creative instead of spectator: hotbar, hand and crosshair, the look-at line works. */
		Shot creative() { creative = true; return this; }

		Shot(String name, double seconds, int time, boolean gui, Cam cam) {
			this.name = name;
			this.seconds = seconds;
			this.time = time;
			this.gui = gui;
			this.cam = cam;
			if (cam instanceof PathCam pc) pc.seconds = seconds;
		}

		Shot setup(Consumer<Ctx> c) { setup = c; return this; }
		Shot after(Consumer<Ctx> c) { after = c; return this; }
		Shot at(double t, Consumer<Ctx> c) {
			events.add(new Event(t, c));
			events.sort((a, b) -> Double.compare(a.time, b.time));
			return this;
		}
	}
}
