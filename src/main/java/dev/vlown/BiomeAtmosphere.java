package dev.vlown;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The colour of the biome the player is in, for the sky, the fog and the haze, and which ground fog it gets.
 * The biome is sampled around the player and eased over time, so walking across a border blends instead of popping.
 */
public final class BiomeAtmosphere {
	/** Ground fog kinds. The index is the position in {@link #FOG_COLORS}. */
	private static final int FOG_DESERT = 0;
	private static final int FOG_SWAMP = 1;
	private static final int FOG_MANGROVE = 2;
	private static final int FOG_PALE = 3;
	private static final int FOG_KINDS = 4;
	private static final float[][] FOG_COLORS = {
		{0.97F, 0.91F, 0.80F},
		{0.80F, 0.92F, 0.74F},
		{0.82F, 0.92F, 0.78F},
		{0.90F, 0.92F, 0.90F},
	};

	/** Layout of the eased state. */
	private static final int R = 0;
	private static final int G = 1;
	private static final int B = 2;
	private static final int HAZE = 3;
	private static final int EXPOSURE = 4;
	private static final int FOG = 5;
	/** Cave fog: how far the player is underground (0..1), then the colour of the cave biome. */
	private static final int CAVE_AMOUNT = FOG + FOG_KINDS;
	private static final int CAVE_COLOR = CAVE_AMOUNT + 1;
	private static final int SIZE = CAVE_COLOR + 3;
	/** Cave fog is mist lit by the cave, so it is darker than the surface fog. */
	private static final float CAVE_LIGHT = 0.6F;

	private static final int SAMPLE_SPACING = 16;
	private static final float EASE = 0.06F;

	private static final float[] target = new float[SIZE];
	private static final float[] prev = new float[SIZE];
	private static final float[] cur = new float[SIZE];
	private static int ticks;
	private static ClientLevel lastLevel;

	/** Brightness and colour of the vanilla fog of the last frame, so ground fog follows the time of day. */
	private static float fogBrightness = 1.0F;
	private static final float[] lastFog = {0.7F, 0.8F, 1.0F};

	private BiomeAtmosphere() {
	}

	/** A biome's colours: sky tint, how hazy it is (0..1) and which ground fog it has (-1 for none). */
	private record Palette(float r, float g, float b, float haze, int fog) {
		static Palette of(int rgb, float haze, int fog) {
			return new Palette((rgb >> 16 & 255) / 255.0F, (rgb >> 8 & 255) / 255.0F, (rgb & 255) / 255.0F, haze, fog);
		}
	}

	private static Palette palette(Holder<Biome> biome) {
		String path = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		return switch (path) {
			case "desert" -> Palette.of(0xF2C785, 0.55F, FOG_DESERT);
			case "badlands", "eroded_badlands", "wooded_badlands" -> Palette.of(0xF5A066, 0.45F, -1);
			case "savanna", "savanna_plateau", "windswept_savanna" -> Palette.of(0xF5D173, 0.35F, -1);
			case "jungle", "sparse_jungle", "bamboo_jungle" -> Palette.of(0x73E09E, 0.50F, -1);
			case "swamp" -> Palette.of(0x78C25A, 0.90F, FOG_SWAMP);
			case "mangrove_swamp" -> Palette.of(0x66BF7A, 0.80F, FOG_MANGROVE);
			case "pale_garden" -> Palette.of(0xC7D1CC, 0.90F, FOG_PALE);
			case "dark_forest" -> Palette.of(0x768066, 0.55F, -1);
			case "cherry_grove" -> Palette.of(0xFFBDDB, 0.40F, -1);
			case "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga" -> Palette.of(0x8CB8B3, 0.35F, -1);
			case "snowy_plains", "snowy_taiga", "snowy_beach", "snowy_slopes", "frozen_river", "grove",
					"ice_spikes", "frozen_peaks", "jagged_peaks" -> Palette.of(0xB8DBFF, 0.30F, -1);
			case "forest", "birch_forest", "old_growth_birch_forest", "flower_forest" -> Palette.of(0x8CCCBF, 0.30F, -1);
			case "meadow" -> Palette.of(0x8CCCFF, 0.25F, -1);
			case "mushroom_fields" -> Palette.of(0xC79EF2, 0.40F, -1);
			case "beach", "stony_shore" -> Palette.of(0xCCD9E6, 0.30F, -1);
			default -> {
				// Everything else (oceans, rivers, modded biomes) takes the colour of its water.
				int water = biome.value().getWaterColor();
				float r = (water >> 16 & 255) / 255.0F;
				float g = (water >> 8 & 255) / 255.0F;
				float b = (water & 255) / 255.0F;
				float m = Math.max(Math.max(r, g), Math.max(b, 0.001F));
				yield new Palette(Mth.lerp(0.25F, r / m, 1.0F), Mth.lerp(0.25F, g / m, 1.0F),
						Mth.lerp(0.25F, b / m, 1.0F), 0.25F, -1);
			}
		};
	}

	/** Client tick. */
	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (level == null || player == null) {
			Arrays.fill(target, 0.0F);
			Arrays.fill(cur, 0.0F);
			Arrays.fill(prev, 0.0F);
			lastLevel = null;
			return;
		}
		boolean fresh = level != lastLevel;
		lastLevel = level;
		System.arraycopy(cur, 0, prev, 0, SIZE);
		if (fresh || ticks++ % 10 == 0) {
			sample(level, player);
		}
		if (fresh) {
			System.arraycopy(target, 0, cur, 0, SIZE);
			System.arraycopy(cur, 0, prev, 0, SIZE);
		}
		for (int i = 0; i < SIZE; i++) {
			float ease = i == EXPOSURE ? 0.15F : EASE;
			cur[i] += (target[i] - cur[i]) * ease;
		}
		GroundFog.tick(mc, level, player);
	}

	private static void sample(ClientLevel level, LocalPlayer player) {
		Arrays.fill(target, 0.0F);
		if (level.dimension() != Level.OVERWORLD) {
			return;
		}
		int px = Mth.floor(player.getX());
		int py = Mth.floor(player.getY());
		int pz = Mth.floor(player.getZ());
		float total = 0.0F;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				float weight = dx == 0 && dz == 0 ? 4.0F : 1.0F;
				Palette p = palette(level.getBiome(px + dx * SAMPLE_SPACING, py, pz + dz * SAMPLE_SPACING));
				target[R] += p.r() * weight;
				target[G] += p.g() * weight;
				target[B] += p.b() * weight;
				target[HAZE] += p.haze() * weight;
				if (p.fog() >= 0) {
					target[FOG + p.fog()] += weight;
				}
				total += weight;
			}
		}
		for (int i = R; i <= HAZE; i++) {
			target[i] /= total;
		}
		for (int i = FOG; i < SIZE; i++) {
			target[i] /= total;
		}
		// Caves and tunnels keep their own look: only sky-lit places take the biome colour.
		int sky = level.getBrightness(LightLayer.SKY, BlockPos.containing(player.getX(), player.getEyeY(), player.getZ()));
		target[EXPOSURE] = Math.clamp((sky - 6) / 9.0F, 0.0F, 1.0F);
		// Underground: no sky light reaches the head and the sky is not in view.
		BlockPos head = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
		target[CAVE_AMOUNT] = sky <= 6 && !level.canSeeSky(head) ? 1.0F : 0.0F;
		float[] color = caveBiomeColor(level.getBiome(head));
		target[CAVE_COLOR] = color[0];
		target[CAVE_COLOR + 1] = color[1];
		target[CAVE_COLOR + 2] = color[2];
	}

	/** Fog colour of a cave biome; every other underground place gets a neutral cool grey. */
	private static float[] caveBiomeColor(Holder<Biome> biome) {
		String path = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		return switch (path) {
			case "lush_caves" -> new float[] {0.60F, 1.00F, 0.55F};
			case "dripstone_caves" -> new float[] {0.95F, 0.78F, 0.60F};
			case "deep_dark" -> new float[] {0.30F, 0.85F, 0.95F};
			case "ice_caves" -> new float[] {0.75F, 0.92F, 1.00F};
			case "sulfur_caves" -> new float[] {1.00F, 0.92F, 0.35F};
			default -> new float[] {0.70F, 0.76F, 0.85F};
		};
	}

	/** 0..1: how far underground the player is. Zero on the surface and in other dimensions. */
	static float caveAmount(float partial) {
		return Math.clamp(get(CAVE_AMOUNT, partial), 0.0F, 1.0F);
	}

	/** Colour of the cave fog: the colour of the cave biome the player is in. */
	static void caveColor(float partial, float[] out) {
		out[0] = get(CAVE_COLOR, partial) * CAVE_LIGHT;
		out[1] = get(CAVE_COLOR + 1, partial) * CAVE_LIGHT;
		out[2] = get(CAVE_COLOR + 2, partial) * CAVE_LIGHT;
	}

	private static float get(int index, float partial) {
		return Mth.lerp(partial, prev[index], cur[index]);
	}

	/** 0..1: how far the biome colours apply, from the setting and from how exposed to the sky the player is. */
	private static float strength(float partial) {
		return Math.min(1.0F, Config.get().biomeSkyAmount / 10.0F * 1.25F) * get(EXPOSURE, partial);
	}

	private static void tint(float partial, float[] out) {
		out[0] = get(R, partial);
		out[1] = get(G, partial);
		out[2] = get(B, partial);
	}

	/** Pulls the sky towards the biome colour, brighter than vanilla and keeping some white. */
	public static void applySky(SkyRenderState state, float partial) {
		if (!Config.get().biomeSky || state.skyColor == null) {
			return;
		}
		float s = strength(partial);
		if (s < 0.002F) {
			return;
		}
		Vector3fc v = state.skyColor;
		float vmax = Math.max(v.x(), Math.max(v.y(), v.z()));
		float bright = Math.min(1.0F, vmax * 1.1F + 0.02F) * (0.5F + 0.5F * state.rainBrightness);
		float[] t = new float[3];
		tint(partial, t);
		state.skyColor = new Vector3f(
				Mth.lerp(s, v.x(), Mth.lerp(0.12F, t[0], 1.0F) * bright),
				Mth.lerp(s, v.y(), Mth.lerp(0.12F, t[1], 1.0F) * bright),
				Mth.lerp(s, v.z(), Mth.lerp(0.12F, t[2], 1.0F) * bright));
	}

	/** Pulls the fog towards a whiter version of the biome colour and brings the haze in closer. */
	public static void applyFog(FogData fog, float partial) {
		float vmax = Math.max(fog.color.x(), Math.max(fog.color.y(), fog.color.z()));
		fogBrightness = vmax;
		lastFog[0] = fog.color.x();
		lastFog[1] = fog.color.y();
		lastFog[2] = fog.color.z();
		Config c = Config.get();
		if (!c.biomeSky) {
			return;
		}
		float s = strength(partial);
		if (s < 0.002F) {
			return;
		}
		float[] t = new float[3];
		tint(partial, t);
		float bright = Math.min(1.0F, vmax * 1.05F + 0.02F);
		float f = Math.min(1.0F, s * 1.25F);
		fog.color.set(
				Mth.lerp(f, fog.color.x(), Mth.lerp(0.42F, t[0], 1.0F) * bright),
				Mth.lerp(f, fog.color.y(), Mth.lerp(0.42F, t[1], 1.0F) * bright),
				Mth.lerp(f, fog.color.z(), Mth.lerp(0.42F, t[2], 1.0F) * bright),
				fog.color.w());
		float haze = Math.min(1.0F, get(HAZE, partial) * c.hazeAmount / 5.0F * get(EXPOSURE, partial));
		if (haze > 0.01F) {
			fog.renderDistanceStart = Math.min(fog.renderDistanceStart, fog.renderDistanceEnd * (1.0F - 0.6F * haze));
		}
	}

	/** Share of the surroundings that has ground fog, 0..1. Already zero underground and in other dimensions. */
	static float fogAmount(float partial) {
		float sum = 0.0F;
		for (int i = 0; i < FOG_KINDS; i++) {
			sum += get(FOG + i, partial);
		}
		return Math.clamp(sum, 0.0F, 1.0F) * Math.clamp((get(EXPOSURE, partial) - 0.3F) / 0.7F, 0.0F, 1.0F);
	}

	/** Colour of the ground fog: the biome's, lit like the vanilla fog is. */
	static void fogColor(float partial, float[] out) {
		float sum = 0.0F;
		float r = 0.0F;
		float g = 0.0F;
		float b = 0.0F;
		for (int i = 0; i < FOG_KINDS; i++) {
			float w = get(FOG + i, partial);
			sum += w;
			r += FOG_COLORS[i][0] * w;
			g += FOG_COLORS[i][1] * w;
			b += FOG_COLORS[i][2] * w;
		}
		if (sum < 0.0001F) {
			sum = 1.0F;
			r = FOG_COLORS[0][0];
			g = FOG_COLORS[0][1];
			b = FOG_COLORS[0][2];
		}
		float light = Math.clamp(fogBrightness * 1.15F, 0.10F, 1.0F);
		out[0] = Mth.lerp(0.15F, r / sum * light, lastFog[0]);
		out[1] = Mth.lerp(0.15F, g / sum * light, lastFog[1]);
		out[2] = Mth.lerp(0.15F, b / sum * light, lastFog[2]);
	}
}
