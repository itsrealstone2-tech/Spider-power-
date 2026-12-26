package com.spiderultimate.powers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.powers.PowerPackets;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4fc;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Draws the summoning circle of the Void Trident on the ground, after the fire-rune reference: a thick orange-gold
 * outer ring with small flame tongues, a band of rune marks with four triangles and four diamonds, a purple ring with
 * cyan accents, a thin inner ring with a turning hexagram, tick marks, a glass-like energy cylinder with a trident
 * sigil in the middle and a light pillar. The circle charges up: the outer ring writes itself, the runes appear one
 * after the other, the rings unwind from a twist, and the inner parts, the flames and the pillar follow. It ends
 * with an orange-purple shockwave. It follows the terrain and leaves the ground visible (no dark disc, no black
 * shapes). Everything here is only visual: the server decides where the area is, how long it lasts and what it does.
 */
public final class VoidRender {
	private static final PowerQuadBatch BATCH = new PowerQuadBatch();
	private static final double TAU = Math.PI * 2.0;
	private static final int MAX_ZONES = 3;
	/** The charge-up of the circle in ticks (22 = 1.1 seconds). */
	private static final int OPEN_TICKS = 22;
	private static final int CLOSE_TICKS = 10;
	/** The shockwave when the trident lands. */
	private static final int SHOCK_TICKS = 12;
	/** The shockwave when the area collapses. */
	private static final int BURST_TICKS = 18;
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

	// the same colours for the few particles
	private static final int P_ORANGE = 0xFF7A10;
	private static final int P_PURPLE = 0x9B3CFF;
	private static final int P_CYAN = 0x5AE6FF;

	/** Rune marks: strokes as (radial, tangential) pairs, both from -1 to 1. Four numbers per stroke. */
	private static final float[][] GLYPHS = {
		{-1.0F, 0.0F, 1.0F, 0.0F, 0.3F, -0.8F, 0.3F, 0.8F},
		{-1.0F, -0.7F, 1.0F, -0.7F, 1.0F, -0.7F, -1.0F, 0.7F, -1.0F, 0.7F, 1.0F, 0.7F},
		{-1.0F, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F, 0.2F, -0.8F, 1.0F, 0.0F, 0.2F, 0.8F},
		{-1.0F, -0.8F, 1.0F, -0.8F, -1.0F, 0.8F, 1.0F, 0.8F, -0.2F, -0.8F, -0.2F, 0.8F},
		{-1.0F, -0.8F, 0.0F, 0.8F, 0.0F, 0.8F, 1.0F, -0.8F},
		{-1.0F, 0.0F, 1.0F, 0.0F, -0.4F, -0.8F, 0.4F, 0.8F},
		{-1.0F, -0.8F, 1.0F, -0.8F, 1.0F, -0.8F, 1.0F, 0.8F, 0.0F, -0.8F, 0.0F, 0.8F},
		{0.0F, -0.8F, 0.0F, 0.8F, 0.0F, 0.8F, 1.0F, 0.2F, 0.0F, -0.8F, -1.0F, -0.2F}
	};

	/** The trident sigil in the middle: strokes as (along, across) pairs in units of the circle radius. Four numbers per stroke. */
	private static final double[][] SIGIL = {
		{-0.30, 0.0, 0.12, 0.0},
		{0.12, -0.11, 0.12, 0.11},
		{0.12, -0.11, 0.28, -0.11},
		{0.12, 0.11, 0.28, 0.11},
		{0.12, 0.0, 0.34, 0.0},
		{0.29, -0.04, 0.34, 0.0},
		{0.29, 0.04, 0.34, 0.0},
		{0.23, -0.145, 0.28, -0.11},
		{0.23, -0.075, 0.28, -0.11},
		{0.23, 0.075, 0.28, 0.11},
		{0.23, 0.145, 0.28, 0.11},
		{-0.30, -0.03, -0.30, 0.03}
	};

	private static final class Zone {
		final int id;
		final Vec3 center;
		final double radius;
		int age;
		int duration;
		float[] heights;
		int half;
		int refreshIn;
		/** Far away: fewer segments, so the drawing stays cheap. */
		boolean far;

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
			boolean near = z.heights != null && z.center.distanceToSqr(mc.player.position()) < 64.0 * 64.0;
			// the landing: a handful of coloured sparks rise from the middle, once
			if (near && z.age == 1) {
				for (int i = 0; i < 10; i++) {
					double ang = RNG.nextDouble() * TAU;
					double rr = 0.8 + RNG.nextDouble() * 1.6;
					double x = z.center.x + Math.cos(ang) * rr;
					double zz = z.center.z + Math.sin(ang) * rr;
					int color = i % 5 == 4 ? P_CYAN : (i % 2 == 0 ? P_ORANGE : P_PURPLE);
					mc.level.addParticle(new DustParticleOptions(color, 0.9F), x, heightAt(z, x, zz) + 0.2, zz, 0.0, 0.05, 0.0);
				}
			}
			// one small flame that rises from the outer ring now and then, nothing more
			if (near && z.age < z.duration && z.age % 10 == 0) {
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
			z.far = z.center.distanceToSqr(cam) > 48.0 * 48.0;
			drawZone(m, z, partial, time);
		}
		ms.popPose();
		BATCH.flush(mc);
	}

	private static double ease(double k) {
		double c = Math.max(0.0, Math.min(1.0, k));
		return 1.0 - (1.0 - c) * (1.0 - c);
	}

	/** 0 before a, 1 after b, smooth in between. */
	private static double stage(double t, double a, double b) {
		double k = Math.max(0.0, Math.min(1.0, (t - a) / (b - a)));
		return k * k * (3.0 - 2.0 * k);
	}

	private static int segsFor(Zone z) {
		return z.far ? 48 : 96;
	}

	private static void drawZone(Matrix4fc m, Zone z, float partial, double time) {
		double age = z.age + partial;
		if (age < z.duration) {
			double t = Math.min(1.0, age / OPEN_TICKS);
			double fade = Math.max(0.0, Math.min(1.0, (z.duration - age) / CLOSE_TICKS));
			circle(m, z, t, fade, time);
			pillar(m, z, stage(t, 0.45, 1.0), fade, time);
			if (age < SHOCK_TICKS) {
				shock(m, z, age / SHOCK_TICKS, 1.0);
			}
		} else {
			burst(m, z, (age - z.duration) / BURST_TICKS, time);
		}
	}

	private static Vec3 gp(Zone z, double r, double a, double lift) {
		double x = z.center.x + Math.cos(a) * r;
		double zz = z.center.z + Math.sin(a) * r;
		return new Vec3(x, heightAt(z, x, zz) + lift, zz);
	}

	/** A point on the ground at a world position. */
	private static Vec3 gw(Zone z, double x, double zz, double lift) {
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

	/** A flat ring that is drawn for the first {@code sweep} (0 to 1) of the turn, starting at angle {@code start}. */
	private static void arc(Matrix4fc m, Zone z, double r0, double r1, int segs, double start, double sweep, double lift,
		float[] col, double alpha) {
		if (sweep <= 0.001 || alpha <= 0.003 || r1 <= r0) {
			return;
		}
		double s = Math.min(1.0, sweep);
		double span = TAU * s;
		int n = Math.max(1, (int) Math.ceil(segs * s));
		for (int i = 0; i < n; i++) {
			band(m, z, r0, r1, start + span * i / n, start + span * (i + 1) / n, lift, col, alpha);
		}
	}

	/** A flat ring made of {@code segs} bands. */
	private static void ring(Matrix4fc m, Zone z, double r0, double r1, int segs, double lift, float[] col, double alpha) {
		arc(m, z, r0, r1, segs, 0.0, 1.0, lift, col, alpha);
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

	/** One rune mark: a few thin strokes, centred at radius rc and angle ang, hh and hw are half height and half width. */
	private static void glyph(Matrix4fc m, Zone z, float[] g, double rc, double ang, double hh, double hw, double w,
		float[] col, double alpha) {
		double ca = Math.cos(ang);
		double sa = Math.sin(ang);
		double cx = z.center.x + ca * rc;
		double cz = z.center.z + sa * rc;
		for (int k = 0; k + 3 < g.length; k += 4) {
			Vec3 a = gw(z, cx + ca * g[k] * hh - sa * g[k + 1] * hw, cz + sa * g[k] * hh + ca * g[k + 1] * hw, 0.11);
			Vec3 b = gw(z, cx + ca * g[k + 2] * hh - sa * g[k + 3] * hw, cz + sa * g[k + 2] * hh + ca * g[k + 3] * hw, 0.11);
			line(m, a, b, w, col, alpha);
		}
	}

	/** A marker triangle whose point touches the outer ring and whose base lies on the inside of the rune band. */
	private static void triangle(Matrix4fc m, Zone z, double apexR, double baseR, double ang, double halfAngle, double w,
		float[] col, double alpha) {
		Vec3 apex = gp(z, apexR, ang, 0.11);
		Vec3 left = gp(z, baseR, ang - halfAngle, 0.11);
		Vec3 right = gp(z, baseR, ang + halfAngle, 0.11);
		line(m, apex, left, w, col, alpha);
		line(m, apex, right, w, col, alpha);
		line(m, left, right, w, col, alpha);
	}

	/** The magic circle on the ground. t is the charge-up from 0 to 1, fade is 1 while the circle stands. */
	private static void circle(Matrix4fc m, Zone z, double t, double fade, double time) {
		double radius = z.radius * ease(t / 0.65);
		if (radius < 0.4 || fade <= 0.01) {
			return;
		}
		final int segs = segsFor(z);
		// the rings start twisted and unwind while the circle charges
		final double wind = (1.0 - t) * (1.0 - t) * 5.0;
		final double pulse = (0.88 + 0.12 * Math.sin(time * 0.18)) * fade;
		final double sOuter = stage(t, 0.00, 0.40);
		final double sBand = stage(t, 0.18, 0.52);
		final double sPurple = stage(t, 0.30, 0.60);
		final double sMarks = stage(t, 0.42, 0.70);
		final double sInner = stage(t, 0.50, 0.80);
		final double sCore = stage(t, 0.70, 1.00);

		// a very faint warm fill, the ground stays clearly visible
		for (int j = 0; j < 3; j++) {
			ring(m, z, radius * j / 3.0, radius * (j + 1) / 3.0, segs / 3, 0.05, ORANGE, 0.06 * fade * sOuter);
		}
		// outer double ring with a soft glow; it writes itself around the circle
		double start = -wind * 0.7;
		arc(m, z, radius - 0.9, radius + 0.35, segs, start, sOuter, 0.06, ORANGE, 0.10 * pulse);
		arc(m, z, radius - 0.30, radius - 0.12, segs, start, sOuter, 0.09, GOLD, 0.95 * pulse);
		arc(m, z, radius - 0.02, radius + 0.10, segs, start, sOuter, 0.09, ORANGE, 0.90 * pulse);
		// small flame tongues on the outer edge
		flames(m, z, radius, stage(t, 0.70, 1.0), fade, time);

		// the rune band: two thin rings, runes, four triangles and four diamonds, all turning slowly together
		double bandRot = time * 0.010 + wind * 0.6;
		arc(m, z, radius * 0.925 - 0.03, radius * 0.925 + 0.03, segs, wind * 0.5, sBand, 0.09, GOLD, 0.80 * fade);
		arc(m, z, radius * 0.775 - 0.03, radius * 0.775 + 0.03, segs, wind * 0.5, sBand, 0.09, ORANGE, 0.80 * fade);
		double hh = radius * 0.050;
		double hw = radius * 0.040;
		for (int i = 0; i < 24; i++) {
			double a = bandRot + i * TAU / 24.0;
			double reveal = stage(t, 0.18 + 0.25 * i / 24.0, 0.36 + 0.25 * i / 24.0);
			if (reveal <= 0.02) {
				continue;
			}
			double al = 0.92 * fade * reveal;
			int kind = i % 6;
			if (kind == 0) {
				triangle(m, z, radius - 0.42, radius * 0.80, a, 0.08, 0.06, GOLD, al);
			} else if (kind == 3) {
				diamond(m, z, radius * 0.855, a, 0.36 * sMarks, 0.11, GOLD, al);
			} else {
				float[] g = GLYPHS[(i * 5 + i / 3 + 1) % GLYPHS.length];
				glyph(m, z, g, radius * 0.85, a, hh, hw, 0.06, i % 2 == 0 ? GOLD : ORANGE, al);
			}
		}

		// the purple ring with a soft glow and cyan accents that turn the other way
		arc(m, z, radius * 0.64, radius * 0.76, segs / 2, -wind * 0.4, sPurple, 0.07, PURPLE, 0.10 * fade);
		arc(m, z, radius * 0.70 - 0.08, radius * 0.70 + 0.08, segs, -wind * 0.4, sPurple, 0.09, PURPLE, 0.90 * fade);
		for (int i = 0; i < 4; i++) {
			diamond(m, z, radius * 0.70, i * TAU / 4.0 - time * 0.02 - wind, 0.22 * sMarks, 0.11, CYAN, 0.95 * fade * sMarks);
		}
		// fine tick marks between the purple ring and the inner ring, turning the other way
		for (int i = 0; i < 36; i++) {
			double a = -time * 0.008 - wind * 0.5 + i * TAU / 36.0;
			double len = i % 5 == 0 ? 0.30 : 0.16;
			double rr = radius * 0.60;
			line(m, gp(z, rr - len * 0.5, a, 0.10), gp(z, rr + len * 0.5, a, 0.10), 0.03, ORANGE, 0.65 * fade * sInner);
		}

		// the inner orange ring and a hexagram made of two triangles that turn against each other
		arc(m, z, radius * 0.50 - 0.05, radius * 0.50 + 0.05, segs, wind * 0.3, sInner, 0.10, ORANGE, 0.75 * fade);
		double rr = radius * 0.50;
		for (int tri = 0; tri < 2; tri++) {
			double rot = (tri == 0 ? 1.0 : -1.0) * (time * 0.015 + wind * 0.3) + tri * Math.PI / 3.0;
			for (int k = 0; k < 3; k++) {
				double a0 = rot + k * TAU / 3.0;
				double a1 = rot + (k + 1) * TAU / 3.0;
				line(m, gp(z, rr, a0, 0.12), gp(z, rr, a1, 0.12), 0.07, tri == 0 ? GOLD : ORANGE, 0.85 * fade * sInner);
				diamond(m, z, rr, a0, 0.17 * sInner, 0.13, tri == 0 ? CYAN : PURPLE, 0.95 * fade * sInner);
			}
		}
		// two soft pulses that run outwards
		for (int k = 0; k < 2; k++) {
			double f = (time * 0.02 + k * 0.5) % 1.0;
			double r = radius * (0.25 + 0.70 * f);
			ring(m, z, r - 0.06, r + 0.06, segs / 2, 0.13, ORANGE, 0.5 * Math.sin(Math.PI * f) * fade * sInner);
		}

		// the trident sigil in the middle
		sigil(m, z, radius, sCore, fade, wind * 0.4);

		// the glass-like energy cylinder with a bright rim on top and at the bottom
		double rc = radius * 0.38;
		double h = 1.3 * sCore;
		if (h > 0.05) {
			int cs = segs / 2;
			for (int i = 0; i < cs; i++) {
				double a0 = i * TAU / cs;
				double a1 = (i + 1) * TAU / cs;
				quad(m, gp(z, rc, a0, 0.06), gp(z, rc, a1, 0.06), gp(z, rc, a1, h), gp(z, rc, a0, h), ORANGE, 0.18 * pulse);
				quad(m, gp(z, rc, a0, h - 0.08), gp(z, rc, a1, h - 0.08), gp(z, rc, a1, h), gp(z, rc, a0, h), GOLD, 0.85 * pulse);
				quad(m, gp(z, rc, a0, 0.06), gp(z, rc, a1, 0.06), gp(z, rc, a1, 0.14), gp(z, rc, a0, 0.14), GOLD, 0.70 * pulse);
			}
		}
	}

	/** The trident sigil: three prongs, a crossbar and a shaft, drawn flat in the middle of the circle. */
	private static void sigil(Matrix4fc m, Zone z, double radius, double st, double fade, double ang) {
		if (st <= 0.02) {
			return;
		}
		double ca = Math.cos(ang);
		double sa = Math.sin(ang);
		double cx = z.center.x;
		double cz = z.center.z;
		for (int k = 0; k < SIGIL.length; k++) {
			double[] s = SIGIL[k];
			Vec3 a = gw(z, cx + (ca * s[0] - sa * s[1]) * radius, cz + (sa * s[0] + ca * s[1]) * radius, 0.12);
			Vec3 b = gw(z, cx + (ca * s[2] - sa * s[3]) * radius, cz + (sa * s[2] + ca * s[3]) * radius, 0.12);
			line(m, a, b, 0.06, k == 1 ? ORANGE : GOLD, 0.90 * fade * st);
		}
	}

	/** Small flame tongues around the outer ring. They sway slowly, nothing flickers. */
	private static void flames(Matrix4fc m, Zone z, double radius, double st, double fade, double time) {
		if (st <= 0.02 || fade <= 0.01) {
			return;
		}
		final int n = z.far ? 24 : 40;
		final double half = 0.40 * TAU / n;
		for (int i = 0; i < n; i++) {
			double a = i * TAU / n + time * 0.004;
			double wave = 0.5 + 0.5 * Math.sin(time * 0.15 + i * 1.9);
			double h = (0.38 + 0.42 * wave + 0.12 * Math.sin(time * 0.29 + i * 0.7)) * st;
			double lean = 0.05 * Math.sin(time * 0.09 + i * 1.3);
			Vec3 b0 = gp(z, radius - 0.12, a - half, 0.05);
			Vec3 b1 = gp(z, radius - 0.12, a + half, 0.05);
			Vec3 tip = gp(z, radius + 0.12, a + lean, 0.05 + h);
			quad(m, b0, b1, tip, tip, ORANGE, 0.34 * fade * st);
			Vec3 g0 = gp(z, radius - 0.12, a - half * 0.5, 0.07);
			Vec3 g1 = gp(z, radius - 0.12, a + half * 0.5, 0.07);
			Vec3 gt = gp(z, radius + 0.08, a + lean * 0.6, 0.07 + h * 0.68);
			quad(m, g0, g1, gt, gt, GOLD, 0.70 * fade * st);
			// the same flame seen from the side
			Vec3 r0 = gp(z, radius - 0.50, a, 0.05);
			Vec3 r1 = gp(z, radius + 0.28, a, 0.05);
			quad(m, r0, r1, tip, tip, ORANGE, 0.20 * fade * st);
		}
	}

	/** One expanding shockwave on the ground: a cyan edge, an orange body and a purple trail. k runs from 0 to 1. */
	private static void shock(Matrix4fc m, Zone z, double k, double strength) {
		double e = ease(k);
		double fade = Math.max(0.0, 1.0 - k);
		if (fade <= 0.01) {
			return;
		}
		double r = z.radius * (0.08 + e);
		double w = 0.18 + 0.55 * fade;
		int segs = segsFor(z);
		ring(m, z, r + w * 0.55, r + w * 0.55 + 0.07, segs, 0.17, CYAN, 0.85 * fade * strength);
		ring(m, z, Math.max(0.0, r - w * 0.4), r + w * 0.55, segs, 0.15, ORANGE, 0.90 * fade * strength);
		ring(m, z, Math.max(0.0, r - w * 1.6), Math.max(0.0, r - w * 0.4), segs, 0.13, PURPLE, 0.75 * fade * strength);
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

	/** A thin light pillar over the centre that fades out upwards, with a floating gold diamond above the trident. */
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
			crossed(m, z.center, y0, y1, 0.46, time * 0.008, PURPLE, 0.045 * a * pulse);
			crossed(m, z.center, y0, y1, 0.30, time * 0.01, ORANGE, 0.07 * a * pulse);
			crossed(m, z.center, y0, y1, 0.12, time * 0.01, GOLD, 0.40 * a * a * pulse);
			crossed(m, z.center, y0, y1, 0.04, time * 0.01, WARM_WHITE, 0.85 * a * a * pulse);
		}
		double dy = gy + 3.6 * open + Math.sin(time * 0.08) * 0.15;
		double spin = time * 0.05;
		Vec3 c = new Vec3(z.center.x, dy, z.center.z);
		double s = 0.40;
		crossed(m, c, dy - s * 1.5, dy + s * 1.5, s, spin, GOLD, 0.95 * fade);
		crossed(m, c, dy - s * 0.75, dy + s * 0.75, s * 0.5, spin, WARM_WHITE, 0.95 * fade);
	}

	/** The collapse: orange-gold and purple waves run outwards along the ground and a short flash column fades. */
	private static void burst(Matrix4fc m, Zone z, double k, double time) {
		double e = ease(k);
		double fade = 1.0 - k;
		double r = z.radius * (0.3 + 0.95 * e);
		double width = 0.25 + 0.6 * fade;
		int segs = segsFor(z);
		ring(m, z, Math.max(0.0, r - width), r + 0.1, segs, 0.10, GOLD, 0.95 * fade);
		ring(m, z, Math.max(0.0, r - width * 2.2), Math.max(0.0, r - width), segs, 0.09, ORANGE, 0.45 * fade);
		ring(m, z, Math.max(0.0, r - width * 4.0), Math.max(0.0, r - width * 2.2), segs, 0.08, PURPLE, 0.40 * fade);
		ring(m, z, r + 0.1, r + 0.17, segs, 0.11, CYAN, 0.80 * fade);
		if (k > 0.15) {
			shock(m, z, (k - 0.15) / 0.85, 0.8);
		}
		double gy = heightAt(z, z.center.x, z.center.z) + 0.06;
		double w = 0.3 + 0.6 * e;
		for (int s = 0; s < 4; s++) {
			double y0 = gy + PILLAR_HEIGHT * s / 4.0;
			double y1 = gy + PILLAR_HEIGHT * (s + 1) / 4.0;
			double a = 1.0 - s / 4.0;
			crossed(m, z.center, y0, y1, w * 1.6, time * 0.01, PURPLE, 0.10 * a * fade * fade);
			crossed(m, z.center, y0, y1, w, time * 0.01, ORANGE, 0.20 * a * fade * fade);
			crossed(m, z.center, y0, y1, w * 0.3, time * 0.01, WARM_WHITE, 0.6 * a * fade * fade);
		}
	}
}
