package dev.vlown.ui;

import dev.vlown.VlownClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;

/** Draws OreUI sprites from this mod's resources. */
final class Sprites {
	private Sprites() {
	}

	static void draw(GuiGraphicsExtractor g, String name, int x, int y, int w, int h) {
		g.blitSprite(GuiPipeline.TEXTURED, VlownClient.id(name), x, y, w, h);
	}

	static boolean inside(int px, int py, int x, int y, int w, int h) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}
}
