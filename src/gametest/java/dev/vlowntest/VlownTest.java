package dev.vlowntest;

import dev.vlown.Config;
import dev.vlown.ui.VlownScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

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
			context.runOnClient(client -> {
				Config.get().gusts = false;
				Config.get().fallingLeafAmount = 10;
				client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			});
			run(world, "time set noon", "weather clear", "gamemode creative @p",
					"execute at @p run tp @p ~ 100 ~ 0 15",
					"execute at @p run fill ~-8 ~-1 ~-8 ~8 ~-1 ~8 grass_block",
					"execute at @p run fill ~-8 ~ ~-8 ~8 ~8 ~8 air",
					"execute at @p run fill ~-6 ~4 ~-6 ~6 ~6 ~6 oak_leaves[persistent=true]",
					"execute at @p run fill ~-1 ~ ~-1 ~1 ~3 ~1 air");
			context.waitTicks(100);
			context.takeScreenshot("1_wind_a");
			context.waitTicks(40);
			context.takeScreenshot("2_wind_b");
			context.runOnClient(client -> client.gui.setScreen(new VlownScreen()));
			context.waitTicks(5);
			context.takeScreenshot("3_menu");
		}
	}
}
