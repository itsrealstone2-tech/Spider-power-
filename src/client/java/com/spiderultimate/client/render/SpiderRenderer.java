package com.spiderultimate.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.client.ClientState;
import com.spiderultimate.client.ClientUtil;
import com.spiderultimate.client.SpiderSense;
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

import java.util.HashMap;
import java.util.Map;

/** Draws the web threads, the flying webs, the web impacts, web wings and the web shield into the world. */
public final class SpiderRenderer {
	private static final QuadBatch BATCH = new QuadBatch();
	/** When each shielded player was first seen with the shield on, so the dome can grow open. */
	private static final Map<Integer, Double> SHIELD_START = new HashMap<>();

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
		if (c.cinematicEffects) {
			senseWorld(mc, m, cam, partial, time, c);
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
			double start = SHIELD_START.computeIfAbsent(ent.getId(), k -> time);
			shield(m, cam, ent, partial, time, Math.min(1.0, (time - start) / 7.0), fp);
		} else {
			SHIELD_START.remove(ent.getId());
		}
		if ((pose.flags & MotionMode.FLAG_TORNADO) != 0) {
			TornadoRender.draw(BATCH, m, cam, ent, partial, time, c);
		} else {
			TornadoRender.forget(ent.getId());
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

	private static Vec3 mix(Vec3 a, Vec3 b, double t) {
		return a.add(b.subtract(a).scale(t));
	}

	/**
	 * Web wings: a membrane of webbing between the shoulder and a trailing edge, held open by six spokes, with two
	 * scalloped threads across it like the cross threads of a real web. The tips flutter a little.
	 */
	private static void wings(Matrix4fc m, Vec3 cam, Entity ent, float partial, float open) {
		Vec3 pos = ent.getPosition(partial).add(0, ent.getBbHeight() * 0.68, 0);
		Vec3 look = ent.getViewVector(partial);
		Vec3 fwd = new Vec3(look.x, 0, look.z);
		fwd = fwd.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : fwd.normalize();
		Vec3 right = fwd.cross(new Vec3(0, 1, 0)).normalize();
		float span = 1.9F * open;
		double flutter = Math.sin((ent.tickCount + partial) * 0.5) * 0.07 * open;
		final int spokes = 6;
		for (int side = -1; side <= 1; side += 2) {
			Vec3 shoulder = pos.add(right.scale(0.22 * side)).add(fwd.scale(-0.1));
			Vec3 tip = pos.add(right.scale(span * side)).add(fwd.scale(-0.55 * open)).add(0, 0.12 * open + flutter, 0);
			Vec3 tipBack = pos.add(right.scale(span * 0.7 * side)).add(fwd.scale(-1.5 * open)).add(0, -0.2 * open + flutter * 1.4, 0);
			Vec3 hip = pos.add(right.scale(0.2 * side)).add(fwd.scale(-0.55)).add(0, -0.7, 0);
			// the trailing edge runs tip -> tipBack -> hip; the spokes end on it
			Vec3[] edge = new Vec3[spokes];
			for (int k = 0; k < spokes; k++) {
				double u = k / (double) (spokes - 1);
				edge[k] = u < 0.4 ? mix(tip, tipBack, u / 0.4) : mix(tipBack, hip, (u - 0.4) / 0.6);
			}
			for (int k = 0; k + 1 < spokes; k++) {
				BATCH.quad(m,
					(float) shoulder.x, (float) shoulder.y, (float) shoulder.z,
					(float) edge[k].x, (float) edge[k].y, (float) edge[k].z,
					(float) edge[k + 1].x, (float) edge[k + 1].y, (float) edge[k + 1].z,
					(float) shoulder.x, (float) shoulder.y, (float) shoulder.z,
					0.85F, 0.93F, 1.0F, 0.30F);
			}
			for (int k = 0; k < spokes; k++) {
				strip(m, cam, shoulder, edge[k], k == 0 || k == spokes - 1 ? 0.05F : 0.03F, 1.0F, 1.0F, 1.0F, 0.9F);
			}
			for (int k = 0; k + 1 < spokes; k++) {
				strip(m, cam, edge[k], edge[k + 1], 0.045F, 1.0F, 1.0F, 1.0F, 0.9F);
			}
			// two scalloped cross threads: each sags towards the shoulder between two spokes
			for (double f : new double[] {0.5, 0.78}) {
				for (int k = 0; k + 1 < spokes; k++) {
					Vec3 a = mix(shoulder, edge[k], f);
					Vec3 b = mix(shoulder, edge[k + 1], f);
					Vec3 mid = mix(mix(a, b, 0.5), shoulder, 0.09);
					strip(m, cam, a, mid, 0.022F, 1.0F, 1.0F, 1.0F, 0.75F);
					strip(m, cam, mid, b, 0.022F, 1.0F, 1.0F, 1.0F, 0.75F);
				}
			}
		}
	}

	/** A point on the dome: polar angle from the top, azimuth around it. */
	private static Vec3 dome(Vec3 c, double r, double theta, double phi) {
		double s = Math.sin(theta);
		return new Vec3(c.x + r * s * Math.cos(phi), c.y + r * Math.cos(theta), c.z + r * s * Math.sin(phi));
	}

	/**
	 * Web shield: a sphere of web around the player. Twelve meridians and six latitude threads, every thread between two
	 * meridians sags inwards like a spider web, and the glass-like panels between them shimmer. It grows open when the
	 * shield starts and the radius breathes a little.
	 */
	private static void shield(Matrix4fc m, Vec3 cam, Entity ent, float partial, double time, double grow, boolean fp) {
		Vec3 center = ent.getPosition(partial).add(0, ent.getBbHeight() * 0.5, 0);
		double ease = 1.0 - (1.0 - grow) * (1.0 - grow);
		double radius = 1.35 * ease * (1.0 + 0.015 * Math.sin(time * 0.3));
		if (radius < 0.05) {
			return;
		}
		final int meridians = 12;
		final int rings = 6;
		double spin = time * 0.03;
		float fill = fp ? 0.4F : 1.0F;
		for (int j = 0; j <= rings; j++) {
			double t0 = Math.PI * j / (rings + 1);
			double t1 = Math.PI * (j + 1) / (rings + 1);
			for (int i = 0; i < meridians; i++) {
				double p0 = spin + i * Math.PI * 2.0 / meridians;
				double p1 = spin + (i + 1) * Math.PI * 2.0 / meridians;
				Vec3 a = dome(center, radius, t0, p0);
				Vec3 b = dome(center, radius, t0, p1);
				Vec3 c2 = dome(center, radius, t1, p1);
				Vec3 d = dome(center, radius, t1, p0);
				float shimmer = (float) (0.06 + 0.05 * Math.sin(time * 0.22 + i * 0.7 + j * 0.9));
				BATCH.quad(m,
					(float) a.x, (float) a.y, (float) a.z, (float) b.x, (float) b.y, (float) b.z,
					(float) c2.x, (float) c2.y, (float) c2.z, (float) d.x, (float) d.y, (float) d.z,
					0.55F, 0.85F, 1.0F, shimmer * fill);
				// meridian thread from this ring to the next
				strip(m, cam, a, d, 0.035F, 0.9F, 0.97F, 1.0F, 0.75F);
			}
		}
		for (int j = 1; j <= rings; j++) {
			double theta = Math.PI * j / (rings + 1);
			for (int i = 0; i < meridians; i++) {
				double p0 = spin + i * Math.PI * 2.0 / meridians;
				double p1 = spin + (i + 1) * Math.PI * 2.0 / meridians;
				Vec3 a = dome(center, radius, theta, p0);
				Vec3 b = dome(center, radius, theta, p1);
				Vec3 mid = dome(center, radius * 0.93, theta, (p0 + p1) * 0.5);
				strip(m, cam, a, mid, 0.03F, 0.9F, 0.97F, 1.0F, 0.75F);
				strip(m, cam, mid, b, 0.03F, 0.9F, 0.97F, 1.0F, 0.75F);
			}
		}
	}

	// ------------------------------------------------------------------ spider sense

	/**
	 * Spider sense in the world: a red ring that spreads from the player's feet when the sense fires, and a small
	 * chevron floating next to the player that points towards every threat in range.
	 */
	private static void senseWorld(Minecraft mc, Matrix4fc m, Vec3 cam, float partial, double time, SpiderConfig c) {
		if (!c.spiderSense || !ClientState.senseOn || mc.player == null) {
			return;
		}
		Entity p = mc.player;
		Vec3 feet = p.getPosition(partial).add(0, 0.05, 0);
		if (SpiderSense.flash > 0) {
			double k = Math.max(0.0, Math.min(1.0, 1.0 - (SpiderSense.flash - partial) / 14.0));
			double radius = 0.7 + k * 4.5;
			float alpha = (float) (0.75 * (1.0 - k));
			float width = (float) (0.16 - 0.10 * k);
			final int segs = 40;
			Vec3 prev = feet.add(radius, 0, 0);
			for (int i = 1; i <= segs; i++) {
				double a = i * Math.PI * 2.0 / segs;
				Vec3 q = feet.add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
				strip(m, cam, prev, q, width, 1.0F, 0.2F, 0.15F, alpha);
				prev = q;
			}
		}
		for (SpiderSense.Threat t : SpiderSense.threats) {
			Vec3 d = new Vec3(t.pos().x - p.getX(), 0, t.pos().z - p.getZ());
			if (d.lengthSqr() < 1.0E-4) {
				continue;
			}
			d = d.normalize();
			Vec3 side = new Vec3(-d.z, 0, d.x);
			Vec3 center = p.getPosition(partial).add(0, 0.9, 0).add(d.scale(1.45));
			Vec3 tip = center.add(d.scale(0.28));
			Vec3 l = center.add(d.scale(-0.08)).add(side.scale(0.26));
			Vec3 r = center.add(d.scale(-0.08)).add(side.scale(-0.26));
			float alpha = (float) (0.55 + 0.3 * Math.sin(time * 0.5));
			float g = t.projectile() ? 0.55F : 0.15F;
			strip(m, cam, tip, l, 0.07F, 1.0F, g, 0.1F, alpha);
			strip(m, cam, tip, r, 0.07F, 1.0F, g, 0.1F, alpha);
		}
	}

	public static void close() {
		// the batch owns native buffers that are released with the game; nothing to do per world
	}
}
