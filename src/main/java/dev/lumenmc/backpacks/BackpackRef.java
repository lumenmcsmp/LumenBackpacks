package dev.lumenmc.backpacks;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Where a player's backpack lives: a slot of the inventory (0 to 40, offhand included) or the worn back slot. */
public sealed interface BackpackRef {
    /** The live stack, or EMPTY if it is not there (any more). */
    ItemStack get(ServerPlayer player);

    record InSlot(int slot) implements BackpackRef {
        @Override
        public ItemStack get(ServerPlayer player) {
            Inventory inv = player.getInventory();
            return slot >= 0 && slot <= Inventory.SLOT_OFFHAND ? inv.getItem(slot) : ItemStack.EMPTY;
        }
    }

    record Worn() implements BackpackRef {
        @Override
        public ItemStack get(ServerPlayer player) {
            return WornBackpack.get(player);
        }
    }
}
