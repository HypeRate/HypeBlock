package io.hyperate.hypeblock.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * /hr &lt;ID&gt;           connect with a HypeRate ID
 * /hr                  show status
 * /hr off              disconnect and forget the ID
 * /hr fake &lt;bpm&gt;|off  test value without a sensor
 * /hr share on|off     send the heart rate to the server (for HypeBlocks)
 * /hr hud on|off|&lt;corner&gt;
 */
final class ClientCommands {
	private ClientCommands() {}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(literal("hr")
				.executes(ClientCommands::status)
				.then(literal("off").executes(context -> {
					HypeBlockConfig.get().deviceId = "";
					HypeBlockConfig.save();
					HypeRateClient.stop();
					context.getSource().sendFeedback(Component.translatable("hypeblock.command.disconnected"));
					return 1;
				}))
				.then(literal("fake")
						.then(literal("off").executes(context -> {
							HeartSource.setFake(0);
							context.getSource().sendFeedback(Component.translatable("hypeblock.command.fake_off"));
							return 1;
						}))
						.then(argument("bpm", IntegerArgumentType.integer(30, 250)).executes(context -> {
							int bpm = IntegerArgumentType.getInteger(context, "bpm");
							HeartSource.setFake(bpm);
							context.getSource().sendFeedback(Component.translatable("hypeblock.command.fake_on", bpm));
							return 1;
						})))
				.then(literal("share")
						.then(literal("on").executes(context -> setShare(context, true)))
						.then(literal("off").executes(context -> setShare(context, false))))
				.then(literal("hud")
						.then(literal("on").executes(context -> setHud(context, true, null)))
						.then(literal("off").executes(context -> setHud(context, false, null)))
						.then(literal("top_left").executes(context -> setHud(context, true, HypeBlockConfig.Corner.TOP_LEFT)))
						.then(literal("top_right").executes(context -> setHud(context, true, HypeBlockConfig.Corner.TOP_RIGHT)))
						.then(literal("bottom_left").executes(context -> setHud(context, true, HypeBlockConfig.Corner.BOTTOM_LEFT)))
						.then(literal("bottom_right").executes(context -> setHud(context, true, HypeBlockConfig.Corner.BOTTOM_RIGHT))))
				.then(argument("id", StringArgumentType.word()).executes(context -> {
					String id = StringArgumentType.getString(context, "id").trim();
					if (!HypeRateClient.DEVICE_ID.matcher(id).matches()) {
						context.getSource().sendError(Component.translatable("hypeblock.command.invalid_id"));
						return 0;
					}
					HypeBlockConfig.get().deviceId = id;
					HypeBlockConfig.save();
					HypeRateClient.restart();
					context.getSource().sendFeedback(Component.translatable("hypeblock.command.connecting", id));
					return 1;
				})));
	}

	private static int status(CommandContext<FabricClientCommandSource> context) {
		HypeBlockConfig config = HypeBlockConfig.get();
		FabricClientCommandSource source = context.getSource();
		if (config.deviceId.isEmpty()) {
			source.sendFeedback(Component.translatable("hypeblock.command.help"));
		} else {
			String state = HypeRateClient.state().name().toLowerCase();
			source.sendFeedback(Component.translatable("hypeblock.command.status", config.deviceId,
					Component.translatable("hypeblock.state." + state)));
		}
		int bpm = HeartSource.current();
		if (bpm > 0) source.sendFeedback(Component.translatable("hypeblock.command.current", bpm));
		source.sendFeedback(Component.translatable(config.share ? "hypeblock.command.share_on" : "hypeblock.command.share_off"));
		return 1;
	}

	private static int setShare(CommandContext<FabricClientCommandSource> context, boolean share) {
		HypeBlockConfig.get().share = share;
		HypeBlockConfig.save();
		context.getSource().sendFeedback(Component.translatable(share ? "hypeblock.command.share_on" : "hypeblock.command.share_off"));
		return 1;
	}

	private static int setHud(CommandContext<FabricClientCommandSource> context, boolean show, HypeBlockConfig.Corner corner) {
		HypeBlockConfig config = HypeBlockConfig.get();
		config.showHud = show;
		if (corner != null) config.hudCorner = corner;
		HypeBlockConfig.save();
		context.getSource().sendFeedback(Component.translatable(show ? "hypeblock.command.hud_on" : "hypeblock.command.hud_off"));
		return 1;
	}
}
