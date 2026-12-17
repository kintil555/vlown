package dev.vlown.ui;

import dev.vlown.ui.ore.Facet;
import dev.vlown.ui.ore.OreStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A row with a label and an Ore UI switch. */
final class VCheckbox extends AbstractWidget {
	private final String name;
	private final Facet<Boolean> value;

	VCheckbox(int x, int y, int width, String name, Facet<Boolean> value) {
		super(x, y, width, 22, Component.literal(name));
		this.name = name;
		this.value = value;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		value.set(!value.get());
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		OreStyle.well(g, getX(), getY(), getWidth(), getHeight(), isHovered);
		g.text(Minecraft.getInstance().font, name, getX() + 7, getY() + 7, OreStyle.TEXT);
		OreStyle.toggle(g, getX() + getWidth() - 34, getY() + 3, value.get(), isHovered);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
