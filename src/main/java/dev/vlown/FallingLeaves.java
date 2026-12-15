package dev.vlown;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Visual-only falling leaves. They drift downwind (the same wind field as the sway shader), land, and vanish
 * after a few seconds. Leaves also cling to the player standing under or against leaves, and drop when hurt.
 */
public final class FallingLeaves {
	private static final double WIND_SPEED = 9.0;
	private static final double RANGE = 14.0;
	private static final int MAX_ATTACHED = 8;

	private static final List<Leaf> LEAVES = new ArrayList<>();
	private static final Random RANDOM = new Random();
	private static ClientLevel lastLevel;
	private static long lastNanos;
	private static int lastHurtTime;
	private static double spawnBudget;
	private static double attachBudget;

	private static final class Leaf {
		Vec3 pos;
		double vx;
		double vy;
		double vz;
		final int color;
		final double size;
		final double phase;
		final double spin;
		double age;
		final double life;
		/** Seconds on the ground; negative while still in the air. */
		double grounded = -1.0;
		final double groundLife;
		/** Offset from the player while clinging to them, otherwise null. */
		Vec3 attachedTo;

		Leaf(Vec3 pos, int color) {
			this.pos = pos;
			this.color = color;
			this.size = 0.09 + RANDOM.nextDouble() * 0.06;
			this.phase = RANDOM.nextDouble() * Math.PI * 2.0;
			this.spin = (RANDOM.nextDouble() - 0.5) * 5.0;
			this.life = 20.0;
			this.groundLife = 3.0 + RANDOM.nextDouble() * 3.0;
		}
	}

	private FallingLeaves() {
	}

	public static void submit(LevelExtractor extractor) {
		Minecraft minecraft = Minecraft.getInstance();
		Config config = Config.get();
		long now = System.nanoTime();
		double delta = Math.min((now - lastNanos) / 1.0e9, 0.1);
		lastNanos = now;

		ClientLevel level = minecraft.level;
		LocalPlayer player = minecraft.player;
		if (level != lastLevel) {
			LEAVES.clear();
			lastLevel = level;
		}
		if (!config.fallingLeaves || level == null || player == null) {
			LEAVES.clear();
			return;
		}
		if (minecraft.isPaused()) {
			delta = 0.0;
		}

		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 playerPos = player.getPosition(partial);
		double seconds = (level.getGameTime() % 24000L + partial) / 20.0;

		if (delta > 0.0) {
			spawnFromTrees(level, player.getEyePosition(), config, delta);
			clingToPlayer(level, player, playerPos, config, delta);
			releaseWhenHurt(player);
		}

		try (Gizmos.TemporaryCollection ignored = extractor.collectPerFrameMainThreadGizmos()) {
			for (Iterator<Leaf> it = LEAVES.iterator(); it.hasNext();) {
				Leaf leaf = it.next();
				if (!update(level, leaf, playerPos, seconds, delta, player.getEyePosition())) {
					it.remove();
					continue;
				}
				draw(leaf, playerPos);
			}
		}
	}

	/** Leaves come off the underside of leaf blocks near the player. */
	private static void spawnFromTrees(ClientLevel level, Vec3 eye, Config config, double delta) {
		int cap = 40 + config.fallingLeafAmount * 25;
		spawnBudget += delta * config.fallingLeafAmount * 1.5;
		while (spawnBudget >= 1.0) {
			spawnBudget -= 1.0;
			if (LEAVES.size() >= cap) {
				return;
			}
			for (int attempt = 0; attempt < 14; attempt++) {
				BlockPos pos = BlockPos.containing(
						eye.x + (RANDOM.nextDouble() * 2.0 - 1.0) * RANGE,
						eye.y + RANDOM.nextDouble() * 12.0 - 5.0,
						eye.z + (RANDOM.nextDouble() * 2.0 - 1.0) * RANGE);
				BlockState state = level.getBlockState(pos);
				if (state.getBlock() instanceof LeavesBlock && level.getBlockState(pos.below()).isAir()) {
					Leaf leaf = new Leaf(new Vec3(pos.getX() + RANDOM.nextDouble(), pos.getY() - 0.05,
							pos.getZ() + RANDOM.nextDouble()), leafColor(level, pos, state));
					leaf.vy = -0.2;
					LEAVES.add(leaf);
					break;
				}
			}
		}
	}

	private static int leafColor(ClientLevel level, BlockPos pos, BlockState state) {
		var sources = Minecraft.getInstance().getBlockColors().getTintSources(state);
		int rgb;
		if (sources.isEmpty()) {
			rgb = state.getMapColor(level, pos).col;
		} else {
			BlockTintSource source = sources.get(0);
			rgb = source.colorAsTerrainParticle(state, level, pos);
		}
		// A little variation, so a tree does not shed identical leaves.
		double shade = 0.8 + RANDOM.nextDouble() * 0.3;
		int r = (int) Math.min(255, (rgb >> 16 & 255) * shade);
		int g = (int) Math.min(255, (rgb >> 8 & 255) * shade);
		int b = (int) Math.min(255, (rgb & 255) * shade);
		return r << 16 | g << 8 | b;
	}

	/** Standing under leaves, or inside or against them, puts leaves on the head and shoulders. */
	private static void clingToPlayer(ClientLevel level, LocalPlayer player, Vec3 playerPos, Config config, double delta) {
		if (!config.leavesOnPlayer || player.isSpectator()) {
			return;
		}
		int attached = 0;
		for (Leaf leaf : LEAVES) {
			if (leaf.attachedTo != null) {
				attached++;
			}
		}
		AABB box = player.getBoundingBox();
		AABB zone = new AABB(box.minX - 0.2, box.minY, box.minZ - 0.2, box.maxX + 0.2, box.maxY + 1.6, box.maxZ + 0.2);
		BlockPos leafPos = null;
		BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
		for (int x = (int) Math.floor(zone.minX); x <= (int) Math.floor(zone.maxX) && leafPos == null; x++) {
			for (int y = (int) Math.floor(zone.minY); y <= (int) Math.floor(zone.maxY) && leafPos == null; y++) {
				for (int z = (int) Math.floor(zone.minZ); z <= (int) Math.floor(zone.maxZ); z++) {
					if (level.getBlockState(cell.set(x, y, z)).getBlock() instanceof LeavesBlock) {
						leafPos = cell.immutable();
						break;
					}
				}
			}
		}
		if (leafPos == null) {
			attachBudget = 0.0;
			return;
		}
		attachBudget += delta * 1.2;
		while (attachBudget >= 1.0) {
			attachBudget -= 1.0;
			if (attached >= MAX_ATTACHED) {
				return;
			}
			Leaf leaf = new Leaf(playerPos, leafColor(level, leafPos, level.getBlockState(leafPos)));
			// Head and shoulders, spread over the width of the player.
			leaf.attachedTo = new Vec3((RANDOM.nextDouble() - 0.5) * 0.6, 1.0 + RANDOM.nextDouble() * 0.95,
					(RANDOM.nextDouble() - 0.5) * 0.6);
			LEAVES.add(leaf);
			attached++;
		}
	}

	/** The leaves are shaken off when the player takes damage. */
	private static void releaseWhenHurt(LocalPlayer player) {
		boolean justHurt = player.hurtTime > 0 && lastHurtTime == 0;
		lastHurtTime = player.hurtTime;
		if (!justHurt) {
			return;
		}
		for (Leaf leaf : LEAVES) {
			if (leaf.attachedTo != null) {
				release(leaf, 1.6);
			}
		}
	}

	private static void release(Leaf leaf, double burst) {
		Vec3 offset = leaf.attachedTo;
		leaf.pos = leaf.pos.add(offset);
		leaf.attachedTo = null;
		double angle = RANDOM.nextDouble() * Math.PI * 2.0;
		leaf.vx = Math.cos(angle) * burst;
		leaf.vz = Math.sin(angle) * burst;
		leaf.vy = 0.4 + RANDOM.nextDouble() * 0.6;
	}

	/** Moves the leaf; false when it is finished. */
	private static boolean update(ClientLevel level, Leaf leaf, Vec3 playerPos, double seconds, double delta, Vec3 eye) {
		leaf.age += delta;
		if (leaf.attachedTo != null) {
			leaf.pos = playerPos;
			// Clinging leaves let go after a while and fall away.
			if (leaf.age > 6.0 + leaf.phase) {
				release(leaf, 0.3);
			}
			return true;
		}
		if (leaf.grounded >= 0.0) {
			leaf.grounded += delta;
			return leaf.grounded < leaf.groundLife;
		}
		if (leaf.age > leaf.life || leaf.pos.distanceToSqr(eye) > 48.0 * 48.0) {
			return false;
		}

		float[] wind = Sway.windAt(leaf.pos.x, leaf.pos.z, (float) seconds);
		double flutter = Math.sin(leaf.age * 3.1 + leaf.phase);
		double targetX = wind[0] * WIND_SPEED + Math.cos(leaf.phase + leaf.age * 1.7) * 0.25;
		double targetZ = wind[1] * WIND_SPEED + Math.sin(leaf.phase * 1.3 + leaf.age * 1.9) * 0.25;
		double targetY = -(0.85 + 0.3 * flutter);
		double follow = Math.min(1.0, delta * 2.5);
		leaf.vx += (targetX - leaf.vx) * follow;
		leaf.vz += (targetZ - leaf.vz) * follow;
		leaf.vy += (targetY - leaf.vy) * follow;

		double nx = leaf.pos.x + leaf.vx * delta;
		double ny = leaf.pos.y + leaf.vy * delta;
		double nz = leaf.pos.z + leaf.vz * delta;
		// Blown into a wall: slide along it.
		if (blocked(level, nx, leaf.pos.y, nz)) {
			nx = leaf.pos.x;
			nz = leaf.pos.z;
			leaf.vx = 0.0;
			leaf.vz = 0.0;
		}
		BlockPos below = BlockPos.containing(nx, ny - 0.03, nz);
		BlockState state = level.getBlockState(below);
		VoxelShape shape = state.getCollisionShape(level, below);
		if (!shape.isEmpty() || !state.getFluidState().isEmpty()) {
			double top = shape.isEmpty() ? 0.9 : shape.max(net.minecraft.core.Direction.Axis.Y);
			if (below.getY() + top >= ny - 0.03 || !state.getFluidState().isEmpty()) {
				ny = below.getY() + top + 0.01;
				leaf.grounded = 0.0;
				leaf.vx = 0.0;
				leaf.vy = 0.0;
				leaf.vz = 0.0;
			}
		}
		leaf.pos = new Vec3(nx, ny, nz);
		return true;
	}

	private static boolean blocked(ClientLevel level, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	private static void draw(Leaf leaf, Vec3 playerPos) {
		double fade = 1.0;
		if (leaf.grounded >= 0.0) {
			fade = Math.clamp((leaf.groundLife - leaf.grounded) / 1.0, 0.0, 1.0);
		} else if (leaf.attachedTo == null) {
			fade = Math.clamp(leaf.age / 0.3, 0.0, 1.0);
		}
		int alpha = (int) (255.0 * fade);
		if (alpha < 4) {
			return;
		}
		Vec3 center = leaf.attachedTo != null ? leaf.pos.add(leaf.attachedTo) : leaf.pos;
		double theta = leaf.phase + leaf.age * (leaf.grounded >= 0.0 ? 0.0 : leaf.spin);
		// 90 degrees is flat; falling leaves rock around that, clinging ones stand slightly upright.
		double tilt = Math.PI / 2.0;
		if (leaf.attachedTo != null) {
			tilt = 0.9 + Math.sin(leaf.age * 2.0 + leaf.phase) * 0.15;
		} else if (leaf.grounded < 0.0) {
			tilt += Math.sin(leaf.age * 3.1 + leaf.phase) * 0.9;
		}
		Vec3 a1 = new Vec3(Math.cos(theta), 0.0, Math.sin(theta)).scale(leaf.size);
		Vec3 a2 = new Vec3(-Math.sin(theta) * Math.sin(tilt), Math.cos(tilt), Math.cos(theta) * Math.sin(tilt)).scale(leaf.size * 1.25);
		Vec3 p0 = center.subtract(a1).subtract(a2);
		Vec3 p1 = center.add(a1).subtract(a2);
		Vec3 p2 = center.add(a1).add(a2);
		Vec3 p3 = center.subtract(a1).add(a2);
		int front = alpha << 24 | leaf.color;
		int back = alpha << 24 | darker(leaf.color);
		// Both windings, so the leaf shows from either side.
		Gizmos.rect(p0, p1, p2, p3, GizmoStyle.fill(front));
		Gizmos.rect(p3, p2, p1, p0, GizmoStyle.fill(back));
	}

	private static int darker(int rgb) {
		return ((rgb >> 16 & 255) * 3 / 4) << 16 | ((rgb >> 8 & 255) * 3 / 4) << 8 | (rgb & 255) * 3 / 4;
	}
}
