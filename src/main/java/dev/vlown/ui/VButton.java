package dev.vlown.ui;

import dev.vlown.ui.ore.Facet;
import dev.vlown.ui.ore.OreStyle;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Module tab or action button. */
final class VButton extends AbstractWidget {
	private final boolean tab;
	private final BooleanSupplier selected;
	private final Facet<String> label;
	private final Runnable action;
	private boolean pressed;

	VButton(int x, int y, int width, int height, boolean tab, BooleanSupplier selected, String label, Runnable action) {
		super(x, y, width, height, Component.literal(label));
		this.tab = tab;
		this.selected = selected;
		this.label = Facet.of(label);
		this.action = action;
		this.label.observe(text -> setMessage(Component.literal(text)));
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		pressed = true;
		action.run();
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		pressed = false;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		boolean on = selected.getAsBoolean();
		OreStyle.Tone tone = !tab ? OreStyle.Tone.PRIMARY : on ? OreStyle.Tone.DARK : OreStyle.Tone.SECONDARY;
		int sink = OreStyle.button(g, tone, getX(), getY(), getWidth(), getHeight(), isHovered, pressed || tab && on);
		g.text(Minecraft.getInstance().font, label.get(),
				getX() + (getWidth() - Minecraft.getInstance().font.width(label.get())) / 2,
				getY() + (getHeight() - OreStyle.LIP - 8) / 2 + sink, tone.textColor(), false);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
