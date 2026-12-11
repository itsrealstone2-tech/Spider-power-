package com.spiderultimate.powers;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;

/** Shared colours of all powers and a small helper for coloured particles (kept few, so nothing gets cluttered). */
public final class PowerFx {
	public static final int DEEP_BLUE = 0x1E50FF;
	public static final int PURPLE = 0x9B3CFF;
	public static final int CYAN = 0x5AE6FF;
	public static final int WHITE = 0xF0F8FF;

	private PowerFx() {
	}

	public static void dust(ServerLevel level, double x, double y, double z, int color, float size, int count, double spread) {
		level.sendParticles(new DustParticleOptions(color, size), x, y, z, count, spread, spread, spread, 0.0);
	}

	/** A few particles in the palette: blue, purple, cyan and one white accent. */
	public static void palette(ServerLevel level, double x, double y, double z, int count, double spread) {
		int each = Math.max(1, count / 3);
		dust(level, x, y, z, DEEP_BLUE, 1.0F, each, spread);
		dust(level, x, y, z, PURPLE, 1.0F, each, spread);
		dust(level, x, y, z, CYAN, 0.8F, each, spread);
		if (count >= 6) {
			dust(level, x, y, z, WHITE, 0.6F, 1, spread);
		}
	}
}
