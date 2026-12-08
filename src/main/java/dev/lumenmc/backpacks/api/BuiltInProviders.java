package dev.lumenmc.backpacks.api;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.BackpackRules;
import dev.lumenmc.backpacks.BackpackSize;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.StackContainer;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/** The two kinds of container this mod knows: backpacks and shulker boxes. */
final class BuiltInProviders {
    static final Identifier BACKPACK = LumenBackpacks.id("backpack");
    static final Identifier SHULKER = Identifier.withDefaultNamespace("shulker_box");
    static final int SHULKER_SLOTS = 27;

    private BuiltInProviders() {}

    static boolean isShulker(ItemStack s) {
        return s.getCount() == 1 && s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
    }

    static final ItemContainerProvider BACKPACKS = new ItemContainerProvider() {
        @Override
        public Identifier kind() {
            return BACKPACK;
        }

        @Override
        public boolean matches(ItemStack stack) {
            return BackpackData.isBackpack(stack);
        }

        @Override
        public ItemContainerView open(ItemStack stack, Runnable afterCommit) {
            StackContainer c = new StackContainer(stack, BackpackLayout.TOTAL, BackpackData::read, BackpackData::write, afterCommit);
            return wrap(c);
        }
    };

    /** A backpack view over an already-built container: ALL effective storage slots (not just the visible window), not power/tool. */
    static ItemContainerView wrap(StackContainer c) {
        return wrap(c, BackpackLayout.effectiveSize(Config.INSTANCE.storageSlots, c.getItems()));
    }

    /** Same, with an explicit size (the open menu's own, so the API and the window agree). */
    static ItemContainerView wrap(StackContainer c, int size) {
        return new StackContainerView(BACKPACK, c, size, (slot, s) -> BackpackRules.canPlace(slot, s) && BackpackSize.fits(c.getItems(), slot, s));
    }

    static final ItemContainerProvider SHULKERS = new ItemContainerProvider() {
        @Override
        public Identifier kind() {
            return SHULKER;
        }

        @Override
        public boolean matches(ItemStack stack) {
            return isShulker(stack);
        }

        @Override
        public ItemContainerView open(ItemStack stack, Runnable afterCommit) {
            StackContainer c = new StackContainer(stack, SHULKER_SLOTS, BuiltInProviders::readShulker, BuiltInProviders::writeShulker, afterCommit);
            return new StackContainerView(SHULKER, c, SHULKER_SLOTS, (slot, s) -> s.isEmpty() || s.getItem().canFitInsideContainerItems() && !BackpackRules.holdsBackpack(s, 0));
        }
    };

    private static List<ItemStack> readShulker(ItemStack box) {
        var items = net.minecraft.core.NonNullList.withSize(SHULKER_SLOTS, ItemStack.EMPTY);
        box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(items);
        return items;
    }

    private static void writeShulker(ItemStack box, List<ItemStack> items) {
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items.subList(0, Math.min(items.size(), SHULKER_SLOTS))));
    }
}
