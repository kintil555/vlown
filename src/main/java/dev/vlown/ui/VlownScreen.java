package dev.vlown.ui;

import dev.vlown.Config;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Settings panel docked to the right: a scrollable module list, and the settings of the selected module. */
public final class VlownScreen extends Screen {
	private static final int PANEL_WIDTH = 340;
	private static final int PANEL_HEIGHT = 232;
	private static final int LIST_WIDTH = 92;
	private static final int ROW = 22;
	private static final int HEADER = 32;

	/** A module and the widgets of its settings page. */
	private record Module(String name, Consumer<List<IntFunction<AbstractWidget>>> page) {
	}

	private static int selected;
	private static int listScroll;
	private static int pageScroll;

	private final List<Module> modules = new ArrayList<>();
	private boolean meshDirty;
	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private int visibleRows;
	private int pageRows;

	public VlownScreen() {
		super(Component.literal("Vlown"));
		Config c = Config.get();
		modules.add(new Module("Water", page -> {
			toggle(page, "Toon water", () -> c.toonWater, () -> c.toonWater = !c.toonWater, true);
			slider(page, 1, 8, () -> c.ditherSize, "Dither size", v -> c.ditherSize = v, false);
		}));
		modules.add(new Module("Shore foam", page -> {
			toggle(page, "Edge foam", () -> c.foam, () -> c.foam = !c.foam, true);
			slider(page, 1, 4, () -> c.foamWidth + 1, "Width", v -> c.foamWidth = v - 1, false);
		}));
		modules.add(new Module("Swim waves", page ->
				toggle(page, "Water interaction", () -> c.interaction, () -> c.interaction = !c.interaction, false)));
		modules.add(new Module("Spray", page -> {
			toggle(page, "Water spray", () -> c.spray, () -> c.spray = !c.spray, false);
			slider(page, 1, 10, () -> c.sprayAmount, "Amount", v -> c.sprayAmount = v, false);
		}));
		modules.add(new Module("Leaves", page -> {
			toggle(page, "Leaf sway", () -> c.leafSway, () -> c.leafSway = !c.leafSway, true);
			swaySliders(page, c);
		}));
		modules.add(new Module("Plants", page -> {
			toggle(page, "Plants and hanging", () -> c.plantSway, () -> c.plantSway = !c.plantSway, true);
			swaySliders(page, c);
		}));
		modules.add(new Module("Cave fog", page -> {
			toggle(page, "Cave fog", () -> c.caveDust, () -> c.caveDust = !c.caveDust, false);
			slider(page, 1, 10, () -> c.caveDustAmount, "Amount", v -> c.caveDustAmount = v, false);
		}));
		modules.add(new Module("Snow on mobs", page -> {
			toggle(page, "Snow on mobs and player", () -> c.entitySnow, () -> c.entitySnow = !c.entitySnow, false);
		}));
		modules.add(new Module("Falling leaves", page -> {
			toggle(page, "Falling leaves", () -> c.fallingLeaves, () -> c.fallingLeaves = !c.fallingLeaves, false);
			slider(page, 1, 10, () -> c.fallingLeafAmount, "Amount", v -> c.fallingLeafAmount = v, false);
			toggle(page, "Leaves on player", () -> c.leavesOnPlayer, () -> c.leavesOnPlayer = !c.leavesOnPlayer, false);
		}));
		modules.add(new Module("Clouds", page -> {
			toggle(page, "Ghibli clouds", () -> c.ghibliClouds, () -> c.ghibliClouds = !c.ghibliClouds, false);
			slider(page, 1, 10, () -> c.cloudAmount, "Amount", v -> c.cloudAmount = v, false);
			slider(page, 1, 10, () -> c.cloudSize, "Size", v -> c.cloudSize = v, false);
			slider(page, 1, 8, () -> c.cloudPixel, "Cube size", v -> c.cloudPixel = v, false);
			slider(page, 1, 8, () -> c.cloudGrid, "Pixel grid", v -> c.cloudGrid = v, false);
			slider(page, 2, 6, () -> c.cloudBands, "Shade bands", v -> c.cloudBands = v, false);
			slider(page, 1, 10, () -> c.cloudSoftness, "Band smoothness", v -> c.cloudSoftness = v, false);
		}));
		modules.add(new Module("Biome color", page -> {
			toggle(page, "Biome foam", () -> c.biomeFoam, () -> c.biomeFoam = !c.biomeFoam, false);
			toggle(page, "Biome sky and fog", () -> c.biomeSky, () -> c.biomeSky = !c.biomeSky, false);
			slider(page, 1, 10, () -> c.biomeSkyAmount, "Sky amount", v -> c.biomeSkyAmount = v, false);
			slider(page, 0, 10, () -> c.hazeAmount, "Haze", v -> c.hazeAmount = v, false);
		}));
		modules.add(new Module("Ground fog", page -> {
			toggle(page, "Ground fog", () -> c.groundFog, () -> c.groundFog = !c.groundFog, false);
			slider(page, 1, 10, () -> c.groundFogAmount, "Amount", v -> c.groundFogAmount = v, false);
		}));
		modules.add(new Module("Trees", page ->
				toggle(page, "Tree ambient occlusion", () -> c.treeAo, () -> c.treeAo = !c.treeAo, true)));
		modules.add(new Module("Rim light", page -> {
			toggle(page, "Rim light", () -> c.rim, () -> c.rim = !c.rim, false);
			slider(page, 1, 10, () -> c.rimStrength, "Strength", v -> c.rimStrength = v, false);
			slider(page, 1, 10, () -> c.rimWidth, "Width", v -> c.rimWidth = v, false);
		}));
		modules.add(new Module("Bloom", page -> {
			toggle(page, "Block bloom", () -> c.bloom, () -> c.bloom = !c.bloom, true);
			slider(page, 1, 10, () -> c.bloomStrength, "Strength", v -> c.bloomStrength = v, false);
			page.add(y -> new VButton(left + pageX(), y, pageWidth(), 20, false, () -> false, () -> "Open configuration",
					() -> minecraft.gui.setScreen(new GlowScreen(this))));
		}));
		modules.add(new Module("Experimental", page ->
				toggle(page, dev.vlown.oreui.OreUiLauncher.available() ? "Ore UI engine (MCEF)" : "Ore UI (needs MCEF Modern)",
						() -> c.oreUiEngine, () -> c.oreUiEngine = !c.oreUiEngine, false)));
		modules.add(new Module("Breeze", page -> {
			toggle(page, "Breeze lines", () -> c.gusts, () -> c.gusts = !c.gusts, false);
			slider(page, 1, 20, () -> c.gustCount, "Amount", v -> c.gustCount = v, false);
			slider(page, 1, 10, () -> c.gustLength, "Length", v -> c.gustLength = v, false);
			slider(page, 1, 10, () -> c.gustOpacity, "Opacity", v -> c.gustOpacity = v, false);
		}));
	}

	/** Strength and speed are shared by leaves, plants and hanging blocks. */
	private void swaySliders(List<IntFunction<AbstractWidget>> page, Config c) {
		slider(page, 0, 15, () -> c.leafStrength, "Wind strength", v -> c.leafStrength = v, true);
		slider(page, 0, 15, () -> c.leafSpeed, "Wind speed", v -> c.leafSpeed = v, true);
	}

	@Override
	protected void init() {
		panelWidth = Math.min(PANEL_WIDTH, width - 8);
		panelHeight = Math.min(PANEL_HEIGHT, height - 8);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		visibleRows = Math.max(1, (panelHeight - HEADER - 8) / ROW);
		// The settings page keeps one row free for the Done button.
		pageRows = 4;

		listScroll = Math.clamp(listScroll, 0, Math.max(0, modules.size() - visibleRows));
		for (int i = listScroll; i < Math.min(modules.size(), listScroll + visibleRows); i++) {
			int index = i;
			addRenderableWidget(new VButton(left + 8, top + HEADER + (i - listScroll) * ROW, LIST_WIDTH, 21, true,
					() -> selected == index, () -> modules.get(index).name(), () -> {
						selected = index;
						pageScroll = 0;
						rebuildWidgets();
					}));
		}

		List<IntFunction<AbstractWidget>> page = page();
		pageScroll = Math.clamp(pageScroll, 0, Math.max(0, page.size() - pageRows));
		// Rows differ in height, so they are stacked from the top; only whole rows are shown.
		int y = top + HEADER;
		int bottom = top + panelHeight - 30;
		for (int i = pageScroll; i < page.size(); i++) {
			AbstractWidget row = page.get(i).apply(y);
			if (y + row.getHeight() > bottom) {
				break;
			}
			addRenderableWidget(row);
			y += row.getHeight() + 4;
		}

		addRenderableWidget(new VButton(left + pageX(), top + panelHeight - 27, pageWidth(), 20, false,
				() -> false, () -> "Done", this::onClose));

	}

	/** Rows of the selected module, each built for a given y. */
	private List<IntFunction<AbstractWidget>> page() {
		List<IntFunction<AbstractWidget>> page = new ArrayList<>();
		modules.get(selected).page().accept(page);
		return page;
	}

	private int pageX() {
		return LIST_WIDTH + 20;
	}

	private int pageWidth() {
		return panelWidth - pageX() - 12;
	}

	private void toggle(List<IntFunction<AbstractWidget>> page, String name, BooleanSupplier value, Runnable flip,
			boolean mesh) {
		page.add(y -> new VCheckbox(left + pageX(), y, pageWidth(), name, value, () -> {
			flip.run();
			meshDirty |= mesh;
		}));
	}

	private void slider(List<IntFunction<AbstractWidget>> page, int min, int max, java.util.function.IntSupplier value,
			String name, IntConsumer setter, boolean mesh) {
		IntConsumer apply = v -> {
			setter.accept(v);
			meshDirty |= mesh;
		};
		// Small ranges get one chip per value, larger ones a track.
		page.add(y -> max - min <= 7
				? new VChips(left + pageX(), y, pageWidth(), min, max, value.getAsInt(), name, apply)
				: new VSlider(left + pageX(), y, pageWidth(), min, max, value.getAsInt(), name, apply));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int step = (int) -Math.signum(scrollY);
		if (step == 0) {
			return false;
		}
		boolean list = mouseX < left + pageX() - 6;
		int max = list ? Math.max(0, modules.size() - visibleRows) : Math.max(0, page().size() - pageRows);
		int current = list ? listScroll : pageScroll;
		int next = Math.clamp(current + step, 0, max);
		if (next == current) {
			return true;
		}
		if (list) {
			listScroll = next;
		} else {
			pageScroll = next;
		}
		rebuildWidgets();
		return true;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		// Dim the world a little, no blur, so changes stay visible around the panel.
		graphics.fill(0, 0, width, height, 0x55000000);
		Sprites.draw(graphics, "background", left, top, panelWidth, panelHeight);
		graphics.text(font, "Vlown Visuals", left + 10, top + 9, 0xFFFFFFFF);
		graphics.text(font, modules.get(selected).name(), left + pageX(), top + HEADER - 12, 0xFFB8A4FF);
		scrollbar(graphics, left + LIST_WIDTH + 12, top + HEADER, visibleRows * ROW - 2, visibleRows, modules.size(), listScroll);
		scrollbar(graphics, left + panelWidth - 8, top + HEADER, panelHeight - HEADER - 34, pageRows, page().size(), pageScroll);
	}

	/** Drawn only when there is more than fits. */
	private void scrollbar(GuiGraphicsExtractor graphics, int x, int y, int length, int shown, int total, int scroll) {
		if (total <= shown) {
			return;
		}
		int thumb = Math.max(12, length * shown / total);
		Sprites.draw(graphics, "scroller_background", x, y, 5, length);
		Sprites.draw(graphics, "scroller", x, y + (length - thumb) * scroll / (total - shown), 5, thumb);
	}

	@Override
	public void removed() {
		Config.get().save();
		// Water and sway settings are baked into chunk meshes, so rebuild once on close.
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
