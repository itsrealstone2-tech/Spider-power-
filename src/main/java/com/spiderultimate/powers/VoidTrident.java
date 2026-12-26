package com.spiderultimate.powers;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Void Trident and its Void area, all decided on the server.
 * <p>
 * Throw (right click with the Void Trident in the main hand): the trident leaves the player's hand (the item is taken
 * from the hand, exactly one exists at any time) and flies to the point that was aimed at (a mob or a block), then
 * drops straight down to the ground if that point was not on the ground. While it flies it is one single 3D item
 * display, head up and leaning a little forward into the flight; there is no second model. It lands at a fixed
 * centre. From the moment it lands the Void area is active for exactly {@code durationTicks} server ticks (200 = 10
 * seconds). During that time every affected mob inside the radius (plus a small range outside it) is pulled to the
 * centre, cannot walk out, and is absorbed when it reaches the centre. The caster is never affected. Then the area
 * collapses with an outward ring, and the trident flies back to the caster (or drops as an item if the caster is
 * gone). The ground circle itself is drawn on the clients; the server only uses a few orange particles.
 */
public final class VoidTrident {
	/** Glow colour of the flying trident: orange. */
	private static final int GLOW = 0xFF7A10;
	private static final double SCALE = 1.5;
	/** Distance from the middle of the model to its top tip, in blocks (11.25 model units at scale 1.5). */
	private static final double TIP = 1.055;
	/** Height of the middle of the hovering trident above the ground. */
	private static final double HOVER = 1.3;
	private static final int MAX_ABSORBS_PER_TICK = 6;

	private enum Phase {
		FLIGHT, ACTIVE, RETURN
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	private static final Map<UUID, Long> READY_AT = new HashMap<>();
	private static long tick;
	private static int nextId = 1;

	private VoidTrident() {
	}

	private static final class Session {
		final ServerPlayer owner;
		final ServerLevel level;
		final ItemStack stack;
		final int id;
		final Display plane;
		final List<Vec3> path = new ArrayList<>();
		final Set<UUID> captured = new HashSet<>();
		final Set<UUID> notified = new HashSet<>();
		Phase phase = Phase.FLIGHT;
		int seg = 1;
		Vec3 tip;
		Vec3 dir;
		Vec3 pos;
		Vec3 center;
		long endTick;
		int age;
		/** Slow turn of the trident around its own length, in radians (grows while it flies and hovers). */
		float spin;

		Session(ServerPlayer owner, ServerLevel level, ItemStack stack, int id, Display plane) {
			this.owner = owner;
			this.level = level;
			this.stack = stack;
			this.id = id;
			this.plane = plane;
		}
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(VoidTrident::tickAll);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> abortFor(handler.getPlayer()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				abortFor(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> abortAll());
	}

	// ---------------------------------------------------------------------------------------------- throw

	/** Returns true when the trident was thrown. Only works with the Void Trident in the main hand. */
	public static boolean tryThrow(ServerPlayer player, InteractionHand hand) {
		if (!player.isAlive() || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		if (hand != InteractionHand.MAIN_HAND || TridentGate.deny(player)) {
			return false;
		}
		UUID id = player.getUUID();
		if (SESSIONS.containsKey(id)) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.void.active"), true);
			return false;
		}
		if (tick < READY_AT.getOrDefault(id, 0L)) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.void.cooldown"), true);
			return false;
		}
		PowersConfig.VoidCfg cfg = PowersConfig.get().voidTrident;
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Vec3 start = eye.add(look.scale(0.8)).add(0.0, -0.3, 0.0);
		Vec3 end = eye.add(look.scale(cfg.throwRange));
		BlockHitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		boolean hitBlock = blockHit.getType() != HitResult.Type.MISS;
		Vec3 impact = end;
		double limit = cfg.throwRange;
		if (hitBlock) {
			Direction face = blockHit.getDirection();
			impact = blockHit.getLocation().add(face.getStepX() * 0.05, face.getStepY() * 0.05, face.getStepZ() * 0.05);
			limit = eye.distanceTo(blockHit.getLocation());
		}
		// a mob on the look ray in front of that point is the aim
		double best = limit;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.5),
			x -> x != player && x.isAlive() && !x.isSpectator() && x.isPickable())) {
			AABB box = e.getBoundingBox().inflate(0.3);
			Optional<Vec3> clip = box.clip(eye, end);
			if (clip.isPresent()) {
				double d = eye.distanceTo(clip.get());
				if (d < best) {
					best = d;
					impact = clip.get();
				}
			}
		}
		Vec3 ground = findGround(level, impact);
		if (ground == null) {
			player.displayClientMessage(Component.translatable("spiderultimate.powers.void.no_target"), true);
			return false;
		}
		List<Vec3> path = new ArrayList<>();
		path.add(start);
		if (impact.y - ground.y > 0.4) {
			path.add(impact);
			path.add(ground);
		} else {
			path.add(ground);
		}
		Vec3 dir = path.get(1).subtract(start);
		dir = dir.lengthSqr() < 1.0E-6 ? look : dir.normalize();
		Vec3 middle = start.subtract(tipDir(dir).scale(TIP));
		Display plane = spawnModel(level, middle, dir);
		if (plane == null) {
			return false;
		}
		// the trident leaves the hand: exactly one exists from now on, it comes back at the end
		ItemStack held = player.getItemInHand(hand);
		ItemStack thrown = held.copyWithCount(1);
		held.shrink(1);
		Session s = new Session(player, level, thrown, nextId++, plane);
		s.path.addAll(path);
		s.tip = start;
		s.dir = dir;
		s.pos = middle;
		s.center = ground;
		SESSIONS.put(id, s);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1.7F);
		return true;
	}

	/** The top of the first solid block below (or at) the point, or null when there is no ground within 24 blocks. */
	private static Vec3 findGround(ServerLevel level, Vec3 p) {
		BlockPos base = BlockPos.containing(p);
		for (int i = 0; i <= 24; i++) {
			BlockPos bp = base.below(i);
			BlockState st = level.getBlockState(bp);
			VoxelShape shape = st.getCollisionShape(level, bp);
			if (!shape.isEmpty()) {
				double top = bp.getY() + shape.max(Direction.Axis.Y);
				if (top <= p.y + 0.6) {
					return new Vec3(p.x, top, p.z);
				}
			}
		}
		return null;
	}

	// ---------------------------------------------------------------------------------------------- visuals of the trident

	/**
	 * Where the head of the trident points while it moves: up, leaning 30 degrees into the horizontal direction of
	 * the flight. Straight up when there is no horizontal movement. This keeps the head up and the shaft down and
	 * changes smoothly, the head never tumbles.
	 */
	private static Vec3 tipDir(Vec3 dir) {
		Vec3 h = new Vec3(dir.x, 0.0, dir.z);
		if (h.lengthSqr() < 1.0E-4) {
			return new Vec3(0.0, 1.0, 0.0);
		}
		Vec3 n = h.normalize();
		return new Vec3(n.x * 0.5, 0.866, n.z * 0.5);
	}

	/**
	 * SNBT transformation that turns the model (authored with its head to the upper right) so that its head points
	 * along tipDir, turned by {@code spin} radians around its own length.
	 */
	private static String orientation(Vec3 dir, float spin) {
		Vector3f from = new Vector3f(1.0F, 1.0F, 0.0F).normalize();
		Vec3 t = tipDir(dir);
		Vector3f to = new Vector3f((float) t.x, (float) t.y, (float) t.z).normalize();
		Quaternionf q = new Quaternionf().rotationTo(from, to);
		// a little roll so the broad side of the prongs is not edge-on for the thrower
		q = new Quaternionf().fromAxisAngleRad(to, 0.7F + spin).mul(q);
		return DisplayEntities.transform(SCALE, q.x, q.y, q.z, q.w, 0.0, 0.0, 0.0);
	}

	/** The single 3D item display of the flying trident. */
	private static Display spawnModel(ServerLevel level, Vec3 at, Vec3 dir) {
		return DisplayEntities.spawn(level, "item_display", at,
			"item:{id:\"heropowers:void_trident\",count:1},item_display:\"none\"",
			orientation(dir, 0.0F), true, GLOW, 1);
	}

	/** Turns the display to the current direction and spin; the client glides there over {@code ticks} ticks. */
	private static void reorient(Session s, int ticks) {
		DisplayEntities.run(s.level, "data merge entity " + s.plane.getUUID() + " {" + orientation(s.dir, s.spin)
			+ ",start_interpolation:0,interpolation_duration:" + ticks + "}");
	}

	private static void place(Session s, Vec3 middle) {
		s.pos = middle;
		s.plane.setPos(middle.x, middle.y, middle.z);
	}

	private static void discardPlanes(Session s) {
		if (!s.plane.isRemoved()) {
			s.plane.discard();
		}
	}

	// ---------------------------------------------------------------------------------------------- tick

	private static void tickAll(MinecraftServer server) {
		tick++;
		PowersConfig.VoidCfg cfg = PowersConfig.get().voidTrident;
		for (Session s : new ArrayList<>(SESSIONS.values())) {
			boolean keep = step(s, cfg);
			if (!keep) {
				SESSIONS.remove(s.owner.getUUID());
			}
		}
		if (tick % 1200 == 0) {
			READY_AT.values().removeIf(readyAt -> readyAt <= tick);
		}
	}

	/** Advances one session by one tick. Returns false when it is over. */
	private static boolean step(Session s, PowersConfig.VoidCfg cfg) {
		if (s.plane.isRemoved() || s.owner.isRemoved() || !s.owner.isAlive()) {
			abort(s);
			return false;
		}
		switch (s.phase) {
			case FLIGHT -> flightStep(s, cfg);
			case ACTIVE -> {
				activeStep(s, cfg);
			}
			case RETURN -> {
				return returnStep(s, cfg);
			}
		}
		return true;
	}

	/**
	 * A thin glowing trail, two dust points per tick: orange at the front and purple behind it, gold in between on
	 * every second tick, and a cyan spark now and then.
	 */
	private static void trail(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 mid = from.add(to.subtract(from).scale(0.5));
		if ((tick & 1L) == 0L) {
			PowerFx.dust(level, to.x, to.y, to.z, PowerFx.ORANGE, 1.2F, 1, 0.04);
			PowerFx.dust(level, mid.x, mid.y, mid.z, PowerFx.PURPLE, 0.9F, 1, 0.05);
		} else {
			PowerFx.dust(level, to.x, to.y, to.z, PowerFx.GOLD, 1.0F, 1, 0.04);
			PowerFx.dust(level, mid.x, mid.y, mid.z, PowerFx.ORANGE, 1.0F, 1, 0.05);
		}
		if (tick % 8L == 0L) {
			PowerFx.dust(level, to.x, to.y, to.z, PowerFx.CYAN, 0.8F, 1, 0.12);
		}
	}

	private static void flightStep(Session s, PowersConfig.VoidCfg cfg) {
		Vec3 goal = s.path.get(s.seg);
		Vec3 delta = goal.subtract(s.tip);
		double d = delta.length();
		boolean arrived = d <= cfg.throwSpeed;
		Vec3 next = arrived ? goal : s.tip.add(delta.scale(cfg.throwSpeed / d));
		trail(s.level, s.tip, next);
		s.tip = next;
		place(s, next.subtract(tipDir(s.dir).scale(TIP)));
		// a slow turn around its own length while it flies (the client glides between the updates)
		s.age++;
		if (s.age % 2 == 0) {
			s.spin += 0.2F;
			reorient(s, 2);
		}
		if (arrived) {
			s.seg++;
			if (s.seg >= s.path.size()) {
				land(s, cfg);
			} else {
				Vec3 turn = s.path.get(s.seg).subtract(s.tip);
				if (turn.lengthSqr() > 1.0E-6) {
					s.dir = turn.normalize();
					reorient(s, 4);
				}
			}
		}
	}

	// ---------------------------------------------------------------------------------------------- the Void area

	private static void land(Session s, PowersConfig.VoidCfg cfg) {
		s.phase = Phase.ACTIVE;
		s.age = 0;
		s.endTick = tick + cfg.durationTicks;
		Vec3 c = s.center;
		// no horizontal part: the head points straight up while the trident hovers over the centre
		s.dir = new Vec3(0.0, -1.0, 0.0);
		reorient(s, 5);
		DisplayEntities.setTeleportDuration(s.level, s.plane, 3);
		place(s, c.add(0.0, HOVER, 0.0));
		ServerLevel level = s.level;
		// the ground circle and the shockwave are drawn on the clients; a few points and two sounds are enough here
		PowerFx.palette(level, c.x, c.y + 0.4, c.z, 6, 0.6);
		PowerFx.ring(level, c.x, c.y + 0.15, c.z, 1.6, 12, PowerFx.ORANGE, 1.0F);
		PowerFx.ring(level, c.x, c.y + 0.15, c.z, 2.6, 10, PowerFx.PURPLE, 0.9F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.6F, 0.4F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2F, 0.6F);
		notifyNearby(s, cfg);
	}

	/** Sends the zone to every nearby player that does not have it yet (also covers players who come closer later). */
	private static void notifyNearby(Session s, PowersConfig.VoidCfg cfg) {
		Vec3 c = s.center;
		int remaining = (int) Math.max(1L, s.endTick - tick);
		for (ServerPlayer p : s.level.players()) {
			if (s.notified.contains(p.getUUID()) || p.distanceToSqr(c.x, c.y, c.z) > 128.0 * 128.0) {
				continue;
			}
			if (ServerPlayNetworking.canSend(p, PowerPackets.VoidZone.TYPE)) {
				ServerPlayNetworking.send(p, new PowerPackets.VoidZone(s.id, c.x, c.y, c.z, (float) cfg.radius, remaining, s.age));
				s.notified.add(p.getUUID());
			}
		}
	}

	private static void broadcastStop(Session s) {
		for (ServerPlayer p : s.level.players()) {
			if (s.notified.contains(p.getUUID()) && ServerPlayNetworking.canSend(p, PowerPackets.VoidZoneStop.TYPE)) {
				ServerPlayNetworking.send(p, new PowerPackets.VoidZoneStop(s.id));
			}
		}
	}

	private static boolean affected(LivingEntity e, ServerPlayer owner, PowersConfig.VoidCfg cfg) {
		if (e == owner || !e.isAlive() || e.isSpectator()) {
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

	private static void activeStep(Session s, PowersConfig.VoidCfg cfg) {
		s.age++;
		ServerLevel level = s.level;
		Vec3 c = s.center;
		// the trident hovers above the centre and bobs gently
		place(s, c.add(0.0, HOVER + Math.sin(s.age * 0.12) * 0.1, 0.0));
		// the trident turns slowly around its own length, smooth because the client glides between the updates
		if (s.age % 4 == 0) {
			s.spin += 0.16F;
			reorient(s, 4);
		}
		if (s.age % 10 == 0) {
			level.sendParticles(ParticleTypes.FLAME, c.x, c.y + HOVER, c.z, 1, 0.15, 0.4, 0.15, 0.01);
			notifyNearby(s, cfg);
		}
		pullAndAbsorb(s, cfg);
		if (tick >= s.endTick) {
			collapse(s, cfg);
			s.phase = Phase.RETURN;
			s.age = 0;
			DisplayEntities.setTeleportDuration(s.level, s.plane, 1);
		}
	}

	private static void pullAndAbsorb(Session s, PowersConfig.VoidCfg cfg) {
		ServerLevel level = s.level;
		Vec3 c = s.center;
		double reach = cfg.radius + cfg.pullRangeExtra;
		AABB box = new AABB(c.x - reach, c.y - 3.0, c.z - reach, c.x + reach, c.y + 7.0, c.z + reach);
		int absorbed = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> affected(x, s.owner, cfg))) {
			Vec3 pos = e.position();
			double dx = c.x - pos.x;
			double dz = c.z - pos.z;
			double dist = Math.sqrt(dx * dx + dz * dz);
			if (dist > reach) {
				continue;
			}
			if (dist <= cfg.radius) {
				s.captured.add(e.getUUID());
			}
			boolean caught = s.captured.contains(e.getUUID());
			if (dist <= cfg.absorbDistance && Math.abs(pos.y - c.y) <= 2.5) {
				if (absorbed < MAX_ABSORBS_PER_TICK) {
					absorbed++;
					absorb(s, e, cfg);
				}
				continue;
			}
			double nx = dx / Math.max(dist, 0.01);
			double nz = dz / Math.max(dist, 0.01);
			double strength = cfg.pullSpeed * (caught ? 1.0 : 0.7) * (0.7 + 0.6 * (1.0 - Math.min(1.0, dist / reach)));
			Vec3 v = e.getDeltaMovement();
			// pull to the centre with a little sideways swirl, the old velocity fades out
			double vx = v.x * 0.35 + nx * strength - nz * strength * 0.25;
			double vz = v.z * 0.35 + nz * strength + nx * strength * 0.25;
			double vy = v.y;
			if (pos.y > c.y + 3.0 && !e.onGround()) {
				vy -= 0.04;
			}
			e.setDeltaMovement(vx, vy, vz);
			e.resetFallDistance();
			if (e instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			if (e instanceof Player) {
				e.hurtMarked = true;
			}
			// a caught mob that still got out (teleporting, a knockback) is put back inside
			if (caught && dist > cfg.radius + 2.0) {
				double k = (cfg.radius - 1.0) / dist;
				e.setPos(c.x - dx * k, pos.y, c.z - dz * k);
			}
		}
		s.captured.removeIf(uuid -> !(level.getEntity(uuid) instanceof LivingEntity le) || !le.isAlive());
	}

	private static void absorb(Session s, LivingEntity e, PowersConfig.VoidCfg cfg) {
		ServerLevel level = s.level;
		Vec3 at = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0);
		level.sendParticles(ParticleTypes.PORTAL, at.x, at.y, at.z, 5, 0.3, 0.5, 0.3, 0.6);
		PowerFx.palette(level, at.x, at.y, at.z, 3, 0.35);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.7F, 0.5F);
		e.hurtServer(level, level.damageSources().playerAttack(s.owner), (float) cfg.absorbDamage);
		s.captured.remove(e.getUUID());
	}

	/** The Void area collapses: damage and a push to everything in range (the visible ring is drawn on the clients). */
	private static void collapse(Session s, PowersConfig.VoidCfg cfg) {
		ServerLevel level = s.level;
		Vec3 c = s.center;
		PowerFx.palette(level, c.x, c.y + 1.0, c.z, 8, 1.0);
		PowerFx.ring(level, c.x, c.y + 0.15, c.z, 3.0, 14, PowerFx.PURPLE, 1.0F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 2.0F, 0.3F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.5F, 0.5F);
		double reach = cfg.radius + cfg.pullRangeExtra;
		AABB box = new AABB(c.x - reach, c.y - 3.0, c.z - reach, c.x + reach, c.y + 7.0, c.z + reach);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> affected(x, s.owner, cfg))) {
			Vec3 out = new Vec3(e.getX() - c.x, 0.0, e.getZ() - c.z);
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
			e.hurtServer(level, level.damageSources().playerAttack(s.owner), (float) cfg.collapseDamage);
			e.setDeltaMovement(out.x * cfg.collapseKnockback, 0.5, out.z * cfg.collapseKnockback);
			if (e instanceof Player) {
				e.hurtMarked = true;
			}
		}
		s.captured.clear();
	}

	// ---------------------------------------------------------------------------------------------- return

	private static boolean returnStep(Session s, PowersConfig.VoidCfg cfg) {
		s.age++;
		ServerPlayer o = s.owner;
		if (o.level() != s.level || s.age > 120) {
			finish(s, false);
			return false;
		}
		Vec3 goal = o.position().add(0.0, 1.0, 0.0);
		Vec3 d = goal.subtract(s.pos);
		double dist = d.length();
		if (dist <= 1.3) {
			finish(s, true);
			return false;
		}
		double speed = Math.min(2.4, 0.5 + s.age * 0.15);
		Vec3 next = s.pos.add(d.scale(Math.min(1.0, speed / dist)));
		trail(s.level, s.pos, next);
		if (s.age % 4 == 1) {
			s.dir = d.scale(1.0 / dist);
			s.spin += 0.25F;
			reorient(s, 4);
		}
		place(s, next);
		return true;
	}

	/** The trident is done: it goes back into the caster's inventory, or drops where it is (then it can be picked up). */
	private static void finish(Session s, boolean deliver) {
		PowersConfig.VoidCfg cfg = PowersConfig.get().voidTrident;
		discardPlanes(s);
		ServerPlayer o = s.owner;
		READY_AT.put(o.getUUID(), tick + cfg.cooldownTicks);
		boolean ownerOk = !o.isRemoved() && o.isAlive() && o.level() == s.level;
		if (deliver && ownerOk) {
			if (!o.getInventory().add(s.stack)) {
				dropStack(s.level, o.position(), s.stack);
			}
			if (cfg.cooldownTicks > 0) {
				o.getCooldowns().addCooldown(new ItemStack(PowerItems.VOID_TRIDENT), cfg.cooldownTicks);
			}
			s.level.playSound(null, o.getX(), o.getY(), o.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7F, 1.8F);
		} else {
			dropStack(s.level, s.pos, s.stack);
		}
	}

	private static void dropStack(ServerLevel level, Vec3 at, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
		item.setDefaultPickUpDelay();
		item.setUnlimitedLifetime();
		level.addFreshEntity(item);
	}

	/** Ends a session early (death, leaving the game, a removed display). Nothing is lost: the item is given back or dropped. */
	private static void abort(Session s) {
		if (s.phase == Phase.ACTIVE) {
			broadcastStop(s);
		}
		finish(s, true);
	}

	private static void abortFor(ServerPlayer player) {
		Session s = SESSIONS.remove(player.getUUID());
		if (s != null) {
			abort(s);
		}
	}

	private static void abortAll() {
		for (Session s : new ArrayList<>(SESSIONS.values())) {
			abort(s);
		}
		SESSIONS.clear();
	}
}
