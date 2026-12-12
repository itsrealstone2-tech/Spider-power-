package com.spiderultimate.powers;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Block Carry. With the Void Trident in the main hand the player grabs the block he looks at (key U) or summons a
 * Stone block out of thin air (key V). The blocks float in a circle around the player, equally spaced. Each block is
 * a vanilla block display that keeps its own texture and is surrounded by a thin orange outline (the vanilla glow
 * outline with an orange colour, it follows the real block edges). Only a very few small orange particles are used.
 * Key I throws the front block at what he aims at, key O lets all go. When the Void Trident is no longer held in the
 * main hand, every orbiting block is released and flying blocks end.
 * <p>
 * Everything is decided on the server: which block is grabbed and removed, the orbit, the throw, the hit and the
 * damage. The clients only see vanilla block display entities and particles. A grabbed block exists once: it is
 * removed from the world when it becomes an orbiting block and comes back as an item when it is released. A summoned
 * Stone block is only a temporary display: it never becomes an item, so no free items can be made. A thrown block
 * breaks on impact (no item), so nothing can be duplicated.
 */
public final class BlockCarry {
	/** Outline glow colour of the carried blocks: orange. */
	private static final int GLOW = 0xFF8A1E;

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();
	private static long tick;

	private BlockCarry() {
	}

	/** One orbiting block. A summoned block has no item behind it. */
	private static final class Orb {
		final Block block;
		final Display display;
		final boolean summoned;
		double phase;
		Vec3 pos;
		int age;

		Orb(Block block, Display display, Vec3 pos, double phase, boolean summoned) {
			this.block = block;
			this.display = display;
			this.pos = pos;
			this.phase = phase;
			this.summoned = summoned;
		}
	}

	/** The carried blocks of one player. */
	private static final class State {
		final ServerPlayer player;
		final ServerLevel level;
		final List<Orb> orbs = new ArrayList<>();
		double base;
		Vec3 lastPos;
		long grabReady;
		long throwReady;

		State(ServerPlayer player, ServerLevel level) {
			this.player = player;
			this.level = level;
		}
	}

	/** A block that was thrown and is flying. */
	private static final class Flight {
		final ServerPlayer owner;
		final ServerLevel level;
		final Orb orb;
		Vec3 pos;
		Vec3 dir;
		final UUID target;
		double traveled;

		Flight(ServerPlayer owner, ServerLevel level, Orb orb, Vec3 dir, UUID target) {
			this.owner = owner;
			this.level = level;
			this.orb = orb;
			this.pos = orb.pos;
			this.dir = dir;
			this.target = target;
		}
	}

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(PowerPackets.CarryGrab.TYPE, (payload, ctx) -> grab(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(PowerPackets.CarrySummon.TYPE, (payload, ctx) -> summon(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(PowerPackets.CarryThrow.TYPE, (payload, ctx) -> throwBlock(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(PowerPackets.CarryDrop.TYPE, (payload, ctx) -> drop(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(BlockCarry::tickAll);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> releasePlayer(handler.getPlayer()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				releasePlayer(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> releaseEverything());
	}

	private static boolean usable(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && player.level() instanceof ServerLevel;
	}

	/** The state of the player, or null. A state from another dimension is released first. */
	private static State stateIn(ServerPlayer player, ServerLevel level) {
		State st = STATES.get(player.getUUID());
		if (st != null && st.level != level) {
			releaseState(st);
			STATES.remove(player.getUUID());
			return null;
		}
		return st;
	}

	// ---------------------------------------------------------------------------------------------- grab / summon

	private static void grab(ServerPlayer player) {
		if (!usable(player) || TridentGate.deny(player)) {
			return;
		}
		ServerLevel level = (ServerLevel) player.level();
		PowersConfig.Carry cfg = PowersConfig.get().carry;
		State st = stateIn(player, level);
		if (st != null && tick < st.grabReady) {
			return;
		}
		int have = st == null ? 0 : st.orbs.size();
		if (have >= cfg.maxBlocks) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.full"), true);
			return;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(cfg.grabRange)),
			ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.no_block"), true);
			return;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (!grabbable(level, pos, state, cfg) || !player.getAbilities().mayBuild
			|| !level.mayInteract(player, pos)
			|| !PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, null)) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.no_block"), true);
			return;
		}
		Block block = state.getBlock();
		Vec3 center = Vec3.atCenterOf(pos);
		// the outline is always on: it is the orange energy outline of the carried block
		Display display = DisplayEntities.spawnBlock(level, center, BuiltInRegistries.BLOCK.getKey(block).toString(),
			cfg.blockScale, true, GLOW);
		if (display == null) {
			return;
		}
		// the block leaves the world in the same tick in which it becomes an orbiting block
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), center.x, center.y, center.z,
			4, 0.3, 0.3, 0.3, 0.05);
		PowerFx.dust(level, center.x, center.y, center.z, PowerFx.ORANGE, 0.9F, 2, 0.3);
		level.playSound(null, center.x, center.y, center.z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
		if (st == null) {
			st = new State(player, level);
			STATES.put(player.getUUID(), st);
		}
		addOrb(st, new Orb(block, display, center, 0.0, false), cfg);
	}

	/** Instant Stone Block Summon: one Stone block appears at the player and joins the orbit at once. */
	private static void summon(ServerPlayer player) {
		if (!usable(player) || TridentGate.deny(player)) {
			return;
		}
		ServerLevel level = (ServerLevel) player.level();
		PowersConfig.Carry cfg = PowersConfig.get().carry;
		State st = stateIn(player, level);
		if (st != null && tick < st.grabReady) {
			return;
		}
		int have = st == null ? 0 : st.orbs.size();
		if (have >= cfg.maxBlocks) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.full"), true);
			return;
		}
		Vec3 start = player.position().add(0.0, cfg.orbitHeight, 0.0).add(player.getLookAngle().scale(0.8));
		Display display = DisplayEntities.spawnBlock(level, start, "minecraft:stone", cfg.blockScale, true, GLOW);
		if (display == null) {
			return;
		}
		PowerFx.dust(level, start.x, start.y, start.z, PowerFx.ORANGE, 0.9F, 2, 0.3);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.9F);
		if (st == null) {
			st = new State(player, level);
			STATES.put(player.getUUID(), st);
		}
		addOrb(st, new Orb(Blocks.STONE, display, start, 0.0, true), cfg);
	}

	private static void addOrb(State st, Orb orb, PowersConfig.Carry cfg) {
		int n = st.orbs.size() + 1;
		orb.phase = 2.0 * Math.PI * (n - 1) / n;
		st.orbs.add(orb);
		st.grabReady = tick + (orb.summoned ? cfg.summonCooldownTicks : cfg.grabCooldownTicks);
		st.player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.count", n, cfg.maxBlocks), true);
	}

	private static boolean grabbable(ServerLevel level, BlockPos pos, BlockState state, PowersConfig.Carry cfg) {
		if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) {
			return false;
		}
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness < 0.0F || hardness > cfg.maxHardness) {
			return false;
		}
		return state.isCollisionShapeFullBlock(level, pos) && state.getBlock().asItem() != Items.AIR;
	}

	// ---------------------------------------------------------------------------------------------- throw

	private static boolean targetable(Entity e, ServerPlayer owner) {
		return e instanceof LivingEntity && e != owner && e.isAlive() && !e.isSpectator() && e.isPickable()
			&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(owner));
	}

	private static void throwBlock(ServerPlayer player) {
		if (!usable(player) || TridentGate.deny(player)) {
			return;
		}
		ServerLevel level = (ServerLevel) player.level();
		PowersConfig.Carry cfg = PowersConfig.get().carry;
		State st = STATES.get(player.getUUID());
		if (st == null || st.orbs.isEmpty() || st.level != level) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.empty"), true);
			return;
		}
		if (tick < st.throwReady) {
			return;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		// the block that is most in front of the player is the one that flies
		Orb chosen = null;
		double bestDot = -2.0;
		for (Orb orb : st.orbs) {
			Vec3 rel = orb.pos.subtract(eye);
			double len = rel.length();
			double dot = len < 1.0E-4 ? 0.0 : rel.scale(1.0 / len).dot(look);
			if (dot > bestDot) {
				bestDot = dot;
				chosen = orb;
			}
		}
		if (chosen == null) {
			return;
		}
		// what is aimed at: the nearest living thing on the look ray, otherwise the point where the ray ends
		Vec3 end = eye.add(look.scale(cfg.throwRange));
		BlockHitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double limit = blockHit.getType() == HitResult.Type.MISS ? cfg.throwRange : eye.distanceTo(blockHit.getLocation());
		LivingEntity target = null;
		double best = limit;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.5), x -> targetable(x, player))) {
			AABB box = e.getBoundingBox().inflate(0.35);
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
			if (d < best) {
				best = d;
				target = e;
			}
		}
		Vec3 aim = target != null ? target.getBoundingBox().getCenter()
			: (blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation());
		Vec3 dir = aim.subtract(chosen.pos);
		dir = dir.lengthSqr() < 0.25 ? look : dir.normalize();

		st.orbs.remove(chosen);
		st.throwReady = tick + cfg.throwCooldownTicks;
		DisplayEntities.setTeleportDuration(level, chosen.display, 1);
		FLIGHTS.add(new Flight(player, level, chosen, dir, target == null ? null : target.getUUID()));
		level.playSound(null, chosen.pos.x, chosen.pos.y, chosen.pos.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.5F);
		player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.count", st.orbs.size(), cfg.maxBlocks), true);
		// the block starts to move in this very tick, there is no wind-up
		Flight f = FLIGHTS.get(FLIGHTS.size() - 1);
		if (!flightStep(f, cfg)) {
			FLIGHTS.remove(f);
		}
	}

	private static void tickFlights() {
		PowersConfig.Carry cfg = PowersConfig.get().carry;
		Iterator<Flight> it = FLIGHTS.iterator();
		while (it.hasNext()) {
			Flight f = it.next();
			if (!flightStep(f, cfg)) {
				it.remove();
			}
		}
	}

	/** Moves a flying block one tick. Returns false when the flight is over. */
	private static boolean flightStep(Flight f, PowersConfig.Carry cfg) {
		ServerLevel level = f.level;
		if (f.orb.display.isRemoved() || f.owner.isRemoved() || !TridentGate.holds(f.owner)) {
			// the owner is gone or put the Void Trident away: the block does not fly on by itself
			endFlightWithDrop(f);
			return false;
		}
		// gentle homing on the aimed mob
		if (f.target != null && level.getEntity(f.target) instanceof LivingEntity t && t.isAlive()) {
			Vec3 desired = t.getBoundingBox().getCenter().subtract(f.pos);
			if (desired.lengthSqr() > 0.01) {
				Vec3 mix = f.dir.scale(0.7).add(desired.normalize().scale(0.3));
				if (mix.lengthSqr() > 1.0E-6) {
					f.dir = mix.normalize();
				}
			}
		}
		Vec3 from = f.pos;
		Vec3 to = from.add(f.dir.scale(cfg.throwSpeed));
		BlockHitResult blockHit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, f.owner));
		boolean blockStop = blockHit.getType() != HitResult.Type.MISS;
		Vec3 stop = blockStop ? blockHit.getLocation() : to;
		double stopDist = from.distanceTo(stop);
		LivingEntity hitEntity = null;
		double hitDist = stopDist;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, stop).inflate(1.0), x -> targetable(x, f.owner))) {
			AABB box = e.getBoundingBox().inflate(0.3);
			double d;
			if (box.contains(from)) {
				d = 0.0;
			} else {
				Optional<Vec3> clip = box.clip(from, stop);
				if (clip.isEmpty()) {
					continue;
				}
				d = from.distanceTo(clip.get());
			}
			if (d <= hitDist) {
				hitDist = d;
				hitEntity = e;
			}
		}
		if (hitEntity != null) {
			impact(f, hitEntity, from.add(f.dir.scale(hitDist)));
			return false;
		}
		if (blockStop) {
			impact(f, null, stop);
			return false;
		}
		f.pos = to;
		f.traveled += cfg.throwSpeed;
		f.orb.pos = to;
		f.orb.display.setPos(to.x, to.y, to.z);
		trail(level, from, to);
		if (f.traveled > cfg.throwRange) {
			impact(f, null, to);
			return false;
		}
		return true;
	}

	/** A thin orange trail along the last step of a thrown block: two orange/gold dust points per tick. */
	private static void trail(ServerLevel level, Vec3 from, Vec3 to) {
		PowerFx.dust(level, to.x, to.y, to.z, PowerFx.ORANGE, 1.1F, 1, 0.03);
		Vec3 mid = from.add(to.subtract(from).scale(0.5));
		PowerFx.dust(level, mid.x, mid.y, mid.z, PowerFx.GOLD, 0.9F, 1, 0.03);
	}

	/** A short orange burst where a thrown block ends. The block breaks, it does not drop. */
	private static void impact(Flight f, LivingEntity victim, Vec3 at) {
		ServerLevel level = f.level;
		PowersConfig.Carry cfg = PowersConfig.get().carry;
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 5, 0.25, 0.25, 0.25, 0.08);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 5, 0.3, 0.3, 0.3, 0.3);
		PowerFx.dust(level, at.x, at.y, at.z, PowerFx.ORANGE, 1.1F, 3, 0.3);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, f.orb.block.defaultBlockState()),
			at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.15);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.7F);
		if (victim != null) {
			victim.hurtServer(level, level.damageSources().playerAttack(f.owner), (float) cfg.throwDamage);
			Vec3 push = new Vec3(f.dir.x, 0.0, f.dir.z);
			if (push.lengthSqr() > 1.0E-6) {
				push = push.normalize().scale(cfg.throwKnockback);
				victim.setDeltaMovement(victim.getDeltaMovement().add(push.x, 0.25 * Math.min(1.0, cfg.throwKnockback + 0.4), push.z));
				victim.hurtMarked = true;
			}
		}
		f.orb.display.discard();
	}

	/** A flight that has to end early: the display goes away, a real block comes back as an item, a summoned one vanishes. */
	private static void endFlightWithDrop(Flight f) {
		if (!f.orb.display.isRemoved()) {
			f.orb.display.discard();
		}
		if (PowersConfig.get().carry.dropOnRelease && !f.orb.summoned) {
			dropBlock(f.level, f.pos, f.orb.block);
		}
	}

	// ---------------------------------------------------------------------------------------------- drop / release

	private static void drop(ServerPlayer player) {
		if (TridentGate.deny(player)) {
			return;
		}
		State st = STATES.get(player.getUUID());
		if (st == null || st.orbs.isEmpty()) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.empty"), true);
			return;
		}
		releaseState(st);
		STATES.remove(player.getUUID());
		player.displayClientMessage(Component.translatable("spiderultimate.powers.carry.dropped"), true);
	}

	private static void releasePlayer(ServerPlayer player) {
		State st = STATES.remove(player.getUUID());
		if (st != null) {
			releaseState(st);
		}
	}

	private static void releaseEverything() {
		for (State st : new ArrayList<>(STATES.values())) {
			releaseState(st);
		}
		STATES.clear();
		for (Flight f : new ArrayList<>(FLIGHTS)) {
			endFlightWithDrop(f);
		}
		FLIGHTS.clear();
	}

	/** Removes the orbiting blocks. Grabbed blocks turn back into items, summoned Stone just disappears. */
	private static void releaseState(State st) {
		boolean items = PowersConfig.get().carry.dropOnRelease;
		for (Orb orb : st.orbs) {
			if (!orb.display.isRemoved()) {
				orb.display.discard();
			}
			if (items && !orb.summoned) {
				dropBlock(st.level, orb.pos, orb.block);
			}
		}
		st.orbs.clear();
	}

	private static void dropBlock(ServerLevel level, Vec3 at, Block block) {
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(block.asItem()));
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	// ---------------------------------------------------------------------------------------------- tick / orbit

	private static void tickAll(MinecraftServer server) {
		tick++;
		List<UUID> finished = new ArrayList<>();
		for (Map.Entry<UUID, State> entry : STATES.entrySet()) {
			State st = entry.getValue();
			ServerPlayer p = st.player;
			if (p.isRemoved() || !p.isAlive() || p.isSpectator() || p.level() != st.level) {
				releaseState(st);
				finished.add(entry.getKey());
				continue;
			}
			if (!TridentGate.holds(p)) {
				// the Void Trident is not in the main hand any more: the blocks are let go at once
				if (!st.orbs.isEmpty()) {
					releaseState(st);
					p.displayClientMessage(Component.translatable("spiderultimate.powers.carry.dropped"), true);
				}
				finished.add(entry.getKey());
				continue;
			}
			if (st.orbs.isEmpty()) {
				if (tick >= st.grabReady && tick >= st.throwReady) {
					finished.add(entry.getKey());
				}
				continue;
			}
			updateOrbs(st);
		}
		for (UUID id : finished) {
			STATES.remove(id);
		}
		tickFlights();
	}

	private static double wrapPi(double a) {
		a = (a + Math.PI) % (2.0 * Math.PI);
		if (a < 0) {
			a += 2.0 * Math.PI;
		}
		return a - Math.PI;
	}

	private static void updateOrbs(State st) {
		PowersConfig.Carry cfg = PowersConfig.get().carry;
		ServerLevel level = st.level;
		ServerPlayer player = st.player;
		st.base += Math.toRadians(cfg.orbitDegreesPerTick);
		if (st.base > 2.0 * Math.PI) {
			st.base -= 2.0 * Math.PI;
		}
		Vec3 pp = player.position();
		Vec3 delta = st.lastPos == null ? Vec3.ZERO : pp.subtract(st.lastPos);
		st.lastPos = pp;
		Vec3 center = pp.add(0.0, cfg.orbitHeight, 0.0).add(delta.scale(1.5));

		// blocks whose display disappeared (for example killed with a command) come back as items (grabbed ones only)
		Iterator<Orb> gone = st.orbs.iterator();
		while (gone.hasNext()) {
			Orb orb = gone.next();
			if (orb.display.isRemoved()) {
				gone.remove();
				if (cfg.dropOnRelease && !orb.summoned) {
					dropBlock(level, orb.pos, orb.block);
				}
			}
		}
		int n = st.orbs.size();
		for (int i = 0; i < n; i++) {
			Orb orb = st.orbs.get(i);
			// the slots keep an exactly equal spacing; when the count changes the blocks glide to their new slot
			double want = 2.0 * Math.PI * i / n;
			double diff = wrapPi(want - orb.phase);
			orb.phase = Math.abs(diff) < 1.0E-3 ? want : orb.phase + diff * 0.2;
			double a = st.base + orb.phase;
			Vec3 slot = center.add(Math.cos(a) * cfg.orbitRadius,
				Math.sin(tick * 0.07 + i * 1.7) * 0.06,
				Math.sin(a) * cfg.orbitRadius);
			// a new block glides out of the player into its slot within a few ticks
			orb.pos = orb.age < 6 ? orb.pos.add(slot.subtract(orb.pos).scale(0.45)) : slot;
			orb.age++;
			orb.display.setPos(orb.pos.x, orb.pos.y, orb.pos.z);
			// only one tiny orange spark per block every 1.5 seconds
			if ((tick + i * 7) % 30 == 0) {
				PowerFx.dust(level, orb.pos.x, orb.pos.y, orb.pos.z, PowerFx.ORANGE, 0.8F, 1, 0.3);
			}
		}
	}
}
