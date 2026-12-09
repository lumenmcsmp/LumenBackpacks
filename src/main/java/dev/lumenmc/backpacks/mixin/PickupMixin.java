package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.Pickups;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Save in backpack: whatever vanilla (and LumenAutoShulker, which has a lower priority number and so runs first) could not place goes to
 * the worn backpack. Late priority on purpose. Only the automatic placement (slot -1) is touched, like picking up from the ground.
 */
@Mixin(value = Inventory.class, priority = 1500)
public abstract class PickupMixin {
    @Inject(method = "add(ILnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"), cancellable = true)
    private void lumenbackpacks$save(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (slot != -1 || stack.isEmpty()) return; // fast path: everything fit, or a placement into a chosen slot
        Inventory inv = (Inventory) (Object) this;
        if (!(inv.player instanceof ServerPlayer sp)) return;
        // like vanilla, any progress counts as "added" (pickup sound, stats, the animation), even when some of it stays behind
        if (Pickups.store(sp, stack) > 0) cir.setReturnValue(true);
    }
}
