package dev.lumenmc.backpacks.api;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackMenu;
import dev.lumenmc.backpacks.BackpackRef;
import dev.lumenmc.backpacks.BackpackSize;
import dev.lumenmc.backpacks.WornBackpack;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Entry point of the public container API (package {@code dev.lumenmc.backpacks.api}, server side).
 *
 * <p>Typical use by another mod, e.g. "find a totem in the player's shulkers, including the ones inside a backpack":
 * <pre>{@code
 * for (ItemContainerView shulker : ItemContainers.shulkersInBackpacks(player)) {
 *     List<ItemStack> got = shulker.extract(s -> s.is(Items.TOTEM_OF_UNDYING), 1);   // saved for you
 * }
 * }</pre>
 * See {@link ItemContainerView} for the rules (short-lived views, commit after live edits).
 */
public final class ItemContainers {
    private static final List<ItemContainerProvider> PROVIDERS = new CopyOnWriteArrayList<>();

    private ItemContainers() {}

    public static void init() {
        register(BuiltInProviders.BACKPACKS);
        register(BuiltInProviders.SHULKERS);
    }

    /** Teaches the API about another container item. A later registration of the same kind replaces the earlier one. */
    public static void register(ItemContainerProvider provider) {
        PROVIDERS.removeIf(p -> p.kind().equals(provider.kind()));
        PROVIDERS.add(provider);
    }

    /** A view of any registered container item, or empty if the stack is not one. Saves into the stack only. */
    public static Optional<ItemContainerView> viewOf(ItemStack stack) {
        return viewOf(stack, () -> {});
    }

    /** Like {@link #viewOf(ItemStack)} but {@code afterCommit} runs after every save (used to chain to the container's own holder). */
    public static Optional<ItemContainerView> viewOf(ItemStack stack, Runnable afterCommit) {
        if (stack.isEmpty()) return Optional.empty();
        for (ItemContainerProvider p : PROVIDERS) if (p.matches(stack)) return Optional.of(p.open(stack, afterCommit));
        return Optional.empty();
    }

    /** Container items directly inside a view (a backpack's shulker boxes), as views whose saves also save the parent. */
    public static List<ItemContainerView> childrenOf(ItemContainerView parent) {
        List<ItemContainerView> out = new ArrayList<>();
        for (int i = 0; i < parent.size(); i++) {
            ItemStack s = parent.get(i);
            if (s.isEmpty()) continue;
            viewOf(s, parent::commit).ifPresent(v -> out.add(parent.kind().equals(BuiltInProviders.BACKPACK) ? new InBackpack(v, parent) : v));
        }
        return out;
    }

    /**
     * Every backpack the player has: the worn one first, then those in the inventory and offhand. A backpack the player has open is
     * viewed through its open menu, so API changes and the player's own clicks never fight.
     */
    public static List<ItemContainerView> backpacksOf(ServerPlayer player) {
        List<ItemContainerView> out = new ArrayList<>();
        ItemStack worn = WornBackpack.get(player);
        if (BackpackData.isBackpack(worn)) out.add(viewOfBackpack(player, worn));
        Inventory inv = player.getInventory();
        for (int i = 0; i <= Inventory.SLOT_OFFHAND; i++) {
            ItemStack s = new BackpackRef.InSlot(i).get(player);
            if (BackpackData.isBackpack(s)) out.add(viewOfBackpack(player, s));
        }
        return out;
    }

    /** Shulker boxes inside the player's backpacks (worn first). Saving one saves its backpack too. */
    public static List<ItemContainerView> shulkersInBackpacks(ServerPlayer player) {
        List<ItemContainerView> out = new ArrayList<>();
        for (ItemContainerView bag : backpacksOf(player)) {
            for (ItemContainerView child : childrenOf(bag)) if (child.kind().equals(BuiltInProviders.SHULKER)) out.add(child);
        }
        return out;
    }

    /** A container inside a backpack: what goes into it counts against the backpack's size cap too. */
    private record InBackpack(ItemContainerView box, ItemContainerView bag) implements ItemContainerView {
        @Override
        public Identifier kind() {
            return box.kind();
        }

        @Override
        public ItemStack owner() {
            return box.owner();
        }

        @Override
        public int size() {
            return box.size();
        }

        @Override
        public ItemStack get(int slot) {
            return box.get(slot);
        }

        @Override
        public boolean canPlace(int slot, ItemStack stack) {
            if (!box.canPlace(slot, stack)) return false;
            if (stack.isEmpty()) return true;
            long total = 0;
            for (ItemStack s : bag.stacks()) total += BackpackSize.of(s);
            return total + BackpackSize.of(stack) <= BackpackSize.MAX_BYTES;
        }

        @Override
        public void set(int slot, ItemStack stack) {
            if (!canPlace(slot, stack)) throw new IllegalArgumentException("Slot " + slot + " of " + kind() + " does not accept " + stack);
            box.set(slot, stack);
        }

        @Override
        public void commit() {
            box.commit();
        }
    }

    private static ItemContainerView viewOfBackpack(ServerPlayer player, ItemStack bag) {
        BackpackMenu open = player.containerMenu instanceof BackpackMenu m ? m : null;
        if (open != null && open.serverContainer() != null && open.serverContainer().owner() == bag) {
            return BuiltInProviders.wrap(open.serverContainer(), open.totalStorageSlots());
        }
        return BuiltInProviders.BACKPACKS.open(bag, () -> {});
    }
}
