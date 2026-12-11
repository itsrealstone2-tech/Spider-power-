package com.spiderultimate.powers;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Payloads of the three powers. Client to server packets are only requests, the server decides everything.
 * Server to client packets only start visual effects.
 */
public final class PowerPackets {
	private PowerPackets() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String path) {
		return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("spiderultimate", path));
	}

	/** Glitch Teleport: "glitch me to where I am looking". */
	public record GlitchRequest() implements CustomPacketPayload {
		public static final Type<GlitchRequest> TYPE = typeOf("glitch_request");
		public static final StreamCodec<RegistryFriendlyByteBuf, GlitchRequest> CODEC =
			StreamCodec.of((buf, payload) -> { }, buf -> new GlitchRequest());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Block Carry: grab the block I am looking at. */
	public record CarryGrab() implements CustomPacketPayload {
		public static final Type<CarryGrab> TYPE = typeOf("carry_grab");
		public static final StreamCodec<RegistryFriendlyByteBuf, CarryGrab> CODEC =
			StreamCodec.of((buf, payload) -> { }, buf -> new CarryGrab());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Block Carry: throw one orbiting block at what I am aiming at. */
	public record CarryThrow() implements CustomPacketPayload {
		public static final Type<CarryThrow> TYPE = typeOf("carry_throw");
		public static final StreamCodec<RegistryFriendlyByteBuf, CarryThrow> CODEC =
			StreamCodec.of((buf, payload) -> { }, buf -> new CarryThrow());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Block Carry: let go of every carried block. */
	public record CarryDrop() implements CustomPacketPayload {
		public static final Type<CarryDrop> TYPE = typeOf("carry_drop");
		public static final StreamCodec<RegistryFriendlyByteBuf, CarryDrop> CODEC =
			StreamCodec.of((buf, payload) -> { }, buf -> new CarryDrop());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to the glitching player's client: start the screen distortion for this many ticks. */
	public record GlitchDistort(int ticks) implements CustomPacketPayload {
		public static final Type<GlitchDistort> TYPE = typeOf("glitch_distort");
		public static final StreamCodec<RegistryFriendlyByteBuf, GlitchDistort> CODEC =
			StreamCodec.of((buf, payload) -> buf.writeVarInt(payload.ticks()), buf -> new GlitchDistort(buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * Server to nearby clients: a Void area (Black Hole) is active at the given ground point. {@code age} ticks have
	 * passed since it started and it collapses in {@code ticks} more ticks (a client that comes close later gets the
	 * remaining time, so the animation continues where it is).
	 */
	public record VoidZone(int id, double x, double y, double z, float radius, int ticks, int age) implements CustomPacketPayload {
		public static final Type<VoidZone> TYPE = typeOf("void_zone");
		public static final StreamCodec<RegistryFriendlyByteBuf, VoidZone> CODEC = StreamCodec.of((buf, p) -> {
			buf.writeVarInt(p.id());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.radius());
			buf.writeVarInt(p.ticks());
			buf.writeVarInt(p.age());
		}, buf -> new VoidZone(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
			buf.readFloat(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to nearby clients: the Void area with this id ended early. */
	public record VoidZoneStop(int id) implements CustomPacketPayload {
		public static final Type<VoidZoneStop> TYPE = typeOf("void_zone_stop");
		public static final StreamCodec<RegistryFriendlyByteBuf, VoidZoneStop> CODEC =
			StreamCodec.of((buf, p) -> buf.writeVarInt(p.id()), buf -> new VoidZoneStop(buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Registers every payload type for both directions (must run on client and server). */
	public static void register() {
		PayloadTypeRegistry.playC2S().register(GlitchRequest.TYPE, GlitchRequest.CODEC);
		PayloadTypeRegistry.playC2S().register(CarryGrab.TYPE, CarryGrab.CODEC);
		PayloadTypeRegistry.playC2S().register(CarryThrow.TYPE, CarryThrow.CODEC);
		PayloadTypeRegistry.playC2S().register(CarryDrop.TYPE, CarryDrop.CODEC);
		PayloadTypeRegistry.playS2C().register(GlitchDistort.TYPE, GlitchDistort.CODEC);
		PayloadTypeRegistry.playS2C().register(VoidZone.TYPE, VoidZone.CODEC);
		PayloadTypeRegistry.playS2C().register(VoidZoneStop.TYPE, VoidZoneStop.CODEC);
	}
}
