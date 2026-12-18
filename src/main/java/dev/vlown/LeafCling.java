package dev.vlown;

import net.minecraft.world.phys.Vec3;

/** Implemented by the vanilla falling leaf particle (FallingParticleMixin): lets a leaf cling to the player's model. */
public interface LeafCling {
	/**
	 * Stick to the player's model at this spot (model space: x = left, y = up from the feet, z = forward, see
	 * FallingLeaves.worldPosition) for holdTicks ticks, then let go. Head spots turn with the head, the rest with the body.
	 */
	void vlown$attach(Vec3 spot, boolean head, int holdTicks);

	boolean vlown$attached();

	/** Let go and fly off sideways at about burst blocks per second. */
	void vlown$release(double burst);
}
