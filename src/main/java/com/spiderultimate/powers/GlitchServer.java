package com.spiderultimate.powers;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server side of Glitch Teleport. The gameplay (targeting, range, cooldown, where the player lands, when) is the
 * same as before; it only works with the Void Trident in the main hand. The server decides whether a glitch happens
 * and where it lands; the client only asks. The body is hidden with the vanilla invisibility flag and orange
 * dimensional fragments drift where it was, so every nearby player sees it break up. One clean orange ring expands on
 * the ground, first where the player was and then where he arrives. The effect is made of world particles around
 * the body only: there is no screen overlay and nothing on the first-person camera or hands.
 */
public final class GlitchServer {
	/** Timeline of one glitch, in server ticks (20 per second). */
	private static final int TELEPORT_TICK = 4;
	private static final int REFORM_TICK = 10;
	/** Expired cooldowns are dropped from the map this often, in ticks. */
	private static final int CLEANUP_INTERVAL = 1200;

	/** Earliest server tick at which each player may glitch again. */
	private static final Map<UUID, Long> READY_AT = new HashMap<>();
	private static final List<Glitch> ACTIVE = new ArrayList<>();
	private static long serverTick;

	private GlitchServer() {
	}

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(PowerPackets.GlitchRequest.TYPE, (payload, ctx) -> onRequest(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
	}

	private static void onRequest(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (!player.isAlive() || player.isSpectator() || player.isPassenger() || isGlitching(player)) {
			return;
		}
		if (TridentGate.deny(player)) {
			return;
		}
		long readyAt = READY_AT.getOrDefault(player.getUUID(), 0L);
		if (serverTick < readyAt) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.glitch.cooldown"), true);
			return;
		}
		PowersConfig.Glitch cfg = PowersConfig.get().glitch;
		Vec3 dest = TeleportTargeting.find(level, player, player.getEyePosition(), player.getLookAngle(), cfg.rangeBlocks);
		if (dest == null) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.glitch.no_target"), true);
			return;
		}
		READY_AT.put(player.getUUID(), serverTick + cfg.cooldownTicks);
		ACTIVE.add(new Glitch(player, level, player.position(), dest,
			player.getYRot(), player.getXRot(), player.isInvisible()));
	}

	private static boolean isGlitching(ServerPlayer player) {
		for (Glitch glitch : ACTIVE) {
			if (glitch.player == player) {
				return true;
			}
		}
		return false;
	}

	private static void tick() {
		serverTick++;
		Iterator<Glitch> it = ACTIVE.iterator();
		while (it.hasNext()) {
			if (!it.next().step()) {
				it.remove();
			}
		}
		if (serverTick % CLEANUP_INTERVAL == 0) {
			READY_AT.values().removeIf(readyAt -> readyAt <= serverTick);
		}
	}

	/** A short orange burst, used when the body breaks apart and when it re-forms (a few purple accents). */
	private static void burst(ServerLevel level, Vec3 at) {
		PowerFx.palette(level, at.x, at.y, at.z, 16, 0.45);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 8, 0.3, 0.7, 0.3, 0.2);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 6, 0.3, 0.7, 0.3, 0.05);
	}

	/** Small glitch fragments that drift around the body while it is hidden. Only a few, so nothing is cluttered. */
	private static void fragments(ServerLevel level, Vec3 at, int age) {
		if (age % 2 == 0) {
			PowerFx.palette(level, at.x, at.y, at.z, 4, 0.35);
		}
		if (age % 3 == 0) {
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 3, 0.3, 0.8, 0.3, 0.2);
		}
	}

	/** The one ring: a smooth expanding orange circle on the ground, k goes from 0 to 1. */
	private static void ring(ServerLevel level, Vec3 feet, double k) {
		double e = 1.0 - (1.0 - Math.min(1.0, Math.max(0.0, k))) * (1.0 - Math.min(1.0, Math.max(0.0, k)));
		PowerFx.ring(level, feet.x, feet.y + 0.08, feet.z, 0.6 + 2.6 * e, 28, PowerFx.ORANGE, 1.1F);
		if (k < 0.6) {
			PowerFx.ring(level, feet.x, feet.y + 0.08, feet.z, 0.4 + 1.6 * e, 8, PowerFx.PURPLE, 0.8F);
		}
	}

	/** One glitch in progress: the body breaks apart at the origin, appears at the destination and re-forms there. */
	private static final class Glitch {
		private final ServerPlayer player;
		private final ServerLevel level;
		private final Vec3 origin;
		private final Vec3 dest;
		private final float yaw;
		private final float pitch;
		private final boolean wasInvisible;
		private int age;

		Glitch(ServerPlayer player, ServerLevel level, Vec3 origin, Vec3 dest, float yaw, float pitch, boolean wasInvisible) {
			this.player = player;
			this.level = level;
			this.origin = origin;
			this.dest = dest;
			this.yaw = yaw;
			this.pitch = pitch;
			this.wasInvisible = wasInvisible;
		}

		/** Advances the glitch by one tick. Returns false once it is over, or was cancelled. */
		boolean step() {
			if (player.isRemoved()) {
				return false;
			}
			if (!player.isAlive()) {
				player.setInvisible(wasInvisible);
				return false;
			}
			if (age > 0 && age < TELEPORT_TICK && !TridentGate.holds(player)) {
				// the Void Trident was put away before the jump: cancel, the body stays, no cooldown is charged
				player.setInvisible(wasInvisible);
				READY_AT.remove(player.getUUID());
				return false;
			}
			if (age == 0) {
				// the body breaks apart where it stands
				burst(level, origin.add(0, 0.9, 0));
				ring(level, origin, 0.0);
				level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.6F);
				player.setInvisible(true);
			} else if (age < TELEPORT_TICK) {
				fragments(level, player.position().add(0, 0.9, 0), age);
				ring(level, origin, age / (double) REFORM_TICK);
			} else if (age == TELEPORT_TICK) {
				if (!TeleportTargeting.isStandable(level, player, dest.x, dest.y, dest.z)) {
					// the landing spot got blocked during the glitch: the body stays where it was, no cooldown is charged
					player.setInvisible(wasInvisible);
					READY_AT.remove(player.getUUID());
					player.displayClientMessage(Component.translatable("spiderultimate.powers.glitch.no_target"), true);
					return false;
				}
				player.connection.teleport(dest.x, dest.y, dest.z, yaw, pitch);
				player.resetFallDistance();
				fragments(level, dest.add(0, 0.9, 0), age);
				ring(level, dest, 0.0);
			} else if (age < REFORM_TICK) {
				fragments(level, player.position().add(0, 0.9, 0), age);
				ring(level, dest, (age - TELEPORT_TICK) / (double) (REFORM_TICK - TELEPORT_TICK));
			} else {
				// the body re-forms at the destination
				player.setInvisible(wasInvisible);
				burst(level, dest.add(0, 0.9, 0));
				level.playSound(null, dest.x, dest.y, dest.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 1.4F);
				return false;
			}
			age++;
			return true;
		}
	}
}
