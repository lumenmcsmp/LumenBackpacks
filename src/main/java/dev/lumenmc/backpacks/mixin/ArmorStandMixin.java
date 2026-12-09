package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.api.Backpacks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An armor stand hands its item straight to the player's hand: not a second backpack. */
@Mixin(ArmorStand.class)
public abstract class ArmorStandMixin {
    @Inject(method = "swapItem", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$onlyOne(Player player, EquipmentSlot slot, ItemStack held, InteractionHand hand, CallbackInfoReturnable<Boolean> cir) {
        ItemStack there = ((ArmorStand) (Object) this).getItemBySlot(slot);
        if (player instanceof ServerPlayer sp && !Backpacks.mayAcquire(sp, there, held)) {
            Backpacks.refused(sp);
            cir.setReturnValue(false);
        }
    }
}
