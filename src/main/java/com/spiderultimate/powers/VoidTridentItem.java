package com.spiderultimate.powers;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * The Void Trident. Right-click throws it. All of it runs on the server (see {@link VoidTrident}); the client only
 * swings the arm and then sees the flying trident and the Void area.
 */
public class VoidTridentItem extends Item {
	public VoidTridentItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			return VoidTrident.tryThrow(serverPlayer, hand) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		return InteractionResult.FAIL;
	}
}
