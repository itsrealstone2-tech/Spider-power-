package com.spiderultimate.powers.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Screen distortion for the player who glitches: a violet wash, black edges that close in and bands that
 * jump around. It fades in and out over the length of the glitch.
 */
public final class Distortion {
	private static int total;
	private static int left;

	private Distortion() {
	}

	static void start(int ticks) {
		total = Math.max(1, ticks);
		left = total;
	}

	static void tick() {
		if (left > 0) {
			left--;
		}
	}

	public static void render(GuiGraphics g, DeltaTracker delta) {
		if (left <= 0 || Minecraft.getInstance().options.hideGui) {
			return;
		}
		int w = g.guiWidth();
		int h = g.guiHeight();
		int elapsed = total - left;
		float progress = (float) elapsed / total;
		int strength = Math.round((float) Math.sin(Math.PI * progress) * 255F);

		// violet wash over the whole screen
		g.fill(0, 0, w, h, argb(strength / 2, 0x7B1FA2));

		// black edges that close in
		int edge = Math.max(4, Math.min(w, h) / 6);
		int black = argb(strength * 2 / 3, 0x000000);
		g.fill(0, 0, w, edge, black);
		g.fill(0, h - edge, w, h, black);
		g.fill(0, 0, edge, h, black);
		g.fill(w - edge, 0, w, h, black);

		// glitch bands that jump to new places every tick, so they flicker
		for (int i = 0; i < 10; i++) {
			int seed = (elapsed * 7919 + i * 104729) * 0x9E3779B1;
			int y = Math.floorMod(seed, h);
			int bandH = 2 + Math.floorMod(seed >> 9, 9);
			int x0 = Math.floorMod(seed >> 4, Math.max(1, w / 2));
			int bandW = w / 4 + Math.floorMod(seed >> 13, Math.max(1, w / 3));
			int color = (i % 3 == 0) ? argb(strength, 0xB388FF) : argb(strength, 0x000000);
			g.fill(x0, y, Math.min(w, x0 + bandW), Math.min(h, y + bandH), color);
		}
	}

	private static int argb(int alpha, int rgb) {
		return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF);
	}
}
