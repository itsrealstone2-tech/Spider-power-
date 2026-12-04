package com.spiderultimate.server;

import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Server side effects of Spider Jump, Web Slam and Web Tornado. */
public final class AbilityEffects {
	private AbilityEffects() {
	}

	/** Dust and a thud where the player leaves the ground. */
	public static void jumpBurst(ServerLevel level, ServerPlayer p) {
		Vec3 at = p.position();
		for (int i = 0; i < 14; i++) {
			double a = i * Math.PI * 2.0 / 14.0;
			level.sendParticles(ParticleTypes.POOF, at.x + Math.cos(a) * 0.4, at.y + 0.1, at.z + Math.sin(a) * 0.4,
				0, Math.cos(a), 0.05, Math.sin(a), 0.12);
		}
		level.playSound(null, at.x, at.y, at.z, ModSounds.WEB_LAND, SoundSource.PLAYERS, 0.8F, 1.6F);
	}

	/**
	 * The shockwave of Web Slam: everything alive around the landing spot is hurt, thrown away from the centre
	 * and slowed down by web. Players are only affected when player pulling is allowed in the config.
	 */
	public static void slamImpact(ServerLevel level, ServerPlayer p, SpiderConfig c) {
		Vec3 at = p.position();
		double r = c.slamRadius;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r, 2.0, r),
			le -> le != p && le.isAlive())) {
			if (e instanceof ServerPlayer && !c.pullPlayers) {
				continue;
			}
			Vec3 away = e.position().subtract(at);
			double horizontal = Math.sqrt(away.x * away.x + away.z * away.z);
			if (horizontal > r) {
				continue;
			}
			double k = 1.0 - horizontal / r;
			double dx = horizontal > 1.0E-3 ? away.x / horizontal : 0.0;
			double dz = horizontal > 1.0E-3 ? away.z / horizontal : 0.0;
			e.hurtServer(level, level.damageSources().playerAttack(p), (float) (c.slamDamage * (0.4 + 0.6 * k)));
			e.setDeltaMovement(e.getDeltaMovement().add(dx * 0.9 * k, 0.45 + 0.3 * k, dz * 0.9 * k));
			e.hurtMarked = true;
			WebEffects.entangle(e, 60, 3);
		}
		for (int ring = 1; ring <= 3; ring++) {
			double rr = r * ring / 3.0;
			int n = 14 + ring * 8;
			for (int i = 0; i < n; i++) {
				double a = i * Math.PI * 2.0 / n;
				level.sendParticles(ParticleTypes.POOF, at.x + Math.cos(a) * rr, at.y + 0.1, at.z + Math.sin(a) * rr,
					0, Math.cos(a), 0.08, Math.sin(a), 0.25);
			}
		}
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.2, at.z, 1, 0, 0, 0, 0);
		WebEffects.burst(level, at.add(0, 0.3, 0), 50, r * 0.35);
		level.playSound(null, at.x, at.y, at.z, ModSounds.WEB_LAND, SoundSource.PLAYERS, 1.3F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.6F, 1.3F);
	}

	/**
	 * One tick of the web tornado: mobs in range are carried around the player in a ring, held at a fixed distance,
	 * lifted a little, webbed and hurt every ten ticks. A spiral of web dust shows it.
	 */
	public static void tornadoTick(ServerLevel level, ServerPlayer p, SpiderConfig c, int ticksLeft) {
		Vec3 center = p.position();
		double r = c.tornadoRadius;
		boolean pulse = ticksLeft % 10 == 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r, 3.0, r),
			le -> le != p && le.isAlive())) {
			if (e instanceof ServerPlayer && !c.pullPlayers) {
				continue;
			}
			Vec3 off = e.position().subtract(center);
			double h = Math.sqrt(off.x * off.x + off.z * off.z);
			if (h > r) {
				continue;
			}
			Vec3 radial = h > 1.0E-3 ? new Vec3(off.x / h, 0, off.z / h) : new Vec3(1, 0, 0);
			Vec3 tangent = new Vec3(-radial.z, 0, radial.x);
			double hold = 2.2;
			double inward = Math.max(-0.15, Math.min(0.25, (h - hold) * 0.12));
			double lift = off.y < 2.5 ? 0.14 : 0.0;
			Vec3 target = tangent.scale(0.5).add(radial.scale(-inward)).add(0, lift, 0);
			e.setDeltaMovement(e.getDeltaMovement().scale(0.6).add(target.scale(0.4)));
			e.hurtMarked = true;
			e.fallDistance = 0.0;
			if (pulse) {
				WebEffects.entangle(e, 40, 2);
				e.hurtServer(level, level.damageSources().playerAttack(p), (float) c.tornadoDamage);
			}
		}
		double t = (c.tornadoDurationTicks - ticksLeft) * 0.55;
		for (int k = 0; k < 10; k++) {
			double hh = k * 0.34;
			double ang = t + hh * 1.9 + (k % 2) * Math.PI;
			double rad = 0.5 + hh * 0.45;
			level.sendParticles(k % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.WHITE_ASH,
				center.x + Math.cos(ang) * rad, center.y + hh, center.z + Math.sin(ang) * rad, 1, 0, 0, 0, 0.0);
		}
		if (ticksLeft % 12 == 0) {
			level.playSound(null, center.x, center.y + 1.0, center.z, ModSounds.WEB_SWING, SoundSource.PLAYERS, 0.8F, 0.7F + (ticksLeft % 24 == 0 ? 0.2F : 0.0F));
		}
	}
}
