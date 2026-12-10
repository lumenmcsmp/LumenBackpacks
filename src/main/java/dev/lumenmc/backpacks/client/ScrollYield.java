package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The mouse wheel over a bundle, or over a shulker box when Easy Shulker Boxes is installed, belongs to that item (it picks which stack to
 * take out), not to the backpack scroll. Without this the backpack scrolled instead and the box could not be used from inside the window.
 */
public final class ScrollYield {
    private static final boolean SHULKER_MOD = FabricLoader.getInstance().isModLoaded("easyshulkerboxes");

    private ScrollYield() {}

    /** True when the wheel should go to the item under the mouse or on the cursor instead of scrolling the backpack. */
    public static boolean itemWantsTheWheel(AbstractContainerScreen<?> screen) {
        if (wants(screen.getMenu().getCarried())) return true;
        Slot hovered = ((AbstractContainerScreenAccessor) screen).lumenbackpacks$hoveredSlot();
        return hovered != null && wants(hovered.getItem());
    }

    static boolean wants(ItemStack stack) {
        if (stack.isEmpty() || ModItems.isOurs(stack)) return false;
        if (stack.has(DataComponents.BUNDLE_CONTENTS)) return true;
        return SHULKER_MOD && stack.has(DataComponents.CONTAINER);
    }
}
