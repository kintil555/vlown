package dev.vlown.sodium;

import dev.vlown.MeshFlags;
import dev.vlown.Sway;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;

/** Added to Sodium's intermediate vertex, so the flags survive deferred translucent quad splitting. */
public interface FlaggedVertex {
	int vlown$flags();

	void vlown$flags(int flags);

	/** Stamps a quad with the flags of the face currently being meshed on this thread. */
	static void stamp(ChunkVertexEncoder.Vertex[] quad) {
		int[] current = MeshFlags.CURRENT.get();
		int flags = current[0];
		boolean sways = (flags & 3) == MeshFlags.LEAVES && Sway.kind(flags) != Sway.FOLIAGE;
		float originX = Float.intBitsToFloat(current[2]);
		float originY = Float.intBitsToFloat(current[1]);
		float originZ = Float.intBitsToFloat(current[3]);
		for (ChunkVertexEncoder.Vertex vertex : quad) {
			int local = 0;
			if (sways) {
				// Bits 16-23: block-local y in 1/255; bits 24-27 and 28-31: block-local x and z in 1/15.
				local = Math.round(Math.clamp(vertex.y - originY, 0.0F, 1.0F) * 255.0F)
						| Math.round(Math.clamp(vertex.x - originX, 0.0F, 1.0F) * 15.0F) << 8
						| Math.round(Math.clamp(vertex.z - originZ, 0.0F, 1.0F) * 15.0F) << 12;
			}
			((FlaggedVertex) vertex).vlown$flags(flags | local << 16);
		}
	}
}
