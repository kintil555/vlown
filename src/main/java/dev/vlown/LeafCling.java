package dev.vlown;

import net.minecraft.world.phys.Vec3;

/** Implemented by the vanilla falling leaf particle (FallingParticleMixin): lets a leaf cling to the player. */
public interface LeafCling {
	/** Follow the player at this offset for holdTicks ticks, then let go. */
	void vlown$attach(Vec3 offset, int holdTicks);

	boolean vlown$attached();

	/** Let go and fly off sideways at about burst blocks per second. */
	void vlown$release(double burst);
}
