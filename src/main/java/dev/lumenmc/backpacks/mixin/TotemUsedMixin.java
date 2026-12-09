package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.power.TotemPower;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The totem has just been used up (the method returns true): the totem upgrade puts the next one in the offhand. */
@Mixin(LivingEntity.class)
public abstract class TotemUsedMixin {
    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"))
    private void lumenbackpacks$refill(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || !((Object) this instanceof ServerPlayer player)) return;
        try {
            TotemPower.refill(player);
        } catch (RuntimeException e) {
            LumenBackpacks.LOGGER.error("Totem refill failed for {}", player.getGameProfile().name(), e);
        }
    }
}
