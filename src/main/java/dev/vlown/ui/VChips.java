package dev.vlown.ui;

import dev.vlown.ui.ore.Facet;
import dev.vlown.ui.ore.OreStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A row with a label and one button per value; the chosen one is green. */
final class VChips extends AbstractWidget {
	private static final int CHIP = 18;
	private final int min;
	private final int max;
	private final String name;
	private final Facet<Integer> value;

	VChips(int x, int y, int width, int min, int max, String name, Facet<Integer> value) {
		super(x, y, width, 38, Component.literal(name));
		this.min = min;
		this.max = max;
		this.name = name;
		this.value = value;
	}

	private int chipX(int i) {
		return getX() + 6 + i * (CHIP + 2);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		for (int i = 0; i <= max - min; i++) {
			if (OreStyle.inside(event.x(), event.y(), chipX(i), getY() + 16, CHIP, 20)) {
				value.set(min + i);
			}
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		OreStyle.well(g, getX(), getY(), getWidth(), 38, false);
		var font = Minecraft.getInstance().font;
		g.text(font, name, getX() + 7, getY() + 5, OreStyle.TEXT);
		for (int i = 0; i <= max - min; i++) {
			boolean on = min + i == value.get();
			OreStyle.Tone tone = on ? OreStyle.Tone.PRIMARY : OreStyle.Tone.DARK;
			OreStyle.button(g, tone, chipX(i), getY() + 16, CHIP, 20,
					OreStyle.inside(g.mouseX(), g.mouseY(), chipX(i), getY() + 16, CHIP, 20), false);
			g.centeredText(font, Integer.toString(min + i), chipX(i) + CHIP / 2, getY() + 21, tone.textColor());
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
