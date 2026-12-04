package com.spiderultimate.client.render;

import java.util.Random;

/**
 * Procedural geometry of the web that sticks to a surface where a web hits.
 *
 * <p>It is pure geometry on a unit disc (radius 1) with no Minecraft types, so it can be tested and previewed on its own.
 * Every web is different: the number of spokes, their lengths and bows, the position of the spiral rings and the
 * scalloped sag between the spokes all come from the seed. Spokes are slightly bowed, the rings between two spokes
 * hang towards the centre like the capture spiral of a real orb web, and one or two spokes are broken short so the
 * rim is ragged instead of a perfect circle.
 */
public final class SplatMesh {
	/** Floats per segment: x0, y0, x1, y1 (unit disc), reach, width (blocks), alpha, ring (-1 for a spoke). */
	public static final int STRIDE = 8;
	public static final int X0 = 0;
	public static final int Y0 = 1;
	public static final int X1 = 2;
	public static final int Y1 = 3;
	/** Radius at which the segment appears while the web unfurls from the centre. */
	public static final int REACH = 4;
	public static final int WIDTH = 5;
	public static final int ALPHA = 6;
	public static final int RING = 7;

	private static final float[] RING_AT = {0.05F, 0.10F, 0.17F, 0.27F, 0.40F, 0.54F, 0.70F, 0.88F};
	private static final int SPOKE_STEPS = 12;
	private static final double HUB = 0.03;
	private static final double SAG = 0.11;

	public final float[] seg;
	public final int count;
	public final int spokes;

	private SplatMesh(float[] seg, int count, int spokes) {
		this.seg = seg;
		this.count = count;
		this.spokes = spokes;
	}

	public static SplatMesh generate(long seed) {
		Random rnd = new Random(seed);
		int k = 11 + rnd.nextInt(3);
		double step = Math.PI * 2.0 / k;
		double base = rnd.nextDouble() * Math.PI * 2.0;
		double[] ang = new double[k];
		double[] len = new double[k];
		double[] bow = new double[k];
		boolean[] major = new boolean[k];
		for (int s = 0; s < k; s++) {
			ang[s] = base + (s + (rnd.nextDouble() - 0.5) * 0.4) * step;
			len[s] = 0.97 + rnd.nextDouble() * 0.11;
			bow[s] = (rnd.nextDouble() - 0.5) * 0.07;
			major[s] = s % 3 == 0;
		}
		int broken = 1 + rnd.nextInt(2);
		for (int b = 0; b < broken; b++) {
			int s = rnd.nextInt(k);
			if (!major[s]) {
				len[s] = 0.58 + rnd.nextDouble() * 0.2;
			}
		}

		int max = k * SPOKE_STEPS + RING_AT.length * k * 3 + 8;
		float[] out = new float[max * STRIDE];
		int n = 0;

		// ---- spokes
		for (int s = 0; s < k; s++) {
			double w0 = major[s] ? 0.062 : 0.046;
			for (int i = 0; i < SPOKE_STEPS; i++) {
				double t0 = i / (double) SPOKE_STEPS;
				double t1 = (i + 1) / (double) SPOKE_STEPS;
				double r0 = HUB + (len[s] - HUB) * t0;
				double r1 = HUB + (len[s] - HUB) * t1;
				double l0 = bow[s] * Math.sin(Math.PI * t0);
				double l1 = bow[s] * Math.sin(Math.PI * t1);
				n = put(out, n, polarX(ang[s], r0, l0), polarY(ang[s], r0, l0), polarX(ang[s], r1, l1), polarY(ang[s], r1, l1),
					(float) r1, (float) (w0 * (1.0 - 0.45 * r1)), (float) (0.95 * (1.0 - 0.2 * r1)), -1);
			}
		}

		// ---- spiral rings that sag between the spokes
		for (int j = 0; j < RING_AT.length; j++) {
			double f = RING_AT[j] * (1.0 + (rnd.nextDouble() - 0.5) * 0.06);
			double width = j <= 2 ? 0.040 : (j == RING_AT.length - 1 ? 0.028 : 0.024);
			for (int s = 0; s < k; s++) {
				int s2 = (s + 1) % k;
				double limit = Math.min(len[s], len[s2]) - 0.02;
				if (f > limit) {
					continue; // the rim is ragged where a spoke is broken
				}
				if (j >= 3 && rnd.nextDouble() < 0.05) {
					continue; // a few missing arcs
				}
				double a1 = s2 == 0 ? ang[0] + Math.PI * 2.0 : ang[s2];
				double lat0 = bow[s] * Math.sin(Math.PI * clamp01((f - HUB) / (len[s] - HUB)));
				double lat1 = bow[s2] * Math.sin(Math.PI * clamp01((f - HUB) / (len[s2] - HUB)));
				int m = f < 0.2 ? 2 : 3;
				double px = 0;
				double py = 0;
				for (int i = 0; i <= m; i++) {
					double t = i / (double) m;
					double a = ang[s] + (a1 - ang[s]) * t;
					double r = f * (1.0 - SAG * Math.sin(Math.PI * t));
					double lat = lat0 + (lat1 - lat0) * t;
					double x = polarX(a, r, lat);
					double y = polarY(a, r, lat);
					if (i > 0) {
						n = put(out, n, (float) px, (float) py, (float) x, (float) y,
							(float) f, (float) width, (float) (0.80 * (1.0 - 0.25 * f)), j);
					}
					px = x;
					py = y;
				}
			}
		}
		return new SplatMesh(out, n, k);
	}

	private static int put(float[] out, int n, double x0, double y0, double x1, double y1, float reach, float width, float alpha, int ring) {
		return put(out, n, (float) x0, (float) y0, (float) x1, (float) y1, reach, width, alpha, ring);
	}

	private static int put(float[] out, int n, float x0, float y0, float x1, float y1, float reach, float width, float alpha, int ring) {
		int o = n * STRIDE;
		out[o + X0] = x0;
		out[o + Y0] = y0;
		out[o + X1] = x1;
		out[o + Y1] = y1;
		out[o + REACH] = reach;
		out[o + WIDTH] = width;
		out[o + ALPHA] = alpha;
		out[o + RING] = ring;
		return n + 1;
	}

	/** Point at radius r along direction a, pushed sideways (perpendicular to the direction) by lat. */
	private static double polarX(double a, double r, double lat) {
		return Math.cos(a) * r - Math.sin(a) * lat;
	}

	private static double polarY(double a, double r, double lat) {
		return Math.sin(a) * r + Math.cos(a) * lat;
	}

	private static double clamp01(double v) {
		return v < 0.0 ? 0.0 : Math.min(v, 1.0);
	}
}
