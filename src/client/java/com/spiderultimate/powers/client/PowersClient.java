package com.spiderultimate.powers.client;

import com.spiderultimate.powers.PowerItems;
import com.spiderultimate.powers.PowerPackets;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client entrypoint of the Powers: keys, the requests to the server and the effects. The keys only do something while
 * the Void Trident is held in the main hand (the server checks this again). There is no screen or camera effect for
 * the player himself.
 */
public class PowersClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		PowerKeys.init();
		ClientPlayNetworking.registerGlobalReceiver(PowerPackets.VoidZone.TYPE,
			(payload, ctx) -> VoidRender.start(payload));
		ClientPlayNetworking.registerGlobalReceiver(PowerPackets.VoidZoneStop.TYPE,
			(payload, ctx) -> VoidRender.stop(payload.id()));
		ClientPlayNetworking.registerGlobalReceiver(PowerPackets.RopeStart.TYPE,
			(payload, ctx) -> RopeRender.start(payload));
		ClientPlayNetworking.registerGlobalReceiver(PowerPackets.RopeStop.TYPE,
			(payload, ctx) -> RopeRender.stop(payload.id()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			VoidRender.clear();
			RopeRender.clear();
			HeroCape.clear();
		});
		VoidRender.init();
		RopeRender.init();
		HeldFx.init();
		HeroCape.init();
		ClientTickEvents.END_CLIENT_TICK.register(PowersClient::tick);
	}

	private static boolean holdingTrident(Minecraft mc) {
		return mc.player != null && mc.player.getMainHandItem().is(PowerItems.VOID_TRIDENT);
	}

	private static void tick(Minecraft mc) {
		boolean hold = holdingTrident(mc);
		while (PowerKeys.GLITCH.consumeClick()) {
			act(mc, hold, new PowerPackets.GlitchRequest(), PowerPackets.GlitchRequest.TYPE);
		}
		while (PowerKeys.GRAB.consumeClick()) {
			act(mc, hold, new PowerPackets.CarryGrab(), PowerPackets.CarryGrab.TYPE);
		}
		while (PowerKeys.SUMMON.consumeClick()) {
			act(mc, hold, new PowerPackets.CarrySummon(), PowerPackets.CarrySummon.TYPE);
		}
		while (PowerKeys.THROW.consumeClick()) {
			act(mc, hold, new PowerPackets.CarryThrow(), PowerPackets.CarryThrow.TYPE);
		}
		while (PowerKeys.DROP.consumeClick()) {
			act(mc, hold, new PowerPackets.CarryDrop(), PowerPackets.CarryDrop.TYPE);
		}
		while (PowerKeys.ROPE.consumeClick()) {
			act(mc, hold, new PowerPackets.RopeRequest(), PowerPackets.RopeRequest.TYPE);
		}
	}

	/** Sends a request when the Void Trident is held; otherwise only tells the player what is missing. */
	private static void act(Minecraft mc, boolean hold, CustomPacketPayload payload, CustomPacketPayload.Type<?> type) {
		if (mc.player == null || mc.screen != null) {
			return;
		}
		if (!hold) {
			mc.player.displayClientMessage(Component.translatable("spiderultimate.powers.need_trident"), true);
			return;
		}
		if (!ClientPlayNetworking.canSend(type)) {
			mc.player.displayClientMessage(Component.translatable("spiderultimate.powers.no_server"), true);
			return;
		}
		ClientPlayNetworking.send(payload);
	}
}
