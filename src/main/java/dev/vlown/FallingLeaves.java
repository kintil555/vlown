package dev.vlown;

import dev.vlown.mixin.UntintedParticleLeavesBlockAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Falling leaves made of the vanilla leaf particles (same textures and tint as the ones leaf blocks shed). They
 * come off the underside of leaf blocks near the player and drift downwind (see FallingParticleMixin). Leaves
 * also cling to the player standing under or against leaves, and drop when hurt.
 */
public final class FallingLeaves {
	private static final double RANGE = 14.0;
	private static final int MAX_ATTACHED = 8;

	private static final List<Particle> FALLING = new ArrayList<>();
	private static final List<Particle> CLINGING = new ArrayList<>();
	private static final Random RANDOM = new Random();
	private static ClientLevel lastLevel;
	private static long lastNanos;
	private static int lastHurtTime;
	private static double spawnBudget;
	private static double attachBudget;
	private static double scanTimer;
	private static BlockPos cachedLeaf;

	private FallingLeaves() {
	}

	/** Called every frame. */
	public static void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		Config config = Config.get();
		long now = System.nanoTime();
		double delta = Math.min((now - lastNanos) / 1.0e9, 0.1);
		lastNanos = now;

		ClientLevel level = minecraft.level;
		LocalPlayer player = minecraft.player;
		if (level != lastLevel) {
			FALLING.clear();
			CLINGING.clear();
			cachedLeaf = null;
			scanTimer = 0.0;
			lastLevel = level;
		}
		if (!config.fallingLeaves || level == null || player == null) {
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		FALLING.removeIf(particle -> !particle.isAlive());
		CLINGING.removeIf(particle -> !particle.isAlive() || !((LeafCling) particle).vlown$attached());

		spawnFromTrees(minecraft, level, player.getEyePosition(), config, delta);
		clingToPlayer(minecraft, level, player, config, delta);
		releaseWhenHurt(player);
	}

	/** Leaves come off the underside of leaf blocks near the player. */
	private static void spawnFromTrees(Minecraft minecraft, ClientLevel level, Vec3 eye, Config config, double delta) {
		int cap = 40 + config.fallingLeafAmount * 25;
		spawnBudget += delta * config.fallingLeafAmount * 1.5;
		while (spawnBudget >= 1.0) {
			spawnBudget -= 1.0;
			if (FALLING.size() >= cap) {
				spawnBudget = 0.0;
				return;
			}
			for (int attempt = 0; attempt < 14; attempt++) {
				BlockPos pos = BlockPos.containing(
						eye.x + (RANDOM.nextDouble() * 2.0 - 1.0) * RANGE,
						eye.y + RANDOM.nextDouble() * 12.0 - 5.0,
						eye.z + (RANDOM.nextDouble() * 2.0 - 1.0) * RANGE);
				BlockState state = level.getBlockState(pos);
				if (state.getBlock() instanceof LeavesBlock && level.getBlockState(pos.below()).isAir()) {
					Particle particle = minecraft.particleEngine.createParticle(leafParticle(level, pos, state),
							pos.getX() + RANDOM.nextDouble(), pos.getY() - 0.05, pos.getZ() + RANDOM.nextDouble(),
							0.0, 0.0, 0.0);
					if (particle != null) {
						FALLING.add(particle);
					}
					break;
				}
			}
		}
	}

	/** The particle the leaf block itself sheds: its own for cherry and pale oak, the tinted one for the rest. */
	private static ParticleOptions leafParticle(ClientLevel level, BlockPos pos, BlockState state) {
		if (state.getBlock() instanceof UntintedParticleLeavesBlockAccessor untinted) {
			return untinted.vlown$leafParticle();
		}
		return ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, level.getClientLeafTintColor(pos));
	}

	/** Standing under leaves, or inside or against them, puts leaves on the head and shoulders. */
	private static void clingToPlayer(Minecraft minecraft, ClientLevel level, LocalPlayer player, Config config, double delta) {
		if (!config.leavesOnPlayer || player.isSpectator()) {
			return;
		}
		// The block scan runs ten times a second instead of every frame.
		scanTimer -= delta;
		if (scanTimer <= 0.0) {
			scanTimer = 0.1;
			cachedLeaf = findLeaf(level, player);
		}
		BlockPos leafPos = cachedLeaf;
		if (leafPos == null) {
			attachBudget = 0.0;
			return;
		}
		attachBudget += delta * 1.2;
		while (attachBudget >= 1.0) {
			attachBudget -= 1.0;
			if (CLINGING.size() >= MAX_ATTACHED) {
				attachBudget = 0.0;
				return;
			}
			boolean[] head = new boolean[1];
			Vec3 spot = modelSpot(head);
			Vec3 at = worldPosition(player, spot, head[0]);
			Particle particle = minecraft.particleEngine.createParticle(leafParticle(level, leafPos, level.getBlockState(leafPos)),
					at.x, at.y, at.z, 0.0, 0.0, 0.0);
			if (particle instanceof LeafCling cling) {
				// Clinging leaves let go after 6 to 7 seconds and fall away.
				cling.vlown$attach(spot, head[0], 120 + RANDOM.nextInt(20));
				CLINGING.add(particle);
			}
		}
	}

	/**
	 * A random spot on the surface of the standing player model, like where an arrow sticks: the head (mostly its
	 * top), the shoulders and the front and back of the torso. Model space: x = left, y = up from the feet, z = forward.
	 * head[0] tells whether the spot belongs to the head.
	 */
	private static Vec3 modelSpot(boolean[] head) {
		double r = RANDOM.nextDouble();
		double side = RANDOM.nextBoolean() ? 1.0 : -1.0;
		if (r < 0.45) {
			head[0] = true;
			double f = RANDOM.nextDouble();
			double a = (RANDOM.nextDouble() - 0.5) * 0.5;
			double v = 1.4 + RANDOM.nextDouble() * 0.5;
			if (f < 0.55) {
				return new Vec3(a, 1.92, (RANDOM.nextDouble() - 0.5) * 0.5);
			} else if (f < 0.775) {
				return new Vec3(a, v, side * 0.27);
			}
			return new Vec3(side * 0.27, v, a);
		}
		if (r < 0.75) {
			return new Vec3(side * (0.25 + RANDOM.nextDouble() * 0.25), 1.46, (RANDOM.nextDouble() - 0.5) * 0.25);
		}
		return new Vec3((RANDOM.nextDouble() - 0.5) * 0.5, 0.8 + RANDOM.nextDouble() * 0.6, side * 0.145);
	}

	/**
	 * World position of a model-space spot: it turns with the body, or with the head around the neck. Sneaking is
	 * the vanilla pose: the body leans forward by 0.5 rad around the shoulders, which sit lower (body.y 3.2), the neck
	 * sits lower too (head.y 4.2) and the whole model is moved down 0.125 (heights in blocks at scale 0.9375).
	 */
	public static Vec3 worldPosition(Player player, Vec3 spot, boolean head) {
		Vec3 feet = player.position();
		boolean sneak = player.isCrouching();
		double pivot = head ? (sneak ? 1.035 : 1.4) : (sneak ? 1.094 : 1.4);
		// Lean around the pivot: the head by its pitch (positive looks down), the body by the sneak lean.
		float lean = head ? player.getXRot() * Mth.DEG_TO_RAD : (sneak ? 0.5F : 0.0F);
		double ny = spot.y - 1.4;
		double y = pivot + ny * Mth.cos(lean) - spot.z * Mth.sin(lean);
		double z = ny * Mth.sin(lean) + spot.z * Mth.cos(lean);
		double x = spot.x;
		float yaw = head ? player.getYHeadRot() : player.yBodyRot;
		float rad = yaw * Mth.DEG_TO_RAD;
		double sin = Mth.sin(rad);
		double cos = Mth.cos(rad);
		// forward = (-sin, cos), left = (cos, sin)
		return new Vec3(feet.x + x * cos - z * sin, feet.y + y, feet.z + x * sin + z * cos);
	}

	/** First leaf block in the zone around the player's head and shoulders, or null. */
	private static BlockPos findLeaf(ClientLevel level, LocalPlayer player) {
		AABB box = player.getBoundingBox();
		AABB zone = new AABB(box.minX - 0.2, box.minY, box.minZ - 0.2, box.maxX + 0.2, box.maxY + 1.6, box.maxZ + 0.2);
		BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
		for (int x = (int) Math.floor(zone.minX); x <= (int) Math.floor(zone.maxX); x++) {
			for (int y = (int) Math.floor(zone.minY); y <= (int) Math.floor(zone.maxY); y++) {
				for (int z = (int) Math.floor(zone.minZ); z <= (int) Math.floor(zone.maxZ); z++) {
					if (level.getBlockState(cell.set(x, y, z)).getBlock() instanceof LeavesBlock) {
						return cell.immutable();
					}
				}
			}
		}
		return null;
	}

	/** The leaves are shaken off when the player takes damage. */
	private static void releaseWhenHurt(LocalPlayer player) {
		boolean justHurt = player.hurtTime > 0 && lastHurtTime == 0;
		lastHurtTime = player.hurtTime;
		if (!justHurt) {
			return;
		}
		for (Particle particle : CLINGING) {
			((LeafCling) particle).vlown$release(1.6);
			FALLING.add(particle);
		}
		CLINGING.clear();
	}
}
