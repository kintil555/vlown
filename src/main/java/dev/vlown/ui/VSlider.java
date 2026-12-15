package dev.vlown.ui;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A card with a label, the value, and a filled track. */
final class VSlider extends AbstractWidget {
	private final int min;
	private final int max;
	private final String name;
	private final IntConsumer setter;
	private int value;

	VSlider(int x, int y, int width, int min, int max, int value, String name, IntConsumer setter) {
		super(x, y, width, 32, Component.literal(name + ": " + value));
		this.min = min;
		this.max = max;
		this.value = value;
		this.name = name;
		this.setter = setter;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		update(event.x());
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		update(event.x());
	}

	private int trackX() {
		return getX() + 8;
	}

	private int trackWidth() {
		return getWidth() - 16;
	}

	private void update(double mouseX) {
		double ratio = Math.clamp((mouseX - trackX()) / trackWidth(), 0.0, 1.0);
		int next = min + (int) Math.round(ratio * (max - min));
		if (next != value) {
			value = next;
			setter.accept(next);
			setMessage(Component.literal(name + ": " + next));
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		Draw.round(g, getX(), getY(), getWidth(), getHeight(), 6, isHovered ? Draw.CARD_HOVER : Draw.CARD);
		var font = Minecraft.getInstance().font;
		g.text(font, name, getX() + 8, getY() + 5, Draw.TEXT);
		String shown = Integer.toString(value);
		g.text(font, shown, getX() + getWidth() - 8 - font.width(shown), getY() + 5, Draw.ACCENT);
		int ty = getY() + 21;
		int filled = trackWidth() * (value - min) / Math.max(1, max - min);
		Draw.round(g, trackX(), ty, trackWidth(), 5, 2, Draw.TRACK);
		if (filled > 0) {
			Draw.round(g, trackX(), ty, filled, 5, 2, Draw.ACCENT);
		}
		Draw.round(g, trackX() + filled - 4, ty - 2, 8, 9, 4, 0xFFFFFFFF);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
