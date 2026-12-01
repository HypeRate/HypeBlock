package io.hyperate.hypeblock.block;

import io.hyperate.hypeblock.HeartRates;
import io.hyperate.hypeblock.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Stores owner, participants and settings, and runs the rule on the server every tick.
 * The client copy gets the same data plus the live values (status, group BPM, per-participant BPM)
 * through the block entity update packet, for the settings screen and the look-at display.
 */
public class HypeBlockEntity extends BlockEntity {
	public static final int MAX_PARTICIPANTS = 16;
	/** Length of one redstone pulse in heartbeat mode. */
	private static final int PULSE_TICKS = 2;
	private static final int SYNC_INTERVAL_TICKS = 5;

	public record Participant(UUID id, String name) {}

	// Saved
	private UUID owner;
	private String ownerName = "";
	private final Map<UUID, String> participants = new LinkedHashMap<>();
	private HypeBlockSettings settings = HypeBlockSettings.DEFAULT;
	/** Bumped on every settings or participant change so an open screen knows to rebuild. */
	private int revision;

	// Live (server computes, client receives)
	private int groupBpm = -1;
	private int countdownSeconds;
	private int[] participantBpm = new int[0];

	// Runtime only
	private int conditionTicks;
	private double beatPhase;
	private int pulseTicks;
	private boolean dirty = true;
	private int syncCooldown;

	public HypeBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.HYPEBLOCK_ENTITY, pos, state);
	}

	// ---- Rule ----

	public static void serverTick(Level level, BlockPos pos, BlockState state, HypeBlockEntity be) {
		be.tickRule(level, pos, state);
	}

	private void tickRule(Level level, BlockPos pos, BlockState state) {
		List<UUID> required = requiredPlayers();
		int[] perParticipant = new int[participants.size()];
		int i = 0;
		for (UUID id : participants.keySet()) {
			perParticipant[i++] = HeartRates.get(id).orElse(-1);
		}

		HypeBlockStatus status;
		int power;
		int value = -1;
		int countdown = 0;

		OptionalInt group = groupValue(required);
		if (group.isEmpty()) {
			// Concept: a missing participant resets the rule and turns the output off.
			resetRule();
			status = HypeBlockStatus.OFFLINE;
			power = 0;
		} else {
			value = group.getAsInt();
			switch (settings.output()) {
				case THRESHOLD -> {
					boolean met = settings.trigger() == HypeBlockSettings.Trigger.ABOVE
							? value > settings.threshold()
							: value < settings.threshold();
					int delayTicks = settings.delaySeconds() * 20;
					if (!met) {
						conditionTicks = 0;
						status = HypeBlockStatus.IDLE;
						power = 0;
					} else if (conditionTicks >= delayTicks) {
						status = HypeBlockStatus.ACTIVE;
						power = 15;
					} else {
						conditionTicks++;
						countdown = (delayTicks - conditionTicks + 19) / 20;
						if (conditionTicks >= delayTicks) {
							status = HypeBlockStatus.ACTIVE;
							power = 15;
						} else {
							status = HypeBlockStatus.COUNTING;
							power = 0;
						}
					}
				}
				case STRENGTH -> {
					power = strength(value);
					status = HypeBlockStatus.ACTIVE;
				}
				default -> { // HEARTBEAT: regular beat at the current BPM, not the measured beats
					beatPhase += value / 1200.0; // beats per tick
					if (beatPhase >= 1) {
						beatPhase -= Math.floor(beatPhase);
						pulseTicks = PULSE_TICKS;
					}
					power = pulseTicks > 0 ? 15 : 0;
					if (pulseTicks > 0) pulseTicks--;
					status = power > 0 ? HypeBlockStatus.ACTIVE : HypeBlockStatus.IDLE;
				}
			}
		}

		if (state.getValue(HypeBlockBlock.STATUS) != status || state.getValue(HypeBlockBlock.POWER) != power) {
			BlockState next = state.setValue(HypeBlockBlock.STATUS, status).setValue(HypeBlockBlock.POWER, power);
			level.setBlock(pos, next, Block.UPDATE_ALL);
		}

		if (value != groupBpm || countdown != countdownSeconds || !java.util.Arrays.equals(perParticipant, participantBpm)) {
			groupBpm = value;
			countdownSeconds = countdown;
			participantBpm = perParticipant;
			dirty = true;
		}
		if (syncCooldown > 0) syncCooldown--;
		if (dirty && syncCooldown == 0) sync();
	}

	private List<UUID> requiredPlayers() {
		if (settings.source() == HypeBlockSettings.Source.OWNER) {
			return owner == null ? List.of() : List.of(owner);
		}
		return new ArrayList<>(participants.keySet());
	}

	/** Average or highest value of all required players; empty if nobody is required or one is missing. */
	private OptionalInt groupValue(List<UUID> required) {
		if (required.isEmpty()) return OptionalInt.empty();
		int sum = 0;
		int max = 0;
		for (UUID id : required) {
			OptionalInt bpm = HeartRates.get(id);
			if (bpm.isEmpty()) return OptionalInt.empty();
			sum += bpm.getAsInt();
			max = Math.max(max, bpm.getAsInt());
		}
		return OptionalInt.of(settings.aggregate() == HypeBlockSettings.Aggregate.MAX
				? max
				: Math.round(sum / (float) required.size()));
	}

	/** 1 at the bottom of the range up to 15 at the top, so 0 always means "no value". */
	private int strength(int bpm) {
		int min = settings.strengthMin();
		int max = settings.strengthMax();
		float t = (bpm - min) / (float) (max - min);
		return Math.max(1, Math.min(15, 1 + Math.round(t * 14)));
	}

	private void resetRule() {
		conditionTicks = 0;
		beatPhase = 0;
		pulseTicks = 0;
	}

	// ---- Changes from players (server side, already permission-checked) ----

	public void setOwner(ServerPlayer player) {
		owner = player.getUUID();
		ownerName = player.getPlainTextName();
		changed();
	}

	public void applySettings(HypeBlockSettings next) {
		HypeBlockSettings clamped = next.clamped();
		if (clamped.equals(settings)) return;
		settings = clamped;
		resetRule();
		changed();
	}

	public boolean join(ServerPlayer player) {
		if (participants.containsKey(player.getUUID())) return true;
		if (participants.size() >= MAX_PARTICIPANTS) return false;
		participants.put(player.getUUID(), player.getPlainTextName());
		resetRule();
		changed();
		return true;
	}

	public void removeParticipant(UUID id) {
		if (participants.remove(id) != null) {
			resetRule();
			changed();
		}
	}

	private void changed() {
		revision++;
		dirty = true;
		setChanged();
		sync();
	}

	private void sync() {
		dirty = false;
		syncCooldown = SYNC_INTERVAL_TICKS;
		if (level != null && !level.isClientSide()) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	// ---- Getters for screen, display and commands ----

	public UUID owner() { return owner; }
	public String ownerName() { return ownerName; }
	public HypeBlockSettings settings() { return settings; }
	public int revision() { return revision; }
	public int groupBpm() { return groupBpm; }
	public int countdownSeconds() { return countdownSeconds; }

	public List<Participant> participants() {
		List<Participant> list = new ArrayList<>(participants.size());
		participants.forEach((id, name) -> list.add(new Participant(id, name)));
		return Collections.unmodifiableList(list);
	}

	/** Live BPM of the participant at this index (same order as {@link #participants()}), -1 if missing. */
	public int participantBpm(int index) {
		return index < participantBpm.length ? participantBpm[index] : -1;
	}

	public boolean isParticipant(UUID id) {
		return participants.containsKey(id);
	}

	// ---- Persistence and sync ----

	@Override
	protected void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		out.storeNullable("owner", UUIDUtil.CODEC, owner);
		out.putString("owner_name", ownerName);
		ValueOutput.ValueOutputList list = out.childrenList("participants");
		participants.forEach((id, name) -> {
			ValueOutput entry = list.addChild();
			entry.store("id", UUIDUtil.CODEC, id);
			entry.putString("name", name);
		});
		settings.save(out.child("settings"));
		out.putInt("revision", revision);
	}

	@Override
	protected void loadAdditional(ValueInput in) {
		super.loadAdditional(in);
		owner = in.read("owner", UUIDUtil.CODEC).orElse(null);
		ownerName = in.getStringOr("owner_name", "");
		participants.clear();
		for (ValueInput entry : in.childrenListOrEmpty("participants")) {
			entry.read("id", UUIDUtil.CODEC).ifPresent(id -> participants.put(id, entry.getStringOr("name", "?")));
		}
		settings = HypeBlockSettings.load(in.childOrEmpty("settings"));
		revision = in.getIntOr("revision", 0);
		// Live values only come with update packets, never from disk.
		groupBpm = in.getIntOr("live_bpm", -1);
		countdownSeconds = in.getIntOr("live_countdown", 0);
		participantBpm = in.getIntArray("live_participants").orElse(new int[0]);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = saveCustomOnly(registries);
		tag.putInt("live_bpm", groupBpm);
		tag.putInt("live_countdown", countdownSeconds);
		tag.putIntArray("live_participants", participantBpm);
		return tag;
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
