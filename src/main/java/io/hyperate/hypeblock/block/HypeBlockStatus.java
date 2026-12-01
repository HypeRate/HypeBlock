package io.hyperate.hypeblock.block;

import net.minecraft.util.StringRepresentable;

/** What the block shows (texture) and what its rule is doing right now. */
public enum HypeBlockStatus implements StringRepresentable {
	/** A needed heart rate is missing (participant offline, sensor off, nobody joined). Output off. */
	OFFLINE("offline"),
	/** All values there, output off. */
	IDLE("idle"),
	/** Threshold met, waiting for the delay to run out. Output still off. */
	COUNTING("counting"),
	/** Output on. */
	ACTIVE("active");

	private final String name;

	HypeBlockStatus(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}
}
