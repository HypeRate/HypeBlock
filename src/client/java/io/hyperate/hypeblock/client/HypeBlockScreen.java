package io.hyperate.hypeblock.client;

import io.hyperate.hypeblock.block.HypeBlockEntity;
import io.hyperate.hypeblock.block.HypeBlockSettings;
import io.hyperate.hypeblock.net.ParticipationPayload;
import io.hyperate.hypeblock.net.UpdateSettingsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/**
 * Settings for one HypeBlock. Reads everything from the client copy of the block entity, sends every
 * change to the server, and rebuilds itself when the server confirms (revision changes).
 */
public class HypeBlockScreen extends Screen {
	private static final int PANEL_W = 320;
	private static final int PANEL_H = 214;
	private static final int COLUMN_W = 150;
	private static final int ROW_H = 24;
	private static final int MAX_LISTED = 8;
	private static final int TEXT = 0xFFFFFFFF;
	private static final int TEXT_DIM = 0xFFA0A0A8;

	private final BlockPos pos;
	private int revision = -1;
	private int left;
	private int top;

	public HypeBlockScreen(BlockPos pos) {
		super(Component.translatable("block.hypeblock.hypeblock"));
		this.pos = pos;
	}

	private HypeBlockEntity block() {
		return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof HypeBlockEntity be ? be : null;
	}

	private boolean canEdit(HypeBlockEntity be) {
		UUID me = minecraft.player.getUUID();
		// The server decides for real (it also lets operators edit); this only greys out buttons.
		return be.owner() == null || be.owner().equals(me) || minecraft.player.permissions() != null
				&& net.minecraft.commands.Commands.LEVEL_GAMEMASTERS.check(minecraft.player.permissions());
	}

	@Override
	protected void init() {
		HypeBlockEntity be = block();
		if (be == null) return;
		revision = be.revision();
		left = (width - PANEL_W) / 2;
		top = (height - PANEL_H) / 2;
		HypeBlockSettings s = be.settings();
		boolean edit = canEdit(be);

		int x = left + 5;
		int y = top + 44;
		cycle(x, y, "hypeblock.screen.source", "hypeblock.source.", s.source(), HypeBlockSettings.Source.values(), s::withSource, edit);
		y += ROW_H;
		cycle(x, y, "hypeblock.screen.aggregate", "hypeblock.aggregate.", s.aggregate(), HypeBlockSettings.Aggregate.values(), s::withAggregate,
				edit && s.source() == HypeBlockSettings.Source.PARTICIPANTS);
		y += ROW_H;
		cycle(x, y, "hypeblock.screen.output", "hypeblock.output.", s.output(), HypeBlockSettings.Output.values(), s::withOutput, edit);
		y += ROW_H;

		switch (s.output()) {
			case THRESHOLD -> {
				Button trigger = Button.builder(Component.translatable("hypeblock.trigger." + lower(s.trigger())),
						b -> send(s.withTrigger(next(HypeBlockSettings.Trigger.values(), s.trigger())))).bounds(x, y, 54, 20).build();
				trigger.active = edit;
				addRenderableWidget(trigger);
				stepper(x + 58, y, COLUMN_W - 58, edit, true, s.threshold(), s::withThreshold);
				y += ROW_H;
				stepper(x + 58, y, COLUMN_W - 58, edit, false, s.delaySeconds(), s::withDelaySeconds);
			}
			case STRENGTH -> {
				stepper(x + 58, y, COLUMN_W - 58, edit, true, s.strengthMin(), s::withStrengthMin);
				y += ROW_H;
				stepper(x + 58, y, COLUMN_W - 58, edit, true, s.strengthMax(), s::withStrengthMax);
			}
			case HEARTBEAT -> {
			}
		}

		// Right column: participants
		int rx = left + PANEL_W - 5 - COLUMN_W;
		List<HypeBlockEntity.Participant> list = be.participants();
		UUID me = minecraft.player.getUUID();
		for (int i = 0; i < Math.min(list.size(), MAX_LISTED); i++) {
			HypeBlockEntity.Participant p = list.get(i);
			if (edit || p.id().equals(me)) {
				addRenderableWidget(Button.builder(Component.literal("x"),
						b -> ClientPlayNetworking.send(new ParticipationPayload(pos, ParticipationPayload.Action.REMOVE, p.id())))
						.bounds(rx + COLUMN_W - 12, top + 58 + i * 13 - 2, 12, 12).build());
			}
		}
		boolean joined = be.isParticipant(me);
		addRenderableWidget(Button.builder(Component.translatable(joined ? "hypeblock.screen.leave" : "hypeblock.screen.join"),
				b -> ClientPlayNetworking.send(new ParticipationPayload(pos,
						joined ? ParticipationPayload.Action.LEAVE : ParticipationPayload.Action.JOIN, me)))
				.bounds(rx, top + 44 + 4 * ROW_H, COLUMN_W, 20).build());

		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
				.bounds(width / 2 - 50, top + PANEL_H - 26, 100, 20).build());
	}

	private <E extends Enum<E>> void cycle(int x, int y, String labelKey, String valuePrefix, E current, E[] values,
			Function<E, HypeBlockSettings> with, boolean active) {
		Component label = Component.translatable(labelKey, Component.translatable(valuePrefix + lower(current)));
		Button button = Button.builder(label, b -> send(with.apply(next(values, current)))).bounds(x, y, COLUMN_W, 20).build();
		button.active = active;
		addRenderableWidget(button);
	}

	/** [-] value [+]; bpm steps by 5 (Shift: 1), seconds by 1. The value text is drawn in extractRenderState. */
	private void stepper(int x, int y, int w, boolean active, boolean bpm, int value, java.util.function.IntFunction<HypeBlockSettings> with) {
		Button minus = Button.builder(Component.literal("-"), b -> send(with.apply(value - step(bpm)))).bounds(x, y, 20, 20).build();
		Button plus = Button.builder(Component.literal("+"), b -> send(with.apply(value + step(bpm)))).bounds(x + w - 20, y, 20, 20).build();
		minus.active = active;
		plus.active = active;
		addRenderableWidget(minus);
		addRenderableWidget(plus);
	}

	private int step(boolean bpm) {
		return bpm && !minecraft.hasShiftDown() ? 5 : 1;
	}

	private void send(HypeBlockSettings settings) {
		ClientPlayNetworking.send(new UpdateSettingsPayload(pos, settings));
	}

	@Override
	public void tick() {
		HypeBlockEntity be = block();
		if (be == null || pos.distToCenterSqr(minecraft.player.position()) > 64) {
			onClose();
			return;
		}
		if (be.revision() != revision) rebuildWidgets();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		HypeBlockEntity be = block();
		if (be == null) return;
		HypeBlockSettings s = be.settings();
		int x = left + 5;
		int rx = left + PANEL_W - 5 - COLUMN_W;

		g.centeredText(font, title, width / 2, top + 6, TEXT);
		g.centeredText(font, StatusText.of(be), width / 2, top + 19, StatusText.color(be.getBlockState(), be));
		if (be.owner() != null) {
			Component owner = canEdit(be)
					? Component.translatable("hypeblock.screen.owner", be.ownerName())
					: Component.translatable("hypeblock.screen.read_only", be.ownerName());
			g.centeredText(font, owner, width / 2, top + 30, TEXT_DIM);
		}

		int y = top + 44 + 3 * ROW_H;
		int textY = 6;
		switch (s.output()) {
			case THRESHOLD -> {
				valueText(g, x + 58, y, Component.translatable("hypeblock.screen.bpm", s.threshold()));
				g.text(font, Component.translatable("hypeblock.screen.delay_label"), x, y + ROW_H + textY, TEXT_DIM);
				valueText(g, x + 58, y + ROW_H, Component.translatable("hypeblock.screen.seconds", s.delaySeconds()));
			}
			case STRENGTH -> {
				g.text(font, Component.translatable("hypeblock.screen.range_from"), x, y + textY, TEXT_DIM);
				valueText(g, x + 58, y, Component.translatable("hypeblock.screen.bpm", s.strengthMin()));
				g.text(font, Component.translatable("hypeblock.screen.range_to"), x, y + ROW_H + textY, TEXT_DIM);
				valueText(g, x + 58, y + ROW_H, Component.translatable("hypeblock.screen.bpm", s.strengthMax()));
				g.text(font, Component.translatable("hypeblock.screen.strength_hint"), x, top + PANEL_H - 53, TEXT_DIM);
			}
			case HEARTBEAT -> g.textWithWordWrap(font, Component.translatable("hypeblock.screen.heartbeat_hint"), x, y + textY, COLUMN_W, TEXT_DIM);
		}
		if (s.output() != HypeBlockSettings.Output.HEARTBEAT && canEdit(be)) {
			g.text(font, Component.translatable("hypeblock.screen.shift_hint"), x, top + PANEL_H - 40, 0xFF707078);
		}

		List<HypeBlockEntity.Participant> list = be.participants();
		g.text(font, Component.translatable("hypeblock.screen.participants", list.size()), rx, top + 44, TEXT);
		if (list.isEmpty()) {
			g.text(font, Component.translatable("hypeblock.screen.no_participants"), rx, top + 58, TEXT_DIM);
		}
		for (int i = 0; i < Math.min(list.size(), MAX_LISTED); i++) {
			int bpm = be.participantBpm(i);
			int rowY = top + 58 + i * 13;
			g.text(font, font.plainSubstrByWidth(list.get(i).name(), COLUMN_W - 60), rx, rowY, TEXT);
			String value = bpm > 0 ? bpm + " BPM" : "--";
			g.text(font, value, rx + COLUMN_W - 16 - font.width(value), rowY, bpm > 0 ? StatusText.COLOR_ACTIVE : TEXT_DIM);
		}
		if (list.size() > MAX_LISTED) {
			g.text(font, "+" + (list.size() - MAX_LISTED), rx, top + 58 + MAX_LISTED * 13, TEXT_DIM);
		}
		if (s.source() == HypeBlockSettings.Source.OWNER && be.owner() != null) {
			g.textWithWordWrap(font, Component.translatable("hypeblock.screen.owner_only", be.ownerName()),
					rx, top + 44 + 5 * ROW_H, COLUMN_W, TEXT_DIM);
		}
	}

	private void valueText(GuiGraphicsExtractor g, int x, int y, Component text) {
		int w = COLUMN_W - 58;
		g.centeredText(font, text, x + w / 2, y + 6, TEXT);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		g.fill(left, top, left + PANEL_W, top + PANEL_H, 0xE0101014);
		g.outline(left, top, PANEL_W, PANEL_H, 0xFF505060);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static String lower(Enum<?> e) {
		return e.name().toLowerCase(Locale.ROOT);
	}

	private static <E> E next(E[] values, E current) {
		for (int i = 0; i < values.length; i++) {
			if (values[i] == current) return values[(i + 1) % values.length];
		}
		return values[0];
	}
}
