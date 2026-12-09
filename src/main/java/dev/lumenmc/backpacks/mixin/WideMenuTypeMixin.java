package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.client.WideClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client only. A generic_9x6 window the server announced as the wide backpack (see {@code WidePayload}) gets the wide menu and screen
 * instead of the fixed 6-row chest; any other window, including every chest of the game, is untouched.
 */
@Mixin(MenuScreens.class)
public abstract class WideMenuTypeMixin {
    @Inject(method = "create", at = @At("HEAD"), cancellable = true)
    private static void lumenbackpacks$wide(MenuType<?> type, Minecraft minecraft, int containerId, Component title, CallbackInfo ci) {
        if (type != MenuType.GENERIC_9x6 || !WideClient.pending() || minecraft.player == null) return;
        WideClient.open(minecraft, containerId, title);
        ci.cancel();
    }
}
