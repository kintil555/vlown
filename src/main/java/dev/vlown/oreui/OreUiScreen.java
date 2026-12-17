package dev.vlown.oreui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vlown.Config;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.dimaskama.mcef.api.MCEFApi;
import net.dimaskama.mcef.api.MCEFBrowser;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Experimental settings screen that shows the Ore UI page (react-facet) in a Chromium browser from MCEF Modern.
 * Only loaded when MCEF Modern is installed; see {@link OreUiLauncher}.
 */
public final class OreUiScreen extends Screen {
	private final Screen parent;
	private OreUiServer server;
	private MCEFBrowser browser;
	private String error;
	private boolean meshDirty;

	OreUiScreen(Screen parent) {
		super(Component.literal("Vlown"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		if (browser == null) {
			tryCreateBrowser();
		} else {
			browser.resize(width, height);
			browser.setFocus(true);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (browser == null) {
			tryCreateBrowser();
		} else if (server.closeRequested()) {
			onClose();
		}
		if (server != null) {
			meshDirty |= server.takeMeshDirty();
		}
	}

	/** Never blocks the render thread: MCEF may still be downloading its native bundle. */
	private void tryCreateBrowser() {
		if (error != null) {
			return;
		}
		CompletableFuture<MCEFApi> future = MCEFApi.getInstanceFuture();
		if (future.isCompletedExceptionally()) {
			error = "MCEF failed to initialize, see the log";
			return;
		}
		if (!future.isDone()) {
			return;
		}
		try {
			server = new OreUiServer();
			browser = future.join().createBrowser(server.url(), true);
			browser.resize(width, height);
			browser.setFocus(true);
		} catch (IOException | RuntimeException e) {
			error = "Could not start the Ore UI page: " + e.getMessage();
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		// The page draws its own dimmed background.
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		if (browser == null) {
			graphics.fill(0, 0, width, height, 0x88000000);
			graphics.centeredText(font, error != null ? error : status(), width / 2, height / 2 - 4, 0xFFFFFFFF);
			if (error != null) {
				graphics.centeredText(font, "Press Esc to go back", width / 2, height / 2 + 10, 0xFFAAAAAA);
			}
			return;
		}
		GpuTextureView view = browser.getTextureView();
		if (view != null) {
			graphics.blit(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), 0, 0, width, height, 0.0F, 1.0F, 0.0F,
					1.0F);
		}
		graphics.requestCursor(browser.getCursorType());
	}

	private static String status() {
		MCEFApi.Initialization init = MCEFApi.initialize();
		float percentage = init.getPercentage();
		String stage = init.getStage().name();
		return percentage >= 0.0F ? String.format(Locale.ROOT, "MCEF: %s %.0f%%", stage, percentage) : "MCEF: " + stage;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		if (browser != null) {
			browser.close();
			browser = null;
		}
		if (server != null) {
			meshDirty |= server.takeMeshDirty();
			server.close();
			server = null;
		}
		Config.get().save();
		// Water and sway settings are baked into chunk meshes, so rebuild once on close.
		if (meshDirty && minecraft.level != null) {
			minecraft.levelExtractor.allChanged();
		}
		meshDirty = false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** The browser consumes keyboard input, so vanilla must not treat keys as GUI navigation. */
	@Override
	public boolean isInputCaptured() {
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (browser != null) {
			browser.onMouseClicked(event, doubleClick);
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (browser != null) {
			browser.onMouseReleased(event);
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (browser != null) {
			browser.onMouseScrolled((int) mouseX, (int) mouseY, scrollY);
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void mouseMoved(double x, double y) {
		if (browser != null) {
			browser.onMouseMoved((int) x, (int) y);
		}
		super.mouseMoved(x, y);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (browser != null) {
			browser.onKeyPressed(event);
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (browser != null) {
			browser.onKeyReleased(event);
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (browser != null) {
			browser.onCharTyped(event);
		}
		return super.charTyped(event);
	}
}
