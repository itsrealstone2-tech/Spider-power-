package com.spiderultimate.client.render;

/**
 * Arm maths of the humanoid player model, without Minecraft types.
 *
 * <p>Conventions (checked against the vanilla bow pose, where {@code rightArm.xRot = -PI/2 + head.xRot} and
 * {@code rightArm.yRot = head.yRot}): an arm with xRot = 0 hangs down; xRot = -PI/2 points forward; xRot = -PI points
 * straight up; a positive yRot swings the arm to the player's right. The arm is the child of the body, so the world
 * direction depends on the body yaw (degrees, Minecraft convention: 0 faces +Z, 90 faces -X).
 */
public final class ArmMath {
	private ArmMath() {
	}

	/**
	 * Rotation that makes an arm point along the world direction (dx, dy, dz): {@code out[0]} = xRot, {@code out[1]} = yRot.
	 * The direction does not have to be normalised.
	 */
	public static void aim(double bodyYawDeg, double dx, double dy, double dz, float[] out) {
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0E-6) {
			out[0] = 0.0F;
			out[1] = 0.0F;
			return;
		}
		dx /= len;
		dy /= len;
		dz /= len;
		double yaw = Math.toRadians(bodyYawDeg);
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double rx = -fz;
		double rz = fx;
		double forward = dx * fx + dz * fz;
		double right = dx * rx + dz * rz;
		double pitch = -Math.asin(Math.max(-1.0, Math.min(1.0, dy))); // positive = pointing down
		double rel = Math.abs(forward) < 1.0E-6 && Math.abs(right) < 1.0E-6 ? 0.0 : Math.atan2(right, forward);
		out[0] = (float) (-Math.PI / 2.0 + pitch);
		out[1] = (float) rel;
	}

	/** The world direction an arm points in for the given rotation (zRot = 0). Inverse of {@link #aim}. */
	public static void direction(double bodyYawDeg, double xRot, double yRot, double[] out) {
		double pitch = xRot + Math.PI / 2.0;
		double upC = -Math.sin(pitch);
		double fwdC = Math.cos(pitch) * Math.cos(yRot);
		double rightC = Math.cos(pitch) * Math.sin(yRot);
		double yaw = Math.toRadians(bodyYawDeg);
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double rx = -fz;
		double rz = fx;
		out[0] = fx * fwdC + rx * rightC;
		out[1] = upC;
		out[2] = fz * fwdC + rz * rightC;
	}
}
