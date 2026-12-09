package dev.lumenmc.backpacks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.api.Backpacks;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One backpack per player, for window clicks: a click that would bring a second backpack from somewhere else (chest, crafting result...)
 * does nothing, so it stays where it was and a recipe consumes no ingredients. Moving around what the player already has is never
 * blocked.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuMixin {
    @Shadow
    @Final
    public NonNullList<Slot> slots;

    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$onlyOne(int slotIndex, int button, ContainerInput input, Player player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer sp) || slotIndex < 0 || slotIndex >= slots.size()) return;
        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        Slot slot = slots.get(slotIndex);
        ItemStack there = slot.getItem();
        if (!BackpackData.isBackpack(there)) return;
        boolean allowed = switch (input) {
            case CLONE -> !player.hasInfiniteMaterials() || Backpacks.count(player) == 0;
            case PICKUP -> Backpacks.isOwnSlot(player, menu, slot) || lumenbackpacks$mayTake(player, menu, slot, menu.getCarried());
            case SWAP -> Backpacks.isOwnSlot(player, menu, slot) || (button >= 0 && button <= 40
                    && lumenbackpacks$mayTake(player, menu, slot, player.getInventory().getItem(button)));
            // throwing it out of a chest is fine (it never reaches the player); throwing a craft result would still make a second one
            case THROW -> !(slot.container instanceof ResultContainer) || lumenbackpacks$mayTake(player, menu, slot, ItemStack.EMPTY);
            default -> true; // QUICK_MOVE is checked per move below
        };
        if (allowed) return;
        ci.cancel();
        Backpacks.refused(sp);
        menu.broadcastFullState(); // the client guessed the move
    }

    /** Shift-click repeats while the slot refills (crafting), so every single move is checked. */
    @WrapOperation(method = "doClick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;quickMoveStack(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack lumenbackpacks$quickMove(AbstractContainerMenu menu, Player player, int index, Operation<ItemStack> original) {
        Slot slot = menu.slots.get(index);
        if (player instanceof ServerPlayer sp && BackpackData.isBackpack(slot.getItem()) && !Backpacks.isOwnSlot(player, menu, slot)
                && !lumenbackpacks$mayTake(player, menu, slot, ItemStack.EMPTY)) {
            Backpacks.refused(sp);
            menu.broadcastFullState();
            return ItemStack.EMPTY;
        }
        return original.call(menu, player, index);
    }

    private static boolean lumenbackpacks$mayTake(Player player, AbstractContainerMenu menu, Slot slot, ItemStack leaving) {
        // an anvil result replaces its input (renaming your only backpack)
        ItemStack used = menu instanceof ItemCombinerMenu && slot.container instanceof ResultContainer ? menu.slots.get(0).getItem() : ItemStack.EMPTY;
        return Backpacks.mayAcquire(player, slot.getItem(), leaving, used);
    }
}
