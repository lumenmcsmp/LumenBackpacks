package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.BackpackFilters.Fn;
import dev.lumenmc.backpacks.api.ItemContainerView;
import dev.lumenmc.backpacks.api.ItemContainers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * What happens to what a player picks up, for the WORN backpack only:
 * <ul>
 * <li><b>Save</b> ({@link #store}): what the inventory could not take goes into the backpack. Order: a shulker box inside the backpack
 * that already holds that item, then the backpack's own slots (merging first), then any other shulker box inside it. Insert only: a
 * shulker is never emptied, a backpack never nests, and the size cap of {@link BackpackSize} is respected (the container API checks
 * both). Items are only moved: the stack passed in shrinks by exactly what was stored.</li>
 * <li><b>Void</b> ({@link #voids}): a listed pickup is discarded. Decided by the pickup hook; nothing is kept anywhere.</li>
 * </ul>
 * Both have a global switch in the config and the player's own switch on the backpack ({@link BackpackFilters}).
 */
public final class Pickups {
    private Pickups() {}

    /** The worn backpack when this player's pickups may use it at all (alive, survival-like, wearing a real backpack). */
    private static ItemStack worn(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.hasInfiniteMaterials()) return ItemStack.EMPTY;
        ItemStack bag = WornBackpack.get(p);
        return !bag.isEmpty() && BackpackData.isBackpack(bag) ? bag : ItemStack.EMPTY;
    }

    private static boolean plain(ItemStack stack) {
        return !stack.isEmpty() && !ModItems.isUiFiller(stack) && !BackpackRules.holdsBackpack(stack, 0);
    }

    /** Whether Save is on and says yes for this stack (room not checked). */
    public static boolean wouldStore(ServerPlayer p, ItemStack stack) {
        if (!Config.INSTANCE.overflow.enabled || !plain(stack)) return false;
        ItemStack bag = worn(p);
        return !bag.isEmpty() && BackpackFilters.on(bag, Fn.SAVE) && BackpackFilters.matches(bag, Fn.SAVE, stack);
    }

    /** A shulker box, bundle or the like that holds something: destroying it would destroy what is inside, which was never listed. */
    private static boolean carriesItems(ItemStack stack) {
        var inner = stack.get(DataComponents.CONTAINER);
        if (inner != null && inner.nonEmptyItems().iterator().hasNext()) return true;
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return bundle != null && !bundle.isEmpty();
    }

    /**
     * Whether Void is on for this player and lists this stack. A container that holds items is never voided (only its type is listed,
     * not what is inside), so it is picked up like anything else.
     */
    public static boolean wouldVoid(ServerPlayer p, ItemStack stack) {
        if (!Config.INSTANCE.voidItems.enabled || !plain(stack) || carriesItems(stack)) return false;
        ItemStack bag = worn(p);
        return !bag.isEmpty() && BackpackFilters.on(bag, Fn.VOID) && BackpackFilters.matches(bag, Fn.VOID, stack);
    }

    private static boolean shulker(ItemContainerView v) {
        ItemStack box = v.owner();
        return v.kind().getPath().equals("shulker_box") && !box.has(DataComponents.CONTAINER_LOOT)
                && box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).size() <= v.size();
    }

    /** The backpack's views: [0] its storage, then its usable shulker boxes. Empty when the worn backpack has no live view. */
    private static List<ItemContainerView> views(ServerPlayer p, ItemStack bag) {
        List<ItemContainerView> all = dev.lumenmc.backpacks.power.Powers.storageViews(p, bag, true);
        List<ItemContainerView> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) if (i == 0 || shulker(all.get(i))) out.add(all.get(i));
        return out;
    }

    /**
     * Stores as much of {@code stack} as the worn backpack takes, shrinking it by exactly that amount. Returns how many items moved.
     * Does nothing (0) when Save is off, the stack is filtered out, or nothing is worn.
     */
    public static int store(ServerPlayer p, ItemStack stack) {
        if (!wouldStore(p, stack)) return 0;
        ItemStack bag = worn(p);
        List<ItemContainerView> views = views(p, bag);
        if (views.isEmpty()) return 0;
        int before = stack.getCount();
        ItemStack rest = stack.copy();
        // 1. a shulker that already holds this item
        for (int i = 1; i < views.size() && !rest.isEmpty(); i++) {
            ItemContainerView v = views.get(i);
            ItemStack like = rest;
            if (v.count(s -> ItemStack.isSameItemSameComponents(s, like)) > 0) rest = v.insert(rest);
        }
        // 2. the backpack's own slots
        if (!rest.isEmpty()) rest = views.get(0).insert(rest);
        // 3. any other shulker
        for (int i = 1; i < views.size() && !rest.isEmpty(); i++) rest = views.get(i).insert(rest);
        int moved = before - rest.getCount();
        if (moved > 0) stack.shrink(moved);
        return moved;
    }

    /** Whether some of {@code stack} would fit in the worn backpack (a cheap look, nothing moves). Used by the magnet. */
    public static boolean room(ServerPlayer p, ItemStack stack) {
        if (!wouldStore(p, stack)) return false;
        ItemStack bag = worn(p);
        for (ItemContainerView v : views(p, bag)) {
            for (int i = 0; i < v.size(); i++) {
                ItemStack in = v.get(i);
                if (in.isEmpty() ? v.canPlace(i, stack) : ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) return true;
            }
        }
        return false;
    }

    /** Tells the player what Void discarded (only with {@code voidItems.notify}). */
    public static void voided(ServerPlayer p, ItemStack stack) {
        if (Config.INSTANCE.voidItems.notify) BackpackAccess.msg(p, "lumenbackpacks.msg.voided", stack.getCount(), stack.getHoverName().getString());
    }
}
