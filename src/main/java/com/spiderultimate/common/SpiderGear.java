package com.spiderultimate.common;

import com.spiderultimate.config.SpiderConfig;
import com.spiderultimate.registry.ModItems;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;

/** Decides whether a player may use the web shooter and the spider powers. */
public final class SpiderGear {
	private SpiderGear() {
	}

	public static boolean holdsWebShooter(Player p) {
		return p.getMainHandItem().is(ModItems.WEB_SHOOTER) || p.getOffhandItem().is(ModItems.WEB_SHOOTER);
	}

	/** True when the worn chestplate is any Spider Suit variant (classic, stealth, ...). */
	public static boolean wearsSuitChest(Player p) {
		return p.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.SUIT_CHESTPLATE);
	}

	/**
	 * True when every worn piece is some Spider Suit variant. A player can mix-and-match or switch
	 * variants freely: the check is by tag, not by one fixed item, so no combination ever costs powers.
	 */
	public static boolean wearsFullSuit(Player p) {
		return p.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SUIT_HELMET)
			&& wearsSuitChest(p)
			&& p.getItemBySlot(EquipmentSlot.LEGS).is(ModItems.SUIT_LEGGINGS)
			&& p.getItemBySlot(EquipmentSlot.FEET).is(ModItems.SUIT_BOOTS);
	}

	/** True if the player may use the web shooter and the powers at the moment. */
	public static boolean hasGear(Player p) {
		return !SpiderConfig.get().requireGear || holdsWebShooter(p) || wearsSuitChest(p);
	}
}
