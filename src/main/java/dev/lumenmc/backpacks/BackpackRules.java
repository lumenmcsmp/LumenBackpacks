package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.power.PowerRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

/** Which stack may go in which backpack slot. Used by the menu slots and by the container API, so both agree. */
public final class BackpackRules {
    private BackpackRules() {}

    public static boolean canPlace(int slot, ItemStack stack) {
        if (stack.isEmpty()) return true;
        if (slot >= 0 && slot < BackpackLayout.STORAGE_MAX) return !BackpackData.isBackpack(stack); // shulkers are fine
        if (slot == BackpackLayout.POWER_SLOT) return PowerRegistry.isPowerItem(stack);
        if (slot == BackpackLayout.TOOL_SLOT) return isTool(stack);
        return false;
    }

    public static boolean isTool(ItemStack stack) {
        return !BackpackData.isBackpack(stack) && (stack.has(DataComponents.TOOL) || stack.isDamageableItem());
    }

    /** Largest stack the slot takes: power and tool slots hold one item. */
    public static int maxStack(int slot, ItemStack stack) {
        return slot >= BackpackLayout.STORAGE_MAX ? 1 : stack.getMaxStackSize();
    }
}
