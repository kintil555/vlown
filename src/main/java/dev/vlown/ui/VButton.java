package dev.vlown.ui;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Rounded module tab, or an accent coloured action button. */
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
		boolean on = tab && selected.getAsBoolean();
		int fill = on || !tab ? (isHovered ? Draw.ACCENT : Draw.ACCENT_DARK) : isHovered ? Draw.CARD_HOVER : Draw.CARD;
		Draw.round(g, getX(), getY(), getWidth(), getHeight(), 5, fill);
		boolean bright = on || !tab;
		g.centeredText(Minecraft.getInstance().font, label.get(), getX() + getWidth() / 2,
				getY() + (getHeight() - 8) / 2, bright ? 0xFF06222F : Draw.TEXT);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
