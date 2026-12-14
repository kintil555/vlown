package dev.vlown;

/**
 * Per-face data stored in the two unused bytes of the 26.4 terrain vertex.
 * type byte: bits 0-1 type, bits 2-4 dither size - 1, bits 5-6 foam width, bit 7 light bands.
 * data byte: water = foam edge mask; leaves = strength (high nibble) and speed (low nibble).
 * terrain.vsh and terrain.fsh decode the same layout.
 */
public final class MeshFlags {
	public static final int LEAVES = 1;
	public static final int WATER_TOON = 2;
	public static final int WATER_PLAIN = 3;

	/** Value for the face being meshed on this thread: low byte type, next byte data. 0 means none. */
	public static final ThreadLocal<int[]> CURRENT = ThreadLocal.withInitial(() -> new int[1]);

	private MeshFlags() {
	}

	public static int leaves() {
		Config c = Config.get();
		if (!c.leafSway) {
			return 0;
		}
		return LEAVES | (c.leafStrength << 4 | c.leafSpeed) << 8;
	}

	public static int water(int edgeMask) {
		Config c = Config.get();
		if (!c.toonWater && !c.foam && !c.lightBands) {
			return 0;
		}
		int mask = c.foam ? edgeMask : 0;
		int type = c.toonWater ? WATER_TOON : WATER_PLAIN;
		int typeByte = type | (c.ditherSize - 1) << 2 | c.foamWidth << 5 | (c.lightBands ? 0x80 : 0);
		return typeByte | mask << 8;
	}
}
