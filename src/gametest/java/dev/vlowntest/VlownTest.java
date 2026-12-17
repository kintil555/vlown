package dev.vlowntest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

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
		}
	}
}
