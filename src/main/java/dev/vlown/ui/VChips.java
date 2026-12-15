package dev.vlown.ui;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A text field row with a label and one OreUI button per value; the chosen one is the purple button. */
final class VChips extends AbstractWidget {
	private static final int CHIP = 18;
	private final int min;
	private final int max;
	private final String name;
	private final IntConsumer setter;
	private int value;

	VChips(int x, int y, int width, int min, int max, int value, String name, IntConsumer setter) {
		super(x, y, width, 38, Component.literal(name));
		this.min = min;
		this.max = max;
		this.value = value;
		this.name = name;
		this.setter = setter;
	}

	private int chipX(int i) {
		return getX() + 6 + i * (CHIP + 2);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		for (int i = 0; i <= max - min; i++) {
			if (Sprites.inside((int) event.x(), (int) event.y(), chipX(i), getY() + 16, CHIP, 20)) {
				value = min + i;
				setter.accept(value);
			}
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		Sprites.draw(g, "text_field", getX(), getY(), getWidth(), 38);
		var font = Minecraft.getInstance().font;
		g.text(font, name, getX() + 7, getY() + 5, 0xFFFFFFFF);
		for (int i = 0; i <= max - min; i++) {
			Sprites.draw(g, min + i == value ? "realms_button" : "button", chipX(i), getY() + 16, CHIP, 20);
			g.centeredText(font, Integer.toString(min + i), chipX(i) + CHIP / 2, getY() + 22, 0xFFFFFFFF);
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
