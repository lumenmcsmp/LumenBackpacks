package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.power.AutoSwitch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AutoSwitch trigger for melee. */
@Mixin(Player.class)
public abstract class PlayerAttackMixin {
    @Inject(method = "attack", at = @At("HEAD"))
    private void lumenbackpacks$autoSwitch(Entity target, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer p) AutoSwitch.onAttack(p, target);
    }
}
