package dev.vlown.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Icon only OreUI button, such as close or page arrows. */
final class VIcon extends AbstractWidget {
	private final String sprite;
	private final Runnable action;

	VIcon(int x, int y, int width, int height, String sprite, String narration, Runnable action) {
		super(x, y, width, height, Component.literal(narration));
		this.sprite = sprite;
		this.action = action;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		action.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		Sprites.draw(g, isHovered ? sprite + "_highlighted" : sprite, getX(), getY(), getWidth(), getHeight());
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
