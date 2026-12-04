package com.spiderultimate.client;

import com.spiderultimate.common.MotionMode;
import com.spiderultimate.common.PoseData;
import com.spiderultimate.physics.V3;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Where the arms of a player point while a web is shot or held. The pose code uses it to raise the arm, and the web
 * origin uses it to find the wrist, so the web leaves exactly where the hand is drawn.
 */
public final class ArmAim {
	/** Ticks the arm stays raised after a shot. */
	public static final float SHOT_WINDOW = 12.0F;
	/** Sideways distance of the shoulder joint from the middle of the body, in blocks. */
	public static final double SHOULDER_SIDE = 0.31;
	/** How far the shoulder joint sits below the eyes. */
	public static final double SHOULDER_DROP = 0.245;
	/** Distance from the shoulder joint to the wrist where the web leaves. */
	public static final double WRIST_LENGTH = 0.60;

	/** A reaching arm: the world direction it points in and how strongly it overrides the normal pose (0..1). */
	public record Reach(Vec3 dir, float strength) {
	}

	private ArmAim() {
	}

	/**
	 * The shoulder joint of the given arm in world space (upright body). It uses the body yaw that the renderer
	 * reported for this player, and the head yaw until the player has been drawn once.
	 */
	public static Vec3 shoulder(Entity e, boolean left, float partial) {
		Vec3 eye = e.getEyePosition(partial);
		double fx;
		double fz;
		ClientState.Remote r = ClientState.remote.get(e.getId());
		if (r != null && r.hasBodyYaw) {
			double yaw = Math.toRadians(r.bodyYaw);
			fx = -Math.sin(yaw);
			fz = Math.cos(yaw);
		} else {
			Vec3 look = e.getViewVector(partial);
			double hl = Math.sqrt(look.x * look.x + look.z * look.z);
			if (hl < 1.0E-3) {
				double yaw = Math.toRadians(e.getYRot());
				fx = -Math.sin(yaw);
				fz = Math.cos(yaw);
			} else {
				fx = look.x / hl;
				fz = look.z / hl;
			}
		}
		// the player's right-hand side is (-fz, 0, fx)
		double side = left ? -SHOULDER_SIDE : SHOULDER_SIDE;
		return new Vec3(eye.x - fz * side, eye.y - SHOULDER_DROP, eye.z + fx * side);
	}

	/**
	 * What the given arm is doing, or null when it simply hangs: following a web that is in the air, staying raised
	 * for a moment after a shot, or reaching for the anchor of a rope that holds the player.
	 */
	public static Reach reach(Entity e, boolean left, float partial) {
		ClientState.Remote r = ClientState.remote.get(e.getId());
		if (r == null) {
			return null;
		}
		Vec3 shoulder = shoulder(e, left, partial);
		// 1. a web of this hand is still flying: the arm follows it
		for (ClientState.FlyingWeb w : ClientState.flying) {
			if (w.entityId == e.getId() && w.left == left && !w.cancelled && w.age <= w.duration + 1) {
				Vec3 d = new Vec3(w.target.x - shoulder.x, w.target.y - shoulder.y, w.target.z - shoulder.z);
				if (d.lengthSqr() > 0.01) {
					return new Reach(d.normalize(), Math.min(1.0F, (w.age + partial) / 1.5F));
				}
			}
		}
		// 2. just fired: the arm stays up, aimed along the view, then relaxes
		float age = r.age - (left ? r.shotTickLeft : r.shotTickRight) + partial;
		if (age >= 0.0F && age < SHOT_WINDOW) {
			float in = Math.min(1.0F, age / 1.5F);
			float out = Math.min(1.0F, (SHOT_WINDOW - age) / 3.0F);
			return new Reach(e.getViewVector(partial), Math.min(in, out));
		}
		// 3. holding a rope
		Minecraft mc = Minecraft.getInstance();
		PoseData pose = mc.player != null && e == mc.player ? ClientState.localPose : r.pose;
		V3 a = pose.anchor[left ? 0 : 1];
		if (a != null && pose.motion != MotionMode.WALL && pose.motion != MotionMode.CEILING) {
			Vec3 d = new Vec3(a.x - shoulder.x, a.y - shoulder.y, a.z - shoulder.z);
			if (d.lengthSqr() > 0.01) {
				return new Reach(d.normalize(), 1.0F);
			}
		}
		return null;
	}
}
