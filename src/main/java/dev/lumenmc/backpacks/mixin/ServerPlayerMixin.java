package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.power.AutoSwitch;
import java.util.OptionalInt;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** AutoSwitch is undone before anything happens to the inventory: dying (before drops and graves) and opening any window. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "die", at = @At("HEAD"))
    private void lumenbackpacks$die(DamageSource source, CallbackInfo ci) {
        AutoSwitch.finish((ServerPlayer) (Object) this);
    }

    @Inject(method = "openMenu", at = @At("HEAD"))
    private void lumenbackpacks$openMenu(MenuProvider provider, CallbackInfoReturnable<OptionalInt> cir) {
        AutoSwitch.restore((ServerPlayer) (Object) this);
    }

    @Inject(method = {"openHorseInventory", "openNautilusInventory"}, at = @At("HEAD"))
    private void lumenbackpacks$openMount(CallbackInfo ci) {
        AutoSwitch.restore((ServerPlayer) (Object) this);
    }
}
