package com.spiderultimate.powers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Settings of the powers, in config/spiderultimate_powers.json. The server reads them. Keys are set in the Controls menu. */
public final class PowersConfig {
	private static final Logger LOGGER = LoggerFactory.getLogger("spiderultimate.powers");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("spiderultimate_powers.json");
	private static final int CURRENT_VERSION = 2;
	private static PowersConfig instance = new PowersConfig();

	/** Version of the settings file. An older file gets the faster Block Carry values once. */
	public int configVersion = CURRENT_VERSION;
	public Glitch glitch = new Glitch();
	public Carry carry = new Carry();
	public VoidCfg voidTrident = new VoidCfg();
	public RopeCfg rope = new RopeCfg();

	/** Glitch Teleport. */
	public static final class Glitch {
		/** Longest distance, in blocks, that the glitch can reach. */
		public double rangeBlocks = 24.0;
		/** Cooldown after a glitch, in ticks (20 ticks = 1 second). */
		public int cooldownTicks = 40;
	}

	/** Block Carry, Stone Summon and Block Throw. */
	public static final class Carry {
		public int maxBlocks = 8;
		public double grabRange = 6.0;
		public int grabCooldownTicks = 4;
		/** Delay between two throws; 2 ticks = one tenth of a second. */
		public int throwCooldownTicks = 2;
		/** Delay between two stone summons. */
		public int summonCooldownTicks = 2;
		public double orbitRadius = 1.8;
		public double orbitHeight = 1.0;
		public double orbitDegreesPerTick = 4.5;
		/** Edge length of an orbiting block, in blocks. */
		public double blockScale = 0.5;
		/** Speed of a thrown block, in blocks per tick. */
		public double throwSpeed = 2.8;
		public double throwRange = 48.0;
		public double throwDamage = 7.0;
		public double throwKnockback = 0.6;
		/** Blocks harder than this (obsidian is 50) cannot be grabbed. */
		public double maxHardness = 50.0;
		/** When grabbed blocks are released (key, trident put away, death, leaving) they drop as items. Summoned stone never drops. */
		public boolean dropOnRelease = true;
		/** Glowing outline around the orbiting blocks (orange). */
		public boolean blueOutline = true;
	}

	/** Void Trident and its Black Hole. */
	public static final class VoidCfg {
		/** Time before the trident can be thrown again after it came back. */
		public int cooldownTicks = 300;
		public double throwRange = 48.0;
		public double throwSpeed = 2.2;
		/** Radius of the Void area in blocks (8 to 9 as designed). */
		public double radius = 8.5;
		/** Exactly 10 seconds. */
		public int durationTicks = 200;
		public double pullSpeed = 0.30;
		/** Mobs this far outside the area are already pulled in. */
		public double pullRangeExtra = 3.0;
		public double absorbDistance = 1.4;
		public double absorbDamage = 1000.0;
		public double collapseDamage = 8.0;
		public double collapseKnockback = 1.6;
		public boolean affectPlayers = false;
		public boolean affectBosses = false;
	}

	/** Rope Capture: an orange energy rope from the trident that lifts and binds one enemy. */
	public static final class RopeCfg {
		public double range = 24.0;
		/** Speed of the rope tip, in blocks per tick. */
		public double speed = 3.0;
		/** How long the target stays bound, in ticks (80 = 4 seconds). */
		public int holdTicks = 80;
		/** How far above its start the target is lifted. */
		public double liftHeight = 3.0;
		public int cooldownTicks = 200;
		public boolean affectPlayers = false;
		public boolean affectBosses = false;
	}

	public static PowersConfig get() {
		return instance;
	}

	public static void load() {
		boolean old = false;
		try {
			if (Files.exists(FILE)) {
				PowersConfig read = GSON.fromJson(Files.readString(FILE), PowersConfig.class);
				instance = read != null ? read : new PowersConfig();
				old = read != null && read.configVersion < CURRENT_VERSION;
			}
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read {}, using default settings", FILE, e);
			instance = new PowersConfig();
		}
		if (instance.glitch == null) {
			instance.glitch = new Glitch();
		}
		if (instance.carry == null) {
			instance.carry = new Carry();
		}
		if (instance.voidTrident == null) {
			instance.voidTrident = new VoidCfg();
		}
		if (instance.rope == null) {
			instance.rope = new RopeCfg();
		}
		if (old) {
			Carry fresh = new Carry();
			instance.carry.grabCooldownTicks = fresh.grabCooldownTicks;
			instance.carry.throwCooldownTicks = fresh.throwCooldownTicks;
			instance.carry.throwSpeed = fresh.throwSpeed;
		}
		instance.configVersion = CURRENT_VERSION;
		Glitch g = instance.glitch;
		g.rangeBlocks = clamp(g.rangeBlocks, 4.0, 64.0);
		g.cooldownTicks = (int) clamp(g.cooldownTicks, 0, 1200);
		Carry c = instance.carry;
		c.maxBlocks = (int) clamp(c.maxBlocks, 1, 16);
		c.grabRange = clamp(c.grabRange, 2.0, 16.0);
		c.grabCooldownTicks = (int) clamp(c.grabCooldownTicks, 0, 200);
		c.throwCooldownTicks = (int) clamp(c.throwCooldownTicks, 0, 200);
		c.summonCooldownTicks = (int) clamp(c.summonCooldownTicks, 0, 200);
		c.orbitRadius = clamp(c.orbitRadius, 0.8, 4.0);
		c.orbitHeight = clamp(c.orbitHeight, 0.0, 2.0);
		c.orbitDegreesPerTick = clamp(c.orbitDegreesPerTick, 0.5, 15.0);
		c.blockScale = clamp(c.blockScale, 0.2, 1.0);
		c.throwSpeed = clamp(c.throwSpeed, 0.5, 5.0);
		c.throwRange = clamp(c.throwRange, 8.0, 96.0);
		c.throwDamage = clamp(c.throwDamage, 0.0, 100.0);
		c.throwKnockback = clamp(c.throwKnockback, 0.0, 4.0);
		c.maxHardness = clamp(c.maxHardness, 0.0, 100.0);
		VoidCfg v = instance.voidTrident;
		v.cooldownTicks = (int) clamp(v.cooldownTicks, 0, 6000);
		v.throwRange = clamp(v.throwRange, 8.0, 96.0);
		v.throwSpeed = clamp(v.throwSpeed, 0.5, 5.0);
		v.radius = clamp(v.radius, 3.0, 16.0);
		v.durationTicks = (int) clamp(v.durationTicks, 20, 1200);
		v.pullSpeed = clamp(v.pullSpeed, 0.05, 1.5);
		v.pullRangeExtra = clamp(v.pullRangeExtra, 0.0, 12.0);
		v.absorbDistance = clamp(v.absorbDistance, 0.5, 4.0);
		v.absorbDamage = clamp(v.absorbDamage, 1.0, 100000.0);
		v.collapseDamage = clamp(v.collapseDamage, 0.0, 200.0);
		v.collapseKnockback = clamp(v.collapseKnockback, 0.0, 6.0);
		RopeCfg r = instance.rope;
		r.range = clamp(r.range, 4.0, 64.0);
		r.speed = clamp(r.speed, 0.5, 8.0);
		// the binding always ends: at most 10 seconds
		r.holdTicks = (int) clamp(r.holdTicks, 10, 200);
		r.liftHeight = clamp(r.liftHeight, 0.0, 8.0);
		r.cooldownTicks = (int) clamp(r.cooldownTicks, 0, 6000);
		save();
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(instance));
		} catch (IOException e) {
			LOGGER.warn("Could not write {}", FILE, e);
		}
	}
}
