package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.ability.Ability;
import dev.lumenmc.backpacks.api.Upgrade;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

/** Which stack may go in which backpack slot. Used by the menu slots and by the container API, so both agree. */
public final class BackpackRules {
    private BackpackRules() {}

    public static boolean canPlace(int slot, ItemStack stack) {
        if (stack.isEmpty()) return true;
        if (slot >= 0 && slot < BackpackLayout.STORAGE_MAX) return !holdsBackpack(stack, 0); // shulkers are fine, unless one carries a backpack
        if (isToolSlot(slot)) return isTool(stack);
        if (slot == BackpackLayout.ABILITY_SLOT) return Ability.of(stack) != null;
        Upgrade upgrade = Upgrade.atSlot(slot);
        return upgrade != null && upgrade.accepts(stack); // the retired power slot accepts nothing
    }

    public static boolean isToolSlot(int slot) {
        return slot >= BackpackLayout.TOOL_SLOT && slot < BackpackLayout.TOOL_SLOT + BackpackLayout.TOOL_SLOTS;
    }

    /**
     * Whether the stack is a backpack or carries one inside (a shulker box or bundle some player filled with a backpack, which vanilla
     * allows because a backpack is a chest to it). Such stacks never go into a backpack, so nesting cannot grow.
     */
    public static boolean holdsBackpack(ItemStack stack, int depth) {
        if (stack.isEmpty()) return false;
        if (BackpackData.isBackpack(stack)) return true;
        if (depth > 4) return true; // absurdly deep: refuse
        var inner = stack.get(DataComponents.CONTAINER);
        if (inner != null) for (ItemStack s : inner.nonEmptyItemCopyStream().toList()) if (holdsBackpack(s, depth + 1)) return true;
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) for (ItemStack s : bundle.itemCopies().toList()) if (holdsBackpack(s, depth + 1)) return true;
        return false;
    }

    public static boolean isTool(ItemStack stack) {
        return !BackpackData.isBackpack(stack) && (stack.has(DataComponents.TOOL) || stack.isDamageableItem());
    }

    /** Largest stack the slot takes: everything past the storage holds one item. */
    public static int maxStack(int slot, ItemStack stack) {
        return slot >= BackpackLayout.STORAGE_MAX ? 1 : stack.getMaxStackSize();
    }
}
