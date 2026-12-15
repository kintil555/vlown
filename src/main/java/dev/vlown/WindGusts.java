package dev.vlown;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

/** Breeze lines: tapered camera-facing ribbons that curl as they travel and fade with age and distance. */
public final class WindGusts {
	private static final int SEGMENTS = 24;
	private static final double SPEED = 5.0;
	private static final double FADE_START = 18.0;
	private static final double FADE_END = 36.0;
	private static final Vec3 WIND = new Vec3(0.93, 0.0, 0.37).normalize();
	private static final Vec3 SIDE = new Vec3(-WIND.z, 0.0, WIND.x);

	private static final List<Gust> GUSTS = new ArrayList<>();
	private static final Random RANDOM = new Random();
	private static ClientLevel lastLevel;
	private static long lastNanos;

	private record Gust(Vec3 origin, double[] age, double life, double phase, double curl) {
	}

	private WindGusts() {
	}

	public static void submit(LevelExtractor extractor) {
		Minecraft minecraft = Minecraft.getInstance();
		Config config = Config.get();
		long now = System.nanoTime();
		double delta = Math.min((now - lastNanos) / 1.0e9, 0.1);
		lastNanos = now;

		if (minecraft.level != lastLevel) {
			GUSTS.clear();
			lastLevel = minecraft.level;
		}
		if (!config.gusts || minecraft.level == null || minecraft.player == null) {
			GUSTS.clear();
			return;
		}
		if (minecraft.isPaused()) {
			delta = 0.0;
		}

		Vec3 eye = minecraft.player.getEyePosition();
		if (delta > 0.0 && GUSTS.size() < config.gustCount && RANDOM.nextDouble() < delta * config.gustCount * 0.6) {
			spawn(minecraft.level, eye);
		}

		try (Gizmos.TemporaryCollection ignored = extractor.collectPerFrameMainThreadGizmos()) {
			for (Iterator<Gust> it = GUSTS.iterator(); it.hasNext();) {
				Gust gust = it.next();
				gust.age[0] += delta;
				if (gust.age[0] >= gust.life) {
					it.remove();
					continue;
				}
				draw(gust, eye, config);
			}
		}
	}

	private static void spawn(ClientLevel level, Vec3 eye) {
		Vec3 origin = eye.add(
				RANDOM.nextDouble() * 36.0 - 18.0 - WIND.x * 8.0,
				RANDOM.nextDouble() * 6.0 - 1.0,
				RANDOM.nextDouble() * 36.0 - 18.0 - WIND.z * 8.0);
		BlockPos pos = BlockPos.containing(origin);
		if (!level.canSeeSky(pos) || !level.getBlockState(pos).isAir()) {
			return;
		}
		GUSTS.add(new Gust(origin, new double[1], 2.5 + RANDOM.nextDouble() * 2.0,
				RANDOM.nextDouble() * Math.PI * 2.0, 0.25 + RANDOM.nextDouble() * 0.5));
	}

	/** Position of the line at time t; the sine terms depend on age, so the shape changes while it moves. */
	private static Vec3 path(Gust gust, double t, double age) {
		double sway = Math.sin(t * 2.6 + gust.phase + age * 1.3) * gust.curl;
		double lift = Math.sin(t * 3.7 + gust.phase * 2.0 - age) * gust.curl * 0.45;
		return gust.origin.add(WIND.scale(t * SPEED)).add(SIDE.scale(sway)).add(0.0, lift, 0.0);
	}

	private static void draw(Gust gust, Vec3 eye, Config config) {
		double age = gust.age[0];
		double lifeFade = Math.min(1.0, Math.min(age / 0.5, (gust.life - age) / 0.9));
		double trail = config.gustLength * 0.14;
		double baseAlpha = lifeFade * config.gustOpacity / 10.0;

		Vec3 previous = path(gust, age, age);
		// Past the fade distance (plus the length of the trail and its curl) nothing of the gust is visible.
		double reach = FADE_END + trail * SPEED + 2.0;
		if (previous.distanceToSqr(eye) > reach * reach) {
			return;
		}
		Vec3 previousSide = Vec3.ZERO;
		for (int i = 1; i <= SEGMENTS; i++) {
			double u = i / (double) SEGMENTS;
			Vec3 point = path(gust, age - trail * u, age);
			// sin() is zero at both ends, which gives the pointed tips.
			double width = 0.055 * Math.sin(Math.PI * u);
			Vec3 side = point.subtract(previous).cross(eye.subtract(point)).normalize().scale(width);

			double distance = point.distanceTo(eye);
			double distanceFade = Math.clamp((FADE_END - distance) / (FADE_END - FADE_START), 0.0, 1.0);
			int alpha = (int) (255.0 * baseAlpha * distanceFade * (1.0 - u * 0.5));
			if (alpha > 3) {
				// Counter-clockwise seen from the camera. "previous" is ahead of "point".
				Gizmos.rect(previous.add(previousSide), previous.subtract(previousSide),
						point.subtract(side), point.add(side), GizmoStyle.fill(alpha << 24 | 0xF2F8FA));
			}
			previous = point;
			previousSide = side;
		}
	}
}
