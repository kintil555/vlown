package dev.vlown;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * The player model for stickman mode: a procedural voxel sprite. StickVoxels cuts a smooth shape (round head, spine,
 * shoulder bar, hip bar and four sticks) into 1 texel cells, and every cell is a 1x1x1 cube here, with only its
 * outward faces. The bones keep the names of the vanilla player model, so every animation, held item and head item still plays; the
 * proportions are Alan Becker's stick figure: big round head, short spine, long thin arms and legs from one point. The model is only the smooth shape: entity.fsh draws it as a
 * flat key colour (class from the texel column) and the screen-space pass post/stick.fsh turns that into the pixel
 * grid of the screen with highlight, shade and outline. Change the palette only in post/stick.fsh.
 */
public final class Stickman {
	private static final PlayerModel[] MODELS = new PlayerModel[2];

	private static ArmorModelSet<PlayerModel> armor;

	private Stickman() {
	}

	/** The stickman model whose left (or right) limbs are the far side ones, baked on first use on the render thread. */
	public static PlayerModel model(boolean leftFar) {
		int i = leftFar ? 1 : 0;
		if (MODELS[i] == null) {
			MODELS[i] = new StickPlayerModel(layer(leftFar).bakeRoot(), 1.5F);
		}
		return MODELS[i];
	}

	/** The player is about this many screen cells tall: a limb is two cells wide, as in the hires-to-pixel sprites. */
	private static final float CELLS_TALL = 30.0F;

	/**
	 * Size of one pixel of the stickman in framebuffer pixels, a whole number so the grid never swims (0 = off). It
	 * follows the distance of the camera to the player, held between 3 and 24 blocks so the first person arm keeps a
	 * sane size, and is read by post/stick.fsh from VlownFog3.w.
	 */
	public static float cell() {
		if (!Config.get().stickman) {
			return 0.0F;
		}
		Minecraft mc = Minecraft.getInstance();
		Camera camera = mc.getEntityRenderDispatcher().camera;
		if (camera == null || !camera.isInitialized()) {
			return 0.0F;
		}
		double distance = camera.entity() == null ? 4.0 : camera.position().distanceTo(camera.entity().position());
		distance = Math.max(3.0, Math.min(24.0, distance));
		double pixelsPerBlock = mc.getWindow().getHeight() / (2.0 * distance * Math.tan(Math.toRadians(camera.getFov()) / 2.0));
		return Math.max(1, Math.min(16, Math.round((float) (1.8 * pixelsPerBlock / CELLS_TALL))));
	}

	/**
	 * Armor fitted to the stick figure: the vanilla armor meshes with every part moved to the stick pivots and scaled
	 * down to the thin limbs (scaling keeps the armor texture layout). The parts keep their names, so the vanilla armor
	 * animation still runs on them.
	 */
	public static PlayerModel armor(EquipmentSlot slot) {
		if (armor == null) {
			armor = PlayerModel.createArmorMeshSet(new CubeDeformation(0.5F), new CubeDeformation(1.0F))
					.map(mesh -> new StickPlayerModel(LayerDefinition.create(fit(mesh), 64, 32).bakeRoot(), 1.0F));
		}
		return armor.get(slot);
	}

	private static MeshDefinition fit(MeshDefinition mesh) {
		PartDefinition root = mesh.getRoot();
		put(root, "head", 0.0F, -0.4F, 0.0F, 0.9F, 0.9F, 0.9F);
		put(root, "body", 0.0F, 0.0F, 0.0F, 0.3F, 0.75F, 0.5F);
		put(root, "right_arm", -1.0F, 2.0F, 0.0F, 0.45F, 1.0F, 0.45F);
		put(root, "left_arm", 1.0F, 2.0F, 0.0F, 0.45F, 1.0F, 0.45F);
		put(root, "right_leg", -1.2F, 9.0F, 0.0F, 0.45F, 1.13F, 0.45F);
		put(root, "left_leg", 1.2F, 9.0F, 0.0F, 0.45F, 1.13F, 0.45F);
		return mesh;
	}

	private static void put(PartDefinition root, String name, float x, float y, float z, float sx, float sy, float sz) {
		root.addOrReplaceChild(name, root.getChild(name).transformed(pose -> new PartPose(x, y, z, 0.0F, 0.0F, 0.0F, sx, sy, sz)));
	}

	private static CubeListBuilder cubes(int bone, boolean leftFar) {
		CubeListBuilder builder = CubeListBuilder.create();
		List<StickVoxels.Voxel> voxels = StickVoxels.bone(bone, leftFar);
		for (StickVoxels.Voxel v : voxels) {
			builder.texOffs(v.u(), v.v()).addBox(v.x(), v.y(), v.z(), 1.0F, 1.0F, 1.0F, faces(v.faces()));
		}
		return builder;
	}

	/** Cube sides of a voxel. A cube's DOWN side is its min y side, as in ModelPart.Cube. */
	private static Set<Direction> faces(int bits) {
		Set<Direction> set = EnumSet.noneOf(Direction.class);
		if ((bits & StickVoxels.WEST) != 0) {
			set.add(Direction.WEST);
		}
		if ((bits & StickVoxels.EAST) != 0) {
			set.add(Direction.EAST);
		}
		if ((bits & StickVoxels.DOWN) != 0) {
			set.add(Direction.DOWN);
		}
		if ((bits & StickVoxels.UP) != 0) {
			set.add(Direction.UP);
		}
		if ((bits & StickVoxels.NORTH) != 0) {
			set.add(Direction.NORTH);
		}
		if ((bits & StickVoxels.SOUTH) != 0) {
			set.add(Direction.SOUTH);
		}
		return set;
	}

	private static LayerDefinition layer(boolean leftFar) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		PartDefinition head = root.addOrReplaceChild("head", cubes(StickVoxels.HEAD, leftFar), PartPose.ZERO);
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);

		PartDefinition body = root.addOrReplaceChild("body", cubes(StickVoxels.BODY, leftFar), PartPose.ZERO);
		body.addOrReplaceChild("jacket", CubeListBuilder.create(), PartPose.ZERO);

		PartDefinition rightArm = root.addOrReplaceChild("right_arm", cubes(StickVoxels.RIGHT_ARM, leftFar), PartPose.offset(-1.5F, 2.0F, 0.0F));
		rightArm.addOrReplaceChild("right_sleeve", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition leftArm = root.addOrReplaceChild("left_arm", cubes(StickVoxels.LEFT_ARM, leftFar), PartPose.offset(1.5F, 2.0F, 0.0F));
		leftArm.addOrReplaceChild("left_sleeve", CubeListBuilder.create(), PartPose.ZERO);

		PartDefinition rightLeg = root.addOrReplaceChild("right_leg", cubes(StickVoxels.RIGHT_LEG, leftFar), PartPose.offset(-1.2F, 9.0F, 0.0F));
		rightLeg.addOrReplaceChild("right_pants", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition leftLeg = root.addOrReplaceChild("left_leg", cubes(StickVoxels.LEFT_LEG, leftFar), PartPose.offset(1.2F, 9.0F, 0.0F));
		leftLeg.addOrReplaceChild("left_pants", CubeListBuilder.create(), PartPose.ZERO);

		return LayerDefinition.create(mesh, 64, 64);
	}
}
