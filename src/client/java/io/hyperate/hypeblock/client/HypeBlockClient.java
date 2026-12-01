package io.hyperate.hypeblock.client;

import io.hyperate.hypeblock.HypeBlock;
import io.hyperate.hypeblock.net.HeartRatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class HypeBlockClient implements ClientModInitializer {
	private static final int SEND_INTERVAL_TICKS = 20;
	private int ticks;
	private int lastSent = -1;

	@Override
	public void onInitializeClient() {
		HypeBlockConfig.load();
		HypeRateClient.restart();

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, HypeBlock.id("heart"), new HeartHud());
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, HypeBlock.id("look_at"), new LookAtHud());
		HypeBlock.openScreen = pos -> Minecraft.getInstance().gui.setScreen(new HypeBlockScreen(pos));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> ClientCommands.register(dispatcher));
		ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			lastSent = -1;
			client.execute(() -> onJoin(client));
		});
	}

	private void onTick(Minecraft client) {
		if (client.player == null || ++ticks < SEND_INTERVAL_TICKS) return;
		ticks = 0;
		if (!ClientPlayNetworking.canSend(HeartRatePayload.TYPE)) return; // server without HypeBlock
		int bpm = HypeBlockConfig.get().share ? HeartSource.current() : 0;
		// Send every second while there is a value (the server treats silence as "sensor gone"),
		// and once when it goes away.
		if (bpm > 0 || lastSent != 0) {
			ClientPlayNetworking.send(new HeartRatePayload(bpm));
			lastSent = bpm;
		}
	}

	private static void onJoin(Minecraft client) {
		if (client.player == null) return;
		HypeBlockConfig config = HypeBlockConfig.get();
		if (config.deviceId.isEmpty()) {
			client.player.sendSystemMessage(Component.translatable("hypeblock.chat.setup"));
		} else if (config.share && !client.isLocalServer() && ClientPlayNetworking.canSend(HeartRatePayload.TYPE)) {
			client.player.sendSystemMessage(Component.translatable("hypeblock.chat.sharing"));
		}
	}
}
