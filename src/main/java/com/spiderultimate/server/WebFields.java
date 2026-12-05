package com.spiderultimate.server;

import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Web fields left by Rapid Fire: a sphere of web around the impact point. Every living thing inside it (except the
 * shooter) is held by a strong slowness that is refreshed every few ticks while it stays inside, so it wears off
 * shortly after leaving or when the field ends.
 */
public final class WebFields {
	private static final int MAX_FIELDS = 64;
	/** A new shot closer than this (squared) to an older field of the same shooter only refreshes that field. */
	private static final double MERGE_DISTANCE_SQR = 16.0;

	private static final class Field {
		final UUID owner;
		final ResourceKey<Level> dimension;
		final Vec3 center;
		int expire;

		Field(UUID owner, ResourceKey<Level> dimension, Vec3 center, int expire) {
			this.owner = owner;
			this.dimension = dimension;
			this.center = center;
			this.expire = expire;
		}
	}

	private static final List<Field> FIELDS = new ArrayList<>();

	private WebFields() {
	}

	/** Creates a field at the impact point, or refreshes a nearby one of the same shooter. */
	public static void add(ServerLevel level, ServerPlayer owner, Vec3 center, SpiderConfig c) {
		int now = level.getServer().getTickCount();
		int expire = now + c.rapidFieldTicks;
		int owned = 0;
		Field oldest = null;
		for (Field f : FIELDS) {
			if (!f.owner.equals(owner.getUUID())) {
				continue;
			}
			if (f.dimension.equals(level.dimension()) && f.center.distanceToSqr(center) < MERGE_DISTANCE_SQR) {
				f.expire = expire;
				return;
			}
			owned++;
			if (oldest == null || f.expire < oldest.expire) {
				oldest = f;
			}
		}
		if (owned >= c.rapidFieldMax && oldest != null) {
			FIELDS.remove(oldest);
		}
		if (FIELDS.size() >= MAX_FIELDS) {
			FIELDS.remove(0);
		}
		FIELDS.add(new Field(owner.getUUID(), level.dimension(), center, expire));
		outline(level, center, c.rapidFieldRadius);
		level.playSound(null, center.x, center.y, center.z, ModSounds.WEB_HIT, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	/** Three great circles of web dust that show how far the field reaches. */
	private static void outline(ServerLevel level, Vec3 c, double r) {
		final int n = 48;
		for (int i = 0; i < n; i++) {
			double a = i * Math.PI * 2.0 / n;
			double cos = Math.cos(a) * r;
			double sin = Math.sin(a) * r;
			level.sendParticles(ParticleTypes.WHITE_ASH, c.x + cos, c.y, c.z + sin, 1, 0, 0, 0, 0.0);
			level.sendParticles(ParticleTypes.WHITE_ASH, c.x + cos, c.y + sin, c.z, 1, 0, 0, 0, 0.0);
			level.sendParticles(ParticleTypes.WHITE_ASH, c.x, c.y + cos, c.z + sin, 1, 0, 0, 0, 0.0);
		}
	}

	/** Holds everything inside the fields and shimmers on their surface. Called once per server tick. */
	public static void tick(MinecraftServer server, SpiderConfig c) {
		if (FIELDS.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		double r = c.rapidFieldRadius;
		Iterator<Field> it = FIELDS.iterator();
		while (it.hasNext()) {
			Field f = it.next();
			ServerLevel level = server.getLevel(f.dimension);
			if (level == null || now >= f.expire) {
				it.remove();
				continue;
			}
			if (now % 4 != 0) {
				continue;
			}
			AABB box = new AABB(f.center, f.center).inflate(r);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
				le -> le.isAlive() && !le.isSpectator() && !le.getUUID().equals(f.owner))) {
				if (e instanceof ServerPlayer && !c.rapidFieldAffectsPlayers) {
					continue;
				}
				if (e.position().distanceTo(f.center) > r) {
					continue;
				}
				WebEffects.entangle(e, 12, c.rapidSlowAmplifier);
			}
			RandomSource random = level.getRandom();
			for (int i = 0; i < 14; i++) {
				double z = random.nextDouble() * 2.0 - 1.0;
				double a = random.nextDouble() * Math.PI * 2.0;
				double s = Math.sqrt(1.0 - z * z);
				level.sendParticles(ParticleTypes.WHITE_ASH, f.center.x + r * s * Math.cos(a), f.center.y + r * z,
					f.center.z + r * s * Math.sin(a), 1, 0, 0, 0, 0.0);
			}
		}
	}

	/** Server shutdown or world change. */
	public static void clear() {
		FIELDS.clear();
	}
}
