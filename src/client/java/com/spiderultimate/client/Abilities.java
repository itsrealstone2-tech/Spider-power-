package com.spiderultimate.client;

import com.spiderultimate.common.Ability;
import com.spiderultimate.common.MotionMode;
import com.spiderultimate.common.SpiderGear;
import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.net.ModPackets;
import com.spiderultimate.physics.V3;
import com.spiderultimate.server.ComboEffects;
import com.spiderultimate.server.PlayerData;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Special abilities (selected with B, used with V). The server validates cost and cooldown again. */
public final class Abilities {
	private Abilities() {
	}

	private static void toast(String key) {
		ClientState.toast(Component.translatable(key).getString());
	}

	/** The living thing in front of the player that the combo goes for, or null. */
	private static LivingEntity comboTarget(Minecraft mc, LocalPlayer p, SpiderConfig c) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		double reach = c.comboRange + 2.0;
		LivingEntity best = null;
		double bestScore = -1.0E9;
		for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach),
			le -> le != p && le.isAlive() && !le.isSpectator() && !(le instanceof Player && !c.pullPlayers))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double dist = to.length();
			if (dist > reach || dist < 0.3) {
				continue;
			}
			double dot = to.scale(1.0 / dist).dot(look);
			if (dot < 0.5) {
				continue;
			}
			double score = dot * 2.0 - dist * 0.02;
			if (score > bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	/** A short dash at the target: only when the player stands or runs normally (the mod's own movement is left alone). */
	private static void lunge(LocalPlayer p, Vec3 center) {
		if (MotionController.mode() != MotionMode.NONE) {
			return;
		}
		Vec3 flat = new Vec3(center.x - p.getX(), 0.0, center.z - p.getZ());
		double dist = flat.length();
		if (dist < 1.8) {
			return;
		}
		Vec3 dir = flat.scale(1.0 / dist);
		double speed = Mth.clamp((dist - 1.0) * 0.2, 0.25, 0.9);
		Vec3 cur = p.getDeltaMovement();
		p.setDeltaMovement(dir.x * speed, p.onGround() ? 0.22 : cur.y, dir.z * speed);
	}

	public static void use(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || !p.isAlive() || p.isSpectator()) {
			return;
		}
		SpiderConfig c = SpiderConfig.get();
		if (!SpiderGear.hasGear(p)) {
			toast("spiderultimate.msg.no_gear");
			return;
		}
		Ability a = ClientState.ability;
		SpiderConfig.AbilityCfg cfg = a.cfg(c);
		if (!cfg.enabled) {
			toast("spiderultimate.msg.disabled");
			return;
		}
		int cd = PlayerData.CD_ABILITY + a.ordinal();
		if (ClientState.cooldowns[cd] > 0) {
			toast("spiderultimate.msg.cooldown");
			return;
		}
		boolean free = p.isCreative() && c.creativeInfiniteEnergy;
		if (!free && ClientState.energy < cfg.energyCost) {
			toast("spiderultimate.msg.no_energy");
			return;
		}
		if ((a == Ability.SLOW_MOTION) && !mc.hasSingleplayerServer()) {
			toast("spiderultimate.msg.slow_motion_sp");
			return;
		}

		Vec3 look = p.getLookAngle();
		Vec3 aim = Vec3.ZERO;
		boolean ok;
		switch (a) {
			case SWING_BOOST -> ok = MotionController.boost(mc, 1.3, Math.max(c.maxSwingSpeed * 1.3, 1.0));
			case QUICK_ZIP -> {
				V3 pt = WebShooter.quickZip(mc);
				ok = pt != null;
				if (ok) {
					aim = ClientUtil.vec(pt);
				}
			}
			case AIR_TRICK -> {
				ok = MotionController.airborneControlled() || !p.onGround();
				if (ok) {
					MotionController.startTrick(14);
				}
			}
			case WEB_SHIELD -> {
				ClientState.cooldowns[PlayerData.CD_SHIELD] = c.shieldDurationTicks;
				ok = true;
			}
			case WALL_LAUNCH -> ok = MotionController.wallLaunch(mc, 1.5);
			case SPIDER_JUMP -> ok = MotionController.spiderJump(mc, 0.95 * c.spiderJumpStrength);
			case WEB_SLAM -> ok = MotionController.slam(mc, 2.0);
			case WEB_TORNADO -> {
				ClientState.cooldowns[PlayerData.CD_TORNADO] = c.tornadoDurationTicks;
				ok = true;
			}
			case WEB_COMBO -> {
				LivingEntity target = comboTarget(mc, p, c);
				if (target == null) {
					toast("spiderultimate.msg.no_target");
					return;
				}
				aim = target.getBoundingBox().getCenter();
				lunge(p, aim);
				ClientState.cooldowns[PlayerData.CD_COMBO] = ComboEffects.duration(c);
				ok = true;
			}
			default -> ok = true;
		}
		if (!ok) {
			toast("spiderultimate.msg.not_now");
			return;
		}
		if (!free) {
			ClientState.energy -= (float) cfg.energyCost;
		}
		ClientState.cooldowns[cd] = cfg.cooldownTicks;
		if (ClientState.serverHasMod) {
			ClientPlayNetworking.send(new ModPackets.AbilityUse(a.ordinal(), look.x, look.y, look.z, aim.x, aim.y, aim.z));
		}
	}
}
