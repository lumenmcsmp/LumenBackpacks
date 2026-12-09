package dev.lumenmc.backpacks.power;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.api.ItemContainerView;
import dev.lumenmc.backpacks.api.ItemContainers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Helpers shared by the powers that are not driven by the ticker (the totem source, the ender chest button). */
public final class Powers {
    /** Key in the power's {@link PowerState}: the player's own switch (missing = OFF; only "on" is ever stored). */
    public static final String ENABLED = "enabled";

    private Powers() {}

    /** Whether the switch {@code id} (a power id or {@code Ability#stateId}) is on for this backpack. Off unless somebody turned it on. */
    public static boolean isOn(ItemStack backpack, Identifier id) {
        return new PowerState(backpack, id).getBoolean(ENABLED, false);
    }

    /** Turns the switch on or off. Off is the default, so it is stored by removing the key. */
    public static void setOn(ItemStack backpack, Identifier id, boolean on) {
        PowerState st = new PowerState(backpack, id);
        if (on) st.setBoolean(ENABLED, true);
        else st.remove(ENABLED);
    }

    /**
     * The player's worn backpack when {@code power} is allowed (server config on) and the player switched it on, else
     * {@link ItemStack#EMPTY}.
     */
    public static ItemStack wornWith(ServerPlayer player, BackpackPower power) {
        if (player == null || !player.isAlive()) return ItemStack.EMPTY;
        ItemStack bag = WornBackpack.get(player);
        if (bag.isEmpty() || !BackpackData.isBackpack(bag)) return ItemStack.EMPTY;
        if (!PowerRegistry.isEnabled(power)) return ItemStack.EMPTY;
        if (!isOn(bag, power.id())) return ItemStack.EMPTY;
        return bag;
    }

    /** The backpack's storage followed (optionally) by the shulker boxes inside it, as live views. */
    public static List<ItemContainerView> storageViews(ServerPlayer player, ItemStack bag, boolean includeShulkers) {
        List<ItemContainerView> out = new ArrayList<>();
        for (ItemContainerView v : ItemContainers.backpacksOf(player)) {
            if (v.owner() != bag) continue;
            out.add(v);
            if (includeShulkers) out.addAll(v.children());
            break;
        }
        return out;
    }
}
