package com.spiderultimate.powers;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Works out where a glitch lands: the exact point the player is looking at, moved down (or up) onto a standable floor.
 * Only world queries are used, so the same world always gives the same answer.
 */
public final class TeleportTargeting {
	/** Half the width of a player, as in vanilla. */
	private static final double HALF_WIDTH = 0.3;
	/** The height of a standing player, as in vanilla. */
	private static final double HEIGHT = 1.8;
	/** How far the search goes down when the look point is in the air. */
	private static final int MAX_DROP = 32;
	/** Stops the body this far in front of the surface that was looked at, so it never lands inside that block. */
	private static final double SURFACE_MARGIN = 0.6;

	private TeleportTargeting() {
	}

	/**
	 * Returns the feet position of the landing spot, or null when there is no safe spot in range.
	 * The horizontal position stays on the point that was looked at. Only the height is snapped to a floor.
	 */
	public static Vec3 find(Level level, Entity self, Vec3 eye, Vec3 look, double range) {
		Vec3 end = eye.add(look.scale(range));
		BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, self));
		boolean missed = hit.getType() == HitResult.Type.MISS;
		Vec3 aim = missed ? end : hit.getLocation().subtract(look.scale(SURFACE_MARGIN));
		int top = Mth.floor(aim.y) + 1;
		for (int feetY = top; feetY >= top - MAX_DROP; feetY--) {
			if (isStandable(level, self, aim.x, feetY, aim.z)) {
				return new Vec3(aim.x, feetY, aim.z);
			}
		}
		return null;
	}

	/** True when a player with its feet at (x, feetY, z) fits there and stands on something solid. */
	public static boolean isStandable(Level level, Entity self, double x, double feetY, double z) {
		BlockPos below = BlockPos.containing(x, feetY - 0.5, z);
		if (level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
			return false;
		}
		AABB body = new AABB(x - HALF_WIDTH, feetY, z - HALF_WIDTH, x + HALF_WIDTH, feetY + HEIGHT, z + HALF_WIDTH);
		if (!level.noCollision(self, body)) {
			return false;
		}
		return level.getFluidState(BlockPos.containing(x, feetY + 0.1, z)).isEmpty()
			&& level.getFluidState(BlockPos.containing(x, feetY + 1.5, z)).isEmpty();
	}
}
