package dev.lumenmc.backpacks.api;

import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The five upgrades. Each one has its own fixed slot in the backpack that accepts only its item; all of them can be installed (and
 * running) at the same time. The order is the slot order: never reorder, it would move players' items.
 */
public enum Upgrade {
    MAGNET(ModItems.MAGNET),
    AUTOFEED(ModItems.AUTOFEED),
    TOTEM(ModItems.TOTEM),
    ENDERCHEST(ModItems.ENDERCHEST),
    AUTOSWITCH(ModItems.AUTOSWITCH);

    private final String kind;

    Upgrade(String kind) {
        this.kind = kind;
    }

    /** The item kind: {@code ModItems.power(kind())}, custom_data {@code {lumenbackpacks:"power_<kind>"}}. */
    public String kind() {
        return kind;
    }

    /** The power id (also its config section). */
    public Identifier id() {
        return LumenBackpacks.id(kind);
    }

    /** Index of its slot in {@code BackpackData.read(backpack)}. */
    public int slot() {
        return BackpackLayout.UPGRADE_SLOT + ordinal();
    }

    public boolean accepts(ItemStack stack) {
        return ModItems.isPower(stack, kind);
    }

    /** The upgrade this item is, or null. */
    public static @Nullable Upgrade of(ItemStack stack) {
        for (Upgrade u : values()) if (u.accepts(stack)) return u;
        return null;
    }

    /** The upgrade that lives at a layout index, or null. */
    public static @Nullable Upgrade atSlot(int slot) {
        int i = slot - BackpackLayout.UPGRADE_SLOT;
        return i >= 0 && i < values().length ? values()[i] : null;
    }
}
