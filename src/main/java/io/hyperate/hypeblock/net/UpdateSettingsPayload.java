package io.hyperate.hypeblock.net;

import io.hyperate.hypeblock.HypeBlock;
import io.hyperate.hypeblock.block.HypeBlockSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: new settings for the HypeBlock at pos (owner or operator only). */
public record UpdateSettingsPayload(BlockPos pos, HypeBlockSettings settings) implements CustomPacketPayload {
	public static final Type<UpdateSettingsPayload> TYPE = new Type<>(HypeBlock.id("update_settings"));
	public static final StreamCodec<RegistryFriendlyByteBuf, UpdateSettingsPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, UpdateSettingsPayload::pos,
			HypeBlockSettings.STREAM_CODEC.cast(), UpdateSettingsPayload::settings,
			UpdateSettingsPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
