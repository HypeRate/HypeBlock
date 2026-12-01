package io.hyperate.hypeblock;

import com.mojang.brigadier.CommandDispatcher;
import io.hyperate.hypeblock.block.HypeBlockEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.OptionalInt;

/**
 * /hypeblock list               who currently shares a heart rate
 * /hypeblock bpm &lt;player&gt;       that player's BPM as the command result
 * /hypeblock value &lt;x y z&gt;      the group BPM a HypeBlock currently uses
 *
 * The result makes them usable from command blocks and data packs, for example
 * {@code execute as @a store result score @s bpm run hypeblock bpm @s}.
 * A missing value fails the command (result 0), so {@code execute if} can test for it.
 */
final class ServerCommands {
	private ServerCommands() {}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("hypeblock")
				.then(Commands.literal("list").executes(context -> {
					CommandSourceStack source = context.getSource();
					int sharing = 0;
					for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
						OptionalInt bpm = HeartRates.get(player.getUUID());
						if (bpm.isEmpty()) continue;
						sharing++;
						Component line = Component.translatable("hypeblock.command.list.entry", player.getDisplayName(), bpm.getAsInt());
						source.sendSuccess(() -> line, false);
					}
					if (sharing == 0) source.sendSuccess(() -> Component.translatable("hypeblock.command.list.none"), false);
					return sharing;
				}))
				.then(Commands.literal("bpm")
						.then(Commands.argument("player", EntityArgument.player()).executes(context -> {
							ServerPlayer player = EntityArgument.getPlayer(context, "player");
							OptionalInt bpm = HeartRates.get(player.getUUID());
							if (bpm.isEmpty()) {
								context.getSource().sendFailure(Component.translatable("hypeblock.command.bpm.none", player.getDisplayName()));
								return 0;
							}
							int value = bpm.getAsInt();
							context.getSource().sendSuccess(() -> Component.translatable("hypeblock.command.list.entry", player.getDisplayName(), value), false);
							return value;
						})))
				.then(Commands.literal("value")
						.then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> {
							BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
							if (!(context.getSource().getLevel().getBlockEntity(pos) instanceof HypeBlockEntity be)) {
								context.getSource().sendFailure(Component.translatable("hypeblock.command.value.no_block"));
								return 0;
							}
							int value = be.groupBpm();
							if (value <= 0) {
								context.getSource().sendFailure(Component.translatable("hypeblock.command.value.none"));
								return 0;
							}
							context.getSource().sendSuccess(() -> Component.translatable("hypeblock.command.value.result", value), false);
							return value;
						}))));
	}
}
