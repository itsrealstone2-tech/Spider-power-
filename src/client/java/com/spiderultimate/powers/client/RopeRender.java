package com.spiderultimate.powers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.powers.PowerPackets;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Draws the Orange Dimensional Rope of the Rope Capture ability: a twisted, segmented energy rope from the owner's
 * hand (where the Trident is held) to the captured target, wrapped around the target in a helix with a golden knot.
 * It is a real rendered tether (quads), not a particle trail, and it follows the interpolated entity positions so it
 * does not flicker. Only visual: the server decides who is captured and for how long.
 */
public final class RopeRender {
	private static final PowerQuadBatch BATCH = new PowerQuadBatch();
	private static final double TAU = Math.PI * 2.0;
	private static final int MAX_ROPES = 8;
	private static final int FADE_TICKS = 6;
	private static final int LINGER_TICKS = 10;
	private static final Map<Integer, Rope> ROPES = new LinkedHashMap<>();

	private static final class Rope {
		final int id;
		final int owner;
		final int target;
		final int extend;
		int hold;
		int age;

		Rope(int id, int owner, int target, int extend, int hold, int age) {
			this.id = id;
			this.owner = owner;
			this.target = target;
			this.extend = Math.max(1, extend);
			this.hold = hold;
			this.age = age;
		}
	}

	private RopeRender() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(RopeRender::tick);
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(RopeRender::render);
	}

	static void start(PowerPackets.RopeStart p) {
		if (!ROPES.containsKey(p.id()) && ROPES.size() >= MAX_ROPES) {
			Integer oldest = ROPES.keySet().iterator().next();
			ROPES.remove(oldest);
		}
		ROPES.put(p.id(), new Rope(p.id(), p.ownerEntityId(), p.targetEntityId(), p.extendTicks(), p.holdTicks(), p.age()));
	}

	static void stop(int id) {
		ROPES.remove(id);
	}

	static void clear() {
		ROPES.clear();
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			ROPES.clear();
			return;
		}
		if (mc.isPaused()) {
			return;
		}
		Iterator<Rope> it = ROPES.values().iterator();
		while (it.hasNext()) {
			Rope r = it.next();
			r.age++;
			if (r.age > r.extend + r.hold + LINGER_TICKS) {
				it.remove();
			}
		}
	}

	// ------------------------------------------------------------------ positions

	private static Vec3 lerpPos(Entity e, float partial) {
		return new Vec3(Mth.lerp((double) partial, e.xo, e.getX()), Mth.lerp((double) partial, e.yo, e.getY()),
			Mth.lerp((double) partial, e.zo, e.getZ()));
	}

	private static Vec3 viewVector(Entity e, float partial) {
		double yaw = Math.toRadians(Mth.lerp((double) partial, e.yRotO, e.getYRot()));
		double pitch = Math.toRadians(Mth.lerp((double) partial, e.xRotO, e.getXRot()));
		double cp = Math.cos(pitch);
		return new Vec3(-Math.sin(yaw) * cp, -Math.sin(pitch), Math.cos(yaw) * cp);
	}

	/** Where the rope leaves the owner: in front of the chest, on the side of the main hand, where the Trident is. */
	private static Vec3 handPos(Entity owner, float partial) {
		Vec3 base = lerpPos(owner, partial);
		Vec3 eye = base.add(0.0, owner.getEyeHeight(), 0.0);
		Vec3 view = viewVector(owner, partial);
		Vec3 right = new Vec3(-view.z, 0.0, view.x);
		if (right.lengthSqr() > 1.0E-6) {
			right = right.normalize();
		}
		return eye.add(view.scale(0.9)).add(right.scale(0.3)).add(0.0, -0.4, 0.0);
	}

	// ------------------------------------------------------------------ drawing

	private static void render(WorldRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || ROPES.isEmpty()) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double time = mc.level.getGameTime() + partial;
		PoseStack ms = ctx.matrices();
		Vec3 cam = ctx.worldState().cameraRenderState.pos;
		ms.pushPose();
		ms.translate(-cam.x, -cam.y, -cam.z);
		Matrix4fc m = ms.last().pose();
		for (Rope r : ROPES.values()) {
			Entity owner = mc.level.getEntity(r.owner);
			Entity target = mc.level.getEntity(r.target);
			if (owner == null || target == null || owner.isRemoved() || target.isRemoved()) {
				continue;
			}
			drawRope(m, r, owner, target, partial, time);
		}
		ms.popPose();
		BATCH.flush(mc);
	}

	private static double ease(double k) {
		double c = Math.max(0.0, Math.min(1.0, k));
		return 1.0 - (1.0 - c) * (1.0 - c);
	}

	private static void drawRope(Matrix4fc m, Rope r, Entity owner, Entity target, float partial, double time) {
		double age = r.age + partial;
		double ext = ease(age / r.extend);
		double total = r.extend + r.hold;
		double fade = Math.max(0.0, Math.min(1.0, (total - age) / FADE_TICKS + 0.0));
		if (age > total) {
			fade = Math.max(0.0, 1.0 - (age - total) / LINGER_TICKS);
			fade *= 0.0;
		}
		if (fade <= 0.01) {
			return;
		}

		Vec3 hand = handPos(owner, partial);
		Vec3 tp = lerpPos(target, partial);
		double h = target.getBbHeight();
		double w = target.getBbWidth();
		Vec3 center = tp.add(0.0, h * 0.5, 0.0);
		Vec3 tip = hand.add(center.subtract(hand).scale(ext));
		double len = tip.subtract(hand).length();
		if (len < 0.05) {
			return;
		}

		// the rope body: a twisted polyline, small helical offset that vanishes at both ends
		int n = (int) Math.max(8, Math.min(36, len * 2.0));
		Vec3 dir = tip.subtract(hand).normalize();
		Vec3 ref = Math.abs(dir.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
		Vec3 u = dir.cross(ref).normalize();
		Vec3 v = dir.cross(u);
		Vec3[] pts = new Vec3[n + 1];
		for (int k = 0; k <= n; k++) {
			double s = k / (double) n;
			double phase = s * len * 2.5 - time * 0.35;
			double amp = 0.07 * Math.sin(Math.PI * s);
			Vec3 p = hand.add(tip.subtract(hand).scale(s));
			pts[k] = p.add(u.scale(Math.cos(phase) * amp)).add(v.scale(Math.sin(phase) * amp));
		}
		for (int k = 0; k < n; k++) {
			float[] c = ropeColor(k);
			ribbon(m, pts[k], pts[k + 1], 0.07, c[0], c[1], c[2], 0.95 * fade);
			ribbon(m, pts[k], pts[k + 1], 0.20, 1.0F, 0.45F, 0.06F, 0.16 * fade);
		}

		// wrap around the target once the rope has arrived
		if (ext >= 0.98) {
			double radius = w * 0.5 + 0.15;
			final int steps = 40;
			Vec3[] ring = new Vec3[steps + 1];
			double wrap = Math.min(1.0, (age - r.extend) / 6.0 + 0.0);
			wrap = Math.max(0.15, wrap);
			for (int k = 0; k <= steps; k++) {
				double s = k / (double) steps * wrap;
				double ang = s * TAU * 2.5 + time * 0.05;
				double y = tp.y + 0.1 + (h - 0.2) * s / Math.max(0.15, wrap);
				ring[k] = new Vec3(tp.x + Math.cos(ang) * radius, y, tp.z + Math.sin(ang) * radius);
			}
			for (int k = 0; k < steps; k++) {
				float[] c = ropeColor(k);
				ribbon(m, ring[k], ring[k + 1], 0.06, c[0], c[1], c[2], 0.95 * fade);
				ribbon(m, ring[k], ring[k + 1], 0.16, 1.0F, 0.45F, 0.06F, 0.14 * fade);
			}
			// golden knot where the rope meets the target
			knot(m, center, 0.16 + 0.02 * Math.sin(time * 0.4), fade);
		}
	}

	/** Mostly orange, golden every second segment, a purple band every sixth. */
	private static float[] ropeColor(int k) {
		if (k % 6 == 5) {
			return new float[] {0.60F, 0.24F, 1.0F};
		}
		if (k % 2 == 1) {
			return new float[] {1.0F, 0.72F, 0.20F};
		}
		return new float[] {1.0F, 0.48F, 0.06F};
	}

	private static void knot(Matrix4fc m, Vec3 c, double s, double fade) {
		quad(m, c.add(-s, 0.0, 0.0), c.add(0.0, s, 0.0), c.add(s, 0.0, 0.0), c.add(0.0, -s, 0.0), 1.0F, 0.72F, 0.20F, 0.95 * fade);
		quad(m, c.add(0.0, 0.0, -s), c.add(0.0, s, 0.0), c.add(0.0, 0.0, s), c.add(0.0, -s, 0.0), 1.0F, 0.72F, 0.20F, 0.95 * fade);
		quad(m, c.add(-s, 0.0, 0.0), c.add(0.0, 0.0, s), c.add(s, 0.0, 0.0), c.add(0.0, 0.0, -s), 1.0F, 0.85F, 0.45F, 0.9 * fade);
	}

	/** Two crossed flat bands between a and b: the rope looks round from every side. */
	private static void ribbon(Matrix4fc m, Vec3 a, Vec3 b, double w, float r, float g, float bl, double alpha) {
		Vec3 d = b.subtract(a);
		if (d.lengthSqr() < 1.0E-8) {
			return;
		}
		Vec3 dn = d.normalize();
		Vec3 ref = Math.abs(dn.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
		Vec3 u = dn.cross(ref).normalize().scale(w);
		Vec3 v = dn.cross(u).normalize().scale(w);
		quad(m, a.subtract(u), a.add(u), b.add(u), b.subtract(u), r, g, bl, alpha);
		quad(m, a.subtract(v), a.add(v), b.add(v), b.subtract(v), r, g, bl, alpha);
	}

	private static float clamp01(double v) {
		return (float) Math.max(0.0, Math.min(1.0, v));
	}

	private static void quad(Matrix4fc m, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float r, float g, float bl, double alpha) {
		BATCH.quad(m,
			(float) a.x, (float) a.y, (float) a.z, (float) b.x, (float) b.y, (float) b.z,
			(float) c.x, (float) c.y, (float) c.z, (float) d.x, (float) d.y, (float) d.z,
			r, g, bl, clamp01(alpha));
	}
}
