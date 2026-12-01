package io.hyperate.hypeblock.client;

/** The heart rate the mod uses on this client: a test value from /hr fake wins over HypeRate. */
public final class HeartSource {
	private static volatile int fakeBpm;

	private HeartSource() {}

	public static int current() {
		int fake = fakeBpm;
		return fake > 0 ? fake : HypeRateClient.current();
	}

	public static boolean isFake() {
		return fakeBpm > 0;
	}

	public static void setFake(int bpm) {
		fakeBpm = Math.max(0, bpm);
	}
}
