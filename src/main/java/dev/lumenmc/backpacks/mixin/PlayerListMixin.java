package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.power.AutoSwitch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The player file is never written with an AutoSwitch exchange pending (autosave, /save-all, leaving, server stop). */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
    @Inject(method = "save", at = @At("HEAD"))
    private void lumenbackpacks$save(ServerPlayer player, CallbackInfo ci) {
        AutoSwitch.restore(player);
    }
}
