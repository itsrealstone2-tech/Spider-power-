package com.spiderultimate.server;

import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Web Combo: a chain of web-charged strikes on one target. The first hit lands after a short wind-up, the hits are
 * ten ticks apart (a mob ignores a second hit that comes sooner), the last one is stronger, knocks the target back
 * and webs it up. The owner lunges at the target on the client; the server only does the damage.
 */
public final class ComboEffects {
	public static final int FIRST_HIT = 6;
	public static final int HIT_INTERVAL = 10;
	private static final int TAIL = 8;

	private ComboEffects() {
	}

	/** How long the combat pose lasts, in ticks. */
	public static int duration(SpiderConfig c) {
		return FIRST_HIT + HIT_INTERVAL * (Math.max(1, c.comboHits) - 1) + TAIL;
	}

	/** The living thing the combo goes for: nearest to the point the client aimed at, else the one in front. */
	public static LivingEntity findTarget(ServerPlayer p, ServerLevel level, SpiderConfig c, Vec3 look, Vec3 aim) {
		Vec3 eye = p.getEyePosition();
		Vec3 dir = look.lengthSqr() > 1.0E-6 ? look.normalize() : p.getLookAngle();
		boolean hasAim = aim.lengthSqr() > 1.0E-6;
		double reach = c.comboRange + 2.0;
		LivingEntity best = null;
		double bestScore = -1.0E9;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach),
			le -> le != p && le.isAlive() && !le.isSpectator())) {
			if (e instanceof ServerPlayer && !c.pullPlayers) {
				continue;
			}
			Vec3 center = e.getBoundingBox().getCenter();
			Vec3 to = center.subtract(eye);
			double dist = to.length();
			if (dist > reach || dist < 0.3 || !p.hasLineOfSight(e)) {
				continue;
			}
			double score;
			if (hasAim) {
				double off = center.distanceTo(aim);
				if (off > 3.0) {
					continue;
				}
				score = -off;
			} else {
				double dot = to.scale(1.0 / dist).dot(dir);
				if (dot < 0.5) {
					continue;
				}
				score = dot * 2.0 - dist * 0.02;
			}
			if (score > bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	/** Starts a combo. Returns false when there is nothing to hit. */
	public static boolean start(ServerPlayer p, ServerLevel level, PlayerData d, SpiderConfig c, Vec3 look, Vec3 aim) {
		LivingEntity target = findTarget(p, level, c, look, aim);
		if (target == null) {
			return false;
		}
		d.comboTargetId = target.getId();
		d.comboStartTick = level.getServer().getTickCount();
		d.comboHitsDone = 0;
		d.cooldowns[PlayerData.CD_COMBO] = duration(c);
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), ModSounds.WEB_SWING, SoundSource.PLAYERS, 1.0F, 1.5F);
		return true;
	}

	/** One server tick of a running combo. Returns true when the combo has to end early (target gone or too far). */
	public static boolean tick(ServerPlayer p, ServerLevel level, PlayerData d, SpiderConfig c, int now) {
		if (d.comboHitsDone >= c.comboHits) {
			return false;
		}
		int due = FIRST_HIT + d.comboHitsDone * HIT_INTERVAL;
		if (now - d.comboStartTick < due) {
			return false;
		}
		Entity e = level.getEntity(d.comboTargetId);
		if (!(e instanceof LivingEntity target) || !target.isAlive() || target.distanceTo(p) > c.comboRange + 4.0F) {
			return true;
		}
		boolean last = d.comboHitsDone == c.comboHits - 1;
		float damage = (float) (c.comboDamage * (last ? 1.8 : 1.0));
		target.hurtServer(level, level.damageSources().playerAttack(p), damage);
		Vec3 away = target.position().subtract(p.position());
		Vec3 flat = new Vec3(away.x, 0.0, away.z);
		flat = flat.lengthSqr() > 1.0E-6 ? flat.normalize() : Vec3.ZERO;
		double kb = last ? 0.9 : 0.25;
		target.setDeltaMovement(target.getDeltaMovement().add(flat.x * kb, last ? 0.35 : 0.1, flat.z * kb));
		target.hurtMarked = true;
		if (last) {
			WebEffects.entangle(target, 60, 3);
		}
		Vec3 at = target.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, last ? 18 : 8, 0.3, 0.4, 0.3, 0.25);
		WebEffects.burst(level, at, last ? 16 : 6, 0.3);
		float pitch = last ? 0.8F : 1.2F + 0.1F * d.comboHitsDone;
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, pitch);
		level.playSound(null, at.x, at.y, at.z, ModSounds.WEB_HIT, SoundSource.PLAYERS, 0.8F, pitch);
		d.comboHitsDone++;
		return false;
	}
}
