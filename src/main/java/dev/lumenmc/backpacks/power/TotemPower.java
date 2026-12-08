package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import dev.lumenmc.backpacks.api.ItemContainerView;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Totem: the totems in the worn backpack (and in the shulker boxes inside it) become available to LumenTotemRefill as a totem source.
 * The power has no tick effect; {@link #take} and {@link #count} are what the source (see {@code compat.TotemBridge}) calls.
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
        o.addProperty("useShulkers", true);
        return o;
    }

    private static List<ItemContainerView> views(ServerPlayer p) {
        BackpackPower self = PowerRegistry.get(ID);
        if (self == null) return List.of();
        ItemStack bag = Powers.wornWith(p, self);
        if (bag.isEmpty()) return List.of();
        return Powers.storageViews(p, bag, Opts.bool(PowerRegistry.configOf(self), "useShulkers", true));
    }

    /** Removes one totem from the backpack (storage first, then its shulker boxes); EMPTY when there is none or the power is off. */
    public static ItemStack take(ServerPlayer p) {
        for (ItemContainerView v : views(p)) {
            List<ItemStack> got = v.extract(s -> s.is(Items.TOTEM_OF_UNDYING), 1);
            if (!got.isEmpty()) return got.get(0);
        }
        return ItemStack.EMPTY;
    }

    public static int count(ServerPlayer p) {
        int n = 0;
        for (ItemContainerView v : views(p)) n += v.count(s -> s.is(Items.TOTEM_OF_UNDYING));
        return n;
    }
}
