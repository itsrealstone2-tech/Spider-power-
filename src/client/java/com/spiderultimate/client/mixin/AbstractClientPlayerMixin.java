package com.spiderultimate.client.mixin;

import com.spiderultimate.client.SuitSkins;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Swaps the skin while the whole Spider Suit is worn (see SuitSkins). Optional: a miss leaves the normal skin. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true, require = 0)
	private void spiderultimate$suitSkin(CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin suit = SuitSkins.override((AbstractClientPlayer) (Object) this, cir.getReturnValue());
		if (suit != null) {
			cir.setReturnValue(suit);
		}
	}
}
