package dev.vlowntest;

import dev.vlown.ui.VlownScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.level.block.Blocks;

/** Screenshots of the settings screens. */
public class VlownTest implements FabricClientGameTest {
	private static void set(Class<?> type, String field, Object value) {
		try {
			var f = type.getDeclaredField(field);
			f.setAccessible(true);
			f.set(null, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Screen glowScreen() {
		try {
			Class<?> type = Class.forName("dev.vlown.ui.GlowScreen");
			set(type, "selected", Blocks.GLOWSTONE);
			var constructor = type.getDeclaredConstructor(Screen.class);
			constructor.setAccessible(true);
			return (Screen) constructor.newInstance(new VlownScreen());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			// Water (switch and chips), Clouds (sliders), Bloom (button).
			for (int module : new int[] {0, 9, 14}) {
				set(VlownScreen.class, "selected", module);
				context.setScreen(VlownScreen::new);
				context.waitTicks(10);
				context.takeScreenshot("ui_module_" + module);
			}
			context.setScreen(VlownTest::glowScreen);
			context.waitTicks(10);
			context.takeScreenshot("ui_glow");
			context.setScreen(() -> null);
		}
	}
}
