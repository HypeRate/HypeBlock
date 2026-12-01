package io.hyperate.hypeblock;

import io.hyperate.hypeblock.block.HypeBlockEntity;
import io.hyperate.hypeblock.net.HeartRatePayload;
import io.hyperate.hypeblock.net.ParticipationPayload;
import io.hyperate.hypeblock.net.UpdateSettingsPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Receives what clients send and checks every request before it touches a block. */
final class ServerNetworking {
	/** Same reach as opening the block: players must stand near it to change it. */
	private static final double MAX_DISTANCE_SQR = 8 * 8;

	private ServerNetworking() {}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(HeartRatePayload.TYPE, HeartRatePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UpdateSettingsPayload.TYPE, UpdateSettingsPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ParticipationPayload.TYPE, ParticipationPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(HeartRatePayload.TYPE,
				(payload, context) -> HeartRates.update(context.player().getUUID(), payload.bpm()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HeartRates.remove(handler.getPlayer().getUUID()));

		ServerPlayNetworking.registerGlobalReceiver(UpdateSettingsPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			HypeBlockEntity be = blockNear(player, payload.pos());
			if (be == null) return;
			if (!canEdit(player, be)) {
				player.sendSystemMessage(Component.translatable("hypeblock.message.not_owner", be.ownerName()));
				return;
			}
			be.applySettings(payload.settings());
		});

		ServerPlayNetworking.registerGlobalReceiver(ParticipationPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			HypeBlockEntity be = blockNear(player, payload.pos());
			if (be == null) return;
			switch (payload.action()) {
				case JOIN -> {
					if (!be.join(player)) player.sendSystemMessage(Component.translatable("hypeblock.message.full", HypeBlockEntity.MAX_PARTICIPANTS));
				}
				case LEAVE -> be.removeParticipant(player.getUUID());
				case REMOVE -> {
					if (payload.target().equals(player.getUUID()) || canEdit(player, be)) be.removeParticipant(payload.target());
				}
			}
		});
	}

	static boolean canEdit(ServerPlayer player, HypeBlockEntity be) {
		return be.owner() == null
				|| be.owner().equals(player.getUUID())
				|| Commands.LEVEL_GAMEMASTERS.check(player.permissions());
	}

	private static HypeBlockEntity blockNear(ServerPlayer player, BlockPos pos) {
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_DISTANCE_SQR) return null;
		if (!player.level().isLoaded(pos)) return null;
		return player.level().getBlockEntity(pos) instanceof HypeBlockEntity be ? be : null;
	}
}
