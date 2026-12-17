package dev.vlown.ui;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** OreUI slider with the label and value on the track. */
final class VSlider extends AbstractWidget {
	private static final int HANDLE = 8;
	private final int min;
	private final int max;
	private final String name;
	private final IntConsumer setter;
	private int value;
	private final IntFunction<String> format;

	VSlider(int x, int y, int width, int min, int max, int value, String name, IntConsumer setter) {
		this(x, y, width, min, max, value, name, setter, Integer::toString);
	}

	VSlider(int x, int y, int width, int min, int max, int value, String name, IntConsumer setter,
			IntFunction<String> format) {
		super(x, y, width, 20, Component.literal(name + ": " + format.apply(value)));
		this.format = format;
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

	private void update(double mouseX) {
		double ratio = Math.clamp((mouseX - getX() - HANDLE / 2.0) / (getWidth() - HANDLE), 0.0, 1.0);
		int next = min + (int) Math.round(ratio * (max - min));
		if (next != value) {
			value = next;
			setter.accept(next);
			setMessage(Component.literal(name + ": " + format.apply(next)));
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		Sprites.draw(g, isHovered ? "slider_highlighted" : "slider", getX(), getY(), getWidth(), getHeight());
		int handleX = getX() + (int) ((getWidth() - HANDLE) * (value - min) / (double) (max - min));
		Sprites.draw(g, isHovered ? "slider_handle_highlighted" : "slider_handle", handleX, getY(), HANDLE, getHeight());
		g.centeredText(Minecraft.getInstance().font, name + ": " + format.apply(value), getX() + getWidth() / 2, getY() + 6, 0xFFFFFFFF);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
