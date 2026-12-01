package io.hyperate.hypeblock.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;

/** Small tile with a pixel heart that beats at the current BPM and the value next to it. */
public final class HeartHud implements HudElement {
	// 7 x 6 pixel heart: '#' body, '+' highlight
	private static final String[] HEART = {
			".##.##.",
			"#+#####",
			"#######",
			".#####.",
			"..###..",
			"...#...",
	};
	private static final int HEART_W = 7;
	private static final int HEART_H = 6;
	private static final int PIXEL = 2;
	private static final int MARGIN = 4;
	private static final int PADDING = 4;

	private static final int COLOR_RED = 0xFFE5334B;
	private static final int COLOR_RED_LIGHT = 0xFFFF8A9A;
	private static final int COLOR_GREY = 0xFF8A8A8A;
	private static final int COLOR_GREY_LIGHT = 0xFFBDBDBD;
	private static final int COLOR_BACKGROUND = 0x90000000;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		HypeBlockConfig config = HypeBlockConfig.get();
		if (!config.showHud || mc.gui.hud.isHidden() || mc.player == null) return;
		if (HeartSource.current() <= 0 && HypeRateClient.state() == HypeRateClient.State.NO_DEVICE_ID) return;

		int bpm = HeartSource.current();
		Font font = mc.font;
		Component label = label(bpm);
		int heartSize = HEART_W * PIXEL;
		int width = PADDING + heartSize + 4 + font.width(label) + PADDING;
		int height = PADDING + Math.max(HEART_H * PIXEL, font.lineHeight) + PADDING;

		boolean right = config.hudCorner == HypeBlockConfig.Corner.TOP_RIGHT || config.hudCorner == HypeBlockConfig.Corner.BOTTOM_RIGHT;
		boolean bottom = config.hudCorner == HypeBlockConfig.Corner.BOTTOM_LEFT || config.hudCorner == HypeBlockConfig.Corner.BOTTOM_RIGHT;
		int x = right ? graphics.guiWidth() - MARGIN - width : MARGIN;
		// Bottom corners sit above the hotbar row so they never cover hearts or hunger.
		int y = bottom ? graphics.guiHeight() - 48 - height : MARGIN;

		graphics.fill(x, y, x + width, y + height, COLOR_BACKGROUND);

		float centerX = x + PADDING + heartSize / 2f;
		float centerY = y + height / 2f;
		float scale = bpm > 0 ? beatScale(bpm) : 1f;
		Matrix3x2fStack pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(centerX, centerY);
		pose.scale(scale * PIXEL, scale * PIXEL);
		pose.translate(-HEART_W / 2f, -HEART_H / 2f);
		int body = bpm > 0 ? COLOR_RED : COLOR_GREY;
		int light = bpm > 0 ? COLOR_RED_LIGHT : COLOR_GREY_LIGHT;
		for (int row = 0; row < HEART_H; row++) {
			String line = HEART[row];
			for (int col = 0; col < HEART_W; col++) {
				char c = line.charAt(col);
				if (c == '.') continue;
				graphics.fill(col, row, col + 1, row + 1, c == '+' ? light : body);
			}
		}
		pose.popMatrix();

		int textX = x + PADDING + heartSize + 4;
		int textY = y + (height - font.lineHeight) / 2 + 1;
		graphics.text(font, label, textX, textY, 0xFFFFFFFF, true);
	}

	private static Component label(int bpm) {
		if (bpm > 0) {
			return HeartSource.isFake()
					? Component.translatable("hypeblock.hud.bpm_test", bpm)
					: Component.translatable("hypeblock.hud.bpm", bpm);
		}
		return switch (HypeRateClient.state()) {
			case CONNECTING, RECONNECTING -> Component.translatable("hypeblock.hud.connecting");
			case REJECTED, NO_API_KEY -> Component.translatable("hypeblock.hud.error");
			default -> Component.translatable("hypeblock.hud.no_value");
		};
	}

	/** A quick swell at each beat, then back to normal size: lub, short pause, rest. */
	private static float beatScale(int bpm) {
		long period = 60_000L / bpm;
		float phase = (System.currentTimeMillis() % period) / (float) period;
		float pulse = (float) Math.exp(-phase * 9.0);
		return 1f + 0.28f * pulse;
	}
}
