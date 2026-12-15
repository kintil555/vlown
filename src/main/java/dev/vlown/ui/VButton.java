package dev.vlown.ui;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Module tab (OreUI tab sprites) or action button (OreUI purple button). */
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
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		String sprite = tab ? selected.getAsBoolean() ? "tab_selected" : "tab" : "realms_button";
		if (isHovered) {
			sprite += "_highlighted";
		}
		Sprites.draw(g, sprite, getX(), getY(), getWidth(), getHeight());
		g.centeredText(Minecraft.getInstance().font, label.get(), getX() + getWidth() / 2,
				getY() + (getHeight() - 8) / 2, 0xFFFFFFFF);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
