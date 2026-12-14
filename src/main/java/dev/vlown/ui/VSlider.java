package dev.vlown.ui;

import dev.vlown.VlownClient;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Integer slider drawn with the OreUI sprites. */
final class VSlider extends AbstractWidget {
	private static final int HANDLE = 8;
	private final int min;
	private final int max;
	private final IntFunction<String> label;
	private final IntConsumer setter;
	private int value;

	VSlider(int x, int y, int width, int min, int max, int value, IntFunction<String> label, IntConsumer setter) {
		super(x, y, width, 20, Component.literal(label.apply(value)));
		this.min = min;
		this.max = max;
		this.value = value;
		this.label = label;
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
			setMessage(Component.literal(label.apply(next)));
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
		graphics.blitSprite(GuiPipeline.TEXTURED, VlownClient.id("slider"), getX(), getY(), getWidth(), getHeight());
		int handleX = getX() + (int) ((getWidth() - HANDLE) * (value - min) / (double) (max - min));
		String handle = isHovered ? "slider_handle_highlighted" : "slider_handle";
		graphics.blitSprite(GuiPipeline.TEXTURED, VlownClient.id(handle), handleX, getY(), HANDLE, getHeight());
		graphics.centeredText(Minecraft.getInstance().font, label.apply(value), getX() + getWidth() / 2, getY() + 6, 0xFFFFFFFF);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
