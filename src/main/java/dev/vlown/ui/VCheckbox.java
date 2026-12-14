package dev.vlown.ui;

import dev.vlown.VlownClient;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A labelled on/off row with an OreUI checkbox on the right. */
final class VCheckbox extends AbstractWidget {
	private static final int BOX = 18;
	private final String name;
	private final BooleanSupplier value;
	private final Runnable flip;

	VCheckbox(int x, int y, int width, String name, BooleanSupplier value, Runnable flip) {
		super(x, y, width, 20, Component.literal(name));
		this.name = name;
		this.value = value;
		this.flip = flip;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		flip.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
		String sprite = value.getAsBoolean() ? "checkbox_selected" : "checkbox";
		if (isHovered) {
			sprite += "_highlighted";
		}
		graphics.text(Minecraft.getInstance().font, name, getX() + 2, getY() + 6, 0xFFFFFFFF);
		graphics.blitSprite(GuiPipeline.TEXTURED, VlownClient.id(sprite), getX() + getWidth() - BOX, getY() + 1, BOX, BOX);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
