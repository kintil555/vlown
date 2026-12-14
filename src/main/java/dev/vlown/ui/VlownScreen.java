package dev.vlown.ui;

import dev.vlown.Config;
import dev.vlown.VlownClient;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class VlownScreen extends Screen {
	private static final int PANEL_WIDTH = 240;
	private static final int PANEL_HEIGHT = 258;
	private static final String[] TABS = {"Water", "Plants", "Wind"};
	private static int tab;

	private boolean meshDirty;
	private int left;
	private int top;
	private int row;

	public VlownScreen() {
		super(Component.literal("Vlown"));
	}

	@Override
	protected void init() {
		left = (width - PANEL_WIDTH) / 2;
		top = (height - PANEL_HEIGHT) / 2;
		int tabWidth = (PANEL_WIDTH - 16) / TABS.length;
		for (int i = 0; i < TABS.length; i++) {
			int index = i;
			addRenderableWidget(new VButton(left + 8 + i * tabWidth, top + 22, tabWidth, 22, true,
					() -> tab == index, () -> TABS[index], () -> {
						tab = index;
						rebuildWidgets();
					}));
		}

		row = top + 52;
		Config c = Config.get();
		switch (tab) {
			case 0 -> {
				toggle("Toon water", () -> c.toonWater, () -> c.toonWater = !c.toonWater, true);
				toggle("Edge foam", () -> c.foam, () -> c.foam = !c.foam, true);
				slider(1, 8, c.ditherSize, v -> "Dither size: " + v, v -> c.ditherSize = v, false);
				slider(0, 3, c.foamWidth, v -> "Foam width: " + (v + 1), v -> c.foamWidth = v, false);
				toggle("Water interaction", () -> c.interaction, () -> c.interaction = !c.interaction, false);
				toggle("Water spray", () -> c.spray, () -> c.spray = !c.spray, false);
				slider(1, 10, c.sprayAmount, v -> "Spray amount: " + v, v -> c.sprayAmount = v, false);
			}
			case 1 -> {
				toggle("Leaf sway", () -> c.leafSway, () -> c.leafSway = !c.leafSway, true);
				toggle("Plants and hanging blocks", () -> c.plantSway, () -> c.plantSway = !c.plantSway, true);
				slider(0, 15, c.leafStrength, v -> "Strength: " + v, v -> c.leafStrength = v, true);
				slider(0, 15, c.leafSpeed, v -> "Speed: " + v, v -> c.leafSpeed = v, true);
			}
			default -> {
				toggle("Breeze lines", () -> c.gusts, () -> c.gusts = !c.gusts, false);
				slider(1, 20, c.gustCount, v -> "Amount: " + v, v -> c.gustCount = v, false);
				slider(1, 10, c.gustLength, v -> "Length: " + v, v -> c.gustLength = v, false);
				slider(1, 10, c.gustOpacity, v -> "Opacity: " + v, v -> c.gustOpacity = v, false);
			}
		}
		addRenderableWidget(new VButton(left + 70, top + PANEL_HEIGHT - 24, 100, 18, false,
				() -> false, () -> "Done", this::onClose));
	}

	private void toggle(String name, BooleanSupplier value, Runnable flip, boolean mesh) {
		addRenderableWidget(new VButton(left + 16, row, PANEL_WIDTH - 32, 20, false, () -> false,
				() -> name + ": " + (value.getAsBoolean() ? "ON" : "OFF"), () -> {
					flip.run();
					meshDirty |= mesh;
				}));
		row += 22;
	}

	private void slider(int min, int max, int value, IntFunction<String> label, IntConsumer setter, boolean mesh) {
		addRenderableWidget(new VSlider(left + 16, row, PANEL_WIDTH - 32, min, max, value, label, v -> {
			setter.accept(v);
			meshDirty |= mesh;
		}));
		row += 22;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		// No blur, so changes stay visible behind the panel.
		graphics.blitSprite(GuiPipeline.TEXTURED, VlownClient.id("background"), left, top, PANEL_WIDTH, PANEL_HEIGHT);
		graphics.centeredText(font, "Vlown Visuals", left + PANEL_WIDTH / 2, top + 8, 0xFFFFFFFF);
	}

	@Override
	public void removed() {
		Config.get().save();
		// Water and leaf settings are baked into chunk meshes, so rebuild once on close.
		if (meshDirty && minecraft.level != null) {
			minecraft.levelExtractor.allChanged();
			meshDirty = false;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
