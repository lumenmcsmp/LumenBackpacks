package dev.lumenmc.backpacks.power;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.api.ItemContainerView;
import dev.lumenmc.backpacks.api.ItemContainers;
import dev.lumenmc.backpacks.api.Upgrade;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Helpers shared by the powers that are not driven by the ticker (the totem source, the ender chest button). */
public final class Powers {
    /** Key in the power's {@link PowerState}: the player's own on/off switch (missing = on). */
    public static final String ENABLED = "enabled";

    private Powers() {}

    /**
     * The player's worn backpack when it carries {@code power}'s item and the power is allowed (server config on, player's switch on),
     * else {@link ItemStack#EMPTY}.
     */
    public static ItemStack wornWith(ServerPlayer player, BackpackPower power) {
        if (player == null || !player.isAlive()) return ItemStack.EMPTY;
        ItemStack bag = WornBackpack.get(player);
        if (bag.isEmpty() || !BackpackData.isBackpack(bag)) return ItemStack.EMPTY;
        List<ItemStack> items = BackpackData.read(bag);
        if (java.util.Arrays.stream(Upgrade.values()).noneMatch(u -> PowerRegistry.forItem(items.get(u.slot())) == power)) return ItemStack.EMPTY;
        if (!PowerRegistry.isEnabled(power)) return ItemStack.EMPTY;
        if (!new PowerState(bag, power.id()).getBoolean(ENABLED, true)) return ItemStack.EMPTY;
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
