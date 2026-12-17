package dev.vlown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.vlown.ui.VlownScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class VlownClient implements ClientModInitializer {
	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("vlown", path);
	}

	@Override
	public void onInitializeClient() {
		Config.load();
		KeyMapping.Category category = KeyMapping.Category.register(id("main"));
		KeyMapping open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.vlown.open", InputConstants.KEY_O, category));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (open.consumeClick()) {
				client.gui.setScreen(new VlownScreen());
			}
			WaterInteraction.tick(client);
			BiomeAtmosphere.tick(client);
			CaveDust.tick(client);
		});
	}
}
