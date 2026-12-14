package dev.vlown.sodium;

import dev.vlown.MeshFlags;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;

/** Added to Sodium's intermediate vertex, so the flags survive deferred translucent quad splitting. */
public interface FlaggedVertex {
	int vlown$flags();

	void vlown$flags(int flags);

	/** Stamps a quad with the flags of the face currently being meshed on this thread. */
	static void stamp(ChunkVertexEncoder.Vertex[] quad) {
		int flags = MeshFlags.CURRENT.get()[0];
		for (ChunkVertexEncoder.Vertex vertex : quad) {
			((FlaggedVertex) vertex).vlown$flags(flags);
		}
	}
}
