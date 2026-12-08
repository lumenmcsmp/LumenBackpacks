package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.BackpackRules;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hoppers and droppers put chest items into a placed shulker box: keep backpacks (and shulkers holding one) out of it too. */
@Mixin(ShulkerBoxBlockEntity.class)
public abstract class ShulkerBoxBlockEntityMixin {
    @Inject(method = "canPlaceItemThroughFace", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$noBackpack(int slot, ItemStack stack, @Nullable Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (BackpackRules.holdsBackpack(stack, 0)) cir.setReturnValue(false);
    }
}
