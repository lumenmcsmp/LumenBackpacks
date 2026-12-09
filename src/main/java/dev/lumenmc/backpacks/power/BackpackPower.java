package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * A power: what a worn backpack does while its item sits in its upgrade slot (see {@code api.Upgrade}; several run at the same
 * time). Registered with {@link PowerRegistry#register}. Powers run on the server only, and only for WORN backpacks.
 *
 * <p>Lifecycle per player: {@link #onActivate} when the power starts (backpack put on with the item in place, or the item put in),
 * {@link #tick} every {@link #tickInterval()} ticks, {@link #onDeactivate} when it stops for any reason (item removed, backpack taken
 * off, player left). A power must not keep references to the player or the context between calls; keep state in
 * {@link PowerContext#state()} instead, which persists on the backpack.
 */
public interface BackpackPower {
    /** Unique id; also the key of the power's section in {@code config/lumenbackpacks.json}. */
    Identifier id();

    /** Whether this item is the power's item (see {@code api.Upgrade}). */
    boolean accepts(ItemStack item);

    /** Ticks between two {@link #tick} calls, rounded up to a multiple of 10. Default 20 (once a second). */
    default int tickInterval() {
        return 20;
    }

    /** The power's options with their default values. Written to the config the first time, then read from there ({@link PowerContext#config()}). */
    default JsonObject defaultConfig() {
        return new JsonObject();
    }

    default void onActivate(PowerContext ctx) {}

    default void tick(PowerContext ctx) {}

    default void onDeactivate(PowerContext ctx) {}
}
