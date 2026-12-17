package dev.vlown.ui.ore;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Ore UI surfaces drawn with plain rectangles: square corners, dark outline, bevel, and a raised lip. */
public final class OreStyle {
	public static final int TEXT = 0xFFFFFFFF;
	public static final int TEXT_DARK = 0xFF1E1E1F;
	public static final int TEXT_MUTED = 0xFFC8C9CC;
	public static final int ACCENT = 0xFF6CC349;
	private static final int OUTLINE = 0xFF1E1E1F;
	/** Height of the darker strip under a raised control; a pressed control sinks by this much. */
	public static final int LIP = 2;

	/** Face, top-left light, bottom-right shade and lip colours of a raised control. */
	public enum Tone {
		PRIMARY(0xFF3C8527, 0xFF639D52, 0xFF4F913C, 0xFF1D4D13, 0xFF2A641C),
		SECONDARY(0xFFD0D1D4, 0xFFF4F4F5, 0xFFE3E3E5, 0xFF58585A, 0xFFB1B2B5),
		DARK(0xFF48494A, 0xFF6D6D6E, 0xFF5A5B5C, 0xFF313233, 0xFF58585A);

		private final int face;
		private final int light;
		private final int shade;
		private final int lip;
		private final int hover;

		Tone(int face, int light, int shade, int lip, int hover) {
			this.face = face;
			this.light = light;
			this.shade = shade;
			this.lip = lip;
			this.hover = hover;
		}

		public int textColor() {
			return this == SECONDARY ? TEXT_DARK : TEXT;
		}
	}

	private OreStyle() {
	}

	public static boolean inside(double px, double py, int x, int y, int w, int h) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}

	/** Returns how far down the content moved, for placing labels. */
	public static int button(GuiGraphicsExtractor g, Tone tone, int x, int y, int w, int h, boolean hovered,
			boolean pressed) {
		int sink = pressed ? LIP : 0;
		int top = y + sink;
		int bottom = y + h;
		g.fill(x, top, x + w, bottom, OUTLINE);
		if (!pressed) {
			g.fill(x + 1, bottom - 1 - LIP, x + w - 1, bottom - 1, tone.lip);
		}
		int faceBottom = bottom - 1 - (pressed ? 0 : LIP);
		bevel(g, x + 1, top + 1, x + w - 1, faceBottom, hovered ? tone.hover : tone.face, tone.light, tone.shade);
		return sink;
	}

	private static void bevel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int face, int light, int shade) {
		g.fill(x0, y0, x1, y1, face);
		g.fill(x0, y0, x1, y0 + 1, light);
		g.fill(x0, y0, x0 + 1, y1, light);
		g.fill(x0, y1 - 1, x1, y1, shade);
		g.fill(x1 - 1, y0 + 1, x1, y1, shade);
	}

	/** Window: a light title bar over a dark body. */
	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int header) {
		g.fill(x, y, x + w, y + h, OUTLINE);
		bevel(g, x + 1, y + 1, x + w - 1, y + header, 0xFFE6E8EB, 0xFFFFFFFF, 0xFFB1B2B5);
		bevel(g, x + 1, y + header + 1, x + w - 1, y + h - 1, 0xFF313233, 0xFF48494A, 0xFF242425);
	}

	/** Sunken well for rows, text fields, slots and tracks. */
	public static void well(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean highlighted) {
		g.fill(x, y, x + w, y + h, highlighted ? TEXT : OUTLINE);
		bevel(g, x + 1, y + 1, x + w - 1, y + h - 1, 0xFF242425, 0xFF18181A, 0xFF48494A);
	}

	/** Ore UI switch, 30 by 16: green with a bar when on, grey with a ring when off. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, boolean hovered) {
		g.fill(x, y + 1, x + 30, y + 15, OUTLINE);
		g.fill(x + 1, y + 2, x + 29, y + 14, on ? 0xFF3C8527 : 0xFF8C8D90);
		if (on) {
			g.fill(x + 7, y + 5, x + 9, y + 11, TEXT);
		} else {
			g.outline(x + 19, y + 5, 6, 6, TEXT_DARK);
		}
		button(g, Tone.SECONDARY, on ? x + 14 : x, y, 16, 16, hovered, false);
	}

	/** Track and handle stay in the lower part of the control, leaving the top nine pixels for the label. */
	public static void slider(GuiGraphicsExtractor g, int x, int y, int w, int h, double ratio, int handle,
			boolean hovered, boolean pressed) {
		well(g, x, y + 11, w, h - 13, hovered);
		int handleX = x + (int) ((w - handle) * ratio);
		g.fill(x + 1, y + 12, handleX + 1, y + h - 3, 0xFF3C8527);
		button(g, Tone.SECONDARY, handleX, y + 9, handle, h - 9, hovered, pressed);
	}

	public static void scrollbar(GuiGraphicsExtractor g, int x, int y, int length, int shown, int total, int scroll) {
		if (total <= shown) {
			return;
		}
		int thumb = Math.max(12, length * shown / total);
		well(g, x, y, 5, length, false);
		g.fill(x + 1, y + (length - thumb) * scroll / (total - shown), x + 4,
				y + (length - thumb) * scroll / (total - shown) + thumb, 0xFFD0D1D4);
	}
}
