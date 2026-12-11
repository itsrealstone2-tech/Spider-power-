package com.spiderultimate.powers;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Spawns the vanilla block_display / item_display entities that carry the visuals of the powers (orbiting blocks,
 * the flying Void Trident). They are created with the vanilla summon command, which fills their data the same way
 * the game does. Every display is tagged. Displays that are left over from an earlier run (crash, stop while
 * blocks were orbiting) carry an old session tag and are removed when they load, so nothing piles up.
 */
public final class DisplayEntities {
	public static final String TAG = "sup_power";
	private static final String SESSION = "sup_s" + Long.toString(System.nanoTime() & 0xFFFFFFFFFFL, 36);
	private static final List<Entity> ORPHANS = new ArrayList<>();

	private DisplayEntities() {
	}

	public static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof Display) {
				Set<String> tags = entity.getTags();
				if (tags.contains(TAG) && !tags.contains(SESSION)) {
					ORPHANS.add(entity);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!ORPHANS.isEmpty()) {
				for (Entity orphan : ORPHANS) {
					orphan.discard();
				}
				ORPHANS.clear();
			}
		});
	}

	/** Runs one command as the server (no chat output). */
	public static void run(ServerLevel level, String command) {
		MinecraftServer server = level.getServer();
		CommandSourceStack source = server.createCommandSourceStack().withLevel(level).withSuppressedOutput();
		server.getCommands().performPrefixedCommand(source, command);
	}

	private static String f(double v) {
		return String.format(Locale.ROOT, "%.5f", v) + "f";
	}

	/** A transformation that scales by {@code scale} around the entity position (so the entity position is the centre). */
	public static String centered(double scale) {
		return transform(scale, 0, 0, 0, 1, -scale / 2, -scale / 2, -scale / 2);
	}

	/** SNBT of a display transformation: uniform scale, left rotation quaternion (x, y, z, w) and translation. */
	public static String transform(double scale, double qx, double qy, double qz, double qw, double tx, double ty, double tz) {
		return "transformation:{left_rotation:[" + f(qx) + "," + f(qy) + "," + f(qz) + "," + f(qw) + "],"
			+ "right_rotation:[0.0f,0.0f,0.0f,1.0f],"
			+ "translation:[" + f(tx) + "," + f(ty) + "," + f(tz) + "],"
			+ "scale:[" + f(scale) + "," + f(scale) + "," + f(scale) + "]}";
	}

	/**
	 * Spawns a display of the given type ("block_display" or "item_display") and returns it, or null when it
	 * could not be created. payload is the type specific SNBT (block_state or item), transformation comes from
	 * {@link #transform}.
	 */
	public static Display spawn(ServerLevel level, String type, Vec3 at, String payload, String transformation,
		boolean glow, int glowColor, int teleportDuration) {
		UUID id = UUID.randomUUID();
		long m = id.getMostSignificantBits();
		long l = id.getLeastSignificantBits();
		StringBuilder nbt = new StringBuilder("{");
		nbt.append("UUID:[I;").append((int) (m >> 32)).append(',').append((int) m).append(',')
			.append((int) (l >> 32)).append(',').append((int) l).append("],");
		nbt.append("Tags:[\"").append(TAG).append("\",\"").append(SESSION).append("\"],");
		nbt.append("teleport_duration:").append(teleportDuration).append(",brightness:{block:15,sky:15},view_range:2.0f,");
		if (glow) {
			nbt.append("Glowing:1b,glow_color_override:").append(glowColor).append(',');
		}
		nbt.append(payload).append(',').append(transformation).append('}');
		String command = String.format(Locale.ROOT, "summon minecraft:%s %.4f %.4f %.4f %s", type, at.x, at.y, at.z, nbt);
		run(level, command);
		Entity spawned = level.getEntity(id);
		return spawned instanceof Display display ? display : null;
	}

	/** Spawns a block display showing the given block, scaled to {@code scale} blocks, centred on {@code at}. */
	public static Display spawnBlock(ServerLevel level, Vec3 at, String blockId, double scale, boolean glow, int glowColor) {
		return spawn(level, "block_display", at, "block_state:{Name:\"" + blockId + "\"}", centered(scale),
			glow, glowColor, 3);
	}

	/** Changes how many ticks the display takes to glide to a new position (1 = follows tightly, 3 = smoother). */
	public static void setTeleportDuration(ServerLevel level, Display display, int ticks) {
		run(level, "data merge entity " + display.getUUID() + " {teleport_duration:" + ticks + "}");
	}
}
