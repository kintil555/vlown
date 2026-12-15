package dev.vlown.ui;

import dev.vlown.VlownClient;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;

/** Draws OreUI sprites from this mod's resources. */
final class Sprites {
	/** Sprite ids are built once; drawing runs on the render thread only. */
	private static final Map<String, Identifier> IDS = new HashMap<>();

	private Sprites() {
	}

	static void draw(GuiGraphicsExtractor g, String name, int x, int y, int w, int h) {
		g.blitSprite(GuiPipeline.TEXTURED, IDS.computeIfAbsent(name, VlownClient::id), x, y, w, h);
	}

	static boolean inside(int px, int py, int x, int y, int w, int h) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}
}
