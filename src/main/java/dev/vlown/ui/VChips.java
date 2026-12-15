package dev.vlown.ui;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A card with a label and one chip per value, for small ranges. */
final class VChips extends AbstractWidget {
	private static final int CHIP = 18;
	private final int min;
	private final int max;
	private final String name;
	private final IntConsumer setter;
	private int value;

	VChips(int x, int y, int width, int min, int max, int value, String name, IntConsumer setter) {
		super(x, y, width, 36, Component.literal(name));
		this.min = min;
		this.max = max;
		this.value = value;
		this.name = name;
		this.setter = setter;
	}

	private int chipX(int i) {
		return getX() + 8 + i * (CHIP + 3);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		for (int i = 0; i <= max - min; i++) {
			if (Draw.inside((int) event.x(), (int) event.y(), chipX(i), getY() + 16, CHIP, 16)) {
				value = min + i;
				setter.accept(value);
			}
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		Draw.round(g, getX(), getY(), getWidth(), getHeight(), 6, Draw.CARD);
		var font = Minecraft.getInstance().font;
		g.text(font, name, getX() + 8, getY() + 5, Draw.TEXT);
		for (int i = 0; i <= max - min; i++) {
			boolean on = min + i == value;
			boolean hover = Draw.inside(lastMouseX, lastMouseY,
					chipX(i), getY() + 16, CHIP, 16);
			Draw.round(g, chipX(i), getY() + 16, CHIP, 16, 4, on ? Draw.ACCENT : hover ? Draw.CARD_HOVER : Draw.TRACK);
			g.centeredText(font, Integer.toString(min + i), chipX(i) + CHIP / 2, getY() + 20, on ? 0xFF06222F : Draw.TEXT);
		}
	}

	private int lastMouseX;
	private int lastMouseY;

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		lastMouseX = mouseX;
		lastMouseY = mouseY;
		super.extractRenderState(g, mouseX, mouseY, partial);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
