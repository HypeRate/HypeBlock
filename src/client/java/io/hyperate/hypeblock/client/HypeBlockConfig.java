package io.hyperate.hypeblock.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.hyperate.hypeblock.HypeBlock;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Client settings in config/hypeblock.json. */
public final class HypeBlockConfig {
	public enum Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypeblock.json");
	private static HypeBlockConfig instance;

	/** HypeRate ID shown in the HypeRate app (the part after hyperate.io/ in the overlay link). */
	public String deviceId = "";
	/** Send the heart rate to the Minecraft server so HypeBlocks can use it. */
	public boolean share = true;
	public boolean showHud = true;
	public Corner hudCorner = Corner.TOP_LEFT;
	/** Developers only: your own HypeRate API key instead of the one built into the mod. */
	public String apiKey = "";

	public static HypeBlockConfig get() {
		if (instance == null) load();
		return instance;
	}

	public static synchronized void load() {
		HypeBlockConfig loaded = null;
		if (Files.exists(FILE)) {
			try {
				loaded = GSON.fromJson(Files.readString(FILE), HypeBlockConfig.class);
			} catch (Exception e) {
				HypeBlock.LOGGER.warn("Could not read {}, using defaults: {}", FILE, e.getMessage());
			}
		}
		instance = loaded != null ? loaded : new HypeBlockConfig();
		if (instance.deviceId == null) instance.deviceId = "";
		if (instance.apiKey == null) instance.apiKey = "";
		if (instance.hudCorner == null) instance.hudCorner = Corner.TOP_LEFT;
	}

	public static synchronized void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
			Files.writeString(temp, GSON.toJson(get()));
			Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			HypeBlock.LOGGER.warn("Could not save {}: {}", FILE, e.getMessage());
		}
	}
}
