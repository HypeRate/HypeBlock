package io.hyperate.hypeblock.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import io.hyperate.hypeblock.HeartRates;
import io.hyperate.hypeblock.ModBlocks;
import io.hyperate.hypeblock.block.HypeBlockBlock;
import io.hyperate.hypeblock.block.HypeBlockEntity;
import io.hyperate.hypeblock.block.HypeBlockSettings;
import io.hyperate.hypeblock.block.HypeBlockStatus;
import io.hyperate.hypeblock.client.HypeBlockScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * End-to-end test in a real client with an integrated server:
 * /hr fake typed in chat → server store → HypeBlock rule → redstone output, plus screenshots of the
 * HUD, the look-at display and the settings screen (build/run/clientGameTest/screenshots).
 */
public class HeartRateClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if ("1".equals(System.getenv("HYPEBLOCK_SAMPLE_WORLD")) || "1".equals(System.getenv("HYPEBLOCK_TRAILER"))) return; // only the sample world builder / trailer
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			TestServerContext server = singleplayer.getServer();
			UUID player = context.computeOnClient(client -> client.player.getUUID());

			// --- Heart rate reaches the server ---
			chat(context, "/hr fake 95");
			server.waitFor(s -> HeartRates.get(player).orElse(0) == 95, 200);
			context.waitTicks(10);
			context.takeScreenshot("hypeblock-hud-95");

			// --- Place a HypeBlock with a lamp on top, owned by the player ---
			BlockPos pos = context.computeOnClient(client -> client.player.blockPosition().east(3).above());
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.setBlockAndUpdate(pos, ModBlocks.HYPEBLOCK.defaultBlockState());
				level.setBlockAndUpdate(pos.above(), Blocks.REDSTONE_LAMP.defaultBlockState());
				HypeBlockEntity be = (HypeBlockEntity) level.getBlockEntity(pos);
				be.setOwner(s.getPlayerList().getPlayer(player));
				be.applySettings(be.settings().withDelaySeconds(1));
			});

			// Owner only, above 110 BPM for 1 s. 95 BPM: ready, no signal.
			waitFor(server, pos, HypeBlockStatus.IDLE, 0);

			// 130 BPM: counting first, then the signal after the delay; the lamp lights up.
			chat(context, "/hr fake 130");
			waitFor(server, pos, HypeBlockStatus.COUNTING, 0);
			waitFor(server, pos, HypeBlockStatus.ACTIVE, 15);
			server.waitFor(s -> s.overworld().getBlockState(pos.above()).getValue(RedstoneLampBlock.LIT), 40);
			context.getInput().lookAt(pos);
			context.waitTicks(10);
			context.takeScreenshot("hypeblock-active-look-at");

			// Settings screen
			context.setScreen(() -> new HypeBlockScreen(pos));
			context.waitTicks(10);
			context.takeScreenshot("hypeblock-screen-threshold");
			context.setScreen(() -> null);

			// Back under the threshold: the signal goes off immediately.
			chat(context, "/hr fake 100");
			waitFor(server, pos, HypeBlockStatus.IDLE, 0);

			// --- Signal strength, switched by clicking in the screen (client → server → client) ---
			// 110 BPM in 60-160 → 1 + round(0.5 * 14) = 8
			context.setScreen(() -> new HypeBlockScreen(pos));
			context.waitTicks(5);
			context.clickScreenButton("Output: Threshold"); // test client runs in English
			server.waitFor(s -> block(s, pos).settings().output() == HypeBlockSettings.Output.STRENGTH, 100);
			context.setScreen(() -> null);
			chat(context, "/hr fake 110");
			waitFor(server, pos, HypeBlockStatus.ACTIVE, 8);
			context.setScreen(() -> new HypeBlockScreen(pos));
			context.waitTicks(10);
			context.takeScreenshot("hypeblock-screen-strength");
			context.setScreen(() -> null);

			// --- Heartbeat: 120 BPM = 2 beats per second → about 4 pulses in 40 ticks ---
			settings(server, pos, s -> s.withOutput(HypeBlockSettings.Output.HEARTBEAT));
			chat(context, "/hr fake 120");
			server.waitFor(s -> HeartRates.get(player).orElse(0) == 120, 100);
			int pulses = countPulses(context, server, pos, 40);
			if (pulses < 3 || pulses > 5) throw new AssertionError("Expected ~4 heartbeat pulses in 2 s, got " + pulses);

			// --- Participants: nobody joined → offline; after joining the block uses the group value ---
			settings(server, pos, s -> s.withOutput(HypeBlockSettings.Output.THRESHOLD)
					.withSource(HypeBlockSettings.Source.PARTICIPANTS).withDelaySeconds(0));
			waitFor(server, pos, HypeBlockStatus.OFFLINE, 0);
			server.runOnServer(s -> block(s, pos).join(s.getPlayerList().getPlayer(player)));
			waitFor(server, pos, HypeBlockStatus.ACTIVE, 15);
			context.setScreen(() -> new HypeBlockScreen(pos));
			context.waitTicks(10);
			context.takeScreenshot("hypeblock-screen-participants");
			context.setScreen(() -> null);

			// --- Sensor gone: offline, output off ---
			chat(context, "/hr fake off");
			server.waitFor(s -> HeartRates.get(player).isEmpty(), 200);
			waitFor(server, pos, HypeBlockStatus.OFFLINE, 0);
		}
	}

	private static HypeBlockEntity block(MinecraftServer server, BlockPos pos) {
		return (HypeBlockEntity) server.overworld().getBlockEntity(pos);
	}

	private static void settings(TestServerContext server, BlockPos pos, UnaryOperator<HypeBlockSettings> change) {
		server.runOnServer(s -> block(s, pos).applySettings(change.apply(block(s, pos).settings())));
	}

	private static void waitFor(TestServerContext server, BlockPos pos, HypeBlockStatus status, int power) {
		try {
			server.waitFor(s -> {
				BlockState state = s.overworld().getBlockState(pos);
				return state.getValue(HypeBlockBlock.STATUS) == status && state.getValue(HypeBlockBlock.POWER) == power;
			}, 200);
		} catch (AssertionError e) {
			BlockState state = server.computeOnServer(s -> s.overworld().getBlockState(pos));
			throw new AssertionError("Expected " + status + "/" + power + " but block is " + state, e);
		}
	}

	private static int countPulses(ClientGameTestContext context, TestServerContext server, BlockPos pos, int ticks) {
		int pulses = 0;
		int last = server.computeOnServer(s -> s.overworld().getBlockState(pos).getValue(HypeBlockBlock.POWER));
		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			int now = server.computeOnServer(s -> s.overworld().getBlockState(pos).getValue(HypeBlockBlock.POWER));
			if (now > 0 && last == 0) pulses++;
			last = now;
		}
		return pulses;
	}

	private static void chat(ClientGameTestContext context, String line) {
		context.getInput().pressKey(options -> options.keyChat);
		context.waitTicks(2);
		context.getInput().typeChars(line);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(2);
	}
}
