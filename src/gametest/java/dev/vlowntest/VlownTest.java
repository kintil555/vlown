package dev.vlowntest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

public class VlownTest implements FabricClientGameTest {
	private static void run(TestSingleplayerContext world, String... commands) {
		for (String command : commands) {
			world.getServer().runCommand(command);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			run(world, "time set midnight", "weather clear", "gamemode spectator @p",
					"tp @p 0 104 0 0 22",
					"fill -10 99 2 10 99 18 minecraft:stone",
					"setblock -6 100 9 minecraft:lantern",
					"setblock -3 100 9 minecraft:sea_lantern",
					"setblock 0 100 9 minecraft:ochre_froglight",
					"fill 3 99 8 5 99 10 minecraft:lava",
					"setblock 7 103 9 minecraft:chain",
					"setblock 7 104 9 minecraft:stone",
					"setblock 7 102 9 minecraft:lantern[hanging=true]",
					"setblock -8 100 9 minecraft:torch",
					"setblock -3 100 7 minecraft:stone");
			context.waitTicks(100);
			context.takeScreenshot("bloom_night");
			run(world, "time set noon");
			context.waitTicks(40);
			context.takeScreenshot("bloom_noon");
		}
	}
}
