package com.spiderultimate.powers;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Every power belongs to the Void Trident. A power only works while the player holds the Void Trident in the main
 * hand; this is checked on the server for every request and every tick of an active power.
 */
public final class TridentGate {
	private TridentGate() {
	}

	/** True while the player holds the Void Trident in the main hand. */
	public static boolean holds(ServerPlayer player) {
		return player.getMainHandItem().is(PowerItems.VOID_TRIDENT);
	}

	/** Returns true (and tells the player) when the power must not work because the Void Trident is not held. */
	public static boolean deny(ServerPlayer player) {
		if (holds(player)) {
			return false;
		}
		player.displayClientMessage(Component.translatable("spiderultimate.powers.need_trident"), true);
		return true;
	}
}
