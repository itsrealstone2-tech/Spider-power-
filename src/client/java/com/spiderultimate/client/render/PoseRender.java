package com.spiderultimate.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.client.ArmAim;
import com.spiderultimate.client.ClientState;
import com.spiderultimate.client.ClientUtil;
import com.spiderultimate.client.MotionController;
import com.spiderultimate.common.MotionMode;
import com.spiderultimate.common.PoseData;
import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.physics.V3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Pose and orientation of player models: crawling on walls and ceilings, gliding, air tricks, arms that shoot and hold
 * the web. The mixins call these methods; the numbers come from {@link PoseData} (local or relayed by the server).
 */
public final class PoseRender {
	/** What the mixins need to know about one render state. */
	public static final class Info {
		public float blend;
		public V3 normal = V3.UP;
		public V3 head = V3.UP;
		public float glide;
		public float trick = -1.0F;
		public int anchors;
		public boolean wallOrCeiling;
		public boolean ceiling;
		public float shoot;
		public boolean shootLeft;
		public float speed;
		public float landing;
		public float age;
		/** Ticks since each hand fired (large when it has not fired for a while). */
		public float shotAgeL = 99.0F;
		public float shotAgeR = 99.0F;
		/** Where each arm reaches (world direction) and how strongly; null while it hangs. */
		public V3 aimL;
		public V3 aimR;
		public float reachL;
		public float reachR;
	}

	private static final Map<AvatarRenderState, Info> INFO = new WeakHashMap<>();
	/** Scratch for {@link ArmMath#aim}; the render thread is the only user. */
	private static final float[] ANGLES = new float[2];

	private PoseRender() {
	}

	public static void capture(Avatar entity, AvatarRenderState state, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !SpiderConfig.get().cinematicEffects) {
			INFO.remove(state);
			return;
		}
		ClientState.Remote r = ClientState.remote.get(entity.getId());
		if (r == null) {
			INFO.remove(state);
			return;
		}
		// remember how the body is turned so that the web can start at the real wrist
		r.bodyYaw = state.bodyRot;
		r.hasBodyYaw = true;

		boolean local = entity == mc.player;
		PoseData pose = local ? ClientState.localPose : r.pose;
		float blend = Mth.lerp(partial, r.prevBlend, r.blend);
		float glide = Mth.lerp(partial, r.prevGlide, r.glide);
		float ageL = r.age - r.shotTickLeft + partial;
		float ageR = r.age - r.shotTickRight + partial;
		boolean shootingL = ageL >= 0 && ageL < ArmAim.SHOT_WINDOW;
		boolean shootingR = ageR >= 0 && ageR < ArmAim.SHOT_WINDOW;
		int anchors = (pose.anchor[0] != null ? 1 : 0) | (pose.anchor[1] != null ? 2 : 0);
		float landing = local ? MotionController.landingTicks() / 12.0F : 0.0F;
		ArmAim.Reach reachL = ArmAim.reach(entity, true, partial);
		ArmAim.Reach reachR = ArmAim.reach(entity, false, partial);
		if (blend < 0.02F && glide < 0.02F && pose.trick < 0.0F && anchors == 0 && !shootingL && !shootingR
			&& reachL == null && reachR == null && landing <= 0.0F) {
			INFO.remove(state);
			return;
		}
		Info i = new Info();
		i.blend = blend;
		i.normal = r.prevNormal.lerp(r.normal, partial);
		i.head = r.prevHead.lerp(r.head, partial);
		i.glide = glide;
		i.trick = pose.trick;
		i.anchors = anchors;
		i.wallOrCeiling = blend > 0.3F;
		i.ceiling = i.normal.y < -0.5;
		float shootAge = r.age - r.shotTick + partial;
		i.shoot = shootAge >= 0 && shootAge < ArmAim.SHOT_WINDOW ? 1.0F - shootAge / ArmAim.SHOT_WINDOW : 0.0F;
		i.shootLeft = r.shotLeft;
		i.speed = (float) r.speed;
		i.landing = landing;
		i.age = state.ageInTicks;
		i.shotAgeL = ageL;
		i.shotAgeR = ageR;
		if (reachL != null) {
			i.aimL = ClientUtil.v3(reachL.dir());
			i.reachL = reachL.strength();
		}
		if (reachR != null) {
			i.aimR = ClientUtil.v3(reachR.dir());
			i.reachR = reachR.strength();
		}
		INFO.put(state, i);
	}

	public static Info info(AvatarRenderState state) {
		return INFO.get(state);
	}

	// ------------------------------------------------------------------ body orientation

	public static void applyRotation(AvatarRenderState state, PoseStack stack, float bodyRot) {
		Info i = INFO.get(state);
		if (i == null || (i.blend < 0.02F && i.glide < 0.02F && i.trick < 0.0F)) {
			return;
		}
		Quaternionf total = new Quaternionf();
		float shiftX = 0;
		float shiftY = 0;
		float shiftZ = 0;

		double yaw = Math.toRadians(bodyRot);
		V3 front = new V3(-Math.sin(yaw), 0, Math.cos(yaw));
		V3 up = V3.UP;
		V3 right = front.cross(up).normalize();

		if (i.blend >= 0.02F) {
			V3 n = i.normal.lengthSqr() < 1.0E-6 ? V3.UP : i.normal.normalize();
			V3 h = i.head.sub(n.scale(i.head.dot(n)));
			h = h.lengthSqr() < 1.0E-6 ? (Math.abs(n.y) > 0.9 ? front : V3.UP) : h.normalize();
			V3 bellyDir = n.scale(-1);
			V3 r2 = bellyDir.cross(h).normalize();
			Matrix3f d = new Matrix3f(
				(float) r2.x, (float) r2.y, (float) r2.z,
				(float) h.x, (float) h.y, (float) h.z,
				(float) bellyDir.x, (float) bellyDir.y, (float) bellyDir.z);
			Matrix3f v = new Matrix3f(
				(float) right.x, (float) right.y, (float) right.z,
				(float) up.x, (float) up.y, (float) up.z,
				(float) front.x, (float) front.y, (float) front.z);
			Matrix3f q = new Matrix3f(d).mul(v.transpose());
			Quaternionf qc = q.getNormalizedRotation(new Quaternionf());
			Quaternionf crawl = new Quaternionf().slerp(qc, Mth.clamp(i.blend, 0.0F, 1.0F));
			total.mul(crawl);
			float dist = (i.ceiling ? 0.76F : 0.16F) * i.blend;
			shiftX = (float) (bellyDir.x * dist);
			shiftY = (float) (bellyDir.y * dist);
			shiftZ = (float) (bellyDir.z * dist);
		}
		if (i.glide >= 0.02F) {
			total.mul(new Quaternionf().setAngleAxis((float) Math.toRadians(70.0 * i.glide), (float) -right.x, 0.0F, (float) -right.z));
		}
		if (i.trick >= 0.0F) {
			total.mul(new Quaternionf().setAngleAxis((float) (Math.PI * 2.0 * i.trick), (float) -right.x, 0.0F, (float) -right.z));
		}

		stack.translate(shiftX, shiftY, shiftZ);
		stack.translate(0.0F, 0.9F, 0.0F);
		stack.mulPose(total);
		stack.translate(0.0F, -0.9F, 0.0F);
	}

	// ------------------------------------------------------------------ limbs

	public static void applyLimbs(PlayerModel model, AvatarRenderState state) {
		Info i = INFO.get(state);
		if (i == null) {
			return;
		}
		float t = i.age * 0.5F;
		float amp = Mth.clamp(i.speed * 7.0F, 0.0F, 1.0F);

		if (i.glide > 0.3F) {
			model.rightArm.xRot = 0.0F;
			model.leftArm.xRot = 0.0F;
			model.rightArm.zRot = 1.35F;
			model.leftArm.zRot = -1.35F;
			model.rightLeg.xRot = 0.2F;
			model.leftLeg.xRot = 0.2F;
			model.rightLeg.zRot = 0.12F;
			model.leftLeg.zRot = -0.12F;
		}
		if (i.wallOrCeiling) {
			float s = Mth.sin(t) * amp;
			model.rightArm.xRot = -2.85F + 0.32F * s;
			model.leftArm.xRot = -2.85F - 0.32F * s;
			model.rightArm.zRot = -0.30F;
			model.leftArm.zRot = 0.30F;
			model.rightLeg.xRot = -0.18F - 0.35F * s;
			model.leftLeg.xRot = -0.18F + 0.35F * s;
			model.rightLeg.zRot = 0.32F;
			model.leftLeg.zRot = -0.32F;
			model.head.xRot = -1.0F;
		} else if (i.landing > 0.0F) {
			model.rightArm.xRot = 0.5F * i.landing;
			model.leftArm.xRot = 0.5F * i.landing;
			model.rightArm.zRot = 0.9F * i.landing;
			model.leftArm.zRot = -0.9F * i.landing;
		}
		// An arm that shoots or holds a web points at where the web goes: the wrist aims at the target, there is no
		// item in the hand. A short kick runs up the arm when the web leaves.
		if (!i.wallOrCeiling && i.glide < 0.3F) {
			reach(model.leftArm, i.aimL, i.reachL, i.shotAgeL, state, true);
			reach(model.rightArm, i.aimR, i.reachR, i.shotAgeR, state, false);
		}
	}

	private static void reach(ModelPart arm, V3 aim, float strength, float shotAge, AvatarRenderState state, boolean left) {
		if (aim == null || strength <= 0.0F) {
			return;
		}
		ArmMath.aim(state.bodyRot, aim.x, aim.y, aim.z, ANGLES);
		float kick = 0.0F;
		if (shotAge >= 0.0F && shotAge < 3.0F) {
			float k = 1.0F - shotAge / 3.0F;
			kick = k * k;
		}
		arm.xRot = Mth.lerp(strength, arm.xRot, ANGLES[0] - 0.38F * kick);
		arm.yRot = Mth.lerp(strength, arm.yRot, ANGLES[1]);
		arm.zRot = Mth.lerp(strength, arm.zRot, left ? -0.03F : 0.03F);
	}

	public static void clear() {
		INFO.clear();
	}

	/** True when the given motion mode makes the model lie flat (used by tests and tools). */
	public static boolean isFlat(int motion) {
		return motion == MotionMode.WALL || motion == MotionMode.CEILING;
	}
}
