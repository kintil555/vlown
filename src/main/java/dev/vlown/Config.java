package dev.vlown;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** User settings. Fields are read by chunk builder threads, so they are volatile. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("vlown.json");
	private static volatile Config instance = new Config();

	public volatile boolean toonWater = true;
	public volatile boolean foam = true;
	public volatile int ditherSize = 2;
	public volatile int foamWidth = 2;
	public volatile boolean interaction = true;
	public volatile boolean spray = true;
	public volatile int sprayAmount = 5;

	public volatile boolean leafSway = true;
	public volatile int leafStrength = 7;
	public volatile int leafSpeed = 6;

	public volatile boolean plantSway = true;

	public volatile boolean fallingLeaves = true;
	public volatile int fallingLeafAmount = 5;
	public volatile boolean leavesOnPlayer = true;

	/** Ground fog in caves. */
	public volatile boolean caveDust = true;
	public volatile int caveDustAmount = 4;

	/** Snow on the feet and the body of mobs and players. */
	public volatile boolean entitySnow = true;

	public volatile boolean gusts = true;
	public volatile int gustCount = 8;
	public volatile int gustLength = 5;
	public volatile int gustOpacity = 6;

	public volatile boolean ghibliClouds = true;
	public volatile int cloudPixel = 6;
	public volatile int cloudAmount = 7;
	public volatile int cloudSize = 5;
	public volatile int cloudBands = 4;
	public volatile int cloudSoftness = 6;
	public volatile int cloudGrid = 3;

	/** Foam, sky, fog and haze take the colour of the biome. */
	public volatile boolean biomeFoam = true;
	public volatile boolean biomeSky = true;
	public volatile int biomeSkyAmount = 6;
	public volatile int hazeAmount = 5;

	/** Drifting ground fog in desert, swamp, mangrove swamp and pale garden. */
	public volatile boolean groundFog = true;
	public volatile int groundFogAmount = 5;

	/** Smooth lighting (ambient occlusion) on leaves and logs. Off = flat light, no dark corners. */
	public volatile boolean treeAo = false;

	/** Rim light on the world: depth based post effect, a soft glow in the colour of the surface on outer silhouettes. */
	public volatile boolean rim = true;
	public volatile int rimStrength = 5;
	public volatile int rimWidth = 5;

	/** Smooth depth-aware bloom around lanterns, lava, sea lanterns, froglights and other bright blocks. */
	public volatile boolean bloom = true;
	public volatile int bloomStrength = 5;

	/** Experimental: show the settings in the Ore UI (react-facet) page rendered by MCEF Modern, if installed. */
	public volatile boolean oreUiEngine = false;

	/** User painted glowing texels per block texture. Render thread only. */
	public List<Glow> glow = new ArrayList<>();

	/** Version of the bundled glow preset already merged into {@link #glow}. */
	public int glowPreset;
	private static final int GLOW_PRESET = 1;

	public static Config get() {
		return instance;
	}

	public static void load() {
		if (!Files.exists(FILE)) {
			instance.addGlowPreset();
			return;
		}
		try {
			Config read = GSON.fromJson(Files.readString(FILE), Config.class);
			if (read != null) {
				read.addGlowPreset();
				read.clamp();
				instance = read;
			}
		} catch (IOException | JsonParseException e) {
			System.err.println("[vlown] Could not read config, using defaults: " + e.getMessage());
		}
	}

	/** Adds bundled entries for textures the user has not set up, once, so "Reset block" stays reset. */
	private void addGlowPreset() {
		if (glowPreset >= GLOW_PRESET) {
			return;
		}
		if (glow == null) {
			glow = new ArrayList<>();
		}
		try (InputStream in = Config.class.getResourceAsStream("/assets/vlown/glow_defaults.json")) {
			Glow[] preset = GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Glow[].class);
			for (Glow entry : preset) {
				// An entry with nothing painted does nothing, so the preset may replace it.
				glow.removeIf(g -> g != null && entry.texture.equals(g.texture) && (g.mask == null || g.empty()));
				if (glow.stream().noneMatch(g -> g != null && entry.texture.equals(g.texture))) {
					glow.add(entry);
				}
			}
			glowPreset = GLOW_PRESET;
		} catch (IOException | JsonParseException e) {
			System.err.println("[vlown] Could not read the glow preset: " + e.getMessage());
		}
	}

	public void save() {
		// Write next to the file and move it over, so a crash mid-write cannot leave a broken config.
		Path tmp = FILE.resolveSibling("vlown.json.tmp");
		try {
			Files.writeString(tmp, GSON.toJson(this));
			try {
				Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			System.err.println("[vlown] Could not save config: " + e.getMessage());
		}
	}

	private void clamp() {
		ditherSize = Math.clamp(ditherSize, 1, 8);
		foamWidth = Math.clamp(foamWidth, 0, 3);
		sprayAmount = Math.clamp(sprayAmount, 1, 10);
		leafStrength = Math.clamp(leafStrength, 0, 15);
		leafSpeed = Math.clamp(leafSpeed, 0, 15);
		fallingLeafAmount = Math.clamp(fallingLeafAmount, 1, 10);
		caveDustAmount = Math.clamp(caveDustAmount, 1, 10);
		gustCount = Math.clamp(gustCount, 1, 20);
		gustLength = Math.clamp(gustLength, 1, 10);
		gustOpacity = Math.clamp(gustOpacity, 1, 10);
		cloudPixel = Math.clamp(cloudPixel, 1, 8);
		cloudAmount = Math.clamp(cloudAmount, 1, 10);
		cloudSize = Math.clamp(cloudSize, 1, 10);
		cloudBands = Math.clamp(cloudBands, 2, 6);
		cloudSoftness = Math.clamp(cloudSoftness, 1, 10);
		cloudGrid = Math.clamp(cloudGrid, 1, 8);
		biomeSkyAmount = Math.clamp(biomeSkyAmount, 1, 10);
		hazeAmount = Math.clamp(hazeAmount, 0, 10);
		groundFogAmount = Math.clamp(groundFogAmount, 1, 10);
		rimStrength = Math.clamp(rimStrength, 1, 10);
		rimWidth = Math.clamp(rimWidth, 1, 10);
		bloomStrength = Math.clamp(bloomStrength, 1, 10);
		if (glow == null) {
			glow = new ArrayList<>();
		}
		glow.removeIf(g -> g == null || g.texture == null);
		glow.forEach(Glow::clamp);
	}
}
