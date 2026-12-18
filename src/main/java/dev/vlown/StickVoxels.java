package dev.vlown;

import java.util.ArrayList;
import java.util.List;

/**
 * Procedural stickman as voxels, made the way "hires to pixel" sprites are made: the character is a smooth signed
 * distance field (a sphere for the head, capsules for spine, bars and limbs), cut into 1 texel (1/16 block) cells, and
 * a cell becomes a voxel when at least half of it is covered. Shading comes from the surface normal of the smooth
 * shape with an ordered dither, so the pixelated model keeps a round look. Pure maths, no Minecraft classes.
 *
 * Every bone keeps the pivot and limb centre of the vanilla player model; coordinates are model pixels, y down.
 * The palette index of a voxel is the first of the ramp in entity.fsh (VLOWN_STICK_RAMP): 0 is ink, 1 to 4 go from
 * shade to light.
 */
public final class StickVoxels {
	public static final int HEAD = 0;
	public static final int BODY = 1;
	public static final int RIGHT_ARM = 2;
	public static final int LEFT_ARM = 3;
	public static final int RIGHT_LEG = 4;
	public static final int LEFT_LEG = 5;
	public static final int BONES = 6;

	/** Bit set of the sides of a voxel that touch no other voxel of its bone. */
	public static final int WEST = 1;
	public static final int EAST = 2;
	public static final int DOWN = 4;
	public static final int UP = 8;
	public static final int NORTH = 16;
	public static final int SOUTH = 32;

	/** Texture block of a voxel is 8 texels wide per palette index, and this many rows deep. */
	public static final int BLOCK_ROWS = 32;

	/**
	 * One 1x1x1 cell. x, y, z is the min corner in bone space; u and v the texture offset of its cube, where u / 8 is
	 * the palette index; faces the exposed sides.
	 */
	public record Voxel(int x, int y, int z, int index, int faces, int u, int v) {
	}

	private static final int SUB = 4;
	private static final float[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

	private interface Sdf {
		float at(float x, float y, float z);
	}

	private StickVoxels() {
	}

	private static float sphere(float x, float y, float z, float cx, float cy, float cz, float r) {
		float dx = x - cx;
		float dy = y - cy;
		float dz = z - cz;
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz) - r;
	}

	private static float capsule(float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz,
			float r) {
		float abx = bx - ax;
		float aby = by - ay;
		float abz = bz - az;
		float t = ((x - ax) * abx + (y - ay) * aby + (z - az) * abz) / (abx * abx + aby * aby + abz * abz);
		t = Math.max(0.0F, Math.min(1.0F, t));
		return sphere(x, y, z, ax + abx * t, ay + aby * t, az + abz * t, r);
	}

	private static Sdf sdf(int bone) {
		return switch (bone) {
			case HEAD -> (x, y, z) -> sphere(x, y, z, 0.0F, -4.0F, 0.0F, 4.2F);
			// Spine, shoulder bar and hip bar, joined into one shape so shared cells exist once.
			case BODY -> (x, y, z) -> Math.min(capsule(x, y, z, 0, 1, 0, 0, 11, 0, 1.0F),
					Math.min(capsule(x, y, z, -4, 1, 0, 4, 1, 0, 1.0F), capsule(x, y, z, -2, 11, 0, 2, 11, 0, 1.0F)));
			case RIGHT_ARM -> (x, y, z) -> capsule(x, y, z, -1, -1, 0, -1, 9, 0, 1.0F);
			case LEFT_ARM -> (x, y, z) -> capsule(x, y, z, 1, -1, 0, 1, 9, 0, 1.0F);
			default -> (x, y, z) -> capsule(x, y, z, 0, 1, 0, 0, 11, 0, 1.0F);
		};
	}

	/** Cell range (min inclusive, max exclusive) per axis that holds the shape of a bone. */
	private static int[] bounds(int bone) {
		return switch (bone) {
			case HEAD -> new int[]{-5, -9, -5, 5, 1, 5};
			case BODY -> new int[]{-6, -1, -2, 6, 13, 2};
			case RIGHT_ARM -> new int[]{-3, -3, -2, 1, 11, 2};
			case LEFT_ARM -> new int[]{-1, -3, -2, 3, 11, 2};
			default -> new int[]{-2, -1, -2, 2, 13, 2};
		};
	}

	/** The voxels of a bone, in bone space. Deterministic: the same call always gives the same cells. */
	public static List<Voxel> bone(int bone) {
		Sdf shape = sdf(bone);
		int[] b = bounds(bone);
		int sx = b[3] - b[0];
		int sy = b[4] - b[1];
		int sz = b[5] - b[2];
		boolean[] solid = new boolean[sx * sy * sz];
		for (int z = 0; z < sz; z++) {
			for (int y = 0; y < sy; y++) {
				for (int x = 0; x < sx; x++) {
					solid[(z * sy + y) * sx + x] = coverage(shape, b[0] + x, b[1] + y, b[2] + z) >= 0.5F;
				}
			}
		}

		boolean back = bone == LEFT_ARM || bone == LEFT_LEG;
		boolean limb = bone >= RIGHT_ARM;
		int lastRow = Integer.MIN_VALUE;
		if (limb) {
			for (int z = 0; z < sz; z++) {
				for (int y = 0; y < sy; y++) {
					for (int x = 0; x < sx; x++) {
						if (solid[(z * sy + y) * sx + x]) {
							lastRow = Math.max(lastRow, b[1] + y);
						}
					}
				}
			}
		}

		int[] used = new int[5];
		List<Voxel> out = new ArrayList<>();
		for (int z = 0; z < sz; z++) {
			for (int y = 0; y < sy; y++) {
				for (int x = 0; x < sx; x++) {
					if (!solid[(z * sy + y) * sx + x]) {
						continue;
					}
					int faces = 0;
					faces |= x == 0 || !solid[(z * sy + y) * sx + x - 1] ? WEST : 0;
					faces |= x == sx - 1 || !solid[(z * sy + y) * sx + x + 1] ? EAST : 0;
					faces |= y == 0 || !solid[(z * sy + y - 1) * sx + x] ? DOWN : 0;
					faces |= y == sy - 1 || !solid[(z * sy + y + 1) * sx + x] ? UP : 0;
					faces |= z == 0 || !solid[((z - 1) * sy + y) * sx + x] ? NORTH : 0;
					faces |= z == sz - 1 || !solid[((z + 1) * sy + y) * sx + x] ? SOUTH : 0;
					if (faces == 0) {
						continue;
					}
					int wx = b[0] + x;
					int wy = b[1] + y;
					int wz = b[2] + z;
					int index = paletteIndex(bone, shape, wx, wy, wz, back, limb && wy == lastRow, solid, b, sx, sy, sz);
					int row = used[index]++ % BLOCK_ROWS;
					out.add(new Voxel(wx, wy, wz, index, faces, index * 8, row * 2));
				}
			}
		}
		return out;
	}

	/** Share of a cell that the shape covers, sampled on a SUB x SUB x SUB grid. */
	private static float coverage(Sdf shape, int cx, int cy, int cz) {
		int inside = 0;
		for (int k = 0; k < SUB; k++) {
			for (int j = 0; j < SUB; j++) {
				for (int i = 0; i < SUB; i++) {
					float px = cx + (i + 0.5F) / SUB;
					float py = cy + (j + 0.5F) / SUB;
					float pz = cz + (k + 0.5F) / SUB;
					if (shape.at(px, py, pz) <= 0.0F) {
						inside++;
					}
				}
			}
		}
		return inside / (float) (SUB * SUB * SUB);
	}

	private static int paletteIndex(int bone, Sdf shape, int x, int y, int z, boolean back, boolean tip, boolean[] solid,
			int[] b, int sx, int sy, int sz) {
		// Eyes: two ink cells, two high, on the front-most cell of their column. Front is -z.
		if (bone == HEAD && (x == -2 || x == 1) && (y == -5 || y == -4) && frontMost(solid, b, sx, sy, sz, x, y, z)) {
			return 0;
		}
		// Hand and foot: ink at the tip of each limb.
		if (tip) {
			return 0;
		}
		float cx = x + 0.5F;
		float cy = y + 0.5F;
		float cz = z + 0.5F;
		float e = 0.5F;
		float nx = shape.at(cx + e, cy, cz) - shape.at(cx - e, cy, cz);
		float ny = shape.at(cx, cy + e, cz) - shape.at(cx, cy - e, cz);
		float nz = shape.at(cx, cy, cz + e) - shape.at(cx, cy, cz - e);
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (len < 1.0E-4F) {
			len = 1.0F;
		}
		// Light from above (-y), a little from the front (-z) and the model's +x side.
		float dot = (nx * 0.30F + ny * -0.80F + nz * -0.52F) / len;
		float tone = 2.7F + 1.7F * dot - (back ? 0.8F : 0.0F);
		// Ordered dither on the head only: a stick two cells wide would turn into stripes.
		float dither = bone == HEAD ? (BAYER[((y & 3) << 2) | ((x + 2 * z) & 3)] + 0.5F) / 16.0F : 0.5F;
		return Math.max(1, Math.min(4, (int) Math.floor(tone + dither)));
	}

	private static boolean frontMost(boolean[] solid, int[] b, int sx, int sy, int sz, int x, int y, int z) {
		int ix = x - b[0];
		int iy = y - b[1];
		for (int iz = 0; iz < sz; iz++) {
			if (solid[(iz * sy + iy) * sx + ix]) {
				return iz == z - b[2];
			}
		}
		return false;
	}
}
