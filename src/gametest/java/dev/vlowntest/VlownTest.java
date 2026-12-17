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
					"tp @p 0 103 2 0 32",
					"fill -10 99 2 10 99 18 minecraft:stone",
					"setblock -5 100 9 minecraft:magma_block",
					"setblock -4 100 7 minecraft:amethyst_block",
					"setblock -3 100 9 minecraft:amethyst_cluster",
					"setblock -2 100 7 minecraft:sculk",
					"setblock -1 100 9 minecraft:sculk_sensor",
					"setblock 0 100 7 minecraft:sculk_catalyst",
					"setblock 1 100 9 minecraft:sculk_shrieker",
					"setblock 2 100 7 minecraft:crying_obsidian",
					"setblock 3 100 9 minecraft:ice_crystal",
					"setblock 4 100 7 minecraft:icicle[vertical_direction=up]",
					"setblock 5 100 9 minecraft:calibrated_sculk_sensor");
			context.waitTicks(100);
			context.takeScreenshot("bloom_night");
			run(world, "time set noon");
			context.waitTicks(40);
			context.takeScreenshot("bloom_noon");
		}
	}
}
