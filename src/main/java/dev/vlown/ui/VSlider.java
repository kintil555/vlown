package dev.vlown.ui;

import dev.vlown.ui.ore.Facet;
import dev.vlown.ui.ore.OreStyle;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Ore UI slider with the label and value on the track. */
final class VSlider extends AbstractWidget {
	private static final int HANDLE = 8;
	private final int min;
	private final int max;
	private final Facet<Integer> value;
	private final Facet<String> label;
	private boolean pressed;

	VSlider(int x, int y, int width, int min, int max, String name, Facet<Integer> value) {
		this(x, y, width, min, max, name, value, String::valueOf);
	}

	VSlider(int x, int y, int width, int min, int max, String name, Facet<Integer> value,
			IntFunction<String> format) {
		super(x, y, width, 20, Component.literal(name));
		this.min = min;
		this.max = max;
		this.value = value;
		this.label = value.map(v -> name + ": " + format.apply(v));
		label.observe(text -> setMessage(Component.literal(text)));
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		pressed = true;
		update(event.x());
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double dx, double dy) {
		update(event.x());
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		pressed = false;
	}

	private void update(double mouseX) {
		double ratio = Math.clamp((mouseX - getX() - HANDLE / 2.0) / (getWidth() - HANDLE), 0.0, 1.0);
		value.set(min + (int) Math.round(ratio * (max - min)));
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		double ratio = Math.clamp((value.get() - min) / (double) (max - min), 0.0, 1.0);
		OreStyle.slider(g, getX(), getY(), getWidth(), getHeight(), ratio, HANDLE, isHovered, pressed);
		g.centeredText(Minecraft.getInstance().font, label.get(), getX() + getWidth() / 2, getY() + 6, OreStyle.TEXT);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
