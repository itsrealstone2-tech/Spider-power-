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
import com.spiderultimate.server.PlayerData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

import java.util.HashMap;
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
		/** Swing, zip and perch weights (0..1) and the velocity of the body. */
		public float swing;
		public float zip;
		public float perch;
		public V3 vel = V3.ZERO;
		/** Whole-body lean in radians: forward pitch and roll to the right, already scaled by the pose weights. */
		public float leanPitch;
		public float leanRoll;
		/** Head-first direction while zipping (null otherwise). */
		public V3 zipDir;
		/** Weights (0..1) of the combo fight pose, the tornado pose and the tuck while turning a wall corner. */
		public float combo;
		public float tornado;
		public float corner;
	}

	/** Smoothed weights of the poses that are driven by flags, one per player. */
	private static final class Extra {
		float combo;
		float tornado;
		float corner;
		int lastAge = -1;
	}

	private static final Map<AvatarRenderState, Info> INFO = new WeakHashMap<>();
	private static final Map<Integer, Extra> EXTRA = new HashMap<>();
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
		float swing = Mth.lerp(partial, r.prevSwing, r.swing);
		float zip = Mth.lerp(partial, r.prevZip, r.zip);
		float perch = Mth.lerp(partial, r.prevPerch, r.perch);

		// poses driven by server flags: smoothed once per game tick
		Extra ex = EXTRA.computeIfAbsent(entity.getId(), k -> new Extra());
		if (ex.lastAge != r.age) {
			ex.lastAge = r.age;
			boolean comboOn = (pose.flags & MotionMode.FLAG_COMBO) != 0
				|| (local && ClientState.cooldowns[PlayerData.CD_COMBO] > 0);
			boolean tornadoOn = (pose.flags & MotionMode.FLAG_TORNADO) != 0
				|| (local && ClientState.cooldowns[PlayerData.CD_TORNADO] > 0);
			ex.combo += ((comboOn ? 1.0F : 0.0F) - ex.combo) * 0.35F;
			ex.tornado += ((tornadoOn ? 1.0F : 0.0F) - ex.tornado) * 0.3F;
			ex.corner *= 0.9F;
			V3 pn = pose.normal();
			if (blend > 0.5F && pn.lengthSqr() > 1.0E-6 && r.normal.dot(pn.normalize()) < 0.85) {
				ex.corner = 1.0F;
			}
		}
		if (EXTRA.size() > 128) {
			EXTRA.clear();
		}

		ArmAim.Reach reachL = ArmAim.reach(entity, true, partial);
		ArmAim.Reach reachR = ArmAim.reach(entity, false, partial);
		if (blend < 0.02F && glide < 0.02F && pose.trick < 0.0F && anchors == 0 && !shootingL && !shootingR
			&& reachL == null && reachR == null && landing <= 0.0F && swing < 0.02F && zip < 0.02F
			&& ex.combo < 0.02F && ex.tornado < 0.02F) {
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
		i.swing = swing;
		i.zip = zip;
		i.perch = perch;
		i.combo = ex.combo;
		i.tornado = ex.tornado;
		i.corner = ex.corner;
		i.vel = new V3(pose.vx, pose.vy, pose.vz);
		computeLean(i, state.bodyRot);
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

	/**
	 * Works out how the whole body leans for the swing, zip and landing poses. Swinging leans into the direction of
	 * travel and rolls into turns, zipping points the body head first along the velocity, landing is a forward crouch.
	 */
	private static void computeLean(Info i, float bodyRotDeg) {
		double yaw = Math.toRadians(bodyRotDeg);
		V3 front = new V3(-Math.sin(yaw), 0, Math.cos(yaw));
		V3 right = front.cross(V3.UP).normalize();
		double pitch = 0.0;
		double roll = 0.0;
		if (i.swing > 0.02F) {
			double fwd = i.vel.x * front.x + i.vel.z * front.z;
			double side = i.vel.x * right.x + i.vel.z * right.z;
			double deg = Mth.clamp(fwd * 70.0, -25.0, 40.0) + 8.0 + Mth.clamp(-i.vel.y * 18.0, -6.0, 10.0);
			pitch += Math.toRadians(deg) * i.swing;
			roll += Math.toRadians(Mth.clamp(side * 50.0, -22.0, 22.0)) * i.swing;
		}
		if (i.zip > 0.02F && i.vel.lengthSqr() > 0.01) {
			V3 d = i.vel.normalize();
			d = new V3(d.x, Math.max(d.y, -0.5), d.z).normalize();
			V3 target = V3.UP.lerp(d, 0.85).normalize();
			i.zipDir = target;
			double ahead = target.x * front.x + target.z * front.z;
			pitch += Math.atan2(ahead, target.y) * i.zip;
		}
		if (i.landing > 0.0F) {
			pitch += Math.toRadians(28.0) * i.landing;
		}
		i.leanPitch = (float) pitch;
		i.leanRoll = (float) roll;
	}

	public static Info info(AvatarRenderState state) {
		return INFO.get(state);
	}

	// ------------------------------------------------------------------ body orientation

	public static void applyRotation(AvatarRenderState state, PoseStack stack, float bodyRot) {
		Info i = INFO.get(state);
		if (i == null || (i.blend < 0.02F && i.glide < 0.02F && i.trick < 0.0F && i.swing < 0.02F && i.zip < 0.02F
			&& i.landing <= 0.0F)) {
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
		if (i.blend < 0.3F && i.glide < 0.3F) {
			if (i.zipDir != null && i.zip >= 0.02F) {
				// head first along the zip direction
				Quaternionf toDir = new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float) i.zipDir.x, (float) i.zipDir.y, (float) i.zipDir.z);
				total.mul(new Quaternionf().slerp(toDir, Mth.clamp(i.zip, 0.0F, 1.0F)));
			} else if (Math.abs(i.leanPitch) > 1.0E-4F) {
				total.mul(new Quaternionf().setAngleAxis(i.leanPitch, (float) -right.x, 0.0F, (float) -right.z));
			}
			if (Math.abs(i.leanRoll) > 1.0E-4F) {
				total.mul(new Quaternionf().setAngleAxis(i.leanRoll, (float) front.x, 0.0F, (float) front.z));
			}
			if (i.landing > 0.0F) {
				// keep the feet on the ground while the upper body tips forward
				shiftY -= (float) (0.9 * (1.0 - Math.cos(i.leanPitch)));
			}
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
			if (i.perch > 0.02F) {
				// resting on the wall: knees drawn up, hands and feet spread, slow breathing, looking around
				float k = Mth.clamp(i.perch, 0.0F, 1.0F);
				float breath = Mth.sin(i.age * 0.09F) * 0.04F;
				model.rightArm.xRot = Mth.lerp(k, model.rightArm.xRot, -2.75F + breath);
				model.leftArm.xRot = Mth.lerp(k, model.leftArm.xRot, -2.95F - breath);
				model.rightArm.zRot = Mth.lerp(k, model.rightArm.zRot, -0.55F);
				model.leftArm.zRot = Mth.lerp(k, model.leftArm.zRot, 0.55F);
				model.rightLeg.xRot = Mth.lerp(k, model.rightLeg.xRot, -0.75F);
				model.leftLeg.xRot = Mth.lerp(k, model.leftLeg.xRot, -0.45F);
				model.rightLeg.zRot = Mth.lerp(k, model.rightLeg.zRot, 0.62F);
				model.leftLeg.zRot = Mth.lerp(k, model.leftLeg.zRot, -0.50F);
				model.head.yRot = Mth.sin(i.age * 0.045F) * 0.55F * k;
			}
			if (i.corner > 0.02F) {
				// turning a corner: knees pulled up, arms and legs spread wide to catch the new surface
				float k = Mth.clamp(i.corner, 0.0F, 1.0F);
				model.rightLeg.xRot = Mth.lerp(k, model.rightLeg.xRot, -1.05F);
				model.leftLeg.xRot = Mth.lerp(k, model.leftLeg.xRot, -0.70F);
				model.rightLeg.zRot = Mth.lerp(k, model.rightLeg.zRot, 0.50F);
				model.leftLeg.zRot = Mth.lerp(k, model.leftLeg.zRot, -0.50F);
				model.rightArm.zRot = Mth.lerp(k, model.rightArm.zRot, -0.80F);
				model.leftArm.zRot = Mth.lerp(k, model.leftArm.zRot, 0.80F);
			}
		} else if (i.landing > 0.0F) {
			// hero landing: one fist forward on the ground, the other arm out behind, one knee forward, one leg back
			float l = i.landing;
			model.rightArm.xRot = -0.55F * l;
			model.rightArm.zRot = 0.12F * l;
			model.leftArm.xRot = 0.55F * l;
			model.leftArm.zRot = -0.85F * l;
			model.rightLeg.xRot = -1.05F * l;
			model.rightLeg.zRot = 0.10F * l;
			model.leftLeg.xRot = 0.65F * l;
			model.leftLeg.zRot = -0.18F * l;
		} else if (i.zip > 0.02F && i.glide < 0.3F) {
			// zipping: stretched, legs together and trailing, the free arm reaches past the head
			float k = Mth.clamp(i.zip, 0.0F, 1.0F);
			model.rightLeg.xRot = Mth.lerp(k, model.rightLeg.xRot, 0.12F);
			model.leftLeg.xRot = Mth.lerp(k, model.leftLeg.xRot, 0.12F);
			model.rightLeg.zRot = Mth.lerp(k, model.rightLeg.zRot, 0.03F);
			model.leftLeg.zRot = Mth.lerp(k, model.leftLeg.zRot, -0.03F);
			model.rightArm.xRot = Mth.lerp(k, model.rightArm.xRot, -3.05F);
			model.leftArm.xRot = Mth.lerp(k, model.leftArm.xRot, -3.05F);
			model.rightArm.zRot = Mth.lerp(k, model.rightArm.zRot, 0.08F);
			model.leftArm.zRot = Mth.lerp(k, model.leftArm.zRot, -0.08F);
		} else if (i.swing > 0.02F && i.glide < 0.3F) {
			// swinging: legs stream out behind, the arm without a web trails back for balance, a little sway
			float k = Mth.clamp(i.swing, 0.0F, 1.0F);
			float sway = Mth.sin(i.age * 0.35F) * 0.07F;
			model.rightLeg.xRot = Mth.lerp(k, model.rightLeg.xRot, 0.55F + sway);
			model.leftLeg.xRot = Mth.lerp(k, model.leftLeg.xRot, 0.28F - sway);
			model.rightLeg.zRot = Mth.lerp(k, model.rightLeg.zRot, 0.10F);
			model.leftLeg.zRot = Mth.lerp(k, model.leftLeg.zRot, -0.10F);
			if (i.aimR == null || i.reachR <= 0.0F) {
				model.rightArm.xRot = Mth.lerp(k, model.rightArm.xRot, 0.75F);
				model.rightArm.zRot = Mth.lerp(k, model.rightArm.zRot, 0.40F);
			}
			if (i.aimL == null || i.reachL <= 0.0F) {
				model.leftArm.xRot = Mth.lerp(k, model.leftArm.xRot, 0.75F);
				model.leftArm.zRot = Mth.lerp(k, model.leftArm.zRot, -0.40F);
			}
		}

		if (!i.wallOrCeiling && i.glide < 0.3F) {
			if (i.tornado > 0.02F) {
				// web tornado: arms thrown wide and up, legs apart, the hands wave as the web spins
				float k = Mth.clamp(i.tornado, 0.0F, 1.0F);
				float wave = Mth.sin(i.age * 0.5F) * 0.12F;
				model.rightArm.xRot = Mth.lerp(k, model.rightArm.xRot, -0.35F + wave);
				model.leftArm.xRot = Mth.lerp(k, model.leftArm.xRot, -0.35F - wave);
				model.rightArm.zRot = Mth.lerp(k, model.rightArm.zRot, 1.75F);
				model.leftArm.zRot = Mth.lerp(k, model.leftArm.zRot, -1.75F);
				model.rightLeg.xRot = Mth.lerp(k, model.rightLeg.xRot, -0.10F);
				model.leftLeg.xRot = Mth.lerp(k, model.leftLeg.xRot, 0.10F);
				model.rightLeg.zRot = Mth.lerp(k, model.rightLeg.zRot, 0.28F);
				model.leftLeg.zRot = Mth.lerp(k, model.leftLeg.zRot, -0.28F);
				model.head.xRot = Mth.lerp(k, model.head.xRot, -0.15F);
			}
			if (i.combo > 0.02F) {
				// web combo: fighting stance, the fists punch one after the other every five ticks
				float k = Mth.clamp(i.combo, 0.0F, 1.0F);
				float phase = i.age / 5.0F;
				int index = (int) Math.floor(phase);
				float punch = Mth.sin((phase - index) * (float) Math.PI);
				boolean rightPunch = (index & 1) == 0;
				float pr = rightPunch ? punch : 0.0F;
				float pl = rightPunch ? 0.0F : punch;
				model.rightArm.xRot = Mth.lerp(k, model.rightArm.xRot, -1.0F - 0.55F * pr);
				model.leftArm.xRot = Mth.lerp(k, model.leftArm.xRot, -1.0F - 0.55F * pl);
				model.rightArm.yRot = Mth.lerp(k, model.rightArm.yRot, -0.35F + 0.15F * pr);
				model.leftArm.yRot = Mth.lerp(k, model.leftArm.yRot, 0.35F - 0.15F * pl);
				model.rightArm.zRot = Mth.lerp(k, model.rightArm.zRot, 0.05F);
				model.leftArm.zRot = Mth.lerp(k, model.leftArm.zRot, -0.05F);
				model.rightLeg.xRot = Mth.lerp(k, model.rightLeg.xRot, -0.45F);
				model.leftLeg.xRot = Mth.lerp(k, model.leftLeg.xRot, 0.35F);
				model.rightLeg.zRot = Mth.lerp(k, model.rightLeg.zRot, 0.10F);
				model.leftLeg.zRot = Mth.lerp(k, model.leftLeg.zRot, -0.10F);
			}
		}
		// An arm that shoots or holds a web points at where the web goes: the wrist aims at the target, there is no
		// item in the hand. A short kick runs up the arm when the web leaves.
		if (!i.wallOrCeiling && i.glide < 0.3F) {
			reach(model.leftArm, i.aimL, i.reachL, i.shotAgeL, state, true, i.leanPitch);
			reach(model.rightArm, i.aimR, i.reachR, i.shotAgeR, state, false, i.leanPitch);
		}
	}

	private static void reach(ModelPart arm, V3 aim, float strength, float shotAge, AvatarRenderState state, boolean left,
		float bodyPitch) {
		if (aim == null || strength <= 0.0F) {
			return;
		}
		ArmMath.aim(state.bodyRot, aim.x, aim.y, aim.z, ANGLES);
		float kick = 0.0F;
		if (shotAge >= 0.0F && shotAge < 3.0F) {
			float k = 1.0F - shotAge / 3.0F;
			kick = k * k;
		}
		// the body may be tipped forward, the arm has to make up for it to point at the same world direction
		arm.xRot = Mth.lerp(strength, arm.xRot, ANGLES[0] + bodyPitch - 0.38F * kick);
		arm.yRot = Mth.lerp(strength, arm.yRot, ANGLES[1]);
		arm.zRot = Mth.lerp(strength, arm.zRot, left ? -0.03F : 0.03F);
	}

	public static void clear() {
		INFO.clear();
		EXTRA.clear();
	}

	/** True when the given motion mode makes the model lie flat (used by tests and tools). */
	public static boolean isFlat(int motion) {
		return motion == MotionMode.WALL || motion == MotionMode.CEILING;
	}
}
