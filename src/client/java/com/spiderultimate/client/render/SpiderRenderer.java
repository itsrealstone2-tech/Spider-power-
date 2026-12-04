package com.spiderultimate.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.client.ClientState;
import com.spiderultimate.client.ClientUtil;
import com.spiderultimate.common.MotionMode;
import com.spiderultimate.common.PoseData;
import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.physics.V3;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.Map;

/** Draws the web threads, the flying webs, the web impacts, web wings and the web shield into the world. */
public final class SpiderRenderer {
	private static final QuadBatch BATCH = new QuadBatch();

	private SpiderRenderer() {
	}

	public static void init() {
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(SpiderRenderer::render);
	}

	private static void render(WorldRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}
		SpiderConfig c = SpiderConfig.get();
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double time = mc.level.getGameTime() + partial;
		PoseStack ms = ctx.matrices();
		Vec3 cam = ctx.worldState().cameraRenderState.pos;
		ms.pushPose();
		ms.translate(-cam.x, -cam.y, -cam.z);
		Matrix4fc m = ms.last().pose();

		drawPlayer(mc, m, cam, mc.player, ClientState.localPose, partial, time, c);
		for (Map.Entry<Integer, ClientState.Remote> e : ClientState.remote.entrySet()) {
			Entity ent = mc.level.getEntity(e.getKey());
			if (ent == null || ent == mc.player) {
				continue;
			}
			drawPlayer(mc, m, cam, ent, e.getValue().pose, partial, time, c);
		}
		for (ClientState.FlyingWeb w : ClientState.flying) {
			Entity shooter = mc.level.getEntity(w.entityId);
			if (shooter == null || w.cancelled || w.handled) {
				continue; // once it arrived, the rope (pose) and the impact web (WebSplats) take over
			}
			Vec3 from = ClientUtil.handPos(shooter, w.left, partial, firstPerson(mc, cam, shooter, partial));
			Vec3 to = ClientUtil.vec(w.target);
			float t = w.progress(partial);
			Vec3 tip = from.add(to.subtract(from).scale(t));
			flyingWeb(m, cam, from, tip, t, time, (float) c.ropeThickness);
		}
		if (c.webSplats) {
			WebSplats.render(BATCH, m, cam, partial, time);
		}
		ms.popPose();
		BATCH.flush(mc);
	}

	/** The camera sits in the head of the local player: the web starts at the lower corner of the screen. */
	private static boolean firstPerson(Minecraft mc, Vec3 cam, Entity ent, float partial) {
		return ent == mc.player && cam.distanceToSqr(ent.getEyePosition(partial)) < 1.0;
	}

	private static void drawPlayer(Minecraft mc, Matrix4fc m, Vec3 cam, Entity ent, PoseData pose, float partial,
								   double time, SpiderConfig c) {
		boolean fp = firstPerson(mc, cam, ent, partial);
		for (int slot = 0; slot < 2; slot++) {
			V3 a = pose.anchor[slot];
			if (a == null) {
				continue;
			}
			Vec3 hand = ClientUtil.handPos(ent, slot == 0, partial, fp);
			Vec3 anchor = ClientUtil.vec(a);
			double slack = pose.motion == MotionMode.SWING ? 0.0 : 0.2;
			attachedWeb(m, cam, hand, anchor, slack, (float) c.ropeThickness, time + slot * 1.7, !c.webSplats);
		}
		ClientState.Remote r = ClientState.remote.get(ent.getId());
		float glide = r == null ? 0.0F : r.prevGlide + (r.glide - r.prevGlide) * partial;
		if ((pose.flags & MotionMode.FLAG_WINGS) != 0 || glide > 0.05F) {
			wings(m, cam, ent, partial, Math.max(glide, (pose.flags & MotionMode.FLAG_WINGS) != 0 ? 0.3F : 0.0F));
		}
		if ((pose.flags & MotionMode.FLAG_SHIELD) != 0) {
			shield(mc, m, cam, ent, partial);
		}
	}

	// ------------------------------------------------------------------ webs

	/**
	 * A web on its way. Three fine strands screw around each other from the wrist to the head (thin at the wrist,
	 * wide at the head), and the head is a spinning web net that opens while it flies: spokes bent backwards like a
	 * parachute, two scalloped rings, a bright hub and a few motion streaks. When it lands, the net becomes the large
	 * web of {@link WebSplats}. It is never a plain straight line.
	 */
	private static void flyingWeb(Matrix4fc m, Vec3 cam, Vec3 from, Vec3 tip, float progress, double time, float thickness) {
		Vec3 d = tip.subtract(from);
		double len = d.length();
		if (len < 0.05) {
			return;
		}
		Vec3 dir = d.scale(1.0 / len);
		Vec3 u = perpendicular(dir);
		Vec3 v = dir.cross(u);
		double spin = time * 1.1; // radians per tick: about three and a half turns a second
		double open = easeOut(Math.min(1.0, progress * 1.4));
		double headRadius = 0.10 + 0.50 * open;

		int n = Math.max(8, Math.min(40, (int) (len * 2.5)));
		double turns = Math.max(1.5, len * 0.35);
		for (int strand = 0; strand < 3; strand++) {
			double phase = spin + strand * Math.PI * 2.0 / 3.0;
			Vec3 prev = null;
			for (int i = 0; i <= n; i++) {
				double s = i / (double) n; // 0 at the wrist, 1 at the head
				double rad = 0.012 + 0.07 * Math.pow(s, 1.4) * (0.6 + 0.4 * open);
				double ang = phase - s * turns * Math.PI * 2.0;
				Vec3 p = from.add(d.scale(s)).add(u.scale(Math.cos(ang) * rad)).add(v.scale(Math.sin(ang) * rad));
				if (prev != null) {
					strip(m, cam, prev, p, thickness * 0.75F, 0.92F, 0.96F, 1.0F, 0.9F);
				}
				prev = p;
			}
		}
		webNet(m, cam, tip, dir, u, v, spin * 1.6, headRadius, thickness);
	}

	/** The head of a flying web: a turning net, cupped backwards. */
	private static void webNet(Matrix4fc m, Vec3 cam, Vec3 tip, Vec3 dir, Vec3 u, Vec3 v, double spin, double radius, float thickness) {
		final int k = 8;
		double cup = radius * 0.6;
		Vec3[] radial = new Vec3[k];
		for (int i = 0; i < k; i++) {
			double a = spin + i * Math.PI * 2.0 / k;
			radial[i] = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
		}
		// bowed spokes
		for (int i = 0; i < k; i++) {
			Vec3 mid = tip.add(radial[i].scale(radius * 0.5)).subtract(dir.scale(cup * 0.18));
			Vec3 rim = tip.add(radial[i].scale(radius)).subtract(dir.scale(cup));
			strip(m, cam, tip, mid, thickness * 0.9F, 1.0F, 1.0F, 1.0F, 0.95F);
			strip(m, cam, mid, rim, thickness * 0.8F, 0.95F, 0.98F, 1.0F, 0.9F);
		}
		// two scalloped rings that sag between the spokes
		for (int ring = 0; ring < 2; ring++) {
			double f = ring == 0 ? 0.5 : 1.0;
			for (int i = 0; i < k; i++) {
				int j = (i + 1) % k;
				Vec3 p0 = tip.add(radial[i].scale(radius * f)).subtract(dir.scale(cup * f * f));
				Vec3 p1 = tip.add(radial[j].scale(radius * f)).subtract(dir.scale(cup * f * f));
				Vec3 mid = p0.add(p1).scale(0.5);
				mid = mid.add(tip.subtract(mid).scale(0.16));
				strip(m, cam, p0, mid, thickness * 0.6F, 0.92F, 0.97F, 1.0F, 0.85F);
				strip(m, cam, mid, p1, thickness * 0.6F, 0.92F, 0.97F, 1.0F, 0.85F);
			}
		}
		// motion streaks behind the rim
		for (int i = 0; i < k; i += 2) {
			Vec3 start = tip.add(radial[i].scale(radius * 0.9)).subtract(dir.scale(cup));
			strip(m, cam, start, start.subtract(dir.scale(0.45 + 0.1 * (i % 3))), thickness * 0.5F, 0.85F, 0.93F, 1.0F, 0.35F);
		}
		// glow and bright hub
		strip(m, cam, tip.subtract(dir.scale(0.05)), tip.add(dir.scale(0.05)), 0.30F, 0.75F, 0.9F, 1.0F, 0.22F);
		strip(m, cam, tip.subtract(dir.scale(0.02)), tip.add(dir.scale(0.02)), 0.10F, 1.0F, 1.0F, 1.0F, 1.0F);
	}

	private static double easeOut(double x) {
		double y = 1.0 - x;
		return 1.0 - y * y * y;
	}

	/**
	 * A web that holds a player to a surface: three fine strands twisting around each other with a slight sag,
	 * a soft shimmer along them, and (when the large impact web is switched off) a small star where they stick.
	 */
	private static void attachedWeb(Matrix4fc m, Vec3 cam, Vec3 hand, Vec3 anchor, double slack, float thickness, double time,
									boolean star) {
		Vec3 d = anchor.subtract(hand);
		double len = d.length();
		if (len < 0.05) {
			return;
		}
		Vec3 dir = d.scale(1.0 / len);
		Vec3 u = perpendicular(dir);
		Vec3 v = dir.cross(u);
		double sag = slack * Math.min(1.0, len * 0.08);
		double turns = Math.max(1.0, len * 0.15);
		int n = Math.max(6, Math.min(28, (int) (len / 1.2)));

		// soft glow along the middle of the bundle
		Vec3 prevGlow = null;
		for (int i = 0; i <= n; i++) {
			double s = i / (double) n;
			Vec3 p = hand.add(d.scale(s)).add(0, -sag * Math.sin(Math.PI * s), 0);
			if (prevGlow != null) {
				strip(m, cam, prevGlow, p, thickness * 2.4F, 0.75F, 0.9F, 1.0F, 0.16F);
			}
			prevGlow = p;
		}
		// three strands that twist around each other
		for (int strand = 0; strand < 3; strand++) {
			double phase = strand * Math.PI * 2.0 / 3.0 + time * 0.12;
			Vec3 prev = null;
			for (int i = 0; i <= n; i++) {
				double s = i / (double) n;
				double ang = phase + s * turns * Math.PI * 2.0;
				double r = 0.035 * (0.7 + 0.3 * Math.sin(s * 6.0 + time * 0.25 + strand));
				Vec3 p = hand.add(d.scale(s))
					.add(u.scale(Math.cos(ang) * r)).add(v.scale(Math.sin(ang) * r))
					.add(0, -sag * Math.sin(Math.PI * s), 0);
				if (prev != null) {
					strip(m, cam, prev, p, thickness * 0.55F, 0.9F, 0.96F, 1.0F, 0.85F);
				}
				prev = p;
			}
		}
		if (star) {
			anchorStar(m, cam, anchor, dir, u, v, time, thickness);
		}
	}

	/** Where a web sticks: a small star of strands in the plane of the surface, slowly breathing. */
	private static void anchorStar(Matrix4fc m, Vec3 cam, Vec3 anchor, Vec3 dir, Vec3 u, Vec3 v, double time, float thickness) {
		strip(m, cam, anchor.subtract(dir.scale(0.02)), anchor.add(dir.scale(0.02)), 0.12F, 1.0F, 1.0F, 1.0F, 0.9F);
		for (int k = 0; k < 6; k++) {
			double a = k * Math.PI / 3.0 + 0.3;
			double reach = 0.16 + 0.05 * Math.sin(time * 0.2 + k);
			Vec3 spoke = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
			strip(m, cam, anchor, anchor.add(spoke.scale(reach)), thickness * 0.5F, 0.9F, 0.97F, 1.0F, 0.75F);
		}
	}

	/** A unit vector perpendicular to the given unit direction. */
	private static Vec3 perpendicular(Vec3 dir) {
		Vec3 p = dir.cross(new Vec3(0, 1, 0));
		if (p.lengthSqr() < 1.0E-6) {
			p = dir.cross(new Vec3(1, 0, 0));
		}
		return p.normalize();
	}

	/** One flat strip between two points, turned to face the camera. */
	private static void strip(Matrix4fc m, Vec3 cam, Vec3 a, Vec3 b, float width, float r, float g, float bl, float alpha) {
		Vec3 dir = b.subtract(a);
		Vec3 mid = a.add(b).scale(0.5).subtract(cam);
		double dist = mid.length();
		Vec3 side = dir.cross(mid);
		if (side.lengthSqr() < 1.0E-10) {
			side = dir.cross(new Vec3(0, 1, 0));
			if (side.lengthSqr() < 1.0E-10) {
				return;
			}
		}
		side = side.normalize().scale(width * 0.5 * (1.0 + dist * 0.02));
		BATCH.quad(m,
			(float) (a.x + side.x), (float) (a.y + side.y), (float) (a.z + side.z),
			(float) (a.x - side.x), (float) (a.y - side.y), (float) (a.z - side.z),
			(float) (b.x - side.x), (float) (b.y - side.y), (float) (b.z - side.z),
			(float) (b.x + side.x), (float) (b.y + side.y), (float) (b.z + side.z),
			r, g, bl, alpha);
	}

	// ------------------------------------------------------------------ wings and shield

	private static void wings(Matrix4fc m, Vec3 cam, Entity ent, float partial, float open) {
		Vec3 pos = ent.getPosition(partial).add(0, ent.getBbHeight() * 0.68, 0);
		Vec3 look = ent.getViewVector(partial);
		Vec3 fwd = new Vec3(look.x, 0, look.z);
		fwd = fwd.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : fwd.normalize();
		Vec3 right = fwd.cross(new Vec3(0, 1, 0)).normalize();
		float span = 1.9F * open;
		for (int side = -1; side <= 1; side += 2) {
			Vec3 shoulder = pos.add(right.scale(0.22 * side)).add(fwd.scale(-0.1));
			Vec3 tip = pos.add(right.scale(span * side)).add(fwd.scale(-0.55 * open)).add(0, 0.12 * open, 0);
			Vec3 tipBack = pos.add(right.scale(span * 0.7 * side)).add(fwd.scale(-1.5 * open)).add(0, -0.2 * open, 0);
			Vec3 hip = pos.add(right.scale(0.2 * side)).add(fwd.scale(-0.55)).add(0, -0.7, 0);
			BATCH.quad(m,
				(float) shoulder.x, (float) shoulder.y, (float) shoulder.z,
				(float) tip.x, (float) tip.y, (float) tip.z,
				(float) tipBack.x, (float) tipBack.y, (float) tipBack.z,
				(float) hip.x, (float) hip.y, (float) hip.z,
				0.85F, 0.93F, 1.0F, 0.38F);
			// webbing: spokes from the shoulder to the trailing edge
			for (int k = 0; k <= 3; k++) {
				double u = k / 3.0;
				Vec3 edge = tipBack.add(hip.subtract(tipBack).scale(u));
				spoke(m, cam, shoulder, edge);
			}
			spoke(m, cam, tip, tipBack);
		}
	}

	private static void spoke(Matrix4fc m, Vec3 cam, Vec3 a, Vec3 b) {
		strip(m, cam, a, b, 0.03F, 1.0F, 1.0F, 1.0F, 0.85F);
	}

	private static void shield(Minecraft mc, Matrix4fc m, Vec3 cam, Entity ent, float partial) {
		Vec3 center = ent.getPosition(partial).add(0, ent.getBbHeight() * 0.5, 0);
		double t = (mc.level.getGameTime() + partial) * 0.06;
		double radius = 1.25;
		int segs = 28;
		for (int ring = 0; ring < 3; ring++) {
			double tilt = t + ring * Math.PI / 3.0;
			Vec3 u = new Vec3(1, 0, 0);
			Vec3 v = new Vec3(0, Math.cos(tilt), Math.sin(tilt));
			if (ring == 0) {
				u = new Vec3(Math.cos(t), 0, -Math.sin(t));
				v = new Vec3(Math.sin(t), 0, Math.cos(t));
			}
			Vec3 prev = center.add(u.scale(radius));
			for (int i = 1; i <= segs; i++) {
				double a = i * Math.PI * 2.0 / segs;
				Vec3 p = center.add(u.scale(Math.cos(a) * radius)).add(v.scale(Math.sin(a) * radius));
				strip(m, cam, prev, p, 0.05F, 0.85F, 0.95F, 1.0F, 0.55F);
				prev = p;
			}
		}
	}

	public static void close() {
		// the batch owns native buffers that are released with the game; nothing to do per world
	}
}
