package dev.lumenmc.backpacks;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * The retired power gems (0.13 and older). Powers and abilities are plain per-player switches now, so a gem has no use: wherever one is
 * found it is deleted, silently, and NOTHING else is touched. A gem is any stack whose {@code custom_data} says
 * {@code lumenbackpacks:"power_<kind>"}. Gems inside shulker boxes, bundles and backpacks (at any depth) are removed from there: the
 * container keeps every other item in the very same slot.
 */
public final class Gems {
    /** Kinds ever given out as gems (the developers' template included). */
    private static final List<String> KINDS = List.of("core", "magnet", "autofeed", "enderchest", "totem", "autoswitch");
    private static final List<CompoundTag> MARKS = KINDS.stream().map(k -> ModItems.tag("power_" + k)).toList();
    private static final int MAX_DEPTH = 8;

    private Gems() {}

    /**
     * An old gem, built exactly as 0.13 built it. Only for tests and for tools that must recognise one: nothing in the mod gives it out
     * any more. {@code kind} is one of core, magnet, autofeed, enderchest, totem, autoswitch.
     */
    public static ItemStack legacy(String kind) {
        Item base = switch (kind) {
            case "magnet" -> Items.HEART_OF_THE_SEA;
            case "autofeed" -> Items.NAUTILUS_SHELL;
            case "enderchest" -> Items.SHULKER_SHELL;
            case "totem" -> Items.DISC_FRAGMENT_5;
            case "autoswitch" -> Items.POPPED_CHORUS_FRUIT;
            case "core" -> Items.PRISMARINE_CRYSTALS;
            default -> throw new IllegalArgumentException("unknown gem " + kind);
        };
        ItemStack s = new ItemStack(base);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(ModItems.tag("power_" + kind)));
        s.set(DataComponents.MAX_STACK_SIZE, 1);
        return s;
    }

    /** Whether the stack itself is an old gem (what it holds is not looked at). */
    public static boolean isGem(ItemInstance item) {
        CustomData d = item.get(DataComponents.CUSTOM_DATA);
        if (d == null) return false;
        for (CompoundTag mark : MARKS) if (d.matchedBy(mark)) return true;
        return false;
    }

    /** Whether the stack is a gem or holds one at any depth. Reads only, allocates nothing per item. */
    public static boolean has(ItemInstance item) {
        return has(item, 0);
    }

    private static boolean has(ItemInstance item, int depth) {
        if (isGem(item)) return true;
        if (depth > MAX_DEPTH) return false;
        ItemContainerContents c = item.get(DataComponents.CONTAINER);
        if (c != null) for (var t : c.nonEmptyItems()) if (has(t, depth + 1)) return true;
        BundleContents b = item.get(DataComponents.BUNDLE_CONTENTS);
        if (b != null) for (var t : b.items()) if (has(t, depth + 1)) return true;
        return false;
    }

    /**
     * Removes the gems INSIDE this stack (it is edited in place; the stack itself is not examined). Returns whether something changed.
     * Container slots keep their positions: a gem leaves an empty slot, everything else stays where it was.
     */
    public static boolean cleanInside(ItemStack stack) {
        return cleanInside(stack, 0);
    }

    private static boolean cleanInside(ItemStack stack, int depth) {
        if (stack.isEmpty() || depth > MAX_DEPTH) return false;
        boolean changed = false;
        ItemContainerContents c = stack.get(DataComponents.CONTAINER);
        if (c != null && has(stack, 0)) {
            NonNullList<ItemStack> raw = NonNullList.withSize(c.size(), ItemStack.EMPTY);
            c.copyInto(raw);
            if (cleanList(raw, depth + 1)) {
                stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(raw));
                if (BackpackData.isBackpack(stack)) BackpackData.refreshLore(stack);
                changed = true;
            }
        }
        BundleContents b = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (b != null) {
            List<ItemStack> kept = new ArrayList<>();
            boolean touched = false;
            for (ItemStack s : b.itemCopies().toList()) {
                if (isGem(s)) {
                    touched = true;
                    continue;
                }
                touched |= cleanInside(s, depth + 1);
                kept.add(s);
            }
            if (touched) {
                stack.set(DataComponents.BUNDLE_CONTENTS, b.copyWithContents(kept.stream()));
                changed = true;
            }
        }
        return changed;
    }

    /** Empties every gem of the list (in place) and cleans the stacks that stay. Returns whether something changed. */
    public static boolean cleanList(List<ItemStack> items, int depth) {
        boolean changed = false;
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) continue;
            if (isGem(s)) {
                items.set(i, ItemStack.EMPTY);
                changed = true;
            } else changed |= cleanInside(s, depth);
        }
        return changed;
    }

    public static boolean cleanList(List<ItemStack> items) {
        return cleanList(items, 0);
    }

    /** Same for a live container (every change goes through {@code setItem}, so it is saved and synced like any other). */
    public static boolean cleanContainer(Container c) {
        // an unopened loot chest rolls its loot on the first getItem(): that marks the chunk dirty and forces a chunk load, which
        // deadlocks the server thread when this runs while neighbouring chunks are still being generated (watchdog crash)
        if (unrolled(c)) return false;
        boolean changed = false;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty() || !has(s)) continue;
            if (isGem(s)) c.setItem(i, ItemStack.EMPTY);
            else {
                cleanInside(s);
                c.setItem(i, s);
            }
            changed = true;
        }
        return changed;
    }

    /** A container with a loot table that was never rolled: reading any slot would roll it (marks the chunk dirty, may load chunks). */
    public static boolean unrolled(Container c) {
        return c instanceof net.minecraft.world.RandomizableContainer r && r.getLootTable() != null;
    }

    /** Writes a backpack's cleaned contents back when it still carries a gem on disk. True when it did. */
    public static boolean purge(ItemStack backpack) {
        if (!BackpackData.isBackpack(backpack) || !has(backpack)) return false;
        cleanInside(backpack);
        return true;
    }
}
