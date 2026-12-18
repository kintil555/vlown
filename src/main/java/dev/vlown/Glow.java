package dev.vlown;

import com.mojang.blaze3d.buffers.Std140Builder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/**
 * User painted glow for one block texture: a 16 x 16 pixel mask and its bloom settings. The list is sent to the terrain
 * shaders in the Globals block, so edits show at once without rebuilding chunks. Render thread only.
 */
public final class Glow {
	public static final int MAX = 128;
	/** Cells per side of the atlas grid that tells a shader which entries to test. */
	private static final int GRID = 8;
	public static final int SIZE = 16;
	private static final int WORDS = SIZE * SIZE / 32;
	/** Info, then per entry: atlas rect, settings, two mask vectors. */
	private static final int[] NO_MASK = new int[WORDS];
	/** Reused every frame (render thread only), so writing the list allocates nothing. */
	private static final Glow[] ENTRIES = new Glow[MAX];
	private static final TextureAtlasSprite[] SPRITES = new TextureAtlasSprite[MAX];
	static final int UBO_VEC4S = 1 + MAX * 4 + GRID * GRID;

	public String texture;
	public int[] mask = new int[WORDS];
	/** 0.25..8, 4 matches the built-in bloom. The shader dithers fractions in steps of 0.25. */
	public float intensity = 4;
	/** 0..9: painted texels darker than this tenth do not glow. */
	public int threshold;
	/** 1..4: share of the wide halo, 3 matches the built-in bloom. */
	public int radius = 3;
	/** 1..16: visible distance in steps of 8 blocks. */
	public int depth = 12;
	/** Painted texels stay bright in the dark. */
	public boolean dark = true;

	public Glow() {
	}

	public Glow(String texture) {
		this.texture = texture;
	}

	public boolean get(int x, int y) {
		int bit = y * SIZE + x;
		return (mask[bit >> 5] >>> (bit & 31) & 1) != 0;
	}

	public void set(int x, int y, boolean on) {
		int bit = y * SIZE + x;
		if (on) {
			mask[bit >> 5] |= 1 << (bit & 31);
		} else {
			mask[bit >> 5] &= ~(1 << (bit & 31));
		}
	}

	public boolean empty() {
		for (int word : mask) {
			if (word != 0) {
				return false;
			}
		}
		return true;
	}

	public void copySettings(Glow from) {
		intensity = from.intensity;
		threshold = from.threshold;
		radius = from.radius;
		depth = from.depth;
		dark = from.dark;
	}

	void clamp() {
		if (mask == null || mask.length != WORDS) {
			mask = new int[WORDS];
		}
		intensity = Math.clamp(intensity, 0.25F, 8.0F);
		threshold = Math.clamp(threshold, 0, 9);
		radius = Math.clamp(radius, 1, 4);
		depth = Math.clamp(depth, 1, 16);
	}

	static void write(Std140Builder builder) {
		Config c = Config.get();
		Glow[] entries = ENTRIES;
		TextureAtlasSprite[] sprites = SPRITES;
		java.util.Arrays.fill(entries, null);
		java.util.Arrays.fill(sprites, null);
		int count = 0;
		// The block atlas is only filled after the first resource load; the title screen renders before that.
		if (c.bloom && !c.glow.isEmpty() && Minecraft.getInstance().level != null) {
			TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
			for (Glow glow : c.glow) {
				Identifier id = Identifier.tryParse(glow.texture);
				// Nothing painted: the built-in glow stays.
				if (id == null || count == MAX || glow.empty()) {
					continue;
				}
				TextureAtlasSprite sprite = atlas.getSprite(id);
				// A texture that a resource pack no longer has resolves to the missing sprite.
				if (sprite != atlas.missingSprite()) {
					entries[count] = glow;
					sprites[count] = sprite;
					count++;
				}
			}
		}
		builder.putVec4(count, 0.0F, 0.0F, 0.0F);
		// std140 arrays: all rects, then all settings, then all masks.
		for (int i = 0; i < MAX; i++) {
			if (i < count) {
				builder.putVec4(sprites[i].getU0(), sprites[i].getV0(), sprites[i].getU1(), sprites[i].getV1());
			} else {
				builder.putVec4(0.0F, 0.0F, 0.0F, 0.0F);
			}
		}
		for (int i = 0; i < MAX; i++) {
			Glow g = entries[i];
			if (g != null) {
				builder.putVec4(g.intensity, g.threshold / 10.0F + (g.dark ? 2.0F : 0.0F), g.radius - 1, g.depth * 8.0F);
			} else {
				builder.putVec4(0.0F, 0.0F, 0.0F, 0.0F);
			}
		}
		for (int i = 0; i < MAX; i++) {
			int[] m = entries[i] != null ? entries[i].mask : NO_MASK;
			builder.putIVec4(m[0], m[1], m[2], m[3]);
			builder.putIVec4(m[4], m[5], m[6], m[7]);
		}
		// One bit per entry whose rect overlaps the cell, so a fragment only tests the textures near it.
		for (int y = 0; y < GRID; y++) {
			for (int x = 0; x < GRID; x++) {
				// 128 bits: entries 0..63 in lo, 64..127 in hi.
				long lo = 0L;
				long hi = 0L;
				for (int i = 0; i < count; i++) {
					TextureAtlasSprite s = sprites[i];
					if (s.getU0() * GRID < x + 1 && s.getU1() * GRID > x && s.getV0() * GRID < y + 1 && s.getV1() * GRID > y) {
						if (i < 64) {
							lo |= 1L << i;
						} else {
							hi |= 1L << (i - 64);
						}
					}
				}
				builder.putIVec4((int) lo, (int) (lo >>> 32), (int) hi, (int) (hi >>> 32));
			}
		}
	}
}
