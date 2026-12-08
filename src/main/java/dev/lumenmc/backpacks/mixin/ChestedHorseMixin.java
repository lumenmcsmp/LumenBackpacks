package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.ModItems;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A tamed donkey, mule or llama without a chest takes a chest item from the player's hand and consumes it. A backpack is a chest item:
 * it would be eaten with all its contents. The horse ignores it instead (PASS), so the right click falls through to the normal
 * backpack use (wear or open).
 */
@Mixin(AbstractChestedHorse.class)
public abstract class ChestedHorseMixin {
    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$keepBackpack(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (ModItems.isBackpack(player.getItemInHand(hand))) cir.setReturnValue(InteractionResult.PASS);
    }
}
