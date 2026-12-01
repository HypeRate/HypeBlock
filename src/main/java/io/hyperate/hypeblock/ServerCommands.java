package io.hyperate.hypeblock;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.OptionalInt;

/** /hypeblock list: shows which players currently share a heart rate with the server. */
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
				})));
	}
}
