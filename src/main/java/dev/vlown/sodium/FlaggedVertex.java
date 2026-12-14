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
		boolean anchored = (flags & 3) == MeshFlags.LEAVES && Sway.kind(flags) != Sway.FOLIAGE;
		float originY = Float.intBitsToFloat(current[1]);
		for (ChunkVertexEncoder.Vertex vertex : quad) {
			// Bits 16-23: height from the anchor in hundredths of a block.
			int height = anchored ? Math.round(Sway.height(flags, vertex.y - originY) * 100.0F) : 0;
			((FlaggedVertex) vertex).vlown$flags(flags | height << 16);
		}
	}
}
