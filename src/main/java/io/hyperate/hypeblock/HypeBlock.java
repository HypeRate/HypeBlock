package io.hyperate.hypeblock;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Consumer;

/** Common entry point: runs on dedicated servers and on the integrated server in singleplayer. */
public class HypeBlock implements ModInitializer {
	public static final String MOD_ID = "hypeblock";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/** Set by the client entry point; opens the HypeBlock settings screen. No-op on dedicated servers. */
	public static Consumer<BlockPos> openScreen = pos -> {};

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		ModBlocks.init();
		ServerNetworking.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> ServerCommands.register(dispatcher));
	}
}
