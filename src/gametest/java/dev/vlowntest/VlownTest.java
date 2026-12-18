package dev.vlowntest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Screenshots of mobs carrying snow. */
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
			run(world, "time set noon", "weather clear", "gamemode creative @p",
					"gamemode spectator @p",
					"execute at @p run tp @p ~ ~1 ~ 0 28",
					"execute at @p run summon minecraft:husk ~1 ~ ~2.6 {NoAI:1b,Rotation:[160f,0f],TicksFrozen:2000}",
					"execute at @p run summon minecraft:husk ~-1 ~ ~2.6 {NoAI:1b,Rotation:[200f,0f]}");
			context.waitTicks(60);
			context.takeScreenshot("snow_mobs");
			run(world, "kill @e[type=husk]",
					"execute at @p run fillbiome ~-14 ~-2 ~-14 ~14 ~14 ~14 minecraft:snowy_plains",
					"weather rain", "execute at @p run tp @p ~ ~ ~ 0 -10");
			context.waitTicks(160);
			context.takeScreenshot("snow_weather");
		}
	}
}
