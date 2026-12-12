package com.spiderultimate.powers;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rope Capture, the fourth power of the Void Trident. With the trident in the main hand the player launches an orange
 * energy rope at the enemy he looks at. The server picks the target and runs the whole effect: the rope reaches the
 * target, the target is lifted and held in the air for a short time and then released. The rope itself is only drawn
 * by the clients (see the client class RopeRender), from the trident to the target, so it cannot break or flicker.
 * The binding ends at once when the trident is not held any more, when the owner dies or leaves, or when the target
 * dies or leaves. It can never last longer than the configured (and clamped) time.
 */
public final class RopeCapture {
	private static final int MAX_EXTEND_TICKS = 20;

	private enum Phase {
		EXTEND, HOLD
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	private static final Map<UUID, Long> READY_AT = new HashMap<>();
	private static long tick;
	private static int nextId = 1;

	private RopeCapture() {
	}

	private static final class Session {
		final ServerPlayer owner;
		final ServerLevel level;
		final LivingEntity target;
		final int id;
		final int extendTicks;
		final int holdTicks;
		final Set<UUID> notified = new HashSet<>();
		Phase phase = Phase.EXTEND;
		int age;
		int total;
		double startY;

		Session(ServerPlayer owner, ServerLevel level, LivingEntity target, int id, int extendTicks, int holdTicks) {
			this.owner = owner;
			this.level = level;
			this.target = target;
			this.id = id;
			this.extendTicks = extendTicks;
			this.holdTicks = holdTicks;
		}
	}

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(PowerPackets.RopeRequest.TYPE, (payload, ctx) -> request(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(RopeCapture::tickAll);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> abortFor(handler.getPlayer()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				abortFor(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> abortAll());
	}

	private static boolean affected(LivingEntity e, ServerPlayer owner, PowersConfig.RopeCfg cfg) {
		if (e == owner || !e.isAlive() || e.isSpectator() || !e.isPickable()) {
			return false;
		}
		if (e instanceof Player && !cfg.affectPlayers) {
			return false;
		}
		if (e instanceof TamableAnimal pet && pet.isOwnedBy(owner)) {
			return false;
		}
		return cfg.affectBosses || e.getMaxHealth() < 150.0F;
	}

	// ---------------------------------------------------------------------------------------------- request

	private static void request(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (TridentGate.deny(player)) {
			return;
		}
		UUID id = player.getUUID();
		if (SESSIONS.containsKey(id)) {
			return;
		}
		if (tick < READY_AT.getOrDefault(id, 0L)) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.rope.cooldown"), true);
			return;
		}
		PowersConfig.RopeCfg cfg = PowersConfig.get().rope;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Vec3 end = eye.add(look.scale(cfg.range));
		BlockHitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double limit = blockHit.getType() == HitResult.Type.MISS ? cfg.range : eye.distanceTo(blockHit.getLocation());
		LivingEntity best = null;
		double bestDist = limit;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.5), x -> affected(x, player, cfg))) {
			AABB box = e.getBoundingBox().inflate(0.4);
			double d;
			if (box.contains(eye)) {
				d = 0.0;
			} else {
				Optional<Vec3> clip = box.clip(eye, end);
				if (clip.isEmpty()) {
					continue;
				}
				d = eye.distanceTo(clip.get());
			}
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		if (best == null) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.rope.no_target"), true);
			return;
		}
		int extend = (int) Math.ceil(Math.max(1.0, bestDist / cfg.speed));
		extend = Math.max(1, Math.min(extend, MAX_EXTEND_TICKS));
		Session s = new Session(player, level, best, nextId++, extend, cfg.holdTicks);
		SESSIONS.put(id, s);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.6F);
		notifyNearby(s);
	}

	// ---------------------------------------------------------------------------------------------- tick

	private static void tickAll(MinecraftServer server) {
		tick++;
		for (Session s : new ArrayList<>(SESSIONS.values())) {
			if (!step(s)) {
				SESSIONS.remove(s.owner.getUUID());
			}
		}
		if (tick % 1200 == 0) {
			READY_AT.values().removeIf(readyAt -> readyAt <= tick);
		}
	}

	/** Advances one rope by one tick. Returns false when it is over. */
	private static boolean step(Session s) {
		ServerPlayer o = s.owner;
		LivingEntity t = s.target;
		if (o.isRemoved() || !o.isAlive() || o.level() != s.level || !TridentGate.holds(o)
			|| t.isRemoved() || !t.isAlive() || t.level() != s.level) {
			finish(s);
			return false;
		}
		PowersConfig.RopeCfg cfg = PowersConfig.get().rope;
		s.age++;
		s.total++;
		if (s.total % 20 == 0) {
			notifyNearby(s);
		}
		if (s.phase == Phase.EXTEND) {
			if (s.age >= s.extendTicks) {
				s.phase = Phase.HOLD;
				s.age = 0;
				s.startY = t.getY();
				Vec3 at = t.position().add(0.0, t.getBbHeight() * 0.5, 0.0);
				PowerFx.palette(s.level, at.x, at.y, at.z, 12, 0.4);
				s.level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1.6F);
			}
			return true;
		}
		hold(s, cfg);
		if (s.age >= s.holdTicks) {
			finish(s);
			return false;
		}
		return true;
	}

	/** Lifts the target and keeps it hanging in the air: it cannot walk away and does not fall. */
	private static void hold(Session s, PowersConfig.RopeCfg cfg) {
		LivingEntity t = s.target;
		double want = s.startY + cfg.liftHeight;
		double dy = want - t.getY();
		// 0.08 compensates the gravity of the next tick, so the target hangs still once it has reached the height
		double vy = Math.max(-0.3, Math.min(0.45, dy * 0.35)) + 0.08;
		t.setDeltaMovement(0.0, vy, 0.0);
		t.resetFallDistance();
		if (t instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		if (t instanceof Player) {
			t.hurtMarked = true;
		}
		if (s.age % 10 == 0) {
			Vec3 at = t.position().add(0.0, t.getBbHeight() * 0.5, 0.0);
			PowerFx.dust(s.level, at.x, at.y, at.z, PowerFx.ORANGE, 0.9F, 3, 0.35);
		}
	}

	// ---------------------------------------------------------------------------------------------- sync

	/** Sends the rope to every nearby player that does not have it yet (also players who come closer later). */
	private static void notifyNearby(Session s) {
		for (ServerPlayer p : s.level.players()) {
			if (s.notified.contains(p.getUUID()) || p.distanceToSqr(s.owner) > 96.0 * 96.0) {
				continue;
			}
			if (ServerPlayNetworking.canSend(p, PowerPackets.RopeStart.TYPE)) {
				ServerPlayNetworking.send(p, new PowerPackets.RopeStart(s.id, s.owner.getId(), s.target.getId(),
					s.extendTicks, s.holdTicks, s.total));
				s.notified.add(p.getUUID());
			}
		}
	}

	private static void broadcastStop(Session s) {
		for (ServerPlayer p : s.level.players()) {
			if (s.notified.contains(p.getUUID()) && ServerPlayNetworking.canSend(p, PowerPackets.RopeStop.TYPE)) {
				ServerPlayNetworking.send(p, new PowerPackets.RopeStop(s.id));
			}
		}
	}

	// ---------------------------------------------------------------------------------------------- end

	/** Releases the target, tells the clients and starts the cooldown. Safe to call once per session. */
	private static void finish(Session s) {
		PowersConfig.RopeCfg cfg = PowersConfig.get().rope;
		READY_AT.put(s.owner.getUUID(), tick + cfg.cooldownTicks);
		broadcastStop(s);
		if (!s.target.isRemoved()) {
			// the target falls from at most the lift height: no fall damage from the rope itself
			s.target.resetFallDistance();
		}
	}

	private static void abortFor(ServerPlayer player) {
		Session s = SESSIONS.remove(player.getUUID());
		if (s != null) {
			finish(s);
		}
	}

	private static void abortAll() {
		for (Session s : new ArrayList<>(SESSIONS.values())) {
			finish(s);
		}
		SESSIONS.clear();
	}
}
