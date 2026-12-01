package io.hyperate.hypeblock.client;

import io.hyperate.hypeblock.block.HypeBlockEntity;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** While the crosshair is on a HypeBlock: its status and BPM just below the crosshair. */
public final class LookAtHud implements HudElement {
	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.hud.isHidden() || mc.level == null || mc.gui.screen() != null) return;
		if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
		if (!(mc.level.getBlockEntity(hit.getBlockPos()) instanceof HypeBlockEntity be)) return;

		Component text = StatusText.of(be);
		int w = mc.font.width(text);
		int x = (g.guiWidth() - w) / 2;
		int y = g.guiHeight() / 2 + 12;
		g.fill(x - 3, y - 2, x + w + 3, y + mc.font.lineHeight + 1, 0x90000000);
		g.text(mc.font, text, x, y, StatusText.color(be.getBlockState(), be), true);
	}
}
