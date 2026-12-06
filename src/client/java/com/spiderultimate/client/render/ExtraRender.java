package com.spiderultimate.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.spiderultimate.client.ClientState;
import com.spiderultimate.client.ClientUtil;
import com.spiderultimate.common.PoseData;
import com.spiderultimate.common.WebMode;
import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.physics.V3;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Extra web visuals that belong to single web modes: the cord that holds a pulled target, the cocoon around a trapped
 * one, the shell that a web bomb throws out, the big web field of Rapid Fire, the sheet between the two ropes of a dual
 * web and the flash at the wrist when a web leaves. They are started when a flying web arrives.
 */
public final class ExtraRender {
	private static final QuadBatch BATCH = new QuadBatch();

	private static final class Tether {
		final int shooter;
		final boolean left;
		final int target;
		final int duration;
		int age;

		Tether(int shooter, boolean left, int target, int duration) {
			this.shooter = shooter;
			this.left = left;
			this.target = target;
			this.duration = duration;
		}
	}

	private static final class Wrap {
		final int target;
		final int duration;
		int age;

		Wrap(int target, int duration) {
			this.target = target;
			this.duration = duration;
		}
	}

	private static final class Burst {
		final Vec3 center;
		final double radius;
		final int duration;
		int age;

		Burst(Vec3 center, double radius, int duration) {
			this.center = center;
			this.radius = radius;
			this.duration = duration;
		}
	}

	/** The Rapid Fire web field: a large web dome around the impact point. */
	private static final class Field {
		final Vec3 center;
		final double radius;
		final int duration;
		int age;

		Field(Vec3 center, double radius, int duration) {
			this.center = center;
			this.radius = radius;
			this.duration = duration;
		}
	}

	private static final List<Tether> TETHERS = new ArrayList<>();
	private static final List<Wrap> WRAPS = new ArrayList<>();
	private static final List<Burst> BURSTS = new ArrayList<>();
	private static final List<Field> FIELDS = new ArrayList<>();
	private static final Set<ClientState.FlyingWeb> SEEN = Collections.newSetFromMap(new IdentityHashMap<>());

	private ExtraRender() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(ExtraRender::tick);
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(ExtraRender::render);
	}

	// ------------------------------------------------------------------ state

	private static void clearAll() {
		TETHERS.clear();
		WRAPS.clear();
		BURSTS.clear();
		FIELDS.clear();
		SEEN.clear();
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			clearAll();
			return;
		}
		if (mc.isPaused()) {
			return;
		}
		SpiderConfig c = SpiderConfig.get();
		TETHERS.removeIf(t -> ++t.age >= t.duration);
		WRAPS.removeIf(w -> ++w.age >= w.duration);
		BURSTS.removeIf(b -> ++b.age >= b.duration);
		FIELDS.removeIf(f -> ++f.age >= f.duration);
		SEEN.retainAll(ClientState.flying);
		for (ClientState.FlyingWeb w : ClientState.flying) {
			if (!w.handled || w.cancelled || !SEEN.add(w)) {
				continue;
			}
			arrived(mc, w, c);
		}
	}

	/** A web reached its target: start the visual that belongs to its mode. */
	private static void arrived(Minecraft mc, ClientState.FlyingWeb w, SpiderConfig c) {
		Vec3 at = ClientUtil.vec(w.target);
		if (w.mode == WebMode.PULL.ordinal()) {
			Entity t = nearest(mc, at, w.entityId, 2.5, false);
			if (t != null) {
				TETHERS.add(new Tether(w.entityId, w.left, t.getId(), 18));
			}
		} else if (w.mode == WebMode.TRAP.ordinal()) {
			Entity t = nearest(mc, at, w.entityId, 2.5, true);
			if (t != null) {
				int duration = Math.min(c.webDurationTicks, 240);
				WRAPS.removeIf(o -> o.target == t.getId());
				WRAPS.add(new Wrap(t.getId(), duration));
			}
		} else if (w.mode == WebMode.BOMB.ordinal()) {
			BURSTS.add(new Burst(at, c.bombRadius, 18));
		} else if (w.mode == WebMode.RAPID.ordinal()) {
			// same rule as the server: a shot within 4 blocks of a field only refreshes it
			for (Field f : FIELDS) {
				if (f.center.distanceToSqr(at) < 16.0) {
					f.age = 0;
					return;
				}
			}
			if (FIELDS.size() < 8) {
				FIELDS.add(new Field(at, c.rapidFieldRadius, c.rapidFieldTicks));
			}
		}
	}

	private static Entity nearest(Minecraft mc, Vec3 at, int exclude, double radius, boolean livingOnly) {
		Entity best = null;
		double bestD = radius * radius;
		AABB box = new AABB(at, at).inflate(radius);
		for (Entity e : mc.level.getEntities((Entity) null, box,
			ent -> ent.getId() != exclude && (ent instanceof LivingEntity || (!livingOnly && ent instanceof ItemEntity)))) {
			double d = e.getBoundingBox().getCenter().distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	// ------------------------------------------------------------------ drawing

	private static boolean firstPerson(Minecraft mc, Vec3 cam, Entity ent, float partial) {
		return ent == mc.player && cam.distanceToSqr(ent.getEyePosition(partial)) < 1.0;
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

		for (Field f : FIELDS) {
			field(m, cam, f, partial, time);
		}
		for (Tether t : TETHERS) {
			Entity shooter = mc.level.getEntity(t.shooter);
			Entity target = mc.level.getEntity(t.target);
			if (shooter == null || target == null) {
				continue;
			}
			Vec3 from = ClientUtil.handPos(shooter, t.left, partial, firstPerson(mc, cam, shooter, partial));
			Vec3 to = target.getPosition(partial).add(0, target.getBbHeight() * 0.5, 0);
			double k = Math.min(1.0, (t.age + partial) / t.duration);
			cord(m, cam, from, to, 0.7 * (1.0 - k), time, (float) c.ropeThickness * 1.3F);
			wrap(m, cam, target, partial, time, 0.8F);
		}
		for (Wrap w : WRAPS) {
			Entity target = mc.level.getEntity(w.target);
			if (target == null || !target.isAlive()) {
				continue;
			}
			float fade = (float) Math.max(0.0, Math.min(1.0, (w.duration - w.age - partial) / 12.0));
			wrap(m, cam, target, partial, time, 0.9F * fade);
		}
		for (Burst b : BURSTS) {
			burst(m, cam, b, partial);
		}
		for (ClientState.FlyingWeb w : ClientState.flying) {
			if (w.cancelled || w.handled || w.age > 2) {
				continue;
			}
			Entity shooter = mc.level.getEntity(w.entityId);
			if (shooter == null) {
				continue;
			}
			Vec3 from = ClientUtil.handPos(shooter, w.left, partial, firstPerson(mc, cam, shooter, partial));
			muzzle(m, cam, from, ClientUtil.vec(w.target), 1.0F - (w.age + partial) / 3.0F);
		}
		dualSheet(mc, m, cam, mc.player, ClientState.localPose, partial);
		for (Map.Entry<Integer, ClientState.Remote> e : ClientState.remote.entrySet()) {
			Entity ent = mc.level.getEntity(e.getKey());
			if (ent == null || ent == mc.player) {
				continue;
			}
			dualSheet(mc, m, cam, ent, e.getValue().pose, partial);
		}
		ms.popPose();
		BATCH.flush(mc);
	}

	/**
	 * The Rapid Fire web field: a big web dome of the configured radius that grows open in a few ticks, breathes while
	 * it lasts and fades out in the last second. The dome is the area where everything is slowed down.
	 */
	private static void field(Matrix4fc m, Vec3 cam, Field f, float partial, double time) {
		double age = f.age + partial;
		double grow = Math.min(1.0, age / 6.0);
		double ease = 1.0 - (1.0 - grow) * (1.0 - grow);
		float fade = (float) Math.max(0.0, Math.min(1.0, (f.duration - age) / 15.0));
		double r = f.radius * ease * (1.0 + 0.012 * Math.sin(time * 0.25));
		if (r < 0.3 || fade <= 0.02F) {
			return;
		}
		shell(m, cam, f.center, r, r, time * 0.01, 14, 7, 0.07F, 0.75F * fade, 0.05F);
		// a web disc on the floor of the field
		final int spokes = 14;
		for (int k = 0; k < spokes; k++) {
			double a = time * 0.01 + k * Math.PI * 2.0 / spokes;
			Vec3 tip = f.center.add(Math.cos(a) * r, 0.05, Math.sin(a) * r);
			strip(m, cam, f.center.add(0, 0.05, 0), tip, 0.06F, 0.92F, 0.97F, 1.0F, 0.6F * fade);
		}
		for (double ring : new double[] {0.3, 0.6, 0.85}) {
			for (int k = 0; k < spokes; k++) {
				double a0 = time * 0.01 + k * Math.PI * 2.0 / spokes;
				double a1 = a0 + Math.PI * 2.0 / spokes;
				Vec3 p0 = f.center.add(Math.cos(a0) * r * ring, 0.05, Math.sin(a0) * r * ring);
				Vec3 p1 = f.center.add(Math.cos(a1) * r * ring, 0.05, Math.sin(a1) * r * ring);
				Vec3 mid = f.center.add(Math.cos((a0 + a1) * 0.5) * r * ring * 0.93, 0.05, Math.sin((a0 + a1) * 0.5) * r * ring * 0.93);
				strip(m, cam, p0, mid, 0.05F, 0.92F, 0.97F, 1.0F, 0.6F * fade);
				strip(m, cam, mid, p1, 0.05F, 0.92F, 0.97F, 1.0F, 0.6F * fade);
			}
		}
	}

	/** The flash at the wrist when a web leaves: a bright core and a short star of spokes. */
	private static void muzzle(Matrix4fc m, Vec3 cam, Vec3 from, Vec3 to, float fade) {
		Vec3 d = to.subtract(from);
		double len = d.length();
		if (len < 0.05 || fade <= 0.0F) {
			return;
		}
		Vec3 dir = d.scale(1.0 / len);
		Vec3 u = perpendicular(dir);
		Vec3 v = dir.cross(u);
		strip(m, cam, from.subtract(dir.scale(0.05)), from.add(dir.scale(0.14)), 0.24F * fade, 0.8F, 0.92F, 1.0F, 0.5F * fade);
		for (int k = 0; k < 6; k++) {
			double a = k * Math.PI / 3.0;
			Vec3 spoke = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
			Vec3 base = from.add(dir.scale(0.06));
			strip(m, cam, base, base.add(dir.scale(0.08)).add(spoke.scale(0.14 + 0.12 * (1.0 - fade))), 0.035F, 1.0F, 1.0F, 1.0F, 0.9F * fade);
		}
	}

	/** A web cord from the wrist to a target: three strands twisting around each other, with a sag that tightens. */
	private static void cord(Matrix4fc m, Vec3 cam, Vec3 a, Vec3 b, double slack, double time, float thickness) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 0.05) {
			return;
		}
		Vec3 dir = d.scale(1.0 / len);
		Vec3 u = perpendicular(dir);
		Vec3 v = dir.cross(u);
		double sag = slack * Math.min(1.0, len * 0.1);
		double turns = Math.max(1.0, len * 0.2);
		int n = Math.max(6, Math.min(28, (int) (len / 1.0)));
		Vec3 prevGlow = null;
		for (int i = 0; i <= n; i++) {
			double s = i / (double) n;
			Vec3 p = a.add(d.scale(s)).add(0, -sag * Math.sin(Math.PI * s), 0);
			if (prevGlow != null) {
				strip(m, cam, prevGlow, p, thickness * 2.4F, 0.75F, 0.9F, 1.0F, 0.18F);
			}
			prevGlow = p;
		}
		for (int strand = 0; strand < 3; strand++) {
			double phase = strand * Math.PI * 2.0 / 3.0 + time * 0.3;
			Vec3 prev = null;
			for (int i = 0; i <= n; i++) {
				double s = i / (double) n;
				double ang = phase + s * turns * Math.PI * 2.0;
				double r = 0.05 * (0.7 + 0.3 * Math.sin(s * 6.0 + time * 0.3 + strand));
				Vec3 p = a.add(d.scale(s)).add(u.scale(Math.cos(ang) * r)).add(v.scale(Math.sin(ang) * r))
					.add(0, -sag * Math.sin(Math.PI * s), 0);
				if (prev != null) {
					strip(m, cam, prev, p, thickness * 0.6F, 0.92F, 0.97F, 1.0F, 0.9F);
				}
				prev = p;
			}
		}
	}

	/** Web wrapped around a creature: a shell of threads that fits its body. */
	private static void wrap(Matrix4fc m, Vec3 cam, Entity ent, float partial, double time, float alpha) {
		if (alpha <= 0.02F) {
			return;
		}
		Vec3 center = ent.getPosition(partial).add(0, ent.getBbHeight() * 0.5, 0);
		double rx = ent.getBbWidth() * 0.5 + 0.15;
		double ry = ent.getBbHeight() * 0.5 + 0.1;
		shell(m, cam, center, rx, ry, time * 0.02, 8, 4, 0.03F, alpha, 0.12F);
	}

	/** The shell a web bomb throws out: it grows to the blast radius and fades, with a flash at the centre. */
	private static void burst(Matrix4fc m, Vec3 cam, Burst b, float partial) {
		double k = Math.min(1.0, (b.age + partial) / b.duration);
		double ease = 1.0 - (1.0 - k) * (1.0 - k);
		float alpha = (float) (0.95 * (1.0 - k));
		double r = Math.max(0.2, b.radius * ease);
		shell(m, cam, b.center, r, r, k * 0.8, 10, 5, 0.06F, alpha, 0.10F);
		if (k < 0.4) {
			float f = (float) (1.0 - k / 0.4);
			strip(m, cam, b.center.add(0, -0.4, 0), b.center.add(0, 0.4, 0), 1.2F * f, 0.8F, 0.92F, 1.0F, 0.5F * f);
		}
	}

	/** A web-like ellipsoid: meridians and latitude threads that sag between them, plus faint panels. */
	private static void shell(Matrix4fc m, Vec3 cam, Vec3 center, double rx, double ry, double spin, int meridians, int rings,
							  float thread, float alpha, float fill) {
		for (int j = 0; j <= rings; j++) {
			double t0 = Math.PI * j / (rings + 1);
			double t1 = Math.PI * (j + 1) / (rings + 1);
			for (int i = 0; i < meridians; i++) {
				double p0 = spin + i * Math.PI * 2.0 / meridians;
				double p1 = spin + (i + 1) * Math.PI * 2.0 / meridians;
				Vec3 a = point(center, rx, ry, t0, p0);
				Vec3 b = point(center, rx, ry, t0, p1);
				Vec3 c2 = point(center, rx, ry, t1, p1);
				Vec3 d = point(center, rx, ry, t1, p0);
				BATCH.quad(m,
					(float) a.x, (float) a.y, (float) a.z, (float) b.x, (float) b.y, (float) b.z,
					(float) c2.x, (float) c2.y, (float) c2.z, (float) d.x, (float) d.y, (float) d.z,
					0.85F, 0.93F, 1.0F, alpha * fill);
				strip(m, cam, a, d, thread, 0.92F, 0.97F, 1.0F, alpha * 0.9F);
			}
		}
		for (int j = 1; j <= rings; j++) {
			double theta = Math.PI * j / (rings + 1);
			for (int i = 0; i < meridians; i++) {
				double p0 = spin + i * Math.PI * 2.0 / meridians;
				double p1 = spin + (i + 1) * Math.PI * 2.0 / meridians;
				Vec3 a = point(center, rx, ry, theta, p0);
				Vec3 b = point(center, rx, ry, theta, p1);
				Vec3 mid = point(center, rx * 0.93, ry * 0.93, theta, (p0 + p1) * 0.5);
				strip(m, cam, a, mid, thread * 0.8F, 0.92F, 0.97F, 1.0F, alpha * 0.85F);
				strip(m, cam, mid, b, thread * 0.8F, 0.92F, 0.97F, 1.0F, alpha * 0.85F);
			}
		}
	}

	private static Vec3 point(Vec3 c, double rx, double ry, double theta, double phi) {
		double s = Math.sin(theta);
		return new Vec3(c.x + rx * s * Math.cos(phi), c.y + ry * Math.cos(theta), c.z + rx * s * Math.sin(phi));
	}

	/** Dual web: a faint sheet and cross threads between the two ropes, like a small web hanging from both wrists. */
	private static void dualSheet(Minecraft mc, Matrix4fc m, Vec3 cam, Entity ent, PoseData pose, float partial) {
		V3 aL = pose.anchor[0];
		V3 aR = pose.anchor[1];
		if (aL == null || aR == null) {
			return;
		}
		boolean fp = firstPerson(mc, cam, ent, partial);
		Vec3 hl = ClientUtil.handPos(ent, true, partial, fp);
		Vec3 hr = ClientUtil.handPos(ent, false, partial, fp);
		Vec3 al = ClientUtil.vec(aL);
		Vec3 ar = ClientUtil.vec(aR);
		BATCH.quad(m,
			(float) hl.x, (float) hl.y, (float) hl.z, (float) al.x, (float) al.y, (float) al.z,
			(float) ar.x, (float) ar.y, (float) ar.z, (float) hr.x, (float) hr.y, (float) hr.z,
			0.85F, 0.93F, 1.0F, 0.10F);
		for (double s : new double[] {0.18, 0.36, 0.54, 0.72, 0.9}) {
			Vec3 a = mix(hl, al, s);
			Vec3 b = mix(hr, ar, s);
			Vec3 mid = mix(a, b, 0.5).add(0, -0.12, 0);
			strip(m, cam, a, mid, 0.03F, 0.92F, 0.97F, 1.0F, 0.8F);
			strip(m, cam, mid, b, 0.03F, 0.92F, 0.97F, 1.0F, 0.8F);
		}
	}

	private static Vec3 mix(Vec3 a, Vec3 b, double t) {
		return a.add(b.subtract(a).scale(t));
	}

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
}
