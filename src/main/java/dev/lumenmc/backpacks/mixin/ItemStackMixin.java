package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.ModItems;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A dropped backpack survives fire and lava (a vanilla chest would burn, taking the contents with it). */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Inject(method = "canBeHurtBy", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$fireProof(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (source.is(DamageTypeTags.IS_FIRE) && ModItems.isBackpack((ItemStack) (Object) this)) cir.setReturnValue(false);
    }
}
