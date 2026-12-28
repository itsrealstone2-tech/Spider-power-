package com.spiderultimate.powers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.powers.PowerItems;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * The hero cape. The picture (CapeTexture, 16 x 30 texels, cut out of the reference cape texture) is drawn as one small
 * coloured quad per texel on a chain of five spring-driven segments, so the cape really moves: it leans back when the
 * player runs or falls, swings sideways when he strafes or turns, flutters a little in a light breeze and hangs
 * still when he stands. It needs no model, no texture slot and no change to the player renderer, so it also shows in
 * the Replay Mod and does not conflict with other cape mods.
 * <p>
 * It is worn by every player who holds the Void Trident, and stays on for one minute after the trident left the hand
 * (it leaves the hand while it is thrown). The local player does not see it from the first-person camera. Everything is
 * client side; the server knows nothing about it.
 */
public final class HeroCape {
	private static final int ROWS = CapeTexture.H;
	private static final int COLS = CapeTexture.W;
	private static final int BONES = 5;
	private static final int ROWS_PER_BONE = ROWS / BONES;
	/** edge length of one texel in blocks: the cape is about 0.74 wide and 1.38 long */
	private static final double TEXEL = 0.046;
	private static final int KEEP_TICKS = 1200;
	private static final double MAX_DISTANCE = 48.0;
	private static final int MAX_CAPES = 24;

	private static final PowerQuadBatch BATCH = new PowerQuadBatch();
	private static final Map<Integer, State> STATES = new HashMap<>();
	private static long ticks;

	private HeroCape() {
	}

	/** The motion of one cape: bone angles (backwards lean and sideways swing) and their speeds, now and one tick ago. */
	private static final class State {
		final double[] pitch = new double[BONES];
		final double[] pitchSpeed = new double[BONES];
		final double[] roll = new double[BONES];
		final double[] rollSpeed = new double[BONES];
		final double[] prevPitch = new double[BONES];
		final double[] prevRoll = new double[BONES];
		long lastHeld = Long.MIN_VALUE / 2;
		boolean seen;
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(HeroCape::tick);
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(HeroCape::render);
	}

	public static void clear() {
		STATES.clear();
	}

	// ------------------------------------------------------------------ motion

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.isPaused()) {
			return;
		}
		ticks++;
		for (State s : STATES.values()) {
			s.seen = false;
		}
		for (Player p : mc.level.players()) {
			State s = STATES.get(p.getId());
			boolean holding = p.getMainHandItem().is(PowerItems.VOID_TRIDENT);
			if (s == null) {
				if (!holding) {
					continue;
				}
				s = new State();
				STATES.put(p.getId(), s);
			}
			s.seen = true;
			if (holding) {
				s.lastHeld = ticks;
			}
			step(s, p);
		}
		Iterator<State> it = STATES.values().iterator();
		while (it.hasNext()) {
			State s = it.next();
			if (!s.seen || ticks - s.lastHeld > KEEP_TICKS) {
				it.remove();
			}
		}
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static void step(State s, Player p) {
		System.arraycopy(s.pitch, 0, s.prevPitch, 0, BONES);
		System.arraycopy(s.roll, 0, s.prevRoll, 0, BONES);
		double yaw = Math.toRadians(p.yBodyRot);
		double vx = p.getX() - p.xo;
		double vy = p.getY() - p.yo;
		double vz = p.getZ() - p.zo;
		// the player looks along (-sin, cos); his right hand is on (-cos, -sin)
		double forward = vx * -Math.sin(yaw) + vz * Math.cos(yaw);
		double sideways = vx * -Math.cos(yaw) + vz * -Math.sin(yaw);
		double turn = Mth.wrapDegrees(p.yBodyRot - p.yBodyRotO);

		double pitchTarget = 0.10 + clamp(forward * 2.2, -0.2, 0.9) + clamp(-vy * 1.3, 0.0, 0.7);
		if (p.isCrouching()) {
			pitchTarget += 0.30;
		}
		double rollTarget = clamp(-sideways * 3.0 - turn * 0.025, -0.8, 0.8);

		double t = ticks;
		for (int i = 0; i < BONES; i++) {
			double frac = (i + 1.0) / BONES;
			double pt = i == 0 ? pitchTarget * 0.55 : s.pitch[i - 1] + 0.02 + 0.12 * pitchTarget;
			pt += Math.sin(t * 0.12 + i * 0.8) * 0.03 * (0.4 + frac);
			s.pitchSpeed[i] += 0.22 * (pt - s.pitch[i]) - 0.35 * s.pitchSpeed[i];
			s.pitch[i] = clamp(s.pitch[i] + s.pitchSpeed[i], 0.02, 1.45);

			double rt = i == 0 ? rollTarget * 0.4 : s.roll[i - 1] * 0.9 + rollTarget * 0.15;
			rt += Math.sin(t * 0.09 + i * 0.9) * 0.025 * frac;
			s.rollSpeed[i] += 0.22 * (rt - s.roll[i]) - 0.35 * s.rollSpeed[i];
			s.roll[i] = clamp(s.roll[i] + s.rollSpeed[i], -0.9, 0.9);
		}
	}

	// ------------------------------------------------------------------ drawing

	private static void render(WorldRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || STATES.isEmpty()) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		PoseStack ms = ctx.matrices();
		Vec3 cam = ctx.worldState().cameraRenderState.pos;
		ms.pushPose();
		ms.translate(-cam.x, -cam.y, -cam.z);
		Matrix4fc m = ms.last().pose();
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		int drawn = 0;
		Set<Integer> done = new HashSet<>();
		for (Player p : mc.level.players()) {
			State s = STATES.get(p.getId());
			if (s == null || !done.add(p.getId())) {
				continue;
			}
			if (p.isSpectator() || p.isInvisible() || p.isSleeping() || p.isFallFlying() || p.isSwimming() || !p.isAlive()) {
				continue;
			}
			if (p == mc.player && firstPerson) {
				continue;
			}
			if (p.distanceToSqr(cam) > MAX_DISTANCE * MAX_DISTANCE || drawn >= MAX_CAPES) {
				continue;
			}
			drawCape(mc, m, p, s, partial);
			drawn++;
		}
		ms.popPose();
		BATCH.flush(mc);
	}

	private static double lerp(double a, double b, double k) {
		return a + (b - a) * k;
	}

	private static void drawCape(Minecraft mc, Matrix4fc m, Player p, State s, float partial) {
		double ox = lerp(p.xo, p.getX(), partial);
		double oy = lerp(p.yo, p.getY(), partial);
		double oz = lerp(p.zo, p.getZ(), partial);
		double yaw = Math.toRadians(lerp(p.yBodyRotO, p.yBodyRot, partial));
		// the player's right and back directions on the ground plane
		double rx = -Math.cos(yaw);
		double rz = -Math.sin(yaw);
		double bx = Math.sin(yaw);
		double bz = -Math.cos(yaw);

		boolean crouch = p.isCrouching();
		double top = crouch ? 1.22 : 1.47;
		double back = crouch ? 0.22 : 0.16;

		// light at the chest, so the cape is dark in a cave and bright in the sun
		BlockPos pos = new BlockPos((int) Math.floor(ox), (int) Math.floor(oy + 1.2), (int) Math.floor(oz));
		double light = 0.30 + 0.70 * (mc.level.getMaxLocalRawBrightness(pos) / 15.0);

		// local positions (right, up, back) of the row borders along the bending chain
		double[] nr = new double[ROWS + 1];
		double[] nu = new double[ROWS + 1];
		double[] nb = new double[ROWS + 1];
		nu[0] = top;
		nb[0] = back;
		for (int r = 0; r < ROWS; r++) {
			double t = (r + 0.5) / ROWS_PER_BONE - 0.5;
			int i0 = (int) clamp(Math.floor(t), 0, BONES - 1);
			int i1 = Math.min(i0 + 1, BONES - 1);
			double f = clamp(t - i0, 0.0, 1.0);
			double a = lerp(lerp(s.prevPitch[i0], s.pitch[i0], partial), lerp(s.prevPitch[i1], s.pitch[i1], partial), f);
			double b = lerp(lerp(s.prevRoll[i0], s.roll[i0], partial), lerp(s.prevRoll[i1], s.roll[i1], partial), f);
			double ca = Math.cos(a);
			double sa = Math.sin(a);
			double cb = Math.cos(b);
			double sb = Math.sin(b);
			nr[r + 1] = nr[r] + sb * TEXEL;
			nu[r + 1] = nu[r] - ca * cb * TEXEL;
			nb[r + 1] = nb[r] + sa * cb * TEXEL;
		}

		for (int r = 0; r < ROWS; r++) {
			for (int c = 0; c < COLS; c++) {
				int argb = CapeTexture.PIX[r * COLS + c];
				if ((argb >>> 24) == 0) {
					continue;
				}
				float cr = ((argb >> 16) & 0xFF) / 255.0F;
				float cg = ((argb >> 8) & 0xFF) / 255.0F;
				float cbl = (argb & 0xFF) / 255.0F;
				// bright texels (the orange collar and the emblem) keep most of their glow in the dark
				double lum = 0.299 * cr + 0.587 * cg + 0.114 * cbl;
				double k = lum > 0.42 ? Math.max(light, 0.9) : light;
				float fr = (float) (cr * k);
				float fg = (float) (cg * k);
				float fb = (float) (cbl * k);
				double l0 = c - COLS / 2.0;
				double l1 = l0 + 1.0;
				// the outer columns curve a little backwards, so the cape is not a flat board
				quad(m, ox, oy, oz, rx, rz, bx, bz,
					nr[r] + l0 * TEXEL, nu[r], nb[r] + curve(l0, r),
					nr[r] + l1 * TEXEL, nu[r], nb[r] + curve(l1, r),
					nr[r + 1] + l1 * TEXEL, nu[r + 1], nb[r + 1] + curve(l1, r + 1),
					nr[r + 1] + l0 * TEXEL, nu[r + 1], nb[r + 1] + curve(l0, r + 1),
					fr, fg, fb);
			}
		}
	}

	private static double curve(double col, int row) {
		double e = col / (COLS / 2.0);
		return 0.07 * e * e * (0.3 + 0.7 * row / ROWS);
	}

	private static void quad(Matrix4fc m, double ox, double oy, double oz, double rx, double rz, double bx, double bz,
		double r1, double u1, double b1, double r2, double u2, double b2,
		double r3, double u3, double b3, double r4, double u4, double b4,
		float cr, float cg, float cb) {
		BATCH.quad(m,
			(float) (ox + r1 * rx + b1 * bx), (float) (oy + u1), (float) (oz + r1 * rz + b1 * bz),
			(float) (ox + r2 * rx + b2 * bx), (float) (oy + u2), (float) (oz + r2 * rz + b2 * bz),
			(float) (ox + r3 * rx + b3 * bx), (float) (oy + u3), (float) (oz + r3 * rz + b3 * bz),
			(float) (ox + r4 * rx + b4 * bx), (float) (oy + u4), (float) (oz + r4 * rz + b4 * bz),
			cr, cg, cb, 1.0F);
	}
}
