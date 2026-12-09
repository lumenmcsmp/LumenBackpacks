package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.api.Backpacks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One backpack per player, for everything that goes through the inventory: pickup, /give, graves, other mods. */
@Mixin(Inventory.class)
public abstract class InventoryMixin {
    @Shadow
    @Final
    public Player player;

    /** Refuses like a full inventory (false, stack untouched); in creative this also keeps vanilla from voiding the stack. */
    @Inject(method = "add(ILnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$onlyOne(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (player instanceof ServerPlayer sp && !Backpacks.mayAcquire(sp, stack)) {
            Backpacks.refused(sp);
            cir.setReturnValue(false);
        }
    }

    /**
     * The cursor, the crafting grid and the like hand the player back their OWN items when a window closes, so the limit does not apply
     * (a player with two from before must not drop one just by closing the inventory). Vanilla splits the stack before adding it, which
     * would lose a refused backpack, so backpacks are put back here: a free slot, else at the feet where they never despawn.
     */
    @Inject(method = "placeItemBackInInventory(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)V", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$giveBack(ItemStack stack, boolean sendPacket, Prediction prediction, CallbackInfo ci) {
        if (!BackpackData.isBackpack(stack) || !(player instanceof ServerPlayer sp)) return;
        ci.cancel();
        Inventory self = (Inventory) (Object) this;
        int slot = self.getFreeSlot();
        if (slot >= 0) {
            self.setItem(slot, stack.copyAndClear());
            if (sendPacket) sp.connection.send(self.createInventoryUpdatePacket(slot));
            return;
        }
        ItemEntity drop = sp.createItemStackToDrop(stack.copyAndClear(), false, false);
        if (drop == null) return;
        drop.setUnlimitedLifetime();
        sp.level().addFreshEntity(drop);
    }
}
