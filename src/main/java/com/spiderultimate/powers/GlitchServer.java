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
 * Server side of Glitch Teleport. The server decides whether a glitch happens (only with the Void Trident in the main
 * hand), where it lands and when the cooldown ends. The client only asks. The body is hidden with the vanilla
 * invisibility flag and blue-purple glitch fragments drift where it was, so every nearby player sees it break up. The
 * effect is made of world particles around the body only: there is no screen overlay and nothing on the first-person
 * camera or hands of the teleporting player.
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

	/** A blue-purple burst, used when the body breaks apart and when it re-forms. */
	private static void burst(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 24, 0.3, 0.7, 0.3, 0.2);
		level.sendParticles(ParticleTypes.ENCHANT, at.x, at.y, at.z, 24, 0.5, 0.9, 0.5, 0.5);
		PowerFx.palette(level, at.x, at.y, at.z, 30, 0.45);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 14, 0.4, 0.8, 0.4, 0.4);
	}

	/** Small glitch fragments that keep drifting around the body while it is hidden. */
	private static void fragments(ServerLevel level, Vec3 at, int age) {
		PowerFx.palette(level, at.x, at.y, at.z, 6, 0.35);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 4, 0.3, 0.8, 0.3, 0.3);
		if (age % 2 == 0) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 2, 0.3, 0.8, 0.3, 0.2);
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
				level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.6F);
				player.setInvisible(true);
			} else if (age < TELEPORT_TICK) {
				fragments(level, player.position().add(0, 0.9, 0), age);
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
			} else if (age < REFORM_TICK) {
				fragments(level, player.position().add(0, 0.9, 0), age);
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
