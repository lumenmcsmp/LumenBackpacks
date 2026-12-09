package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.api.Backpacks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shelves swap items straight into the hand or the hotbar: not a second backpack. */
@Mixin(ShelfBlock.class)
public abstract class ShelfBlockMixin {
    @Inject(method = "swapSingleItem", at = @At("HEAD"), cancellable = true)
    private static void lumenbackpacks$single(ItemStack held, Player player, ShelfBlockEntity shelf, int hitSlot, Inventory inventory,
            CallbackInfoReturnable<Boolean> cir) {
        if (player instanceof ServerPlayer sp && !Backpacks.mayAcquire(sp, shelf.getItems().get(hitSlot), inventory.getSelectedItem())) {
            Backpacks.refused(sp);
            cir.setReturnValue(false);
        }
    }

    /** Powered shelves swap the whole hotbar: with a backpack on them, only for a player who has none (and just one on them). */
    @Inject(method = "swapHotbar", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$hotbar(Level level, BlockPos pos, Inventory inventory, CallbackInfoReturnable<Boolean> cir) {
        int onShelves = 0;
        for (BlockPos part : ((ShelfBlock) (Object) this).getAllBlocksConnectedTo(level, pos)) {
            if (level.getBlockEntity(part) instanceof ShelfBlockEntity shelf) {
                for (ItemStack s : shelf.getItems()) if (BackpackData.isBackpack(s)) onShelves++;
            }
        }
        if (onShelves > 0 && inventory.player instanceof ServerPlayer sp && (onShelves > 1 || Backpacks.count(sp) > 0)) {
            Backpacks.refused(sp);
            cir.setReturnValue(false);
        }
    }
}
