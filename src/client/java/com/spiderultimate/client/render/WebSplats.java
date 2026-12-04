package com.spiderultimate.client.render;

import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.physics.V3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The large web that sticks to a wall, ceiling or floor where a web hit (about 3.6 blocks across by default).
 *
 * <p>Each web is built from {@link SplatMesh}: curved spokes and sagging spiral rings in the plane of the surface.
 * When it lands it unfurls from the centre outwards with a short flash ring, settles with a slight expansion, stays for
 * the configured time and fades out. Strands are only drawn where there really is a wall behind them and free air in
 * front, so a web at a corner or at the edge of a platform does not float in the air.
 */
public final class WebSplats {
	private static final int MAX_SPLATS = 14;
	private static final int FLASH_POINTS = 24;
	private static final int FADE_TICKS = 30;
	private static final int UNFURL_TICKS = 7;
	private static final List<Splat> SPLATS = new ArrayList<>();
	private static int counter;

	private static final class Splat {
		final double cx;
		final double cy;
		final double cz;
		final double nx;
		final double ny;
		final double nz;
		final double ux;
		final double uy;
		final double uz;
		final double vx;
		final double vy;
		final double vz;
		final float radius;
		final int life;
		final SplatMesh mesh;
		final boolean[] ok;
		final boolean[] flashOk = new boolean[FLASH_POINTS];
		final float phase;
		int age;

		Splat(double[] c, double[] n, double[] u, double[] v, float radius, int life, SplatMesh mesh, float phase) {
			this.cx = c[0];
			this.cy = c[1];
			this.cz = c[2];
			this.nx = n[0];
			this.ny = n[1];
			this.nz = n[2];
			this.ux = u[0];
			this.uy = u[1];
			this.uz = u[2];
			this.vx = v[0];
			this.vy = v[1];
			this.vz = v[2];
			this.radius = radius;
			this.life = life;
			this.mesh = mesh;
			this.ok = new boolean[mesh.count];
			this.phase = phase;
		}
	}

	private WebSplats() {
	}

	public static void clear() {
		SPLATS.clear();
	}

	public static int count() {
		return SPLATS.size();
	}

	/** Advances all webs by one tick and drops the ones that have faded out. */
	public static void tick(Minecraft mc) {
		if (mc.level == null) {
			SPLATS.clear();
			return;
		}
		Iterator<Splat> it = SPLATS.iterator();
		while (it.hasNext()) {
			Splat s = it.next();
			s.age++;
			if (s.age >= s.life) {
				it.remove();
			}
		}
	}

	/**
	 * Puts a web on the surface that was hit.
	 *
	 * @param point  where the web hit
	 * @param normal the surface normal (pointing out of the block)
	 * @param scale  1.0 for a normal web, smaller for rapid fire, larger for bombs
	 */
	public static void spawn(Minecraft mc, V3 point, V3 normal, float scale) {
		SpiderConfig cfg = SpiderConfig.get();
		ClientLevel level = mc.level;
		if (!cfg.webSplats || level == null) {
			return;
		}
		double nx = normal.x;
		double ny = normal.y;
		double nz = normal.z;
		double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (nl < 0.5) {
			nx = 0.0;
			ny = 1.0;
			nz = 0.0;
			nl = 1.0;
		}
		nx /= nl;
		ny /= nl;
		nz /= nl;
		double cx = point.x + nx * 0.04;
		double cy = point.y + ny * 0.04;
		double cz = point.z + nz * 0.04;

		// a new web on top of an old one replaces it, so rapid fire at one spot does not pile up
		Iterator<Splat> it = SPLATS.iterator();
		while (it.hasNext()) {
			Splat s = it.next();
			double dx = s.cx - cx;
			double dy = s.cy - cy;
			double dz = s.cz - cz;
			if (s.nx * nx + s.ny * ny + s.nz * nz > 0.9 && dx * dx + dy * dy + dz * dz < 0.36) {
				it.remove();
			}
		}
		while (SPLATS.size() >= MAX_SPLATS) {
			SPLATS.remove(0);
		}

		long seed = (long) Math.floor(point.x * 31.0) * 73856093L ^ (long) Math.floor(point.y * 31.0) * 19349663L
			^ (long) Math.floor(point.z * 31.0) * 83492791L ^ level.getGameTime() * 2654435761L ^ (++counter * 40503L);
		SplatMesh mesh = SplatMesh.generate(seed);

		// in-plane basis, turned by a random angle so no two webs line up
		double ux;
		double uy;
		double uz;
		if (Math.abs(ny) > 0.9) {
			ux = 1.0;
			uy = 0.0;
			uz = 0.0;
		} else {
			double l = Math.sqrt(nx * nx + nz * nz);
			ux = -nz / l;
			uy = 0.0;
			uz = nx / l;
		}
		double vx = ny * uz - nz * uy;
		double vy = nz * ux - nx * uz;
		double vz = nx * uy - ny * ux;
		double rot = ((seed >>> 8) & 1023L) / 1023.0 * Math.PI * 2.0;
		double cr = Math.cos(rot);
		double sr = Math.sin(rot);
		double[] u = {ux * cr + vx * sr, uy * cr + vy * sr, uz * cr + vz * sr};
		double[] v = {-ux * sr + vx * cr, -uy * sr + vy * cr, -uz * sr + vz * cr};

		float radius = (float) (cfg.webSplatRadius * Math.max(0.3F, scale));
		Splat sp = new Splat(new double[] {cx, cy, cz}, new double[] {nx, ny, nz}, u, v, radius,
			Math.max(FADE_TICKS + 10, cfg.webSplatTicks), mesh, (float) ((seed & 255L) / 255.0 * Math.PI * 2.0));

		// strands only where a wall is behind them and air is in front
		float[] seg = mesh.seg;
		for (int i = 0; i < mesh.count; i++) {
			int o = i * SplatMesh.STRIDE;
			double x0 = seg[o + SplatMesh.X0] * radius;
			double y0 = seg[o + SplatMesh.Y0] * radius;
			double x1 = seg[o + SplatMesh.X1] * radius;
			double y1 = seg[o + SplatMesh.Y1] * radius;
			sp.ok[i] = attached(level, sp, x0, y0) && attached(level, sp, x1, y1);
		}
		for (int k = 0; k < FLASH_POINTS; k++) {
			double a = k * Math.PI * 2.0 / FLASH_POINTS;
			sp.flashOk[k] = attached(level, sp, Math.cos(a) * radius * 0.8, Math.sin(a) * radius * 0.8);
		}
		SPLATS.add(sp);
	}

	/** True when the point of the web plane at (x, y) has solid ground behind it and free space in front. */
	private static boolean attached(ClientLevel level, Splat s, double x, double y) {
		double px = s.cx + s.ux * x + s.vx * y;
		double py = s.cy + s.uy * x + s.vy * y;
		double pz = s.cz + s.uz * x + s.vz * y;
		BlockPos back = BlockPos.containing(px - s.nx * 0.12, py - s.ny * 0.12, pz - s.nz * 0.12);
		if (level.getBlockState(back).getCollisionShape(level, back).isEmpty()) {
			return false;
		}
		BlockPos front = BlockPos.containing(px + s.nx * 0.10, py + s.ny * 0.10, pz + s.nz * 0.10);
		return level.getBlockState(front).getCollisionShape(level, front).isEmpty();
	}

	// ------------------------------------------------------------------ drawing

	public static void render(QuadBatch batch, Matrix4fc m, Vec3 cam, float partial, double time) {
		for (Splat s : SPLATS) {
			double dx = s.cx - cam.x;
			double dy = s.cy - cam.y;
			double dz = s.cz - cam.z;
			double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (dist > 110.0) {
				continue;
			}
			float age = s.age + partial;
			float fade = clamp01((s.life - age) / FADE_TICKS);
			fade = fade * fade * (3.0F - 2.0F * fade);
			float grow = clamp01(age / UNFURL_TICKS);
			float extent = 1.0F - (1.0F - grow) * (1.0F - grow) * (1.0F - grow);
			float settle = clamp01(age / 50.0F);
			settle = settle * settle * (3.0F - 2.0F * settle);
			float bump = age < 9.0F ? (float) (Math.sin(Math.PI * age / 9.0) * (1.0 - age / 9.0)) * 0.10F : 0.0F;
			double rs = s.radius * (1.0 + 0.05 * settle + bump);
			double widthScale = 1.0 + dist * 0.02;
			// white at the moment of impact, a cool silver later
			float warm = 1.0F - clamp01(age / 12.0F);
			float cr = 0.93F + 0.07F * warm;
			float cg = 0.97F + 0.03F * warm;

			float[] seg = s.mesh.seg;
			for (int i = 0; i < s.mesh.count; i++) {
				if (!s.ok[i]) {
					continue;
				}
				int o = i * SplatMesh.STRIDE;
				float vis = clamp01((extent - seg[o + SplatMesh.REACH]) * 12.0F);
				if (vis <= 0.0F) {
					continue;
				}
				float shimmer = (float) (0.92 + 0.08 * Math.sin(time * 0.3 + s.phase + seg[o + SplatMesh.RING] * 0.9));
				float alpha = seg[o + SplatMesh.ALPHA] * vis * fade * shimmer;
				if (alpha < 0.02F) {
					continue;
				}
				double x0 = seg[o + SplatMesh.X0] * rs;
				double y0 = seg[o + SplatMesh.Y0] * rs;
				double x1 = seg[o + SplatMesh.X1] * rs;
				double y1 = seg[o + SplatMesh.Y1] * rs;
				ribbon(batch, m,
					s.cx + s.ux * x0 + s.vx * y0, s.cy + s.uy * x0 + s.vy * y0, s.cz + s.uz * x0 + s.vz * y0,
					s.cx + s.ux * x1 + s.vx * y1, s.cy + s.uy * x1 + s.vy * y1, s.cz + s.uz * x1 + s.vz * y1,
					s.nx, s.ny, s.nz, seg[o + SplatMesh.WIDTH] * widthScale, cr, cg, 1.0F, Math.min(1.0F, alpha));
			}

			// the flash ring of the impact
			if (age < 8.0F) {
				float f = age / 8.0F;
				float ease = 1.0F - (1.0F - f) * (1.0F - f);
				double fr = rs * (0.12 + 0.75 * ease);
				float fa = 0.85F * (1.0F - f) * (1.0F - f) * fade;
				double fw = (0.16 * (1.0 - f) + 0.03) * widthScale;
				for (int k = 0; k < FLASH_POINTS; k++) {
					int k2 = (k + 1) % FLASH_POINTS;
					if (!s.flashOk[k] || !s.flashOk[k2]) {
						continue;
					}
					double a0 = k * Math.PI * 2.0 / FLASH_POINTS;
					double a1 = k2 * Math.PI * 2.0 / FLASH_POINTS;
					double x0 = Math.cos(a0) * fr;
					double y0 = Math.sin(a0) * fr;
					double x1 = Math.cos(a1) * fr;
					double y1 = Math.sin(a1) * fr;
					ribbon(batch, m,
						s.cx + s.ux * x0 + s.vx * y0, s.cy + s.uy * x0 + s.vy * y0, s.cz + s.uz * x0 + s.vz * y0,
						s.cx + s.ux * x1 + s.vx * y1, s.cy + s.uy * x1 + s.vy * y1, s.cz + s.uz * x1 + s.vz * y1,
						s.nx, s.ny, s.nz, fw, 1.0F, 1.0F, 1.0F, fa);
				}
			}
		}
	}

	/**
	 * One strand: a flat ribbon lying in the plane of the surface (so it can never sink into the wall), a little
	 * longer than the segment so that neighbouring segments overlap and a bent strand has no gaps.
	 */
	private static void ribbon(QuadBatch batch, Matrix4fc m, double ax, double ay, double az, double bx, double by, double bz,
							   double nx, double ny, double nz, double width, float r, float g, float b, float a) {
		double dx = bx - ax;
		double dy = by - ay;
		double dz = bz - az;
		double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dl < 1.0E-6) {
			return;
		}
		dx /= dl;
		dy /= dl;
		dz /= dl;
		double sx = ny * dz - nz * dy;
		double sy = nz * dx - nx * dz;
		double sz = nx * dy - ny * dx;
		double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl < 1.0E-6) {
			return;
		}
		double h = width * 0.5 / sl;
		sx *= h;
		sy *= h;
		sz *= h;
		double ext = width * 0.35;
		ax -= dx * ext;
		ay -= dy * ext;
		az -= dz * ext;
		bx += dx * ext;
		by += dy * ext;
		bz += dz * ext;
		batch.quad(m,
			(float) (ax + sx), (float) (ay + sy), (float) (az + sz),
			(float) (ax - sx), (float) (ay - sy), (float) (az - sz),
			(float) (bx - sx), (float) (by - sy), (float) (bz - sz),
			(float) (bx + sx), (float) (by + sy), (float) (bz + sz),
			r, g, b, a);
	}

	private static float clamp01(float v) {
		return v < 0.0F ? 0.0F : Math.min(v, 1.0F);
	}
}
