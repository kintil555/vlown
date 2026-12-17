package dev.vlowntest;

import dev.vlown.Config;
import dev.vlown.Glow;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.Screen;

public class VlownTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			for (String command : new String[] {"time set midnight", "weather clear",
					"execute at @p run tp @p ~ ~ ~ 0 5",
					"execute at @p run fill ~-4 ~ ~5 ~-2 ~2 ~5 stone",
					"execute at @p run fill ~2 ~ ~5 ~4 ~2 ~5 glowstone"}) {
				world.getServer().runCommand(command);
			}
			context.waitTicks(40);
			context.takeScreenshot("1_before");
			context.runOnClient(client -> {
				Glow glow = new Glow("minecraft:block/stone");
				for (int x = 4; x < 12; x++) {
					for (int y = 4; y < 12; y++) {
						glow.set(x, y, true);
					}
				}
				glow.intensity = 7;
				Config.get().glow.add(glow);
			});
			context.waitTicks(10);
			context.takeScreenshot("2_painted");
			context.runOnClient(client -> {
				try {
					Class<?> screen = Class.forName("dev.vlown.ui.GlowScreen");
					var selected = screen.getDeclaredField("selected");
					selected.setAccessible(true);
					selected.set(null, net.minecraft.world.level.block.Blocks.STONE);
					var constructor = screen.getDeclaredConstructor(Screen.class);
					constructor.setAccessible(true);
					client.gui.setScreen((Screen) constructor.newInstance((Screen) null));
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			});
			context.waitTicks(10);
			context.takeScreenshot("3_editor");
		}
	}
}
