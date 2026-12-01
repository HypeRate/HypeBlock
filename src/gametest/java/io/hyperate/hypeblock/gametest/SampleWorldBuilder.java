package io.hyperate.hypeblock.gametest;

import io.hyperate.hypeblock.HeartRates;
import io.hyperate.hypeblock.ModBlocks;
import io.hyperate.hypeblock.block.HypeBlockBlock;
import io.hyperate.hypeblock.block.HypeBlockEntity;
import io.hyperate.hypeblock.block.HypeBlockSettings;
import io.hyperate.hypeblock.client.HeartSource;
import io.hyperate.hypeblock.client.HypeBlockScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Builds the "HypeBlock Showcase" sample world and takes the screenshots for README and website.
 * Only runs with HYPEBLOCK_SAMPLE_WORLD=1:
 *
 *   HYPEBLOCK_SAMPLE_WORLD=1 ./gradlew runClientGameTest
 *
 * Output: build/sample-world/HypeBlock Showcase/ (the save) and build/run/clientGameTest/screenshots/.
 *
 * Layout: a stone walkway along +x, five stations on its south side, each with a sign.
 * All blocks are ownerless and use "participants", so every player can try them by pressing Join.
 */
public class SampleWorldBuilder implements FabricClientGameTest {
	static final String WORLD_NAME = "HypeBlock Showcase";
	private static final int[] STATION_X = {4, 20, 36, 52, 68};

	private int y; // standing height (first air block above the grass)

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"1".equals(System.getenv("HYPEBLOCK_SAMPLE_WORLD"))) return;
		context.getInput().resizeWindow(1600, 900);
		context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));

		Path save;
		try (TestSingleplayerContext sp = context.worldBuilder()
				.setUseConsistentSettings(false)
				.adjustSettings(this::flatCreative)
				.create()) {
			sp.getConnection().waitForChunksRender();
			TestServerContext server = sp.getServer();
			save = sp.getWorldSave().getSaveDirectory();
			UUID player = context.computeOnClient(client -> client.player.getUUID());

			server.runOnServer(this::build);
			context.waitTicks(40);
			sp.getConnection().waitForChunksRender();

			shots(context, server, player);

			// Leave the world clean for players: no participants, player back at spawn with some blocks.
			context.runOnClient(client -> HeartSource.setFake(0));
			server.runOnServer(s -> {
				for (BlockPos pos : hypeBlocks()) block(s, pos).removeParticipant(player);
				ServerPlayer p = s.getPlayerList().getPlayer(player);
				p.getInventory().clearContent();
				p.getInventory().add(new net.minecraft.world.item.ItemStack(ModBlocks.HYPEBLOCK_ITEM, 16));
				p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REDSTONE, 64));
				p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REDSTONE_LAMP, 32));
				p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REPEATER, 16));
				p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICKY_PISTON, 16));
			});
			tp(server, -2.5, y, -0.5, -90, 10);
			context.waitTicks(20);
		}
		copySave(save, Path.of("..", "sample-world", WORLD_NAME));
		context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.FULL));
	}

	private void flatCreative(WorldCreationUiState ui) {
		ui.setName(WORLD_NAME);
		ui.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
		ui.setAllowCommands(true);
		ui.setGenerateStructures(false);
		Stream.concat(ui.getNormalPresetList().stream(), ui.getAltPresetList().stream())
				.filter(entry -> entry.preset().is(WorldPresets.FLAT))
				.findFirst()
				.ifPresent(ui::setWorldType);
	}

	// ---------------------------------------------------------------- build

	private void build(MinecraftServer server) {
		ServerLevel level = server.overworld();
		y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
		int ground = y - 1;

		GameRules rules = level.getGameRules();
		rules.set(GameRules.ADVANCE_TIME, false, server);
		rules.set(GameRules.ADVANCE_WEATHER, false, server);
		rules.set(GameRules.SPAWN_MOBS, false, server);
		rules.set(GameRules.SPAWN_MONSTERS, false, server);
		rules.set(GameRules.COMMAND_BLOCK_OUTPUT, false, server);
		run(server, "time set noon");
		run(server, "setworldspawn -2 " + y + " -1");
		run(server, "weather clear");

		// Walkway
		for (int x = -6; x <= 76; x++) {
			for (int z = -2; z <= 0; z++) set(level, x, ground, z, Blocks.SMOOTH_STONE.defaultBlockState());
		}
		sign(level, -2, y, 1, "HypeBlock", "/hr <your ID>", "Right-click a", "block, Join!");

		heartbeat(level, STATION_X[0], ground);
		strength(level, STATION_X[1], ground);
		calmDoor(level, STATION_X[2], ground);
		bridge(level, STATION_X[3], ground);
		commandBlock(server, level, STATION_X[4], ground);
		run(server, "kill @e[type=!player]"); // slimes from the flat world generator
	}

	/** 1: a heart of redstone lamps in the floor, dust on top, beating with the heartbeat output. */
	private void heartbeat(ServerLevel level, int ox, int ground) {
		sign(level, ox - 2, y, 1, "Heartbeat", "Join the block:", "the heart beats", "with your pulse");
		hypeBlock(level, ox, y, 2, s -> s.withOutput(HypeBlockSettings.Output.HEARTBEAT));
		set(level, ox, y, 3, Blocks.REDSTONE_WIRE.defaultBlockState());
		String[] heart = {
				"...#...",
				"..###..",
				".#####.",
				"#######",
				"#######",
				".##.##.",
		};
		for (int row = 0; row < heart.length; row++) {
			for (int col = 0; col < 7; col++) {
				if (heart[row].charAt(col) != '#') continue;
				int x = ox - 3 + col;
				int z = 4 + row;
				set(level, x, ground, z, Blocks.REDSTONE_LAMP.defaultBlockState());
				set(level, x, y, z, Blocks.REDSTONE_WIRE.defaultBlockState());
			}
		}
	}

	/** 2: fifteen lamps in a row; dust loses one level per block, so the lit length shows the BPM. */
	private void strength(ServerLevel level, int ox, int ground) {
		sign(level, ox - 2, y, 1, "Signal strength", "More lamps =", "higher pulse", "(60-160 BPM)");
		hypeBlock(level, ox, y, 2, s -> s.withOutput(HypeBlockSettings.Output.STRENGTH));
		for (int i = 0; i < 15; i++) {
			set(level, ox, ground, 3 + i, Blocks.REDSTONE_LAMP.defaultBlockState());
			set(level, ox, y, 3 + i, Blocks.REDSTONE_WIRE.defaultBlockState());
			set(level, ox - 1, ground, 3 + i, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
			set(level, ox + 1, ground, 3 + i, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
		}
	}

	/** 3: an iron door in a wall that only opens after 5 calm seconds below 80 BPM. */
	private void calmDoor(ServerLevel level, int ox, int ground) {
		sign(level, ox - 3, y, 1, "Calm door", "Stay below", "80 BPM for 5 s", "to open it");
		BlockState wall = Blocks.STONE_BRICKS.defaultBlockState();
		for (int x = ox - 2; x <= ox + 2; x++) {
			for (int h = 0; h < 4; h++) set(level, x, y + h, 4, wall);
		}
		// small room behind the door with the "treasure"
		for (int x = ox - 2; x <= ox + 2; x++) {
			for (int z = 5; z <= 8; z++) {
				for (int h = 0; h < 4; h++) {
					boolean edge = x == ox - 2 || x == ox + 2 || z == 8 || h == 3;
					set(level, x, y + h, z, edge ? wall : Blocks.AIR.defaultBlockState());
				}
			}
		}
		set(level, ox, y, 7, Blocks.DIAMOND_BLOCK.defaultBlockState());
		set(level, ox, y + 2, 7, Blocks.GLOWSTONE.defaultBlockState());
		BlockState door = Blocks.IRON_DOOR.defaultBlockState()
				.setValue(DoorBlock.FACING, Direction.NORTH)
				.setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
		set(level, ox, y, 4, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		set(level, ox, y + 1, 4, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		hypeBlock(level, ox + 1, y, 4, s -> s.withTrigger(HypeBlockSettings.Trigger.BELOW).withThreshold(80).withDelaySeconds(5));
	}

	/** 4: the HypeBridge from the concept: warning lamp over 110 BPM, the bridge opens after 5 s over 110. */
	private void bridge(ServerLevel level, int ox, int ground) {
		sign(level, ox - 3, y, 1, "HypeBridge", "110+ BPM: lamp", "110+ for 5 s:", "bridge opens!");
		for (int z = 5; z <= 11; z++) {
			// lava pit: two lava columns left of the bridge, lava under it
			set(level, ox - 2, ground, z, Blocks.LAVA.defaultBlockState());
			set(level, ox - 1, ground, z, Blocks.LAVA.defaultBlockState());
			set(level, ox - 2, ground - 1, z, Blocks.LAVA.defaultBlockState());
			set(level, ox - 1, ground - 1, z, Blocks.LAVA.defaultBlockState());
			set(level, ox, ground - 1, z, Blocks.LAVA.defaultBlockState());
			set(level, ox - 3, ground, z, Blocks.STONE_BRICKS.defaultBlockState());
			set(level, ox - 3, y, z, Blocks.GLASS.defaultBlockState());
			// bridge: iron trapdoors on the top half, opened by the dust line on the right
			set(level, ox, ground, z, Blocks.IRON_TRAPDOOR.defaultBlockState()
					.setValue(TrapDoorBlock.HALF, Half.TOP)
					.setValue(TrapDoorBlock.FACING, Direction.EAST));
			set(level, ox + 1, ground, z, Blocks.STONE_BRICKS.defaultBlockState());
			set(level, ox + 1, y, z, Blocks.REDSTONE_WIRE.defaultBlockState());
			set(level, ox + 1, y + 1, z, Blocks.GLASS.defaultBlockState());
		}
		for (int x = ox - 3; x <= ox + 1; x++) {
			set(level, x, ground, 4, Blocks.SMOOTH_STONE.defaultBlockState());
			set(level, x, ground, 12, Blocks.SMOOTH_STONE.defaultBlockState());
		}
		set(level, ox, y, 13, Blocks.GOLD_BLOCK.defaultBlockState());
		// trigger block feeds the dust line, warning block lights the lamp on top of it
		hypeBlock(level, ox + 1, y, 4, s -> s.withThreshold(110).withDelaySeconds(5));
		hypeBlock(level, ox - 2, y, 3, s -> s.withThreshold(110).withDelaySeconds(0));
		set(level, ox - 2, y + 1, 3, Blocks.REDSTONE_LAMP.defaultBlockState());
	}

	/** 5: for experts: a repeating command block writes every player's BPM into a scoreboard. */
	private void commandBlock(MinecraftServer server, ServerLevel level, int ox, int ground) {
		sign(level, ox - 2, y, 1, "For experts", "Command block", "puts your BPM", "in the sidebar");
		run(server, "scoreboard objectives add bpm dummy {\"text\":\"Heart rate\",\"color\":\"red\"}");
		run(server, "scoreboard objectives setdisplay sidebar bpm");
		set(level, ox, y, 3, Blocks.REPEATING_COMMAND_BLOCK.defaultBlockState());
		if (level.getBlockEntity(new BlockPos(ox, y, 3)) instanceof CommandBlockEntity cb) {
			cb.getCommandBlock().setCommand("execute as @a store result score @s bpm run hypeblock bpm @s");
			cb.getCommandBlock().setTrackOutput(false);
			cb.setAutomatic(true);
			cb.setChanged();
		}
		sign(level, ox + 2, y, 1, "Command:", "hypeblock bpm", "<player>", "hypeblock value");
	}

	// ---------------------------------------------------------------- screenshots

	private void shots(ClientGameTestContext context, TestServerContext server, UUID player) {
		server.runOnServer(s -> {
			for (BlockPos pos : hypeBlocks()) block(s, pos).join(s.getPlayerList().getPlayer(player));
			// spectator: no hand, no hotbar in the pictures; sidebar only for the command block shot
			run(s, "gamemode spectator @a");
			run(s, "scoreboard objectives setdisplay sidebar");
		});
		bpm(context, server, player, 118);

		// Overview along the walkway
		look(server, -7, y + 6, -7, 28, y, 9);
		context.waitTicks(40);
		context.takeScreenshot("showcase-overview");

		// 1 Heartbeat: from above, catch a beat
		int ox = STATION_X[0];
		look(server, ox + 0.5, y + 9, -0.5, ox + 0.5, y, 6.5);
		context.waitTicks(30);
		BlockPos heartBlock = new BlockPos(ox, y, 2);
		BlockPos heartLamp = new BlockPos(ox, y - 1, 7);
		server.waitFor(s -> s.overworld().getBlockState(heartLamp).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT), 100);
		context.waitTicks(1);
		context.takeScreenshot("showcase-heartbeat");

		// 2 Signal strength at 118 BPM: 9 of 15 lamps
		ox = STATION_X[1];
		look(server, ox - 4.5, y + 5, 0.5, ox + 0.5, y, 9);
		context.waitTicks(30);
		context.takeScreenshot("showcase-strength");

		// 3 Calm door: calm down and wait
		ox = STATION_X[2];
		bpm(context, server, player, 72);
		look(server, ox + 0.5, y + 2, -2.5, ox + 0.5, y + 1, 6);
		BlockPos door = new BlockPos(ox, y, 4);
		server.waitFor(s -> s.overworld().getBlockState(door).getValue(DoorBlock.OPEN), 200);
		context.waitTicks(20);
		context.takeScreenshot("showcase-calm-door");

		// 4 HypeBridge: warning first, then the bridge opens
		ox = STATION_X[3];
		bpm(context, server, player, 124);
		look(server, ox + 5.5, y + 5, 0.5, ox - 0.5, y - 1, 8);
		context.waitTicks(25);
		context.takeScreenshot("showcase-bridge-warning");
		BlockPos trapdoor = new BlockPos(ox, y - 1, 6);
		server.waitFor(s -> s.overworld().getBlockState(trapdoor).getValue(TrapDoorBlock.OPEN), 200);
		context.waitTicks(10);
		context.takeScreenshot("showcase-bridge-open");

		// 5 Command block + sidebar
		ox = STATION_X[4];
		bpm(context, server, player, 96);
		server.runOnServer(s -> run(s, "scoreboard objectives setdisplay sidebar bpm"));
		look(server, ox + 0.5, y + 2.5, -2.5, ox + 0.5, y + 0.5, 3.5);
		context.waitTicks(40);
		context.takeScreenshot("showcase-command-block");

		// Settings screen of the bridge trigger block
		context.setScreen(() -> new HypeBlockScreen(new BlockPos(STATION_X[3] + 1, y, 4)));
		context.waitTicks(10);
		context.takeScreenshot("showcase-settings");
		context.setScreen(() -> null);
		server.runOnServer(s -> run(s, "gamemode creative @a"));
	}

	private void look(TestServerContext server, double x, double py, double z, double tx, double ty, double tz) {
		server.runOnServer(s -> run(s, String.format(java.util.Locale.ROOT,
				"tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, py, z, tx, ty, tz)));
	}

	private static void bpm(ClientGameTestContext context, TestServerContext server, UUID player, int bpm) {
		context.runOnClient(client -> HeartSource.setFake(bpm, false));
		server.waitFor(s -> HeartRates.get(player).orElse(0) == bpm, 100);
	}

	private void tp(TestServerContext server, double x, double py, double z, float yaw, float pitch) {
		server.runOnServer(s -> run(s, String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, py, z, yaw, pitch)));
	}

	// ---------------------------------------------------------------- helpers

	private List<BlockPos> hypeBlocks() {
		return List.of(
				new BlockPos(STATION_X[0], y, 2),
				new BlockPos(STATION_X[1], y, 2),
				new BlockPos(STATION_X[2] + 1, y, 4),
				new BlockPos(STATION_X[3] + 1, y, 4),
				new BlockPos(STATION_X[3] - 2, y, 3));
	}

	private static HypeBlockEntity block(MinecraftServer server, BlockPos pos) {
		return (HypeBlockEntity) server.overworld().getBlockEntity(pos);
	}

	private static void hypeBlock(ServerLevel level, int x, int y, int z, UnaryOperator<HypeBlockSettings> settings) {
		BlockPos pos = new BlockPos(x, y, z);
		level.setBlockAndUpdate(pos, ModBlocks.HYPEBLOCK.defaultBlockState());
		HypeBlockEntity be = (HypeBlockEntity) level.getBlockEntity(pos);
		be.applySettings(settings.apply(HypeBlockSettings.DEFAULT.withSource(HypeBlockSettings.Source.PARTICIPANTS)));
	}

	private static void sign(ServerLevel level, int x, int y, int z, String... lines) {
		BlockPos pos = new BlockPos(x, y, z);
		// rotation 8: the front faces north, towards the walkway
		level.setBlockAndUpdate(pos, Blocks.DARK_OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8));
		if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
			List<Component> text = Stream.of(lines).map(l -> (Component) Component.literal(l)).toList();
			sign.setText(new SignText(text, text, DyeColor.WHITE, true), SignTextSlot.FRONT);
			sign.setWaxed(true);
			sign.setChanged();
			level.sendBlockUpdated(pos, sign.getBlockState(), sign.getBlockState(), 3);
		}
	}

	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		level.setBlock(new BlockPos(x, y, z), state, 3);
	}

	private static void run(MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
	}

	private static void copySave(Path from, Path relativeTo) {
		Path target = Path.of(System.getProperty("user.dir")).resolve(relativeTo).normalize();
		try {
			if (Files.exists(target)) {
				try (Stream<Path> old = Files.walk(target)) {
					old.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
				}
			}
			try (Stream<Path> files = Files.walk(from)) {
				for (Path p : (Iterable<Path>) files::iterator) {
					if (p.getFileName().toString().equals("session.lock")) continue;
					Path dest = target.resolve(from.relativize(p).toString());
					if (Files.isDirectory(p)) Files.createDirectories(dest);
					else Files.copy(p, dest);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
