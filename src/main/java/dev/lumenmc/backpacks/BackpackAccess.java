package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.power.BackpackPower;
import dev.lumenmc.backpacks.power.EnderChestPower;
import dev.lumenmc.backpacks.power.PowerRegistry;
import dev.lumenmc.backpacks.power.PowerState;
import dev.lumenmc.backpacks.power.Powers;
import dev.lumenmc.backpacks.skin.Skins;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Everything the server does with a player's backpack: open it, wear it, take it off, change its look. All entry points validate on the
 * server (the client only ever sends "please"), and every move is a plain transfer of the same stack instance, so nothing is created or
 * lost.
 */
public final class BackpackAccess {
    public static final int NAME_MAX = 40;

    private BackpackAccess() {}

    // ---- opening ----

    /** Opens the backpack in an inventory slot (0 to 40). */
    public static boolean openFromInventory(ServerPlayer player, int slot) {
        return open(player, new BackpackRef.InSlot(slot));
    }

    /** Opens the worn backpack. */
    public static boolean openWorn(ServerPlayer player) {
        return open(player, new BackpackRef.Worn());
    }

    /** What the key and the inventory button do: the worn backpack, else the first one carried (hotbar first). */
    public static boolean openPreferred(ServerPlayer player) {
        if (WornBackpack.has(player)) return openWorn(player);
        int slot = firstCarried(player);
        if (slot >= 0) return openFromInventory(player, slot);
        msg(player, "lumenbackpacks.msg.none");
        return false;
    }

    public static int firstCarried(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i <= Inventory.SLOT_OFFHAND; i++) if (BackpackData.isBackpack(inv.getItem(i))) return i;
        return -1;
    }

    private static boolean open(ServerPlayer player, BackpackRef ref) {
        if (!player.isAlive() || player.isSpectator()) return false;
        ItemStack stack = ref.get(player);
        if (!BackpackData.isBackpack(stack)) return false;
        StackContainer container = new StackContainer(stack, BackpackLayout.TOTAL, BackpackData::read, BackpackData::write, () -> {});
        Config cfg = Config.INSTANCE;
        Identifier skin = Skins.effective(player.registryAccess(), BackpackData.skin(stack));
        boolean worn = ref instanceof BackpackRef.Worn;
        OpenData data = new OpenData(BackpackLayout.effectiveRows(cfg.rows, container.getItems()), cfg.powerSlot, cfg.toolSlot,
                ref instanceof BackpackRef.InSlot s ? s.slot() : -1, worn, skin == null ? LumenBackpacks.id("forest") : skin,
                customName(stack));
        player.openMenu(new ExtendedMenuProvider<OpenData>() {
            @Override
            public OpenData getScreenOpeningData(ServerPlayer p) {
                return data;
            }

            @Override
            public Component getDisplayName() {
                return stack.getHoverName();
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
                return new BackpackMenu(id, inv, data, container, ref);
            }
        });
        return player.containerMenu instanceof BackpackMenu;
    }

    private static String customName(ItemStack stack) {
        Component c = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
        return c == null ? "" : c.getString();
    }

    /** The backpack menu the player has open, if any. */
    public static BackpackMenu openMenu(ServerPlayer player) {
        return player.containerMenu instanceof BackpackMenu m && m.serverContainer() != null ? m : null;
    }

    // ---- wearing ----

    /** Wears the backpack from an inventory slot. Refuses when one is already worn. */
    public static boolean equip(ServerPlayer player, int slot) {
        ItemStack stack = new BackpackRef.InSlot(slot).get(player);
        if (!BackpackData.isBackpack(stack)) return false;
        if (WornBackpack.has(player)) {
            msg(player, "lumenbackpacks.msg.already_worn");
            return false;
        }
        player.closeContainer();
        player.getInventory().setItem(slot, ItemStack.EMPTY);
        WornBackpack.set(player, stack);
        player.getInventory().setChanged();
        msg(player, "lumenbackpacks.msg.worn");
        return true;
    }

    /** Takes the worn backpack off into a free inventory slot. Refuses (and keeps it worn) when the inventory is full. */
    public static boolean unequip(ServerPlayer player) {
        ItemStack stack = WornBackpack.get(player);
        if (stack.isEmpty()) return false;
        Inventory inv = player.getInventory();
        int free = inv.getFreeSlot();
        if (free < 0 || free >= Inventory.INVENTORY_SIZE) {
            msg(player, "lumenbackpacks.msg.no_space");
            return false;
        }
        player.closeContainer();
        WornBackpack.take(player);
        inv.setItem(free, stack);
        msg(player, "lumenbackpacks.msg.taken_off");
        return true;
    }

    /** The screen's wear/take off button: acts on the backpack the player has open, then opens it again. */
    public static boolean toggleWear(ServerPlayer player) {
        BackpackMenu menu = openMenu(player);
        if (menu == null || menu.ref() == null) return false;
        boolean ok;
        if (menu.ref() instanceof BackpackRef.Worn) {
            ok = unequip(player);
            if (ok) openFromInventory(player, firstCarried(player));
            else openWorn(player);
        } else {
            int slot = ((BackpackRef.InSlot) menu.ref()).slot();
            ok = equip(player, slot);
            if (ok) openWorn(player);
            else open(player, menu.ref());
        }
        return ok;
    }

    // ---- appearance ----

    /** Sets the skin and name of the open backpack. An unknown skin is ignored; a blank name clears the custom name. */
    public static boolean setAppearance(ServerPlayer player, Identifier skin, String name) {
        BackpackMenu menu = openMenu(player);
        if (menu == null) return false;
        ItemStack stack = menu.serverContainer().owner();
        if (skin != null && Skins.list(player.registryAccess()).contains(skin)) stack.set(ModComponents.SKIN, skin);
        String n = name == null ? "" : name.strip();
        if (n.length() > NAME_MAX) n = n.substring(0, NAME_MAX);
        if (n.isEmpty()) stack.remove(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
        else stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(n));
        if (menu.ref() instanceof BackpackRef.Worn) WornBackpack.set(player, stack); // re-sync the look to the others
        player.getInventory().setChanged();
        return true;
    }

    // ---- powers ----

    public static final int POWER_TOGGLE = 0;
    public static final int POWER_ENDER = 1;

    /** A button of the open backpack window: switch its power on/off, or open the ender chest (worn backpack with that power only). */
    public static boolean powerAction(ServerPlayer player, int action) {
        if (action == POWER_ENDER) return EnderChestPower.openFromButton(player);
        if (action != POWER_TOGGLE) return false;
        BackpackMenu menu = openMenu(player);
        if (menu == null) return false;
        ItemStack stack = menu.serverContainer().owner();
        BackpackPower power = PowerRegistry.forItem(BackpackData.powerItem(stack));
        if (power == null) return false;
        PowerState st = new PowerState(stack, power.id());
        boolean on = !st.getBoolean(Powers.ENABLED, true);
        if (on) st.remove(Powers.ENABLED);
        else st.setBoolean(Powers.ENABLED, false);
        msg(player, on ? "lumenbackpacks.msg.power_on" : "lumenbackpacks.msg.power_off", BackpackData.powerItem(stack).getHoverName().getString());
        return true;
    }

    // ---- messages ----

    public static void msg(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.literal(Lang.tr(player.clientInformation().language(), key, args)), true);
    }
}
