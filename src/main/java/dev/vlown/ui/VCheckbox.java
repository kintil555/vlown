package dev.vlown.ui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A text field row with a label and an OreUI checkbox. */
final class VCheckbox extends AbstractWidget {
	private final String name;
	private final BooleanSupplier value;
	private final Runnable flip;

	VCheckbox(int x, int y, int width, String name, BooleanSupplier value, Runnable flip) {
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
		Sprites.draw(g, isHovered ? "text_field_highlighted" : "text_field", getX(), getY(), getWidth(), getHeight());
		g.text(Minecraft.getInstance().font, name, getX() + 7, getY() + 7, 0xFFFFFFFF);
		String box = value.getAsBoolean() ? "checkbox_selected" : "checkbox";
		if (isHovered) {
			box += "_highlighted";
		}
		Sprites.draw(g, box, getX() + getWidth() - 21, getY() + 1, 20, 20);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
