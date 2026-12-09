package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.power.AutoSwitch;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * AutoSwitch is undone before the player's own inventory actions. Injected after the hop to the server thread (these handlers are first
 * called on the network thread).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PacketListenerMixin {
    private static final String ON_SERVER_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Shadow
    public ServerPlayer player;

    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER))
    private void lumenbackpacks$click(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        AutoSwitch.restore(player);
    }

    @Inject(method = "handlePlaceRecipe", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER))
    private void lumenbackpacks$recipe(ServerboundPlaceRecipePacket packet, CallbackInfo ci) {
        AutoSwitch.restore(player);
    }

    @Inject(method = "handlePickItemFromBlock", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER))
    private void lumenbackpacks$pickBlock(ServerboundPickItemFromBlockPacket packet, CallbackInfo ci) {
        AutoSwitch.restore(player);
    }

    @Inject(method = "handlePickItemFromEntity", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER))
    private void lumenbackpacks$pickEntity(ServerboundPickItemFromEntityPacket packet, CallbackInfo ci) {
        AutoSwitch.restore(player);
    }

    @Inject(method = "handleSetCarriedItem", at = @At(value = "INVOKE", target = ON_SERVER_THREAD, shift = At.Shift.AFTER))
    private void lumenbackpacks$slot(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        if (packet.getSlot() >= 0 && packet.getSlot() < 9) AutoSwitch.onSlotChange(player, packet.getSlot());
    }
}
