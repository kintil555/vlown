package dev.vlown.ui;

import dev.vlown.VlownClient;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Button or tab drawn with the OreUI sprites. */
final class VButton extends AbstractWidget {
	private final boolean tab;
	private final BooleanSupplier selected;
	private final Supplier<String> label;
	private final Runnable action;

	VButton(int x, int y, int width, int height, boolean tab, BooleanSupplier selected, Supplier<String> label, Runnable action) {
		super(x, y, width, height, Component.literal(label.get()));
		this.tab = tab;
		this.selected = selected;
		this.label = label;
		this.action = action;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		action.run();
		setMessage(Component.literal(label.get()));
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
		String sprite;
		if (tab) {
			sprite = selected.getAsBoolean() ? "tab_selected" : "tab";
			if (isHovered) {
				sprite += "_highlighted";
			}
		} else {
			sprite = isHovered ? "button_highlighted" : "button";
		}
		graphics.blitSprite(GuiPipeline.TEXTURED, VlownClient.id(sprite), getX(), getY(), getWidth(), getHeight());
		graphics.centeredText(Minecraft.getInstance().font, label.get(), getX() + getWidth() / 2,
				getY() + (getHeight() - 8) / 2, 0xFFFFFFFF);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
