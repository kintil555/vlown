package dev.vlown.ui;

import dev.vlown.Config;
import dev.vlown.Glow;
import dev.vlown.ui.ore.Facet;
import dev.vlown.ui.ore.OreStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** Bloom configuration: search a block, paint the glowing texels of its textures and tune their bloom. */
final class GlowScreen extends Screen {
	private static final int LIST_WIDTH = 130;
	private static final int SIDE_WIDTH = 130;
	private static final int ROW = 18;

	private static String query = "";
	private static Block selected;
	private static int textureIndex;
	private static int brush = 2;
	private static int listScroll;

	private final Screen parent;
	private final List<Block> matches = new ArrayList<>();
	private List<TextureAtlasSprite> textures = List.of();
	private GlowCanvas canvas;
	private EditBox search;
	private String message = "";
	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private int cell;

	GlowScreen(Screen parent) {
		super(Component.literal("Vlown bloom configuration"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		panelWidth = Math.min(420, width - 4);
		panelHeight = Math.min(236, height - 4);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		canvas = null;
		textures = selected == null ? List.of() : GlowTextures.of(selected);
		textureIndex = Math.clamp(textureIndex, 0, Math.max(0, textures.size() - 1));

		boolean focused = search != null && search.isFocused();
		search = new EditBox(font, left + 12, top + 26, LIST_WIDTH - 8, 10, Component.literal("Search block"));
		// The sunken field behind it is drawn with the background.
		search.setBordered(false);
		search.setMaxLength(64);
		search.setValue(query);
		search.setResponder(value -> {
			query = value;
			listScroll = 0;
			filter();
		});
		addRenderableWidget(search);
		if (focused || selected == null) {
			setInitialFocus(search);
		}
		filter();

		int middle = left + LIST_WIDTH + 16;
		int middleWidth = panelWidth - LIST_WIDTH - SIDE_WIDTH - 32;
		int side = left + panelWidth - SIDE_WIDTH - 8;
		addRenderableWidget(new VIcon(left + panelWidth - 20, top + 5, 14, 14, "x", "Back", this::onClose));
		if (textures.isEmpty()) {
			return;
		}
		TextureAtlasSprite sprite = textures.get(textureIndex);
		// Header, texture row, brush slider and buttons take 92 pixels around the canvas.
		cell = Math.max(3, Math.min(middleWidth, panelHeight - 92) / Glow.SIZE);
		int size = cell * Glow.SIZE;
		int canvasX = middle + (middleWidth - size) / 2;
		addRenderableWidget(new VIcon(middle, top + 23, 23, 13, "<", "Previous texture", () -> step(-1)));
		addRenderableWidget(new VIcon(middle + middleWidth - 23, top + 23, 23, 13, ">", "Next texture",
				() -> step(1)));
		canvas = addRenderableWidget(new GlowCanvas(canvasX, top + 42, cell, sprite, () -> find(sprite), () -> brush,
				(x, y, erase) -> paint(sprite, x, y, erase)));
		int below = top + 46 + size;
		addRenderableWidget(new VSlider(middle, below, middleWidth, 1, 8, "Brush", bind(brush, v -> brush = v)));
		int half = (middleWidth - 4) / 2;
		addRenderableWidget(new VButton(middle, below + 22, half, 18, false, () -> false, "Fill",
				() -> fill(sprite, true)));
		addRenderableWidget(new VButton(middle + half + 4, below + 22, half, 18, false, () -> false, "Clear",
				() -> fill(sprite, false)));

		Glow shown = settings();
		int y = top + 22;
		addRenderableWidget(new VSlider(side, y, SIDE_WIDTH, 1, 32, "Intensity",
				bind(Math.round(shown.intensity * 4), v -> tune(sprite, g -> g.intensity = v / 4.0F)),
				v -> Float.toString(v / 4.0F)));
		addRenderableWidget(new VSlider(side, y + 23, SIDE_WIDTH, 0, 9, "Threshold",
				bind(shown.threshold, v -> tune(sprite, g -> g.threshold = v))));
		addRenderableWidget(new VSlider(side, y + 46, SIDE_WIDTH, 1, 4, "Radius",
				bind(shown.radius, v -> tune(sprite, g -> g.radius = v))));
		addRenderableWidget(new VSlider(side, y + 69, SIDE_WIDTH, 1, 16, "Depth (x8)",
				bind(shown.depth, v -> tune(sprite, g -> g.depth = v))));
		addRenderableWidget(new VCheckbox(side, y + 92, SIDE_WIDTH, "Glow in dark",
				bind(settings().dark, next -> tune(sprite, g -> g.dark = next))));
		addRenderableWidget(new VButton(side, y + 118, SIDE_WIDTH, 20, false, () -> false, "Reset block", () -> {
			Config.get().glow.removeIf(g -> textures.stream().anyMatch(t -> name(t).equals(g.texture)));
			message = "";
			rebuildWidgets();
		}));
	}

	/** A facet that reports user changes, but not its initial value, so opening the screen edits nothing. */
	private static <T> Facet<T> bind(T initial, Consumer<T> onChange) {
		Facet<T> facet = Facet.of(initial);
		boolean[] live = {false};
		facet.observe(next -> {
			if (live[0]) {
				onChange.accept(next);
			}
		});
		live[0] = true;
		return facet;
	}

	private static String name(TextureAtlasSprite sprite) {
		return sprite.contents().name().toString();
	}

	private static Glow find(TextureAtlasSprite sprite) {
		String name = name(sprite);
		for (Glow glow : Config.get().glow) {
			if (name.equals(glow.texture)) {
				return glow;
			}
		}
		return null;
	}

	/** Settings of the selected block: those of the shown texture, else of another of its textures, else defaults. */
	private Glow settings() {
		Glow glow = textures.isEmpty() ? null : find(textures.get(textureIndex));
		for (int i = 0; glow == null && i < textures.size(); i++) {
			glow = find(textures.get(i));
		}
		return glow != null ? glow : new Glow("");
	}

	/** The entry of a texture, added when it is first edited. Null when the list is full. */
	private Glow create(TextureAtlasSprite sprite) {
		Glow glow = find(sprite);
		if (glow != null) {
			return glow;
		}
		if (Config.get().glow.size() >= Glow.MAX) {
			message = "Limit of " + Glow.MAX + " textures reached";
			return null;
		}
		glow = new Glow(name(sprite));
		glow.copySettings(settings());
		Config.get().glow.add(glow);
		return glow;
	}

	/** Bloom settings belong to the block: they apply to every one of its textures that glows. */
	private void tune(TextureAtlasSprite sprite, Consumer<Glow> change) {
		if (create(sprite) == null) {
			return;
		}
		for (TextureAtlasSprite texture : textures) {
			Glow glow = find(texture);
			if (glow != null) {
				change.accept(glow);
			}
		}
	}

	private void paint(TextureAtlasSprite sprite, int x, int y, boolean erase) {
		// Erasing an unedited texture must not replace its built-in glow with an empty mask.
		Glow glow = erase ? find(sprite) : create(sprite);
		if (glow == null) {
			return;
		}
		for (int i = 0; i < brush; i++) {
			for (int j = 0; j < brush; j++) {
				int px = x - (brush - 1) / 2 + i;
				int py = y - (brush - 1) / 2 + j;
				if (GlowCanvas.inBrush(i, j, brush) && px >= 0 && px < Glow.SIZE && py >= 0 && py < Glow.SIZE) {
					glow.set(px, py, !erase);
				}
			}
		}
	}

	private void fill(TextureAtlasSprite sprite, boolean on) {
		Glow glow = create(sprite);
		if (glow == null) {
			return;
		}
		for (int x = 0; x < Glow.SIZE; x++) {
			for (int y = 0; y < Glow.SIZE; y++) {
				glow.set(x, y, on);
			}
		}
	}

	private void step(int by) {
		textureIndex = Math.floorMod(textureIndex + by, textures.size());
		rebuildWidgets();
	}

	private void filter() {
		String needle = query.trim().toLowerCase(Locale.ROOT);
		matches.clear();
		for (Block block : BuiltInRegistries.BLOCK) {
			if (needle.isEmpty() || block.getName().getString().toLowerCase(Locale.ROOT).contains(needle)
					|| BuiltInRegistries.BLOCK.getKey(block).toString().contains(needle)) {
				matches.add(block);
			}
		}
		listScroll = Math.clamp(listScroll, 0, Math.max(0, matches.size() - rows()));
	}

	private int rows() {
		return Math.max(1, (panelHeight - 50) / ROW);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int row = Math.floorDiv((int) event.y() - (top + 42), ROW);
		if (event.isLeftMouse() && OreStyle.inside((int) event.x(), (int) event.y(), left + 8, top + 42, LIST_WIDTH, rows() * ROW)
				&& listScroll + row < matches.size()) {
			selected = matches.get(listScroll + row);
			textureIndex = 0;
			message = "";
			search.setFocused(false);
			setFocused(null);
			rebuildWidgets();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		// Handled here because the screen only forwards left button drags.
		if (canvas != null && canvas.painting()) {
			canvas.dragTo(event.x(), event.y());
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (canvas != null) {
			canvas.stop();
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX < left + LIST_WIDTH + 12) {
			listScroll = Math.clamp(listScroll - (int) Math.signum(scrollY) * 3, 0, Math.max(0, matches.size() - rows()));
			return true;
		}
		if (canvas != null && canvas.isMouseOver(mouseX, mouseY)) {
			brush = Math.clamp(brush + (int) Math.signum(scrollY), 1, 8);
			rebuildWidgets();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		graphics.fill(0, 0, width, height, 0x55000000);
		OreStyle.panel(graphics, left, top, panelWidth, panelHeight, 18);
		graphics.text(font, "Bloom configuration", left + 10, top + 6, OreStyle.TEXT_DARK, false);
		OreStyle.well(graphics, left + 8, top + 21, LIST_WIDTH, 18, search.isFocused());
		if (query.isEmpty() && !search.isFocused()) {
			graphics.text(font, "Search...", left + 12, top + 26, 0xFFAAAAAA);
		}
		if (canvas != null) {
			OreStyle.well(graphics, canvas.getX() - 1, canvas.getY() - 1, canvas.getWidth() + 2, canvas.getHeight() + 2, false);
		}

		for (int i = 0; i < rows() && listScroll + i < matches.size(); i++) {
			Block block = matches.get(listScroll + i);
			int y = top + 42 + i * ROW;
			boolean hovered = OreStyle.inside(graphics.mouseX(), graphics.mouseY(), left + 8, y, LIST_WIDTH, ROW);
			if (block == selected) {
				OreStyle.button(graphics, OreStyle.Tone.PRIMARY, left + 8, y, LIST_WIDTH - 7, ROW, false, false);
			} else if (hovered) {
				OreStyle.button(graphics, OreStyle.Tone.DARK, left + 8, y, LIST_WIDTH - 7, ROW, true, false);
			}
			OreStyle.well(graphics, left + 8, y, ROW, ROW, false);
			if (block.asItem() != Items.AIR) {
				graphics.item(new ItemStack(block), left + 9, y + 1);
			}
			graphics.enableScissor(left + 28, y, left + 1 + LIST_WIDTH, y + ROW);
			graphics.text(font, block.getName(), left + 28, y + 5, 0xFFFFFFFF);
			graphics.disableScissor();
		}

		OreStyle.scrollbar(graphics, left + LIST_WIDTH + 3, top + 42, rows() * ROW, rows(), matches.size(), listScroll);

		int middle = left + LIST_WIDTH + 16;
		int middleWidth = panelWidth - LIST_WIDTH - SIDE_WIDTH - 32;
		if (textures.isEmpty()) {
			graphics.centeredText(font, selected == null ? "Pick a block" : "No block texture",
					middle + middleWidth / 2, top + 90, OreStyle.ACCENT);
		} else {
			String path = textures.get(textureIndex).contents().name().getPath();
			String label = (textureIndex + 1) + "/" + textures.size() + " " + path.substring(path.lastIndexOf('/') + 1);
			graphics.enableScissor(middle + 25, top + 22, middle + middleWidth - 25, top + 38);
			graphics.centeredText(font, label, middle + middleWidth / 2, top + 26, OreStyle.ACCENT);
			graphics.disableScissor();
		}
		String status = !message.isEmpty() ? message : Config.get().bloom ? "" : "Block bloom is off";
		graphics.text(font, status, left + LIST_WIDTH + 16, top + 8, 0xFFFF8080);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		Config.get().save();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
