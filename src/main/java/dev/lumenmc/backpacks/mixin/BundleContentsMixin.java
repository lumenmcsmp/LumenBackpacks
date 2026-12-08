package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.BackpackRules;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Backpacks (and shulker boxes holding one) never go into bundles. */
@Mixin(BundleContents.class)
public abstract class BundleContentsMixin {
    @Inject(method = "canItemBeInBundle", at = @At("HEAD"), cancellable = true)
    private static void lumenbackpacks$noBackpack(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (BackpackRules.holdsBackpack(stack, 0)) cir.setReturnValue(false);
    }
}
