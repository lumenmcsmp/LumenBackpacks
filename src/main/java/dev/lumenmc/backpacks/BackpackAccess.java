package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.api.Upgrade;
import dev.lumenmc.backpacks.power.AutoSwitch;
import dev.lumenmc.backpacks.power.EnderChestPower;
import dev.lumenmc.backpacks.power.PowerRegistry;
import dev.lumenmc.backpacks.power.Powers;
import dev.lumenmc.backpacks.skin.Skins;
import dev.lumenmc.backpacks.net.OpenedPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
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

    /** The inventory slot holding exactly this stack instance, or -1. */
    private static int slotOf(ServerPlayer player, ItemStack stack) {
        Inventory inv = player.getInventory();
        for (int i = 0; i <= Inventory.SLOT_OFFHAND; i++) if (inv.getItem(i) == stack) return i;
        return -1;
    }

    private static boolean open(ServerPlayer player, BackpackRef ref) {
        if (!player.isAlive() || player.isSpectator()) return false;
        // BEFORE the contents are read: a window loaded with an AutoSwitch exchange pending would save the stale copy over the tool
        AutoSwitch.restore(player);
        ItemStack stack = ref.get(player);
        if (!BackpackData.isBackpack(stack)) return false;
        StackContainer container = new StackContainer(stack, BackpackLayout.TOTAL, BackpackData::read, BackpackData::write, () -> {});
        Config cfg = Config.INSTANCE;
        Identifier skin = Skins.effective(BackpackData.skin(stack));
        boolean worn = ref instanceof BackpackRef.Worn;
        boolean wide = WideUi.wants.test(player);
        // the control row: all five tools for the chest window and for wide clients that know wide_v2; wide clients of 0.12 keep three
        int mode = !cfg.fiveToolRow ? BackpackView.MODE_CLASSIC : !wide ? BackpackView.MODE_ROW
                : WideUi.five.test(player) ? BackpackView.MODE_WIDE5 : BackpackView.MODE_CLASSIC;
        OpenData data = new OpenData(BackpackLayout.effectiveSize(cfg.storageSlots, container.getItems()), cfg.powerSlot, cfg.toolSlot,
                ref instanceof BackpackRef.InSlot s ? s.slot() : -1, worn, skin == null ? LumenBackpacks.id("forest") : skin,
                customName(stack), wide, mode);
        // a plain vanilla chest window: every client can show it (clients with the mod and the option get all rows at once)
        if (data.wide()) WideUi.announce(player, data.visibleRows() + 1, mode == BackpackView.MODE_WIDE5);
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new BackpackMenu(id, inv, data, container, ref), stack.getHoverName()));
        boolean open = player.containerMenu instanceof BackpackMenu;
        if (data.wide() && !open) WideUi.announce(player, 0, false);
        // clients that have the mod add their own buttons on top of the vanilla window
        if (open && ServerPlayNetworking.canSend(player, OpenedPayload.TYPE)) {
            ServerPlayNetworking.send(player, new OpenedPayload(player.containerMenu.containerId, worn, data.skin(), data.name()));
        }
        return open;
    }

    private static String customName(ItemStack stack) {
        Component c = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
        return c == null ? "" : c.getString();
    }

    /** The backpack menu the player has open, if any. */
    public static BackpackMenu openMenu(ServerPlayer player) {
        return player.containerMenu instanceof BackpackMenu m ? m : null;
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
        AutoSwitch.finish(player); // a borrowed tool goes back into the backpack before it comes off
        ItemStack stack = WornBackpack.get(player);
        if (stack.isEmpty()) return false;
        Inventory inv = player.getInventory();
        int free = inv.getFreeSlot();
        if (free < 0 || free >= Inventory.INVENTORY_SIZE) {
            msg(player, "lumenbackpacks.msg.no_space");
            return false;
        }
        player.closeContainer(); // returns the cursor item to the inventory: it may take the slot found above, so look again
        WornBackpack.take(player);
        int slot = inv.getFreeSlot();
        if (slot >= 0 && slot < Inventory.INVENTORY_SIZE) inv.setItem(slot, stack);
        else if (!inv.add(stack)) player.level().addFreshEntity(player.createItemStackToDrop(stack, false, false)); // never overwrite what is in a slot, never lose the backpack
        msg(player, "lumenbackpacks.msg.taken_off");
        return true;
    }

    /**
     * Wear / take off. With a backpack window open it acts on that backpack and reopens it; otherwise (the inventory button, the command)
     * it takes the worn one off, or wears the first one carried.
     */
    public static boolean toggleWear(ServerPlayer player) {
        BackpackMenu menu = openMenu(player);
        if (menu == null || menu.ref() == null) {
            if (WornBackpack.has(player)) return unequip(player);
            int slot = firstCarried(player);
            if (slot < 0) {
                msg(player, "lumenbackpacks.msg.none");
                return false;
            }
            return equip(player, slot);
        }
        boolean ok;
        if (menu.ref() instanceof BackpackRef.Worn) {
            ItemStack taken = WornBackpack.get(player);
            ok = unequip(player);
            if (ok) openFromInventory(player, slotOf(player, taken)); // this very backpack, not just the first one carried
            else openWorn(player);
        } else {
            int slot = ((BackpackRef.InSlot) menu.ref()).slot();
            ok = equip(player, slot);
            if (ok) openWorn(player);
            else open(player, menu.ref());
        }
        return ok;
    }

    /**
     * Right click with a backpack in hand (the vanilla way, no mod needed). With {@code rightClickEquips} (default) it wears the backpack
     * when the back slot is free, otherwise it opens it; Shift flips that. A second backpack while one is worn simply opens.
     */
    public static boolean useInHand(ServerPlayer player, InteractionHand hand) {
        int slot = hand == InteractionHand.OFF_HAND ? Inventory.SLOT_OFFHAND : player.getInventory().getSelectedSlot();
        if (!BackpackData.isBackpack(player.getInventory().getItem(slot))) return false;
        boolean wantWear = Config.INSTANCE.rightClickEquips ^ player.isShiftKeyDown();
        if (wantWear && !WornBackpack.has(player)) return equip(player, slot);
        return openFromInventory(player, slot);
    }

    // ---- appearance ----

    /** Sets the skin and name of the open backpack. An unknown skin is ignored; a blank name clears the custom name. */
    public static boolean setAppearance(ServerPlayer player, Identifier skin, String name) {
        BackpackMenu menu = openMenu(player);
        if (menu == null) return false;
        ItemStack stack = menu.serverContainer().owner();
        if (skin != null && Skins.list().contains(skin)) BackpackData.setSkin(stack, skin);
        String n = name == null ? "" : name.strip();
        if (n.length() > NAME_MAX) n = n.substring(0, NAME_MAX);
        if (n.isEmpty()) stack.remove(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
        else stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(n));
        if (menu.ref() instanceof BackpackRef.Worn) WornBackpack.set(player, stack); // re-sync the look to the others
        player.getInventory().setChanged();
        menu.refreshUi();
        return true;
    }

    /** The window's look button: next (or previous) skin, keeping the name. */
    public static boolean cycleSkin(ServerPlayer player, int step) {
        BackpackMenu menu = openMenu(player);
        if (menu == null) return false;
        ItemStack stack = menu.serverContainer().owner();
        Identifier next = Skins.list().cycle(Skins.effective(BackpackData.skin(stack)), step);
        return next != null && setAppearance(player, next, customName(stack));
    }

    /** Whether this player's client can show the look picker. Replaceable by the headless test. */
    public static java.util.function.Predicate<ServerPlayer> lookPicker =
            p -> net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p, dev.lumenmc.backpacks.net.OpenLookPayload.TYPE);

    /** The look icon of the window: the picker for clients with the mod, the next skin ({@code step}) for the rest. */
    public static boolean look(ServerPlayer player, int step) {
        BackpackMenu menu = openMenu(player);
        if (menu == null) return false;
        if (!lookPicker.test(player)) return cycleSkin(player, step);
        ItemStack stack = menu.serverContainer().owner();
        Identifier skin = Skins.effective(BackpackData.skin(stack));
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new dev.lumenmc.backpacks.net.OpenLookPayload(
                menu.containerId, skin == null ? LumenBackpacks.id("forest") : skin, customName(stack)));
        return true;
    }

    /** Hides or shows the worn backpack on the wearer's back (for everybody who sees them, and for them). It stays worn and keeps working. */
    public static boolean toggleHidden(ServerPlayer player) {
        ItemStack worn = WornBackpack.get(player);
        if (worn.isEmpty()) {
            msg(player, "lumenbackpacks.msg.hide_needs_worn");
            return false;
        }
        boolean now = !BackpackData.hidden(worn);
        BackpackData.setHidden(worn, now);
        WornBackpack.set(player, worn); // re-sync the look
        player.getInventory().setChanged();
        msg(player, now ? "lumenbackpacks.msg.hidden" : "lumenbackpacks.msg.shown");
        BackpackMenu menu = openMenu(player);
        if (menu != null) menu.refreshUi();
        return true;
    }

    // ---- powers ----

    /** Action of {@code PowerRequest}: open the ender chest (worn backpack with that upgrade only). */
    public static final int POWER_ENDER = 1;

    public static boolean powerAction(ServerPlayer player, int action) {
        return action == POWER_ENDER && EnderChestPower.openFromButton(player);
    }

    /** The powers page's switch of a power: turns it on or off for the open backpack (all start off). False when the server turned it off. */
    public static boolean toggleUpgrade(ServerPlayer player, Upgrade upgrade) {
        return toggle(player, upgrade.id(), upgrade.nameKey(), PowerRegistry.isEnabled(upgrade.id()));
    }

    private static boolean toggle(ServerPlayer player, Identifier id, String nameKey, boolean serverAllows) {
        BackpackMenu menu = openMenu(player);
        if (menu == null || !serverAllows) return false;
        ItemStack bag = menu.serverContainer().owner();
        boolean on = !Powers.isOn(bag, id);
        Powers.setOn(bag, id, on);
        BackpackData.refreshLore(bag); // the tooltip lists what is on
        msg(player, on ? "lumenbackpacks.msg.power_on" : "lumenbackpacks.msg.power_off", Lang.tr(player.clientInformation().language(), nameKey));
        return true;
    }

    /** The filters page's switch: Save in backpack / Void for the open backpack (the player's own switch, kept on the backpack). */
    public static boolean toggleFilter(ServerPlayer player, BackpackFilters.Fn fn) {
        BackpackMenu menu = openMenu(player);
        if (menu == null) return false;
        ItemStack bag = menu.serverContainer().owner();
        boolean on = !BackpackFilters.on(bag, fn);
        BackpackFilters.setOn(bag, fn, on);
        msg(player, on ? "lumenbackpacks.msg.power_on" : "lumenbackpacks.msg.power_off", Lang.tr(player.clientInformation().language(), "lumenbackpacks.ui.fn." + fn.key));
        return true;
    }

    /** White list <-> black list of one function. */
    public static boolean toggleFilterMode(ServerPlayer player, BackpackFilters.Fn fn) {
        BackpackMenu menu = openMenu(player);
        if (menu == null) return false;
        ItemStack bag = menu.serverContainer().owner();
        BackpackFilters.setWhite(bag, fn, !BackpackFilters.white(bag, fn));
        return true;
    }

    // ---- messages ----

    public static void msg(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.literal(Lang.tr(player.clientInformation().language(), key, args)), true);
    }
}
