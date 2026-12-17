package dev.vlown.oreui;

import dev.vlown.Config;
import dev.vlown.ui.VlownScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** Picks the settings screen. The MCEF classes are only touched when MCEF Modern is installed. */
public final class OreUiLauncher {
	private OreUiLauncher() {
	}

	public static boolean available() {
		return FabricLoader.getInstance().isModLoaded("mcef-modern");
	}

	public static Screen create() {
		if (Config.get().oreUiEngine && available()) {
			return Holder.create();
		}
		return new VlownScreen();
	}

	/** Separate class so MCEF types are only linked when the experimental engine is really used. */
	private static final class Holder {
		static Screen create() {
			return new OreUiScreen(null);
		}
	}
}
