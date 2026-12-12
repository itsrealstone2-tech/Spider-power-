package com.spiderultimate.powers;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;

/**
 * Shared colours of all powers and small helpers for coloured particles (kept few, so nothing gets cluttered).
 * Orange is the main energy colour; gold, purple and cyan are accents.
 */
public final class PowerFx {
	public static final int ORANGE = 0xFF7A10;
	public static final int GOLD = 0xFFB830;
	public static final int PURPLE = 0x9B3CFF;
	public static final int CYAN = 0x5AE6FF;
	public static final int WHITE = 0xF0F8FF;

	private PowerFx() {
	}

	public static void dust(ServerLevel level, double x, double y, double z, int color, float size, int count, double spread) {
		level.sendParticles(new DustParticleOptions(color, size), x, y, z, count, spread, spread, spread, 0.0);
	}

	/** A few particles in the palette: mostly orange, some gold, one purple and one cyan accent. */
	public static void palette(ServerLevel level, double x, double y, double z, int count, double spread) {
		dust(level, x, y, z, ORANGE, 1.0F, Math.max(1, count / 2), spread);
		dust(level, x, y, z, GOLD, 0.9F, Math.max(1, count / 4), spread);
		if (count >= 4) {
			dust(level, x, y, z, PURPLE, 0.8F, 1, spread);
		}
		if (count >= 10) {
			dust(level, x, y, z, CYAN, 0.7F, 1, spread);
		}
	}

	/** One flat ring of dust particles around a centre. */
	public static void ring(ServerLevel level, double cx, double cy, double cz, double radius, int points, int color, float size) {
		for (int i = 0; i < points; i++) {
			double a = Math.PI * 2.0 * i / points;
			dust(level, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius, color, size, 1, 0.0);
		}
	}
}
