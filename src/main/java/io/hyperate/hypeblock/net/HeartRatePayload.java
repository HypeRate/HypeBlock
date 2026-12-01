package io.hyperate.hypeblock.net;

import io.hyperate.hypeblock.HypeBlock;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server, about once a second: the player's current heart rate, 0 if there is none. */
public record HeartRatePayload(int bpm) implements CustomPacketPayload {
	public static final Type<HeartRatePayload> TYPE = new Type<>(HypeBlock.id("heart_rate"));
	public static final StreamCodec<RegistryFriendlyByteBuf, HeartRatePayload> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, HeartRatePayload::bpm, HeartRatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
