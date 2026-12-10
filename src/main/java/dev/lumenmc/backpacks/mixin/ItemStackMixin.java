package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.ModItems;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A dropped backpack survives fire, lava, cactus, explosions and lightning (a vanilla chest item would be destroyed, taking the contents with it). */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Inject(method = "canBeHurtBy", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$fireProof(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        // fire, lava, cactus, explosions, lightning...: everything but /kill and the void (those bypass invulnerability anyway)
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && (ModItems.isBackpack((ItemStack) (Object) this) || dev.lumenmc.backpacks.bucket.BackpackBucket.isBucket((ItemStack) (Object) this))) cir.setReturnValue(false);
    }
}
