package io.hyperate.hypeblock.client;

/** The heart rate the mod uses on this client: a test value from /hr fake wins over HypeRate. */
public final class HeartSource {
	private static volatile int fakeBpm;
	private static volatile boolean fakeLabelled = true;

	private HeartSource() {}

	public static int current() {
		int fake = fakeBpm;
		return fake > 0 ? fake : HypeRateClient.current();
	}

	/** True while a /hr fake value is shown with its "(test)" label. */
	public static boolean isFake() {
		return fakeBpm > 0 && fakeLabelled;
	}

	public static void setFake(int bpm) {
		setFake(bpm, true);
	}

	/** labelled = false is for the screenshots in the sample world builder, so they look like a real sensor. */
	public static void setFake(int bpm, boolean labelled) {
		fakeBpm = Math.max(0, bpm);
		fakeLabelled = labelled;
	}
}
