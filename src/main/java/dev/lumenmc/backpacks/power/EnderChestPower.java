package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.compat.EnderAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Portable ender chest: with the worn backpack carrying the item, the backpack window has an "Ender chest" button and (config) the open
 * key with Shift held opens it too. It has no tick effect; everything happens on request, on the server. The chest is the player's own
 * vanilla ender chest inventory, so nothing is copied.
 */
public final class EnderChestPower implements BackpackPower {
    public static final Identifier ID = LumenBackpacks.id("enderchest");

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean accepts(ItemStack item) {
        return ModItems.isPower(item, ModItems.ENDERCHEST);
    }

    @Override
    public int tickInterval() {
        return 200;
    }

    @Override
    public JsonObject defaultConfig() {
        JsonObject o = new JsonObject();
        o.addProperty("button", true); // button in the backpack window
        o.addProperty("shiftKey", true); // Shift + the open-backpack key / inventory button
        o.addProperty("useEnderChestMod", true); // follow LumenEnderChest's rules (cooldown, dimensions) when that mod is installed
        return o;
    }

    private static JsonObject config() {
        return PowerRegistry.configOf(PowerRegistry.get(ID));
    }

    /** Whether the player can open the chest from the backpack right now (power item worn, allowed, switched on). */
    public static boolean available(ServerPlayer p) {
        BackpackPower self = PowerRegistry.get(ID);
        return self != null && !Powers.wornWith(p, self).isEmpty();
    }

    /** The window button was pressed. */
    public static boolean openFromButton(ServerPlayer p) {
        if (!available(p) || !Opts.bool(config(), "button", true)) {
            BackpackAccess.msg(p, "lumenbackpacks.msg.ender_unavailable");
            return false;
        }
        return EnderAccess.open(p, Opts.bool(config(), "useEnderChestMod", true));
    }

    /** The open key was pressed: with Shift held and the power available, opens the chest instead of the backpack. True when handled. */
    public static boolean openFromKey(ServerPlayer p) {
        if (!p.isShiftKeyDown() || !available(p) || !Opts.bool(config(), "shiftKey", true)) return false;
        EnderAccess.open(p, Opts.bool(config(), "useEnderChestMod", true));
        return true;
    }
}
