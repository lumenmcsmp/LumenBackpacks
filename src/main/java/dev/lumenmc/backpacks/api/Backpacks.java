package dev.lumenmc.backpacks.api;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.power.PowerRegistry;
import dev.lumenmc.backpacks.power.Powers;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;

/**
 * Questions about a player's backpacks: how many they have (a player may only get ONE) and which upgrades a backpack carries.
 *
 * <p>A mod that puts items straight into a player's possession (writing slots, wearing a backpack) must ask {@link #mayAcquire} first.
 * {@code Inventory.add} already refuses a second backpack on its own: it returns false and leaves the stack untouched, as when the
 * inventory is full.
 */
public final class Backpacks {
    private static final Map<ServerPlayer, Integer> LAST_WARNING = new WeakHashMap<>();

    private Backpacks() {}

    // ---- one per player ----

    /**
     * Whether this menu slot is part of what the player has: their inventory (armor and offhand included), or a temporary input that
     * goes back to them when the window closes (crafting grid, anvil / smithing input, trade payment).
     */
    public static boolean isOwnSlot(Player player, AbstractContainerMenu menu, Slot slot) {
        if (slot.container == player.getInventory()) return true;
        if (slot.container instanceof ResultContainer) return false;
        if (slot.container instanceof TransientCraftingContainer) return true;
        if (menu instanceof ItemCombinerMenu) return true;
        return menu instanceof MerchantMenu && slot.index < 2;
    }

    /** Every backpack the player has right now: worn, inventory, offhand, cursor and temporary inputs. Live stacks, no repeats. */
    public static List<ItemStack> held(Player player) {
        List<ItemStack> out = new ArrayList<>();
        add(out, WornBackpack.get(player));
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) add(out, inv.getItem(i));
        addMenu(out, player, player.inventoryMenu);
        if (player.containerMenu != player.inventoryMenu) addMenu(out, player, player.containerMenu);
        return out;
    }

    private static void addMenu(List<ItemStack> out, Player player, AbstractContainerMenu menu) {
        add(out, menu.getCarried());
        for (Slot s : menu.slots) if (s.container != player.getInventory() && isOwnSlot(player, menu, s)) add(out, s.getItem());
    }

    private static void add(List<ItemStack> out, ItemStack s) {
        if (!BackpackData.isBackpack(s)) return;
        for (ItemStack have : out) if (have == s) return;
        out.add(s);
    }

    /** How many backpacks the player has. More than one only for players who had them before the limit, or through creative / admin commands. */
    public static int count(Player player) {
        return held(player).size();
    }

    /**
     * Whether the player may get {@code incoming}. True for anything that is not a backpack, for a backpack they already have (the same
     * stack instance, being moved around) and when they have no other one. {@code leaving} are stacks that go away in the same move
     * (the other half of a swap, an anvil input).
     */
    public static boolean mayAcquire(Player player, ItemStack incoming, ItemStack... leaving) {
        if (!BackpackData.isBackpack(incoming)) return true;
        List<ItemStack> have = held(player);
        for (ItemStack s : have) if (s == incoming) return true;
        for (ItemStack gone : leaving) have.removeIf(s -> s == gone);
        return have.isEmpty();
    }

    /** Tells the player why the backpack stayed where it was (at most once every two seconds: pickup retries every tick). */
    public static void refused(ServerPlayer player) {
        int now = player.level().getServer().getTickCount();
        Integer last = LAST_WARNING.get(player);
        if (last != null && now - last >= 0 && now - last < 40) return;
        LAST_WARNING.put(player, now);
        BackpackAccess.msg(player, "lumenbackpacks.msg.one_only");
    }

    // ---- upgrades and tools ----

    /** The upgrades installed in a backpack (whether or not they are switched on). */
    public static EnumSet<Upgrade> upgrades(ItemStack backpack) {
        EnumSet<Upgrade> out = EnumSet.noneOf(Upgrade.class);
        if (!BackpackData.isBackpack(backpack)) return out;
        List<ItemStack> items = BackpackData.read(backpack);
        for (Upgrade u : Upgrade.values()) if (u.accepts(items.get(u.slot()))) out.add(u);
        return out;
    }

    /** Whether the upgrade works for this player right now: in the WORN backpack, allowed by the server config, switched on. */
    public static boolean isActive(ServerPlayer player, Upgrade upgrade) {
        var power = PowerRegistry.get(upgrade.id());
        return power != null && !Powers.wornWith(player, power).isEmpty();
    }

    /** Copies of the five tool slots (empty stacks included), in slot order. */
    public static List<ItemStack> tools(ItemStack backpack) {
        List<ItemStack> items = BackpackData.read(backpack);
        java.util.ArrayList<ItemStack> out = new java.util.ArrayList<>();
        for (int n = 0; n < BackpackLayout.TOOL_SLOTS; n++) out.add(items.get(BackpackLayout.toolSlot(n)));
        return List.copyOf(out);
    }
}
