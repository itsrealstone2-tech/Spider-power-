package com.spiderultimate.powers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.client.render.QuadBatch;
import com.spiderultimate.powers.PowerPackets;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4fc;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Draws the Void area of the Void Trident: the dark disc and the glowing orange boundary that follow the ground,
 * the Black Hole above the centre (black core, glowing rings, swirling vortex) and the burst when it collapses.
 * It also spawns the particles that are drawn into the centre. Everything here is only visual: the server decides
 * where the area is, how long it lasts and what it does.
 */
public final class VoidRender {
	private static final QuadBatch BATCH = new QuadBatch();
	private static final double TAU = Math.PI * 2.0;
	private static final int MAX_ZONES = 3;
	private static final int OPEN_TICKS = 12;
	private static final int IMPLODE_TICKS = 8;
	private static final int BURST_TICKS = 16;
	private static final int GRID_REFRESH = 20;
	/** Height of the Black Hole above the ground at the centre. */
	private static final double CORE_HEIGHT = 3.2;
	private static final Random RNG = new Random();
	private static final Map<Integer, Zone> ZONES = new LinkedHashMap<>();

	private static final class Zone {
		final int id;
		final Vec3 center;
		final double radius;
		int age;
		int duration;
		float[] heights;
		int half;
		int refreshIn;

		Zone(int id, Vec3 center, double radius, int age, int duration) {
			this.id = id;
			this.center = center;
			this.radius = radius;
			this.age = age;
			this.duration = duration;
		}
	}

	private VoidRender() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(VoidRender::tick);
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(VoidRender::render);
	}

	static void start(PowerPackets.VoidZone p) {
		Zone existing = ZONES.get(p.id());
		if (existing != null) {
			existing.age = p.age();
			existing.duration = p.age() + p.ticks();
			return;
		}
		if (ZONES.size() >= MAX_ZONES) {
			Integer oldest = ZONES.keySet().iterator().next();
			ZONES.remove(oldest);
		}
		ZONES.put(p.id(), new Zone(p.id(), new Vec3(p.x(), p.y(), p.z()), p.radius(), p.age(), p.age() + p.ticks()));
	}

	static void stop(int id) {
		ZONES.remove(id);
	}

	static void clear() {
		ZONES.clear();
	}

	// ------------------------------------------------------------------ state and particles

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			ZONES.clear();
			return;
		}
		if (mc.isPaused()) {
			return;
		}
		Iterator<Zone> it = ZONES.values().iterator();
		while (it.hasNext()) {
			Zone z = it.next();
			z.age++;
			if (z.age > z.duration + BURST_TICKS) {
				it.remove();
				continue;
			}
			if (z.center.distanceToSqr(mc.player.position()) > 160.0 * 160.0) {
				continue;
			}
			if (--z.refreshIn <= 0) {
				refreshGrid(mc, z);
				z.refreshIn = GRID_REFRESH;
			}
			if (z.age < z.duration && z.center.distanceToSqr(mc.player.position()) < 96.0 * 96.0) {
				particles(mc, z);
			}
		}
	}

	/** Remembers the height of the ground in every column of the area, so the drawing can follow the terrain. */
	private static void refreshGrid(Minecraft mc, Zone z) {
		int half = (int) Math.ceil(z.radius) + 2;
		int n = half * 2 + 1;
		if (z.heights == null || z.heights.length != n * n) {
			z.heights = new float[n * n];
		}
		z.half = half;
		int cx = (int) Math.floor(z.center.x);
		int cz = (int) Math.floor(z.center.z);
		int top = (int) Math.floor(z.center.y + 1.0);
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		for (int ix = -half; ix <= half; ix++) {
			for (int iz = -half; iz <= half; iz++) {
				float h = (float) z.center.y;
				for (int y = top; y >= top - 6; y--) {
					mp.set(cx + ix, y, cz + iz);
					VoxelShape shape = mc.level.getBlockState(mp).getCollisionShape(mc.level, mp);
					if (!shape.isEmpty()) {
						h = (float) (y + shape.max(Direction.Axis.Y));
						break;
					}
				}
				z.heights[(ix + half) * n + (iz + half)] = h;
			}
		}
	}

	private static double heightAt(Zone z, double x, double zz) {
		if (z.heights == null) {
			return z.center.y;
		}
		int n = z.half * 2 + 1;
		int ix = (int) Math.floor(x) - (int) Math.floor(z.center.x);
		int iz = (int) Math.floor(zz) - (int) Math.floor(z.center.z);
		ix = Math.max(-z.half, Math.min(z.half, ix));
		iz = Math.max(-z.half, Math.min(z.half, iz));
		return z.heights[(ix + z.half) * n + (iz + z.half)];
	}

	/** Particles that start in the area and are drawn towards the Black Hole, with a little swirl. */
	private static void particles(Minecraft mc, Zone z) {
		double open = Math.min(1.0, z.age / (double) OPEN_TICKS);
		Vec3 core = z.center.add(0.0, CORE_HEIGHT, 0.0);
		for (int i = 0; i < 6; i++) {
			double ang = RNG.nextDouble() * TAU;
			double r = z.radius * (0.25 + 0.75 * RNG.nextDouble()) * open;
			double x = z.center.x + Math.cos(ang) * r;
			double zz = z.center.z + Math.sin(ang) * r;
			double y = heightAt(z, x, zz) + 0.2 + RNG.nextDouble() * 2.2;
			Vec3 to = core.subtract(x, y, zz);
			double dist = to.length();
			if (dist < 0.5) {
				continue;
			}
			Vec3 dir = to.scale(1.0 / dist);
			double speed = dist / 14.0;
			double vx = dir.x * speed - dir.z * 0.05;
			double vy = dir.y * speed;
			double vz = dir.z * speed + dir.x * 0.05;
			if (i % 3 == 0) {
				mc.level.addParticle(ParticleTypes.SQUID_INK, x, y, zz, vx, vy, vz);
			} else if (i % 3 == 1) {
				mc.level.addParticle(ParticleTypes.FLAME, x, y, zz, vx, vy, vz);
			} else {
				mc.level.addParticle(ParticleTypes.SMALL_FLAME, x, y, zz, vx, vy, vz);
			}
		}
	}

	// ------------------------------------------------------------------ drawing

	private static void render(WorldRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || ZONES.isEmpty()) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double time = mc.level.getGameTime() + partial;
		PoseStack ms = ctx.matrices();
		Vec3 cam = ctx.worldState().cameraRenderState.pos;
		ms.pushPose();
		ms.translate(-cam.x, -cam.y, -cam.z);
		Matrix4fc m = ms.last().pose();
		for (Zone z : ZONES.values()) {
			if (z.heights == null || z.center.distanceToSqr(cam) > 160.0 * 160.0) {
				continue;
			}
			drawZone(m, cam, z, partial, time);
		}
		ms.popPose();
		BATCH.flush(mc);
	}

	private static double ease(double k) {
		double c = Math.max(0.0, Math.min(1.0, k));
		return 1.0 - (1.0 - c) * (1.0 - c);
	}

	private static void drawZone(Matrix4fc m, Vec3 cam, Zone z, float partial, double time) {
		double age = z.age + partial;
		double open = ease(age / OPEN_TICKS);
		double endIn = z.duration - age;
		double implode = Math.max(0.0, Math.min(1.0, (IMPLODE_TICKS - endIn) / IMPLODE_TICKS));
		if (age < z.duration) {
			ground(m, z, open, time);
			blackHole(m, z, open * (1.0 - implode * implode), implode, time);
		} else {
			burst(m, z, (age - z.duration) / BURST_TICKS);
		}
	}

	private static Vec3 gp(Zone z, double r, double a, double lift) {
		double x = z.center.x + Math.cos(a) * r;
		double zz = z.center.z + Math.sin(a) * r;
		return new Vec3(x, heightAt(z, x, zz) + lift, zz);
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

	/** A flat band on the ground between two radii, from angle a0 to a1. */
	private static void groundBand(Matrix4fc m, Zone z, double r0, double r1, double a0, double a1, double lift,
		float r, float g, float b, double alpha) {
		quad(m, gp(z, r0, a0, lift), gp(z, r0, a1, lift), gp(z, r1, a1, lift), gp(z, r1, a0, lift), r, g, b, alpha);
	}

	/** The dark disc, the glowing boundary, the boundary curtain, pulses and spiral arms on the ground. */
	private static void ground(Matrix4fc m, Zone z, double open, double time) {
		double radius = z.radius * open;
		if (radius < 0.2) {
			return;
		}
		double pulse = 0.85 + 0.15 * Math.sin(time * 0.25);
		final int segs = 48;
		final int bands = 6;
		for (int j = 0; j < bands; j++) {
			double r0 = radius * j / bands;
			double r1 = radius * (j + 1) / bands;
			double al = 0.80 - 0.45 * (j / (double) bands);
			for (int i = 0; i < segs; i++) {
				groundBand(m, z, r0, r1, i * TAU / segs, (i + 1) * TAU / segs, 0.06, 0.02F, 0.0F, 0.05F, al);
			}
		}
		// the glowing boundary on the ground, with a wide soft glow
		final int bsegs = 96;
		for (int i = 0; i < bsegs; i++) {
			double a0 = i * TAU / bsegs;
			double a1 = (i + 1) * TAU / bsegs;
			groundBand(m, z, radius - 1.0, radius + 0.6, a0, a1, 0.07, 1.0F, 0.40F, 0.05F, 0.16 * pulse);
			groundBand(m, z, radius - 0.28, radius + 0.12, a0, a1, 0.09, 1.0F, 0.55F, 0.10F, 0.95 * pulse);
			// glowing curtain standing on the boundary
			for (int k = 0; k < 3; k++) {
				double l0 = 0.09 + k * 0.45;
				double l1 = 0.09 + (k + 1) * 0.45;
				quad(m, gp(z, radius, a0, l0), gp(z, radius, a1, l0), gp(z, radius, a1, l1), gp(z, radius, a0, l1),
					1.0F, 0.45F, 0.06F, (0.30 - 0.10 * k) * pulse);
			}
		}
		// rings that run inward
		for (int k = 0; k < 3; k++) {
			double f = (time * 0.02 + k / 3.0) % 1.0;
			double r = radius * (1.0 - f);
			double al = 0.6 * Math.sin(Math.PI * f);
			if (r > 0.8) {
				for (int i = 0; i < segs; i++) {
					groundBand(m, z, r - 0.10, r + 0.10, i * TAU / segs, (i + 1) * TAU / segs, 0.10, 1.0F, 0.5F, 0.08F, al);
				}
			}
		}
		// spiral arms swirling into the centre
		final int steps = 28;
		for (int arm = 0; arm < 4; arm++) {
			double off = arm * TAU / 4.0 + time * 0.05;
			for (int s = 0; s < steps; s++) {
				double t0 = s / (double) steps;
				double t1 = (s + 1) / (double) steps;
				double r0 = radius * (1.0 - 0.92 * t0);
				double r1 = radius * (1.0 - 0.92 * t1);
				double a0 = off + 2.8 * t0;
				double a1 = off + 2.8 * t1;
				double w0 = 0.20 * (1.0 - t0 * 0.6);
				double w1 = 0.20 * (1.0 - t1 * 0.6);
				quad(m, gp(z, r0 - w0, a0, 0.11), gp(z, r0 + w0, a0, 0.11), gp(z, r1 + w1, a1, 0.11), gp(z, r1 - w1, a1, 0.11),
					1.0F, 0.42F, 0.06F, 0.55 * (1.0 - t0 * 0.5));
			}
		}
	}

	private static Vec3 pt(Vec3 c, double r, double theta, double phi) {
		double s = Math.sin(theta);
		return new Vec3(c.x + r * s * Math.cos(phi), c.y + r * Math.cos(theta), c.z + r * s * Math.sin(phi));
	}

	private static void sphere(Matrix4fc m, Vec3 c, double r, int lat, int lon, float cr, float cg, float cb, double alpha) {
		if (r < 0.02) {
			return;
		}
		for (int i = 0; i < lat; i++) {
			double t0 = Math.PI * i / lat;
			double t1 = Math.PI * (i + 1) / lat;
			for (int j = 0; j < lon; j++) {
				double p0 = j * TAU / lon;
				double p1 = (j + 1) * TAU / lon;
				quad(m, pt(c, r, t0, p0), pt(c, r, t0, p1), pt(c, r, t1, p1), pt(c, r, t1, p0), cr, cg, cb, alpha);
			}
		}
	}

	/** A point of a flat disc that is tilted about the X axis and turned about the Y axis. */
	private static Vec3 tilted(Vec3 core, double r, double ang, double tilt, double yaw) {
		double x = Math.cos(ang) * r;
		double z = Math.sin(ang) * r;
		double y2 = -z * Math.sin(tilt);
		double z2 = z * Math.cos(tilt);
		double x3 = x * Math.cos(yaw) - z2 * Math.sin(yaw);
		double z3 = x * Math.sin(yaw) + z2 * Math.cos(yaw);
		return core.add(x3, y2, z3);
	}

	/** The Black Hole: deep black core, orange glow shells, spinning rings, a vortex and a funnel down to the ground. */
	private static void blackHole(Matrix4fc m, Zone z, double scale, double implode, double time) {
		if (scale < 0.03) {
			return;
		}
		Vec3 core = z.center.add(0.0, CORE_HEIGHT, 0.0);
		double cr = 1.15 * scale * (1.0 + 0.03 * Math.sin(time * 0.3));
		double glow = 1.0 + implode * 2.0;
		sphere(m, core, cr * 1.7, 8, 14, 1.0F, 0.35F, 0.04F, 0.06 * glow);
		sphere(m, core, cr * 1.35, 8, 14, 1.0F, 0.45F, 0.05F, 0.12 * glow);
		sphere(m, core, cr * 1.15, 8, 14, 1.0F, 0.55F, 0.10F, 0.25 * glow);
		sphere(m, core, cr, 10, 16, 0.0F, 0.0F, 0.0F, 1.0);

		// glowing rings: broken into dashes, so their spin can be seen
		final int ringSegs = 48;
		for (int k = 0; k < 3; k++) {
			double r = (1.9 + 0.7 * k) * scale;
			double tilt = 0.35 + 0.12 * k;
			double yaw = time * (0.06 - 0.015 * k) * (k % 2 == 0 ? 1.0 : -1.0);
			double w = (0.14 + 0.04 * k) * scale;
			float g = 0.55F - 0.12F * k;
			for (int i = 0; i < ringSegs; i++) {
				if ((i + k) % 5 == 4) {
					continue;
				}
				double a0 = i * TAU / ringSegs;
				double a1 = (i + 1) * TAU / ringSegs;
				quad(m, tilted(core, r - w, a0, tilt, yaw), tilted(core, r + w, a0, tilt, yaw),
					tilted(core, r + w, a1, tilt, yaw), tilted(core, r - w, a1, tilt, yaw),
					1.0F, g, 0.06F, (0.90 - 0.18 * k) * Math.min(1.0, scale * 1.5));
			}
		}

		// vortex arms spiralling into the core, in the plane of the inner ring
		final int steps = 24;
		for (int arm = 0; arm < 3; arm++) {
			double off = arm * TAU / 3.0 + time * 0.14;
			for (int s = 0; s < steps; s++) {
				double t0 = s / (double) steps;
				double t1 = (s + 1) / (double) steps;
				double r0 = (3.8 - 2.5 * t0) * scale;
				double r1 = (3.8 - 2.5 * t1) * scale;
				double a0 = off + 3.4 * t0;
				double a1 = off + 3.4 * t1;
				double w0 = 0.20 * (1.0 - 0.7 * t0) * scale;
				double w1 = 0.20 * (1.0 - 0.7 * t1) * scale;
				quad(m, tilted(core, r0 - w0, a0, 0.35, 0.0), tilted(core, r0 + w0, a0, 0.35, 0.0),
					tilted(core, r1 + w1, a1, 0.35, 0.0), tilted(core, r1 - w1, a1, 0.35, 0.0),
					1.0F, 0.5F, 0.08F, 0.75 * (1.0 - 0.3 * t0));
			}
		}

		// a dark funnel from the ground to the core
		final int blades = 10;
		for (int i = 0; i < blades; i++) {
			double a0 = i * TAU / blades + time * 0.08;
			double a1 = (i + 0.5) * TAU / blades + time * 0.08;
			Vec3 g0 = gp(z, 1.5 * scale, a0, 0.12);
			Vec3 g1 = gp(z, 1.5 * scale, a1, 0.12);
			Vec3 c0 = core.add(Math.cos(a0 + 0.8) * 0.5 * scale, -0.4 * scale, Math.sin(a0 + 0.8) * 0.5 * scale);
			Vec3 c1 = core.add(Math.cos(a1 + 0.8) * 0.5 * scale, -0.4 * scale, Math.sin(a1 + 0.8) * 0.5 * scale);
			quad(m, g0, g1, c1, c0, 0.08F, 0.01F, 0.0F, 0.32);
		}
	}

	/** The collapse: a shockwave runs outwards along the ground, a flash column and a shell leave the centre. */
	private static void burst(Matrix4fc m, Zone z, double k) {
		double e = ease(k);
		double fade = 1.0 - k;
		double r = z.radius * (0.1 + 1.1 * e);
		final int segs = 72;
		double width = 0.3 + 1.0 * fade;
		for (int i = 0; i < segs; i++) {
			double a0 = i * TAU / segs;
			double a1 = (i + 1) * TAU / segs;
			groundBand(m, z, Math.max(0.0, r - width), r + 0.2, a0, a1, 0.10, 1.0F, 0.6F, 0.15F, 0.95 * fade);
			groundBand(m, z, Math.max(0.0, r - width * 3.0), r - width, a0, a1, 0.08, 1.0F, 0.35F, 0.05F, 0.30 * fade);
			for (int h = 0; h < 3; h++) {
				double l0 = 0.10 + h * 0.7 * fade;
				double l1 = 0.10 + (h + 1) * 0.7 * fade;
				quad(m, gp(z, r, a0, l0), gp(z, r, a1, l0), gp(z, r, a1, l1), gp(z, r, a0, l1), 1.0F, 0.5F, 0.08F, (0.5 - 0.15 * h) * fade);
			}
		}
		Vec3 core = z.center.add(0.0, CORE_HEIGHT, 0.0);
		sphere(m, core, 0.4 + 7.0 * e, 8, 14, 1.0F, 0.5F, 0.10F, 0.30 * fade * fade);
		sphere(m, core, 0.3 + 3.0 * e, 8, 14, 1.0F, 0.85F, 0.55F, 0.45 * fade * fade);
	}
}
