package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.Config;
import dev.lumenmc.backpacks.LumenBackpacks;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** All powers. Other mods call {@link #register} from their initializer. */
public final class PowerRegistry {
    private static final Map<Identifier, BackpackPower> POWERS = new LinkedHashMap<>();

    private PowerRegistry() {}

    public static void init() {
        register(new MagnetPower());
        register(new AutofeedPower());
        register(new EnderChestPower());
        register(new TotemPower());
        register(new AutoSwitchPower());
    }

    /** Adds a power. Its default options are added to the config file. Registering an id twice replaces the first. */
    public static synchronized void register(BackpackPower power) {
        if (POWERS.put(power.id(), power) != null) LumenBackpacks.LOGGER.warn("Backpack power {} registered twice, using the last", power.id());
        Config.INSTANCE.powerConfig(power.id().toString(), defaultsOf(power));
    }

    public static synchronized BackpackPower get(Identifier id) {
        return POWERS.get(id);
    }

    public static synchronized List<BackpackPower> all() {
        return new ArrayList<>(POWERS.values());
    }

    /** The power an item activates, or null. The first registered power that accepts the item wins. */
    public static synchronized BackpackPower forItem(ItemStack item) {
        if (item.isEmpty()) return null;
        for (BackpackPower p : POWERS.values()) if (p.accepts(item)) return p;
        return null;
    }

    public static boolean isPowerItem(ItemStack item) {
        return forItem(item) != null;
    }

    /** The power's defaults with the common {@code enabled} switch first (the power may define its own). */
    static JsonObject defaultsOf(BackpackPower power) {
        JsonObject out = new JsonObject();
        out.addProperty("enabled", true);
        power.defaultConfig().entrySet().forEach(e -> out.add(e.getKey(), e.getValue().deepCopy()));
        return out;
    }

    /** Whether the server config lets the power run at all ({@code powers.<id>.enabled}). */
    public static boolean isEnabled(BackpackPower power) {
        return Opts.bool(configOf(power), "enabled", true);
    }

    /** The power's options as configured (defaults filled in). */
    public static JsonObject configOf(BackpackPower power) {
        return Config.INSTANCE.powerConfig(power.id().toString(), defaultsOf(power));
    }
}
