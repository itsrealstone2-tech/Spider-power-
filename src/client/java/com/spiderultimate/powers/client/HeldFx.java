package com.spiderultimate.powers.client;

import com.spiderultimate.powers.PowerItems;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

import java.util.Random;

/**
 * The idle energy of a held Void Trident: every few ticks one small orange, gold, purple or cyan spark drifts up
 * beside the hand. It is only shown for players that are close, uses the game's own particle setting (so "decreased"
 * and "minimal" make it rarer) and never touches the server.
 */
public final class HeldFx {
	private static final int[] COLORS = {0xFF7A10, 0x9B3CFF, 0xFFB830, 0x9B3CFF, 0xFF7A10, 0x5AE6FF};
	private static final Random RNG = new Random();
	private static int ticks;

	private HeldFx() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(HeldFx::tick);
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || mc.isPaused()) {
			return;
		}
		ticks++;
		// one spark per held trident every 0.3 seconds
		if (ticks % 6 != 0) {
			return;
		}
		for (Player p : mc.level.players()) {
			if (p.isSpectator() || p.isInvisible() || !p.getMainHandItem().is(PowerItems.VOID_TRIDENT)) {
				continue;
			}
			if (p.distanceToSqr(mc.player) > 40.0 * 40.0) {
				continue;
			}
			spark(mc, p, ticks / 6);
		}
	}

	private static void spark(Minecraft mc, Player p, int n) {
		// the local player is placed by the head direction (what the camera sees), the others by their body
		double yaw = Math.toRadians(p == mc.player ? p.getYRot() : p.yBodyRot);
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		// the player's right is (-cos, -sin); a left-handed player holds it on the other side
		double side = p.getMainArm() == HumanoidArm.RIGHT ? 0.38 : -0.38;
		double x = p.getX() + fx * 0.5 - Math.cos(yaw) * side + (RNG.nextDouble() - 0.5) * 0.3;
		double z = p.getZ() + fz * 0.5 - Math.sin(yaw) * side + (RNG.nextDouble() - 0.5) * 0.3;
		double y = p.getY() + (p.isCrouching() ? 0.8 : 1.0) + RNG.nextDouble() * 0.9;
		int color = COLORS[n % COLORS.length];
		mc.level.addParticle(new DustParticleOptions(color, 0.7F), x, y, z, 0.0, 0.015, 0.0);
	}
}
