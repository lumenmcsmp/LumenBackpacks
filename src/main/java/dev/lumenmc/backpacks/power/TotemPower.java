package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.api.ItemContainerView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/**
 * Totem: right after a totem saves the player, the next one goes to the empty offhand. It is taken from the loose inventory, the shulker
 * boxes in the inventory, the worn backpack and the shulker boxes inside it. Exactly one totem moves; a box keeps everything else.
 * (The inventory part comes from our standalone LumenTotemRefill, MIT. With that mod also installed nothing happens twice: both only
 * fill an empty offhand.)
 */
public final class TotemPower implements BackpackPower {
    public static final Identifier ID = LumenBackpacks.id("totem");

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean accepts(ItemStack item) {
        return ModItems.isPower(item, ModItems.TOTEM);
    }

    @Override
    public int tickInterval() {
        return 200;
    }

    @Override
    public JsonObject defaultConfig() {
        JsonObject o = new JsonObject();
        o.addProperty("useShulkers", true); // shulker boxes in the inventory and inside the backpack
        o.addProperty("looseFirst", true); // false = shulker boxes before loose totems
        o.addProperty("notify", true);
        return o;
    }

    /** Called after a totem was used up. Fills an empty offhand when the upgrade is active; true when it did. */
    public static boolean refill(ServerPlayer player) {
        if (!player.getItemInHand(InteractionHand.OFF_HAND).isEmpty() || !active(player)) return false;
        ItemStack totem = take(player);
        if (totem.isEmpty()) return false;
        player.setItemInHand(InteractionHand.OFF_HAND, totem);
        player.containerMenu.broadcastChanges();
        if (Opts.bool(config(), "notify", true)) BackpackAccess.msg(player, "lumenbackpacks.msg.totem", count(player));
        return true;
    }

    private static boolean active(ServerPlayer p) {
        BackpackPower self = PowerRegistry.get(ID);
        return self != null && !Powers.wornWith(p, self).isEmpty();
    }

    private static JsonObject config() {
        return PowerRegistry.configOf(PowerRegistry.get(ID));
    }

    /** Removes one totem from wherever the upgrade looks; EMPTY when there is none or the upgrade is not active. */
    public static ItemStack take(ServerPlayer p) {
        if (!active(p)) return ItemStack.EMPTY;
        boolean boxes = Opts.bool(config(), "useShulkers", true);
        boolean looseFirst = Opts.bool(config(), "looseFirst", true);
        Inventory inv = p.getInventory();
        Supplier<ItemStack> loose = () -> {
            for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
                if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) return inv.getItem(i).split(1);
            }
            return ItemStack.EMPTY;
        };
        Supplier<ItemStack> inventoryBoxes = () -> {
            for (int i = 0; boxes && i < Inventory.INVENTORY_SIZE; i++) {
                if (!isShulker(inv.getItem(i))) continue;
                ItemStack got = takeFrom(inv.getItem(i));
                if (!got.isEmpty()) {
                    inv.setChanged();
                    return got;
                }
            }
            return ItemStack.EMPTY;
        };
        List<ItemContainerView> views = views(p, boxes);
        Supplier<ItemStack> backpack = () -> views.isEmpty() ? ItemStack.EMPTY : extract(views.subList(0, 1));
        Supplier<ItemStack> backpackBoxes = () -> views.isEmpty() ? ItemStack.EMPTY : extract(views.subList(1, views.size()));
        for (Supplier<ItemStack> source : looseFirst ? List.of(loose, inventoryBoxes, backpack, backpackBoxes)
                : List.of(inventoryBoxes, loose, backpackBoxes, backpack)) {
            ItemStack got = source.get();
            if (!got.isEmpty()) return got;
        }
        return ItemStack.EMPTY;
    }

    /** Spare totems everywhere the upgrade looks. */
    public static int count(ServerPlayer p) {
        if (!active(p)) return 0;
        boolean boxes = Opts.bool(config(), "useShulkers", true);
        Inventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(Items.TOTEM_OF_UNDYING)) n += s.getCount();
            else if (boxes && isShulker(s)) {
                for (ItemStack in : contents(s)) if (in.is(Items.TOTEM_OF_UNDYING)) n += in.getCount();
            }
        }
        for (ItemContainerView v : views(p, boxes)) n += v.count(s -> s.is(Items.TOTEM_OF_UNDYING));
        return n;
    }

    /** The backpack's storage followed by its shulker boxes. */
    private static List<ItemContainerView> views(ServerPlayer p, boolean boxes) {
        BackpackPower self = PowerRegistry.get(ID);
        ItemStack bag = self == null ? ItemStack.EMPTY : Powers.wornWith(p, self);
        return bag.isEmpty() ? new ArrayList<>() : Powers.storageViews(p, bag, boxes);
    }

    private static ItemStack extract(List<ItemContainerView> views) {
        for (ItemContainerView v : views) {
            List<ItemStack> got = v.extract(s -> s.is(Items.TOTEM_OF_UNDYING), 1);
            if (!got.isEmpty()) return got.get(0);
        }
        return ItemStack.EMPTY;
    }

    /** A single box only: a stack of boxes (LumenStackableShulkers stacks empty ones) is never written. */
    private static boolean isShulker(ItemStack s) {
        return s.getCount() == 1 && s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
    }

    private static NonNullList<ItemStack> contents(ItemStack box) {
        ItemContainerContents c = box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        // at least 27, never fewer than the component holds: writing back a shorter list would delete the extra items
        NonNullList<ItemStack> items = NonNullList.withSize(Math.max(27, c.size()), ItemStack.EMPTY);
        c.copyInto(items);
        return items;
    }

    private static ItemStack takeFrom(ItemStack box) {
        NonNullList<ItemStack> items = contents(box);
        for (ItemStack s : items) {
            if (!s.is(Items.TOTEM_OF_UNDYING)) continue;
            ItemStack one = s.split(1);
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
            return one;
        }
        return ItemStack.EMPTY;
    }
}
