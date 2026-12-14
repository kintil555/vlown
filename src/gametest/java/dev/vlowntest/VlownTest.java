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
			run(world,
					"time set noon",
					"weather clear",
					"gamemode survival @p",
					"execute at @p run fill ~-8 ~-2 ~2 ~8 ~-1 ~30 water",
					"execute at @p run fill ~-1 ~-1 ~34 ~1 ~-1 ~36 sand");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));

			// Entry splash: fall from a few blocks above the water.
			run(world, "execute at @p run tp @p ~ ~3 ~4 0 28");
			context.waitTicks(11);
			context.takeScreenshot("1_splash_early");
			context.waitTicks(6);
			context.takeScreenshot("2_splash_mid");
			context.waitTicks(8);
			context.takeScreenshot("2b_splash_late");
			context.waitTicks(60);
			context.takeScreenshot("3_idle");

			// Fast swim: about 4.4 blocks per second.
			for (int i = 0; i < 34; i++) {
				run(world, "execute at @p run tp @p ~ ~ ~0.22");
				context.waitTick();
			}
			context.takeScreenshot("4_swim_fast");
			context.waitTicks(8);
			context.takeScreenshot("4b_after_fast");

			// Slow swim.
			context.waitTicks(40);
			for (int i = 0; i < 30; i++) {
				run(world, "execute at @p run tp @p ~ ~ ~0.07");
				context.waitTick();
			}
			context.takeScreenshot("5_swim_slow");

			// Shore foam from above.
			run(world, "execute at @p run tp @p ~ ~ ~12 0 50");
			context.waitTicks(30);
			context.takeScreenshot("6_shore");

			// Waves running into the shore foam: swim fast towards the edge of the pond and look from above.
			for (int i = 0; i < 12; i++) {
				run(world, "execute at @p run tp @p ~ ~ ~0.22");
				context.waitTick();
			}
			context.takeScreenshot("7_shore_wave_early");
			context.waitTicks(10);
			context.takeScreenshot("7b_shore_wave_late");

			// A boat pushed across the pond, seen head on.
			run(world, "execute at @p run tp @p ~ ~ ~ 180 20",
					"execute at @p run summon minecraft:oak_boat ~ ~ ~-14 {Motion:[0.0,0.0,0.45]}");
			context.waitTicks(14);
			context.takeScreenshot("8_boat_wake_early");
			context.waitTicks(10);
			context.takeScreenshot("8b_boat_wake_late");

			// A boat driven across the pond: its wake has to be as visible as the player's.
			run(world, "execute at @p run tp @p ~ ~ ~ 180 22",
					"execute at @p run summon minecraft:oak_boat ~ ~ ~-14 {Motion:[0.0,0.0,0.45]}");
			context.waitTicks(14);
			context.takeScreenshot("8_boat_wake_early");
			context.waitTicks(10);
			context.takeScreenshot("8b_boat_wake_late");
		}
	}
}
