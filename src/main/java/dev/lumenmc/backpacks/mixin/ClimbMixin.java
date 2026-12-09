package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.client.ClientClimb;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Spider ability, client only: pushing against a wall counts as being on a ladder. */
@Mixin(LivingEntity.class)
public abstract class ClimbMixin {
    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void lumenbackpacks$climb(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && ClientClimb.climbs((LivingEntity) (Object) this)) cir.setReturnValue(true);
    }
}
