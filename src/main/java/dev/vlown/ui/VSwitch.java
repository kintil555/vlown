package dev.vlown.ui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A card with a label and a pill switch. */
final class VSwitch extends AbstractWidget {
	private final String name;
	private final BooleanSupplier value;
	private final Runnable flip;

	VSwitch(int x, int y, int width, String name, BooleanSupplier value, Runnable flip) {
		super(x, y, width, 22, Component.literal(name));
		this.name = name;
		this.value = value;
		this.flip = flip;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		flip.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		Draw.round(g, getX(), getY(), getWidth(), getHeight(), 6, isHovered ? Draw.CARD_HOVER : Draw.CARD);
		g.text(Minecraft.getInstance().font, name, getX() + 8, getY() + 7, Draw.TEXT);
		boolean on = value.getAsBoolean();
		int sx = getX() + getWidth() - 30;
		int sy = getY() + 5;
		Draw.round(g, sx, sy, 22, 12, 6, on ? Draw.ACCENT : Draw.TRACK);
		Draw.round(g, on ? sx + 11 : sx + 1, sy + 1, 10, 10, 5, on ? 0xFFFFFFFF : Draw.MUTED);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
