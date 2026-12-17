package dev.vlown.ui;

import dev.vlown.Glow;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;

/** The enlarged texture with its glow mask. Left button paints, right button erases. */
final class GlowCanvas extends AbstractWidget {
	/** Receives one brush step. */
	interface Painter {
		void paint(int x, int y, boolean erase);
	}

	private final TextureAtlasSprite sprite;
	private final Supplier<Glow> glow;
	private final Supplier<Integer> brush;
	private final Painter painter;
	private final int cell;
	private boolean painting;
	private boolean erasing;
	private int lastX;
	private int lastY;

	GlowCanvas(int x, int y, int cell, TextureAtlasSprite sprite, Supplier<Glow> glow, Supplier<Integer> brush, Painter painter) {
		super(x, y, cell * Glow.SIZE, cell * Glow.SIZE, Component.literal("Glow mask"));
		this.cell = cell;
		this.sprite = sprite;
		this.glow = glow;
		this.brush = brush;
		this.painter = painter;
	}

	@Override
	protected boolean isValidClickButton(MouseButtonInfo info) {
		return info.isLeftMouse() || info.isRightMouse();
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		painting = true;
		erasing = event.isRightMouse();
		lastX = column(event.x());
		lastY = row(event.y());
		painter.paint(lastX, lastY, erasing);
	}

	boolean painting() {
		return painting;
	}

	/** Paints the line from the last cell, so a fast drag leaves no gaps. */
	void dragTo(double mouseX, double mouseY) {
		int x = column(mouseX);
		int y = row(mouseY);
		int steps = Math.max(Math.abs(x - lastX), Math.abs(y - lastY));
		for (int i = 1; i <= steps; i++) {
			painter.paint(lastX + Math.round((x - lastX) * i / (float) steps),
					lastY + Math.round((y - lastY) * i / (float) steps), erasing);
		}
		lastX = x;
		lastY = y;
	}

	void stop() {
		painting = false;
	}

	private int column(double mouseX) {
		return (int) Math.floor((mouseX - getX()) / cell);
	}

	private int row(double mouseY) {
		return (int) Math.floor((mouseY - getY()) / cell);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
		int x = getX();
		int y = getY();
		for (int i = 0; i < Glow.SIZE; i++) {
			for (int j = 0; j < Glow.SIZE; j++) {
				g.fill(x + i * cell, y + j * cell, x + (i + 1) * cell, y + (j + 1) * cell,
						(i + j) % 2 == 0 ? 0xFF2A2A30 : 0xFF38383F);
			}
		}
		g.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, getWidth(), getHeight());
		Glow current = glow.get();
		if (current != null) {
			for (int i = 0; i < Glow.SIZE; i++) {
				for (int j = 0; j < Glow.SIZE; j++) {
					if (current.get(i, j)) {
						g.fill(x + i * cell, y + j * cell, x + (i + 1) * cell, y + (j + 1) * cell, 0x66FFE040);
						g.outline(x + i * cell, y + j * cell, cell, cell, 0xFFFFE040);
					}
				}
			}
		}
		// Pixel grid over the whole texture.
		for (int i = 1; i < Glow.SIZE; i++) {
			g.fill(x + i * cell, y, x + i * cell + 1, y + getHeight(), 0x50000000);
			g.fill(x, y + i * cell, x + getWidth(), y + i * cell + 1, 0x50000000);
		}
		if (isHovered) {
			// Brush preview.
			int size = brush.get();
			int mouseColumn = column(g.mouseX());
			int mouseRow = row(g.mouseY());
			for (int i = 0; i < size; i++) {
				for (int j = 0; j < size; j++) {
					int px = mouseColumn - (size - 1) / 2 + i;
					int py = mouseRow - (size - 1) / 2 + j;
					if (inBrush(i, j, size) && px >= 0 && px < Glow.SIZE && py >= 0 && py < Glow.SIZE) {
						g.outline(x + px * cell, y + py * cell, cell, cell, 0xAAFFFFFF);
					}
				}
			}
		}
	}

	/** Round brush inside a size x size square. */
	static boolean inBrush(int i, int j, int size) {
		double dx = i - (size - 1) / 2.0;
		double dy = j - (size - 1) / 2.0;
		return dx * dx + dy * dy <= size * size / 4.0;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
