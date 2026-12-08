package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.BackpackRules;
import net.minecraft.world.inventory.ShulkerBoxSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A backpack is a chest to vanilla, which lets chests into shulker boxes. Keep backpacks (and shulkers holding one) out, as before. */
@Mixin(ShulkerBoxSlot.class)
public abstract class ShulkerBoxSlotMixin {
    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$noBackpack(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (BackpackRules.holdsBackpack(stack, 0)) cir.setReturnValue(false);
    }
}
