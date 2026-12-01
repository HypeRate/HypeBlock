package io.hyperate.hypeblock.net;

import io.hyperate.hypeblock.HypeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * Client → server: join or leave the HypeBlock at pos yourself, or (owner/operator) remove someone.
 * Nobody can add another player: taking part is always the player's own choice.
 */
public record ParticipationPayload(BlockPos pos, Action action, UUID target) implements CustomPacketPayload {
	public enum Action { JOIN, LEAVE, REMOVE }

	public static final Type<ParticipationPayload> TYPE = new Type<>(HypeBlock.id("participation"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ParticipationPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ParticipationPayload::pos,
			ByteBufCodecs.VAR_INT.map(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), ParticipationPayload::action,
			UUIDUtil.STREAM_CODEC, ParticipationPayload::target,
			ParticipationPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
