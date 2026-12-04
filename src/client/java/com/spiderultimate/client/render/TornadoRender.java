package com.spiderultimate.client.render;

import com.spiderultimate.config.SpiderConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.HashMap;
import java.util.Map;

/**
 * The web tornado: a funnel of five spinning web threads that widens towards the top, crossed by scalloped rings
 * and a faint ring on the ground. It grows open in a few ticks when the ability starts.
 */
public final class TornadoRender {
	private static final Map<Integer, Double> START = new HashMap<>();
	private static final double HEIGHT = 3.4;

	private TornadoRender() {
	}

	/** Call when the player has no tornado, so that the next one grows open again. */
	public static void forget(int entityId) {
		START.remove(entityId);
	}

	public static void draw(QuadBatch batch, Matrix4fc m, Vec3 cam, Entity ent, float partial, double time, SpiderConfig c) {
		double start = START.computeIfAbsent(ent.getId(), k -> time);
		double grow = Math.min(1.0, (time - start) / 8.0);
		double ease = 1.0 - (1.0 - grow) * (1.0 - grow);
		if (ease < 0.02) {
			return;
		}
		Vec3 base = ent.getPosition(partial);
		double top = HEIGHT * ease;
		double rMax = Math.max(0.5, Math.min(2.6, c.tornadoRadius * 0.5)) * ease;
		double spin = time * 0.6;
		final int strands = 5;
		final int steps = 24;
		for (int s = 0; s < strands; s++) {
			Vec3 prev = null;
			for (int i = 0; i <= steps; i++) {
				double f = i / (double) steps;
				double rad = 0.35 + (rMax - 0.35) * Math.pow(f, 1.1);
				double ang = spin * (1.0 + 0.5 * (1.0 - f)) + s * Math.PI * 2.0 / strands + f * 5.5;
				Vec3 p = base.add(Math.cos(ang) * rad, top * f, Math.sin(ang) * rad);
				if (prev != null) {
					strip(batch, m, cam, prev, p, 0.07F + 0.04F * (float) f, 0.9F, 0.97F, 1.0F, 0.75F);
					strip(batch, m, cam, prev, p, 0.4F, 0.7F, 0.9F, 1.0F, 0.10F);
				}
				prev = p;
			}
		}
		// scalloped rings: every thread between two points sags inwards
		final int segs = 12;
		for (int ring = 1; ring <= 5; ring++) {
			double f = ring / 5.0;
			double h = top * f;
			double rad = 0.35 + (rMax - 0.35) * Math.pow(f, 1.1);
			double a0 = spin * 0.8 + ring;
			Vec3 prev = base.add(Math.cos(a0) * rad, h, Math.sin(a0) * rad);
			for (int i = 1; i <= segs; i++) {
				double a = a0 + i * Math.PI * 2.0 / segs;
				double half = a - Math.PI / segs;
				Vec3 mid = base.add(Math.cos(half) * rad * 0.93, h - 0.05, Math.sin(half) * rad * 0.93);
				Vec3 p = base.add(Math.cos(a) * rad, h, Math.sin(a) * rad);
				strip(batch, m, cam, prev, mid, 0.04F, 0.9F, 0.97F, 1.0F, 0.6F);
				strip(batch, m, cam, mid, p, 0.04F, 0.9F, 0.97F, 1.0F, 0.6F);
				prev = p;
			}
		}
		// faint ring on the ground
		double gr = rMax * (0.9 + 0.05 * Math.sin(time * 0.4));
		Vec3 prev = base.add(gr, 0.05, 0);
		for (int i = 1; i <= 32; i++) {
			double a = i * Math.PI * 2.0 / 32.0;
			Vec3 p = base.add(Math.cos(a) * gr, 0.05, Math.sin(a) * gr);
			strip(batch, m, cam, prev, p, 0.09F, 0.8F, 0.93F, 1.0F, 0.35F);
			prev = p;
		}
	}

	/** One flat strip between two points, turned to face the camera. */
	private static void strip(QuadBatch batch, Matrix4fc m, Vec3 cam, Vec3 a, Vec3 b, float width, float r, float g, float bl, float alpha) {
		Vec3 dir = b.subtract(a);
		Vec3 mid = a.add(b).scale(0.5).subtract(cam);
		double dist = mid.length();
		Vec3 side = dir.cross(mid);
		if (side.lengthSqr() < 1.0E-10) {
			side = dir.cross(new Vec3(0, 1, 0));
			if (side.lengthSqr() < 1.0E-10) {
				return;
			}
		}
		side = side.normalize().scale(width * 0.5 * (1.0 + dist * 0.02));
		batch.quad(m,
			(float) (a.x + side.x), (float) (a.y + side.y), (float) (a.z + side.z),
			(float) (a.x - side.x), (float) (a.y - side.y), (float) (a.z - side.z),
			(float) (b.x - side.x), (float) (b.y - side.y), (float) (b.z - side.z),
			(float) (b.x + side.x), (float) (b.y + side.y), (float) (b.z + side.z),
			r, g, bl, alpha);
	}
}
