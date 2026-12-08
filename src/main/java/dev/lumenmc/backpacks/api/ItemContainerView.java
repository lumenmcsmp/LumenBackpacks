package dev.lumenmc.backpacks.api;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * A safe, mutable view of the slots of an item that holds items (a backpack, a shulker box...). Get one from {@link ItemContainers}.
 *
 * <p>Rules for callers:
 * <ul>
 *   <li>Views are short lived: take one, do the work in the same tick, drop it. Do not keep it across ticks.</li>
 *   <li>{@link #get} and {@link #stacks()} hand out the LIVE stacks. Changing one (shrink, grow) is fine but you must call
 *       {@link #commit()} afterwards; {@link #set}, {@link #insert} and {@link #extract} commit by themselves.</li>
 *   <li>{@link #set} refuses a stack the container does not accept ({@link #canPlace}); nothing is changed then.</li>
 *   <li>Nothing is ever created or destroyed by the view: what you take out is exactly what leaves the container.</li>
 *   <li>Server side only (the player's real inventory lives there).</li>
 * </ul>
 */
public interface ItemContainerView {
    /** What kind of container this is, e.g. {@code lumenbackpacks:backpack} or {@code minecraft:shulker_box}. */
    Identifier kind();

    /** The item that holds the contents (live). Changing the view changes its components. */
    ItemStack owner();

    /** Number of usable slots; valid slot indexes are 0 to size()-1. */
    int size();

    /** The live stack in a slot (EMPTY when none). */
    ItemStack get(int slot);

    /** Whether the slot accepts the stack. Always true for an empty stack. */
    boolean canPlace(int slot, ItemStack stack);

    /** Replaces a slot's content and saves. Throws {@link IllegalArgumentException} when {@link #canPlace} is false. */
    void set(int slot, ItemStack stack);

    /** Writes live changes to the owner (and to whatever holds the owner, e.g. the backpack around a shulker). */
    void commit();

    /** The live stacks of every slot, empty ones included, in slot order. */
    default Iterable<ItemStack> stacks() {
        return () -> new java.util.Iterator<>() {
            private int i;

            @Override
            public boolean hasNext() {
                return i < size();
            }

            @Override
            public ItemStack next() {
                return get(i++);
            }
        };
    }

    /** Live non-empty stacks matching the filter. */
    default List<ItemStack> find(Predicate<ItemStack> filter) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : stacks()) if (!s.isEmpty() && filter.test(s)) out.add(s);
        return out;
    }

    /** Total count of matching items. */
    default int count(Predicate<ItemStack> filter) {
        int n = 0;
        for (ItemStack s : find(filter)) n += s.getCount();
        return n;
    }

    /**
     * Puts as much of {@code stack} as fits (merging into matching stacks first, then empty slots) and returns what did not fit.
     * The argument is not modified. Saves when something moved.
     */
    default ItemStack insert(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack rest = stack.copy();
        boolean changed = false;
        for (int i = 0; i < size() && !rest.isEmpty(); i++) {
            ItemStack in = get(i);
            if (in.isEmpty() || !ItemStack.isSameItemSameComponents(in, rest) || !canPlace(i, rest)) continue;
            int room = Math.min(in.getMaxStackSize(), maxStackFor(i, in)) - in.getCount();
            if (room <= 0) continue;
            int moved = Math.min(room, rest.getCount());
            in.grow(moved);
            rest.shrink(moved);
            changed = true;
        }
        for (int i = 0; i < size() && !rest.isEmpty(); i++) {
            if (!get(i).isEmpty() || !canPlace(i, rest)) continue;
            int moved = Math.min(rest.getCount(), maxStackFor(i, rest));
            set(i, rest.split(moved));
            changed = false; // set() already saved
        }
        if (changed) commit();
        return rest;
    }

    /** Largest stack a slot takes for the given stack. */
    default int maxStackFor(int slot, ItemStack stack) {
        return stack.getMaxStackSize();
    }

    /** Takes up to {@code max} items matching the filter out of the container and returns them (possibly several stacks merged by type). */
    default List<ItemStack> extract(Predicate<ItemStack> filter, int max) {
        List<ItemStack> out = new ArrayList<>();
        int left = max;
        boolean changed = false;
        for (int i = 0; i < size() && left > 0; i++) {
            ItemStack in = get(i);
            if (in.isEmpty() || !filter.test(in)) continue;
            ItemStack taken = in.split(Math.min(left, in.getCount()));
            left -= taken.getCount();
            out.add(taken);
            changed = true;
        }
        if (changed) commit();
        return out;
    }

    /** Container items directly inside this one (a backpack's shulkers), as views that commit through this one. */
    default List<ItemContainerView> children() {
        return ItemContainers.childrenOf(this);
    }
}
