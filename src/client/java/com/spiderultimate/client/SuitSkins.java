package com.spiderultimate.client;

import com.spiderultimate.common.SpiderGear;
import com.spiderultimate.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * The Spider Suit is a skin, not armour: while a player wears all four suit pieces, their skin texture is
 * swapped for a full-body suit texture (classic or slim arms, classic or stealth colours). The model type,
 * cape and elytra of the real skin are kept. Everything that renders a player asks AbstractClientPlayer.getSkin():
 * the third-person model, the first-person arm and other players on a server, so one hook covers all of them.
 * No packets are needed: the worn pieces are already synced by vanilla.
 */
public final class SuitSkins {
	private static final String NS = "spiderultimate";
	/** classic, classic_slim, stealth, stealth_slim */
	private static final ClientAsset.Texture[] TEXTURES = new ClientAsset.Texture[4];
	/** 0 = not checked yet, 1 = texture exists, -1 = texture missing (the player keeps the normal skin). */
	private static final byte[] AVAILABLE = new byte[4];

	private SuitSkins() {
	}

	/** The skin to use instead of {@code original}, or null to keep the original. */
	public static PlayerSkin override(AbstractClientPlayer player, PlayerSkin original) {
		if (original == null || !SpiderGear.wearsFullSuit(player)) {
			return null;
		}
		boolean stealth = player.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.SPIDER_SUIT_STEALTH_CHESTPLATE);
		boolean slim = original.model() == PlayerModelType.SLIM;
		ClientAsset.Texture body = texture(stealth, slim);
		if (body == null) {
			return null;
		}
		return new PlayerSkin(body, original.cape(), original.elytra(), original.model(), original.secure());
	}

	/** True while the given player is shown with a suit skin (used by other client code, e.g. the web renderer). */
	public static boolean isSuited(AbstractClientPlayer player) {
		return SpiderGear.wearsFullSuit(player) && texture(false, false) != null;
	}

	private static ClientAsset.Texture texture(boolean stealth, boolean slim) {
		int idx = (stealth ? 2 : 0) + (slim ? 1 : 0);
		if (AVAILABLE[idx] == 0) {
			String name = (stealth ? "stealth" : "classic") + (slim ? "_slim" : "");
			Identifier path = Identifier.fromNamespaceAndPath(NS, "textures/entity/suit/" + name + ".png");
			boolean exists = Minecraft.getInstance().getResourceManager().getResource(path).isPresent();
			AVAILABLE[idx] = (byte) (exists ? 1 : -1);
			if (exists) {
				TEXTURES[idx] = new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath(NS, "suit/" + name), path);
			}
		}
		return AVAILABLE[idx] > 0 ? TEXTURES[idx] : null;
	}
}
