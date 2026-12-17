package dev.vlown.ui;

import dev.vlown.ui.ore.OreStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Small square button with a text glyph, such as close or page arrows. */
final class VIcon extends AbstractWidget {
	private final String glyph;
	private final Runnable action;

	VIcon(int x, int y, int width, int height, String glyph, String narration, Runnable action) {
		super(x, y, width, height, Component.literal(narration));
		this.glyph = glyph;
		this.action = action;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		action.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		OreStyle.button(g, OreStyle.Tone.SECONDARY, getX(), getY(), getWidth(), getHeight(), isHovered, false);
		var font = Minecraft.getInstance().font;
		g.text(font, glyph, getX() + (getWidth() - font.width(glyph) + 1) / 2, getY() + (getHeight() - 9) / 2,
				OreStyle.TEXT_DARK, false);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
