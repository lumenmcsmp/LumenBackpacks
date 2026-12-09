package dev.lumenmc.backpacks.power;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.api.Upgrade;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Runs the powers of worn backpacks. Once every 10 ticks it checks each online player's worn backpack, starts or stops the powers
 * that match the upgrade slots, and ticks each one on its own interval. A power that throws is stopped without touching the others.
 */
public final class PowerTicker {
    private static final int CHECK = 10;
    private static final Map<UUID, Set<Identifier>> ACTIVE = new HashMap<>();

    private PowerTicker() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(PowerTicker::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stop(handler.getPlayer()));
    }

    /** The powers currently running for a player. */
    public static Set<Identifier> activePowers(ServerPlayer player) {
        return Set.copyOf(ACTIVE.getOrDefault(player.getUUID(), Set.of()));
    }

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (now % CHECK != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                update(p, now);
            } catch (RuntimeException e) {
                LumenBackpacks.LOGGER.error("Backpack powers failed for {}; stopping them", p.getGameProfile().name(), e);
                ACTIVE.remove(p.getUUID());
            }
        }
    }

    /** One check-and-tick for a player, as the server tick does it. Public so the headless test can drive it without waiting. */
    public static void update(ServerPlayer p, int now) {
        ItemStack bag = WornBackpack.get(p);
        Map<BackpackPower, ItemStack> wanted = new LinkedHashMap<>();
        if (p.isAlive() && !bag.isEmpty() && BackpackData.isBackpack(bag)) {
            List<ItemStack> items = BackpackData.read(bag);
            for (Upgrade u : Upgrade.values()) {
                ItemStack item = items.get(u.slot());
                BackpackPower power = PowerRegistry.forItem(item);
                if (power != null && PowerRegistry.isEnabled(power)) wanted.put(power, item); // the server config may switch it off
            }
        }
        Set<Identifier> running = ACTIVE.computeIfAbsent(p.getUUID(), k -> new LinkedHashSet<>());
        for (Identifier id : new ArrayList<>(running)) {
            if (wanted.keySet().stream().anyMatch(w -> w.id().equals(id))) continue;
            running.remove(id);
            deactivate(p, bag, id);
        }
        wanted.forEach((power, item) -> {
            try {
                PowerContext ctx = context(p, bag, item, power);
                if (running.add(power.id())) power.onActivate(ctx);
                int interval = Math.max(CHECK, (power.tickInterval() + CHECK - 1) / CHECK * CHECK);
                if (now % interval == 0) power.tick(ctx);
            } catch (RuntimeException e) {
                LumenBackpacks.LOGGER.error("Backpack power {} failed for {}; stopping it", power.id(), p.getGameProfile().name(), e);
                running.remove(power.id());
            }
        });
        if (running.isEmpty()) ACTIVE.remove(p.getUUID());
    }

    /** Stops whatever runs for the player (leaving, dying, taking the backpack off). */
    public static void stop(ServerPlayer p) {
        Set<Identifier> running = ACTIVE.remove(p.getUUID());
        if (running == null) return;
        ItemStack bag = WornBackpack.get(p);
        for (Identifier id : running) deactivate(p, bag, id);
    }

    private static void deactivate(ServerPlayer p, ItemStack bag, Identifier id) {
        BackpackPower power = PowerRegistry.get(id);
        if (power == null) return;
        ItemStack item = ItemStack.EMPTY;
        if (BackpackData.isBackpack(bag)) {
            for (ItemStack s : BackpackData.read(bag)) if (!s.isEmpty() && power.accepts(s)) item = s;
        }
        power.onDeactivate(context(p, bag, item, power));
    }

    private static PowerContext context(ServerPlayer p, ItemStack bag, ItemStack item, BackpackPower power) {
        return new PowerContext(p, bag, item, new PowerState(bag, power.id()), PowerRegistry.configOf(power));
    }
}
