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

	private static void run(TestSingleplayerContext world, String... commands) {
		for (String command : commands) {
			world.getServer().runCommand(command);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			run(world, "time set midnight", "weather clear", "gamemode creative @p",
					"execute at @p run tp @p ~ ~ ~ 0 15",
					"execute at @p run fill ~-6 ~-1 ~3 ~-1 ~3 ~6 minecraft:oak_leaves[persistent=true]",
					"execute at @p run fill ~1 ~-2 ~3 ~5 ~-1 ~7 water",
					"execute at @p run fill ~1 ~-2 ~3 ~5 ~-2 ~7 seagrass",
					"execute at @p run fill ~-1 ~ ~8 ~1 ~1 ~8 glowstone");
			context.waitTicks(60);
			context.takeScreenshot("bloom_night");
			context.setScreen(() -> null);
		}
	}
}
