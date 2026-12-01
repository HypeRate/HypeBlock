package io.hyperate.hypeblock.block;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Everything a player can set on a HypeBlock. Immutable; the block entity swaps the whole object. */
public record HypeBlockSettings(
		Source source,
		Aggregate aggregate,
		Output output,
		Trigger trigger,
		int threshold,
		int delaySeconds,
		int strengthMin,
		int strengthMax) {

	public enum Source { OWNER, PARTICIPANTS }
	public enum Aggregate { AVERAGE, MAX }
	public enum Output { THRESHOLD, STRENGTH, HEARTBEAT }
	public enum Trigger { ABOVE, BELOW }

	public static final int MIN_BPM = 40;
	public static final int MAX_BPM = 220;
	public static final int MAX_DELAY_SECONDS = 60;
	/** Signal strength needs some room between the ends of its range. */
	public static final int MIN_STRENGTH_SPAN = 10;

	public static final HypeBlockSettings DEFAULT = new HypeBlockSettings(
			Source.OWNER, Aggregate.AVERAGE, Output.THRESHOLD, Trigger.ABOVE, 110, 5, 60, 160);

	public static final StreamCodec<ByteBuf, HypeBlockSettings> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public HypeBlockSettings decode(ByteBuf buf) {
			return new HypeBlockSettings(
					pick(Source.values(), ByteBufCodecs.VAR_INT.decode(buf)),
					pick(Aggregate.values(), ByteBufCodecs.VAR_INT.decode(buf)),
					pick(Output.values(), ByteBufCodecs.VAR_INT.decode(buf)),
					pick(Trigger.values(), ByteBufCodecs.VAR_INT.decode(buf)),
					ByteBufCodecs.VAR_INT.decode(buf),
					ByteBufCodecs.VAR_INT.decode(buf),
					ByteBufCodecs.VAR_INT.decode(buf),
					ByteBufCodecs.VAR_INT.decode(buf)).clamped();
		}

		@Override
		public void encode(ByteBuf buf, HypeBlockSettings s) {
			ByteBufCodecs.VAR_INT.encode(buf, s.source.ordinal());
			ByteBufCodecs.VAR_INT.encode(buf, s.aggregate.ordinal());
			ByteBufCodecs.VAR_INT.encode(buf, s.output.ordinal());
			ByteBufCodecs.VAR_INT.encode(buf, s.trigger.ordinal());
			ByteBufCodecs.VAR_INT.encode(buf, s.threshold);
			ByteBufCodecs.VAR_INT.encode(buf, s.delaySeconds);
			ByteBufCodecs.VAR_INT.encode(buf, s.strengthMin);
			ByteBufCodecs.VAR_INT.encode(buf, s.strengthMax);
		}
	};

	/** Keeps every value in its allowed range; the server applies this to whatever a client sends. */
	public HypeBlockSettings clamped() {
		int min = clamp(strengthMin, MIN_BPM, MAX_BPM - MIN_STRENGTH_SPAN);
		int max = clamp(strengthMax, min + MIN_STRENGTH_SPAN, MAX_BPM);
		return new HypeBlockSettings(source, aggregate, output, trigger,
				clamp(threshold, MIN_BPM, MAX_BPM), clamp(delaySeconds, 0, MAX_DELAY_SECONDS), min, max);
	}

	public HypeBlockSettings withSource(Source v) { return new HypeBlockSettings(v, aggregate, output, trigger, threshold, delaySeconds, strengthMin, strengthMax); }
	public HypeBlockSettings withAggregate(Aggregate v) { return new HypeBlockSettings(source, v, output, trigger, threshold, delaySeconds, strengthMin, strengthMax); }
	public HypeBlockSettings withOutput(Output v) { return new HypeBlockSettings(source, aggregate, v, trigger, threshold, delaySeconds, strengthMin, strengthMax); }
	public HypeBlockSettings withTrigger(Trigger v) { return new HypeBlockSettings(source, aggregate, output, v, threshold, delaySeconds, strengthMin, strengthMax); }
	public HypeBlockSettings withThreshold(int v) { return new HypeBlockSettings(source, aggregate, output, trigger, v, delaySeconds, strengthMin, strengthMax).clamped(); }
	public HypeBlockSettings withDelaySeconds(int v) { return new HypeBlockSettings(source, aggregate, output, trigger, threshold, v, strengthMin, strengthMax).clamped(); }
	public HypeBlockSettings withStrengthMin(int v) { return new HypeBlockSettings(source, aggregate, output, trigger, threshold, delaySeconds, Math.min(v, strengthMax - MIN_STRENGTH_SPAN), strengthMax).clamped(); }
	public HypeBlockSettings withStrengthMax(int v) { return new HypeBlockSettings(source, aggregate, output, trigger, threshold, delaySeconds, strengthMin, Math.max(v, strengthMin + MIN_STRENGTH_SPAN)).clamped(); }

	public void save(ValueOutput out) {
		out.putString("source", source.name());
		out.putString("aggregate", aggregate.name());
		out.putString("output", output.name());
		out.putString("trigger", trigger.name());
		out.putInt("threshold", threshold);
		out.putInt("delay", delaySeconds);
		out.putInt("strength_min", strengthMin);
		out.putInt("strength_max", strengthMax);
	}

	public static HypeBlockSettings load(ValueInput in) {
		HypeBlockSettings d = DEFAULT;
		return new HypeBlockSettings(
				parse(Source.class, in.getStringOr("source", ""), d.source),
				parse(Aggregate.class, in.getStringOr("aggregate", ""), d.aggregate),
				parse(Output.class, in.getStringOr("output", ""), d.output),
				parse(Trigger.class, in.getStringOr("trigger", ""), d.trigger),
				in.getIntOr("threshold", d.threshold),
				in.getIntOr("delay", d.delaySeconds),
				in.getIntOr("strength_min", d.strengthMin),
				in.getIntOr("strength_max", d.strengthMax)).clamped();
	}

	private static int clamp(int v, int min, int max) {
		return Math.max(min, Math.min(max, v));
	}

	private static <E> E pick(E[] values, int ordinal) {
		return values[Math.floorMod(ordinal, values.length)];
	}

	private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
		try {
			return Enum.valueOf(type, name);
		} catch (IllegalArgumentException e) {
			return fallback;
		}
	}
}
