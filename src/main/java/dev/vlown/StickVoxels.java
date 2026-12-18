package dev.vlown;

import java.util.ArrayList;
import java.util.List;

/**
 * Procedural stickman as voxels, made the way "hires to pixel" sprites are made: the character is a smooth signed
 * distance field (a sphere for the head, capsules for spine, bars and limbs), cut into 1 texel (1/16 block) cells, and
 * a cell becomes a voxel when at least half of it is covered. Colour and shading are not made here: the screen-space
 * pass post/stick.fsh turns the rendered model into the pixel grid of the screen. Pure maths, no Minecraft classes.
 *
 * Every bone keeps the pivot and limb centre of the vanilla player model; coordinates are model pixels, y down.
 * The palette index of a voxel is only its class (BACK or FRONT).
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

	/** Class of a voxel, read by entity.fsh from the texel column: far side limbs (left) and the rest. The screen-space pass vlown:stick does all colouring. */
	public static final int BACK = 1;
	public static final int FRONT = 3;

	/** Texture block of a voxel is 8 texels wide per palette index, and this many rows deep. */
	public static final int BLOCK_ROWS = 32;

	/**
	 * One 1x1x1 cell. x, y, z is the min corner in bone space; u and v the texture offset of its cube, where u / 8 is
	 * the palette index; faces the exposed sides.
	 */
	public record Voxel(int x, int y, int z, int index, int faces, int u, int v) {
	}

	private static final int SUB = 4;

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
			// Short spine, hip at y 9. No shoulder or hip bars: like Alan Becker's figure the limbs start from one point.
			case BODY -> (x, y, z) -> capsule(x, y, z, 0, 1, 0, 0, 9, 0, 0.9F);
			// Long thin arms from the shoulder (pivot y 2), the hand 10 below the pivot like the vanilla hand, so held items fit.
			case RIGHT_ARM, LEFT_ARM -> (x, y, z) -> capsule(x, y, z, 0, -2, 0, 0, 10, 0, 0.9F);
			// Very long legs: hip at y 9, feet on the ground at y 24.
			default -> (x, y, z) -> capsule(x, y, z, 0, 0, 0, 0, 14, 0, 0.95F);
		};
	}

	/** Cell range (min inclusive, max exclusive) per axis that holds the shape of a bone. */
	private static int[] bounds(int bone) {
		return switch (bone) {
			case HEAD -> new int[]{-5, -9, -5, 5, 1, 5};
			case BODY -> new int[]{-2, -1, -2, 2, 11, 2};
			case RIGHT_ARM, LEFT_ARM -> new int[]{-2, -4, -2, 2, 12, 2};
			default -> new int[]{-2, -2, -2, 2, 16, 2};
		};
	}

	/** The voxels of a bone, in bone space. Deterministic. leftFar marks the left limbs as the far side ones (darker), else the right ones. */
	public static List<Voxel> bone(int bone, boolean leftFar) {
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

		boolean back = leftFar ? bone == LEFT_ARM || bone == LEFT_LEG : bone == RIGHT_ARM || bone == RIGHT_LEG;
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
					int index = back ? BACK : FRONT;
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
}
