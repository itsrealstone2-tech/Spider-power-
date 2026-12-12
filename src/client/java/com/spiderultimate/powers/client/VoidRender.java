package com.spiderultimate.powers.client;

import com.mojang.blaze3d.vertex.PoseStack;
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
 * Draws the ground energy circle of the Void Trident: a clean orange-gold double ring with a purple ring, cyan
 * accents, rotating rune marks, a slowly turning hexagram, pulses that run outwards, a glass-like energy cylinder and
 * a thin light pillar with a floating diamond. It follows the terrain, leaves the ground visible (no dark disc, no
 * black shapes) and ends with one outward ring. Everything here is only visual: the server decides where the area is,
 * how long it lasts and what it does.
 */
public final class VoidRender {
	private static final PowerQuadBatch BATCH = new PowerQuadBatch();
	private static final double TAU = Math.PI * 2.0;
	private static final int MAX_ZONES = 3;
	private static final int OPEN_TICKS = 12;
	private static final int CLOSE_TICKS = 8;
	private static final int BURST_TICKS = 16;
	private static final int GRID_REFRESH = 20;
	private static final double PILLAR_HEIGHT = 16.0;
	private static final Random RNG = new Random();
	private static final Map<Integer, Zone> ZONES = new LinkedHashMap<>();

	// palette (identity colours, nothing is remapped)
	private static final float[] ORANGE = {1.0F, 0.50F, 0.08F};
	private static final float[] GOLD = {1.0F, 0.76F, 0.20F};
	private static final float[] PURPLE = {0.62F, 0.24F, 1.0F};
	private static final float[] CYAN = {0.35F, 0.90F, 1.0F};
	private static final float[] WARM_WHITE = {1.0F, 0.93F, 0.70F};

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
			// one small flame that rises from the outer ring now and then, nothing more
			if (z.age < z.duration && z.age % 6 == 0 && z.heights != null
				&& z.center.distanceToSqr(mc.player.position()) < 64.0 * 64.0) {
				double ang = RNG.nextDouble() * TAU;
				double r = z.radius * 0.97;
				double x = z.center.x + Math.cos(ang) * r;
				double zz = z.center.z + Math.sin(ang) * r;
				mc.level.addParticle(ParticleTypes.FLAME, x, heightAt(z, x, zz) + 0.1, zz, 0.0, 0.05, 0.0);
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
			drawZone(m, z, partial, time);
		}
		ms.popPose();
		BATCH.flush(mc);
	}

	private static double ease(double k) {
		double c = Math.max(0.0, Math.min(1.0, k));
		return 1.0 - (1.0 - c) * (1.0 - c);
	}

	private static void drawZone(Matrix4fc m, Zone z, float partial, double time) {
		double age = z.age + partial;
		if (age < z.duration) {
			double open = ease(age / OPEN_TICKS);
			double fade = Math.max(0.0, Math.min(1.0, (z.duration - age) / CLOSE_TICKS));
			circle(m, z, open, fade, time);
			pillar(m, z, open, fade, time);
		} else {
			burst(m, z, (age - z.duration) / BURST_TICKS, time);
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

	private static void quad(Matrix4fc m, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float[] col, double alpha) {
		BATCH.quad(m,
			(float) a.x, (float) a.y, (float) a.z, (float) b.x, (float) b.y, (float) b.z,
			(float) c.x, (float) c.y, (float) c.z, (float) d.x, (float) d.y, (float) d.z,
			col[0], col[1], col[2], clamp01(alpha));
	}

	/** A flat band on the ground between two radii, from angle a0 to a1. */
	private static void band(Matrix4fc m, Zone z, double r0, double r1, double a0, double a1, double lift,
		float[] col, double alpha) {
		quad(m, gp(z, r0, a0, lift), gp(z, r0, a1, lift), gp(z, r1, a1, lift), gp(z, r1, a0, lift), col, alpha);
	}

	/** A flat ring made of {@code segs} bands. */
	private static void ring(Matrix4fc m, Zone z, double r0, double r1, int segs, double lift, float[] col, double alpha) {
		for (int i = 0; i < segs; i++) {
			band(m, z, r0, r1, i * TAU / segs, (i + 1) * TAU / segs, lift, col, alpha);
		}
	}

	/** A straight flat line on the ground between two ground points. */
	private static void line(Matrix4fc m, Vec3 a, Vec3 b, double w, float[] col, double alpha) {
		double dx = b.x - a.x;
		double dz = b.z - a.z;
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0E-4) {
			return;
		}
		double px = -dz / len * w;
		double pz = dx / len * w;
		quad(m, a.add(px, 0.0, pz), a.add(-px, 0.0, -pz), b.add(-px, 0.0, -pz), b.add(px, 0.0, pz), col, alpha);
	}

	/** A flat diamond (rune mark) lying on the ground. */
	private static void diamond(Matrix4fc m, Zone z, double r, double ang, double size, double lift, float[] col, double alpha) {
		Vec3 c = gp(z, r, ang, lift);
		double ca = Math.cos(ang);
		double sa = Math.sin(ang);
		// long axis points outwards, short axis along the ring
		quad(m, c.add(ca * size * 1.6, 0.0, sa * size * 1.6), c.add(-sa * size, 0.0, ca * size),
			c.add(-ca * size * 1.6, 0.0, -sa * size * 1.6), c.add(sa * size, 0.0, -ca * size), col, alpha);
	}

	/** The magic circle on the ground. */
	private static void circle(Matrix4fc m, Zone z, double open, double fade, double time) {
		double radius = z.radius * open;
		if (radius < 0.4 || fade <= 0.01) {
			return;
		}
		double pulse = (0.88 + 0.12 * Math.sin(time * 0.18)) * fade;
		final int segs = 96;

		// a very faint warm fill, the ground stays clearly visible
		for (int j = 0; j < 3; j++) {
			ring(m, z, radius * j / 3.0, radius * (j + 1) / 3.0, 48, 0.05, ORANGE, 0.06 * fade);
		}
		// outer double ring with a soft glow
		ring(m, z, radius - 0.9, radius + 0.35, segs, 0.06, ORANGE, 0.10 * pulse);
		ring(m, z, radius - 0.30, radius - 0.12, segs, 0.09, GOLD, 0.95 * pulse);
		ring(m, z, radius - 0.02, radius + 0.10, segs, 0.09, ORANGE, 0.90 * pulse);
		// subtle purple secondary ring and a thin inner orange ring
		ring(m, z, radius * 0.72 - 0.07, radius * 0.72 + 0.07, segs, 0.09, PURPLE, 0.90 * fade);
		ring(m, z, radius * 0.50 - 0.05, radius * 0.50 + 0.05, segs, 0.10, ORANGE, 0.75 * fade);

		// rotating rune dashes between the outer ring and the purple ring
		for (int i = 0; i < 24; i++) {
			double a = time * 0.012 + i * TAU / 24.0;
			band(m, z, radius * 0.86 - 0.12, radius * 0.86 + 0.12, a, a + TAU / 24.0 * 0.45, 0.10, GOLD, 0.90 * fade);
		}
		// diamonds on the outer ring (big on the four main directions, small in between)
		for (int i = 0; i < 8; i++) {
			double a = i * TAU / 8.0 + time * 0.004;
			diamond(m, z, radius - 0.2, a, i % 2 == 0 ? 0.42 : 0.24, 0.11, i % 2 == 0 ? GOLD : ORANGE, 0.95 * fade);
		}
		// cyan accents on the purple ring, turning the other way
		for (int i = 0; i < 4; i++) {
			diamond(m, z, radius * 0.72, i * TAU / 4.0 - time * 0.02, 0.22, 0.11, CYAN, 0.95 * fade);
		}
		// two triangles that turn slowly against each other (a hexagram)
		double rr = radius * 0.50;
		for (int t = 0; t < 2; t++) {
			double rot = (t == 0 ? 1.0 : -1.0) * time * 0.015 + t * Math.PI / 3.0;
			for (int k = 0; k < 3; k++) {
				double a0 = rot + k * TAU / 3.0;
				double a1 = rot + (k + 1) * TAU / 3.0;
				line(m, gp(z, rr, a0, 0.12), gp(z, rr, a1, 0.12), 0.07, t == 0 ? GOLD : ORANGE, 0.85 * fade);
			}
		}
		// two soft pulses that run outwards
		for (int k = 0; k < 2; k++) {
			double f = (time * 0.02 + k * 0.5) % 1.0;
			double r = radius * (0.25 + 0.70 * f);
			ring(m, z, r - 0.06, r + 0.06, 72, 0.13, ORANGE, 0.5 * Math.sin(Math.PI * f) * fade);
		}
		// the glass-like energy cylinder in the middle, with a bright rim on top and at the bottom
		double rc = radius * 0.38;
		double h = 1.3 * open;
		for (int i = 0; i < 48; i++) {
			double a0 = i * TAU / 48.0;
			double a1 = (i + 1) * TAU / 48.0;
			quad(m, gp(z, rc, a0, 0.06), gp(z, rc, a1, 0.06), gp(z, rc, a1, h), gp(z, rc, a0, h), ORANGE, 0.20 * pulse);
			quad(m, gp(z, rc, a0, h - 0.08), gp(z, rc, a1, h - 0.08), gp(z, rc, a1, h), gp(z, rc, a0, h), GOLD, 0.85 * pulse);
			quad(m, gp(z, rc, a0, 0.06), gp(z, rc, a1, 0.06), gp(z, rc, a1, 0.14), gp(z, rc, a0, 0.14), GOLD, 0.70 * pulse);
		}
	}

	private static void crossed(Matrix4fc m, Vec3 base, double y0, double y1, double w, double ang, float[] col, double alpha) {
		double ca = Math.cos(ang) * w;
		double sa = Math.sin(ang) * w;
		for (int k = 0; k < 2; k++) {
			double dx = k == 0 ? ca : -sa;
			double dz = k == 0 ? sa : ca;
			quad(m, new Vec3(base.x - dx, y0, base.z - dz), new Vec3(base.x + dx, y0, base.z + dz),
				new Vec3(base.x + dx, y1, base.z + dz), new Vec3(base.x - dx, y1, base.z - dz), col, alpha);
		}
	}

	/** A thin light pillar over the centre that fades out upwards, with a floating gold diamond. */
	private static void pillar(Matrix4fc m, Zone z, double open, double fade, double time) {
		if (open < 0.05 || fade <= 0.01) {
			return;
		}
		double gy = heightAt(z, z.center.x, z.center.z) + 0.06;
		double pulse = (0.9 + 0.1 * Math.sin(time * 0.2)) * fade;
		double top = PILLAR_HEIGHT * open;
		final int slices = 6;
		for (int s = 0; s < slices; s++) {
			double y0 = gy + top * s / slices;
			double y1 = gy + top * (s + 1) / slices;
			double a = 1.0 - s / (double) slices;
			crossed(m, z.center, y0, y1, 0.30, time * 0.01, ORANGE, 0.07 * a * pulse);
			crossed(m, z.center, y0, y1, 0.12, time * 0.01, GOLD, 0.40 * a * a * pulse);
			crossed(m, z.center, y0, y1, 0.04, time * 0.01, WARM_WHITE, 0.85 * a * a * pulse);
		}
		double dy = gy + 2.6 * open + Math.sin(time * 0.08) * 0.15;
		double spin = time * 0.05;
		Vec3 c = new Vec3(z.center.x, dy, z.center.z);
		double s = 0.45;
		crossed(m, c, dy - s * 1.5, dy + s * 1.5, s, spin, GOLD, 0.95 * fade);
		crossed(m, c, dy - s * 0.75, dy + s * 0.75, s * 0.5, spin, WARM_WHITE, 0.95 * fade);
	}

	/** The collapse: one clean ring runs outwards along the ground and a short flash column fades. */
	private static void burst(Matrix4fc m, Zone z, double k, double time) {
		double e = ease(k);
		double fade = 1.0 - k;
		double r = z.radius * (0.3 + 0.9 * e);
		double width = 0.25 + 0.6 * fade;
		ring(m, z, Math.max(0.0, r - width), r + 0.1, 96, 0.10, GOLD, 0.95 * fade);
		ring(m, z, Math.max(0.0, r - width * 3.0), r - width, 96, 0.08, ORANGE, 0.22 * fade);
		double gy = heightAt(z, z.center.x, z.center.z) + 0.06;
		double w = 0.3 + 0.6 * e;
		for (int s = 0; s < 4; s++) {
			double y0 = gy + PILLAR_HEIGHT * s / 4.0;
			double y1 = gy + PILLAR_HEIGHT * (s + 1) / 4.0;
			double a = 1.0 - s / 4.0;
			crossed(m, z.center, y0, y1, w, time * 0.01, ORANGE, 0.20 * a * fade * fade);
			crossed(m, z.center, y0, y1, w * 0.3, time * 0.01, WARM_WHITE, 0.6 * a * fade * fade);
		}
	}
}
