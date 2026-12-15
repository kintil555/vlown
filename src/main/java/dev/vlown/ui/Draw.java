package dev.vlown.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Rounded rectangles and the colours of the settings panel. */
final class Draw {
	static final int PANEL = 0xF2141A24;
	static final int SIDEBAR = 0xFF0E131B;
	static final int CARD = 0xFF1D2634;
	static final int CARD_HOVER = 0xFF283449;
	static final int ACCENT = 0xFF38BDF8;
	static final int ACCENT_DARK = 0xFF0EA5E9;
	static final int TRACK = 0xFF2E3B52;
	static final int TEXT = 0xFFF1F5F9;
	static final int MUTED = 0xFF8FA3BF;

	private Draw() {
	}

	/** Filled rectangle with quarter-circle corners of the given radius. */
	static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
		int r = Math.min(radius, Math.min(w, h) / 2);
		for (int i = 0; i < r; i++) {
			// Inset of row i from the left edge of a circle of radius r.
			int inset = r - (int) Math.floor(Math.sqrt(r * r - (r - i - 0.5) * (r - i - 0.5)) + 0.5);
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
			g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
		}
		g.fill(x, y + r, x + w, y + h - r, color);
	}

	static boolean inside(int px, int py, int x, int y, int w, int h) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}
}
