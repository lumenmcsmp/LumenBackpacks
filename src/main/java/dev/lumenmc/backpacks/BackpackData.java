package dev.lumenmc.backpacks;

import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Reads and writes what a backpack item stack holds. Pure data, no player or menu involved. */
public final class BackpackData {
    private BackpackData() {}

    public static boolean isBackpack(ItemStack stack) {
        return stack.getItem() instanceof BackpackItem;
    }

    /** A fresh list of {@link BackpackLayout#TOTAL} copies of the stored stacks. */
    public static NonNullList<ItemStack> read(ItemStack backpack) {
        NonNullList<ItemStack> items = NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY);
        ItemContainerContents c = backpack.get(ModComponents.CONTENTS);
        if (c != null) c.copyInto(items);
        return items;
    }

    /** Stores the stacks (copied) on the backpack. Slots past {@link BackpackLayout#TOTAL} are ignored. */
    public static void write(ItemStack backpack, List<ItemStack> items) {
        List<ItemStack> trimmed = items.size() > BackpackLayout.TOTAL ? items.subList(0, BackpackLayout.TOTAL) : items;
        ItemContainerContents c = ItemContainerContents.fromItems(trimmed);
        if (c.equals(ItemContainerContents.EMPTY)) backpack.remove(ModComponents.CONTENTS);
        else backpack.set(ModComponents.CONTENTS, c);
    }

    /** The skin id stored on the backpack, or null when it has none (the default applies). */
    public static Identifier skin(ItemStack backpack) {
        return backpack.get(ModComponents.SKIN);
    }

    public static ItemStack powerItem(ItemStack backpack) {
        ItemContainerContents c = backpack.get(ModComponents.CONTENTS);
        if (c == null || c.size() <= BackpackLayout.POWER_SLOT) return ItemStack.EMPTY;
        return read(backpack).get(BackpackLayout.POWER_SLOT);
    }

    public static CompoundTag powerState(ItemStack backpack) {
        CompoundTag t = backpack.get(ModComponents.POWER_STATE);
        return t == null ? new CompoundTag() : t.copy();
    }
}
