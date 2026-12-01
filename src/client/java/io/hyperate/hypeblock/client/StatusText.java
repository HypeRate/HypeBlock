package io.hyperate.hypeblock.client;

import io.hyperate.hypeblock.block.HypeBlockBlock;
import io.hyperate.hypeblock.block.HypeBlockEntity;
import io.hyperate.hypeblock.block.HypeBlockSettings;
import io.hyperate.hypeblock.block.HypeBlockStatus;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

/** One line describing a HypeBlock's state, shared by the settings screen and the look-at display. */
final class StatusText {
	static final int COLOR_OFFLINE = 0xFF9A9AA6;
	static final int COLOR_IDLE = 0xFFFFFFFF;
	static final int COLOR_COUNTING = 0xFFFFB347;
	static final int COLOR_ACTIVE = 0xFFFF5A6E;

	private StatusText() {}

	static Component of(HypeBlockEntity be) {
		HypeBlockStatus status = be.getBlockState().getValue(HypeBlockBlock.STATUS);
		Component base = switch (status) {
			case OFFLINE -> {
				if (be.settings().source() == HypeBlockSettings.Source.PARTICIPANTS && be.participants().isEmpty()) {
					yield Component.translatable("hypeblock.status.nobody");
				}
				if (be.settings().source() == HypeBlockSettings.Source.OWNER && be.owner() == null) {
					yield Component.translatable("hypeblock.status.no_owner");
				}
				yield Component.translatable("hypeblock.status.offline");
			}
			case IDLE -> Component.translatable("hypeblock.status.idle");
			case COUNTING -> Component.translatable("hypeblock.status.counting", be.countdownSeconds());
			// Heartbeat mode flips between IDLE and ACTIVE with every beat; keep the text steady.
			case ACTIVE -> Component.translatable(be.settings().output() == HypeBlockSettings.Output.HEARTBEAT
					? "hypeblock.output.heartbeat" : "hypeblock.status.active");
		};
		if (be.settings().output() == HypeBlockSettings.Output.HEARTBEAT && status == HypeBlockStatus.IDLE) {
			base = Component.translatable("hypeblock.output.heartbeat");
		}
		return be.groupBpm() > 0 ? Component.translatable("hypeblock.status.with_bpm", base, be.groupBpm()) : base;
	}

	static int color(BlockState state, HypeBlockEntity be) {
		HypeBlockStatus status = state.getValue(HypeBlockBlock.STATUS);
		if (be.settings().output() == HypeBlockSettings.Output.HEARTBEAT && status == HypeBlockStatus.IDLE) return COLOR_ACTIVE;
		return switch (status) {
			case OFFLINE -> COLOR_OFFLINE;
			case IDLE -> COLOR_IDLE;
			case COUNTING -> COLOR_COUNTING;
			case ACTIVE -> COLOR_ACTIVE;
		};
	}
}
