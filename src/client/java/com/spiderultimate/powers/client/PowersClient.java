package com.spiderultimate.powers.client;

import com.spiderultimate.powers.PowerPackets;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client entrypoint of the Powers: keys, the requests to the server and the effects. */
public class PowersClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		PowerKeys.init();
		ClientPlayNetworking.registerGlobalReceiver(PowerPackets.GlitchDistort.TYPE,
			(payload, ctx) -> Distortion.start(payload.ticks()));
		ClientPlayNetworking.registerGlobalReceiver(PowerPackets.VoidZone.TYPE,
			(payload, ctx) -> VoidRender.start(payload));
		ClientPlayNetworking.registerGlobalReceiver(PowerPackets.VoidZoneStop.TYPE,
			(payload, ctx) -> VoidRender.stop(payload.id()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> VoidRender.clear());
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath("spiderultimate", "distortion"), Distortion::render);
		VoidRender.init();
		ClientTickEvents.END_CLIENT_TICK.register(PowersClient::tick);
	}

	private static void tick(Minecraft mc) {
		Distortion.tick();
		while (PowerKeys.GLITCH.consumeClick()) {
			send(mc, new PowerPackets.GlitchRequest(), PowerPackets.GlitchRequest.TYPE);
		}
		while (PowerKeys.GRAB.consumeClick()) {
			send(mc, new PowerPackets.CarryGrab(), PowerPackets.CarryGrab.TYPE);
		}
		while (PowerKeys.THROW.consumeClick()) {
			send(mc, new PowerPackets.CarryThrow(), PowerPackets.CarryThrow.TYPE);
		}
		while (PowerKeys.DROP.consumeClick()) {
			send(mc, new PowerPackets.CarryDrop(), PowerPackets.CarryDrop.TYPE);
		}
	}

	/** Sends a request, or tells the player that the server has no Powers. The server checks everything again. */
	private static void send(Minecraft mc, CustomPacketPayload payload, CustomPacketPayload.Type<?> type) {
		if (mc.player == null || mc.screen != null) {
			return;
		}
		if (!ClientPlayNetworking.canSend(type)) {
			mc.player.displayClientMessage(Component.translatable("spiderultimate.powers.no_server"), true);
			return;
		}
		ClientPlayNetworking.send(payload);
	}
}
