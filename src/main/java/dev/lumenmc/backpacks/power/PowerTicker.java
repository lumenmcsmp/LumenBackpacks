package dev.lumenmc.backpacks.power;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.LumenBackpacks;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Runs the powers of worn backpacks. Once every 10 ticks it checks each online player's worn backpack, starts or stops the power
 * that matches the power slot, and ticks it on its own interval. Everything it needs per player is one map entry.
 */
public final class PowerTicker {
    private static final int CHECK = 10;
    private static final Map<UUID, Identifier> ACTIVE = new HashMap<>();

    private PowerTicker() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(PowerTicker::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stop(handler.getPlayer()));
    }

    /** The power currently running for a player, or null. */
    public static Identifier activePower(ServerPlayer player) {
        return ACTIVE.get(player.getUUID());
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (now % CHECK != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                update(p, now);
            } catch (RuntimeException e) {
                LumenBackpacks.LOGGER.error("A backpack power failed for {}; stopping it", p.getGameProfile().name(), e);
                ACTIVE.remove(p.getUUID());
            }
        }
    }

    /** One check-and-tick for a player, as the server tick does it. Public so the headless test can drive it without waiting. */
    public static void update(ServerPlayer p, int now) {
        ItemStack bag = WornBackpack.get(p);
        ItemStack item = bag.isEmpty() || !BackpackData.isBackpack(bag) ? ItemStack.EMPTY : BackpackData.powerItem(bag);
        BackpackPower power = p.isAlive() ? PowerRegistry.forItem(item) : null;
        if (power != null && !PowerRegistry.isEnabled(power)) power = null; // switched off in the server config
        Identifier running = ACTIVE.get(p.getUUID());
        if (running != null && (power == null || !power.id().equals(running))) {
            BackpackPower old = PowerRegistry.get(running);
            ACTIVE.remove(p.getUUID());
            if (old != null) old.onDeactivate(context(p, bag, item, old));
            running = null;
        }
        if (power == null) return;
        PowerContext ctx = context(p, bag, item, power);
        if (running == null) {
            ACTIVE.put(p.getUUID(), power.id());
            power.onActivate(ctx);
        }
        int interval = Math.max(CHECK, (power.tickInterval() + CHECK - 1) / CHECK * CHECK);
        if (now % interval == 0) power.tick(ctx);
    }

    /** Stops whatever runs for the player (leaving, dying, taking the backpack off). */
    public static void stop(ServerPlayer p) {
        Identifier running = ACTIVE.remove(p.getUUID());
        if (running == null) return;
        BackpackPower old = PowerRegistry.get(running);
        ItemStack bag = WornBackpack.get(p);
        if (old != null) old.onDeactivate(context(p, bag, BackpackData.isBackpack(bag) ? BackpackData.powerItem(bag) : ItemStack.EMPTY, old));
    }

    private static PowerContext context(ServerPlayer p, ItemStack bag, ItemStack item, BackpackPower power) {
        return new PowerContext(p, bag, item, new PowerState(bag, power.id()), PowerRegistry.configOf(power));
    }
}
