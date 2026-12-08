package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.power.PowerTicker;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;

/** Death and respawn: a worn backpack behaves like the inventory (drops unless keepInventory) and never vanishes. */
public final class BackpackEvents {
    private BackpackEvents() {}

    public static void init() {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer p) onDeath(p);
        });
        // New player object after death or the End portal: carry the worn backpack over (nothing is left to carry after a real drop).
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            ItemStack worn = WornBackpack.get(oldPlayer);
            if (!worn.isEmpty()) WornBackpack.set(newPlayer, worn);
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> Config.save()); // powers added their default options by now
    }

    /** Drops the worn backpack, contents and all, as an ordinary (fire proof) item unless the keepInventory rule is on. */
    static void onDeath(ServerPlayer p) {
        PowerTicker.stop(p);
        ItemStack worn = WornBackpack.get(p);
        if (worn.isEmpty()) return;
        if (p.level().getGameRules().get(GameRules.KEEP_INVENTORY)) return;
        WornBackpack.take(p);
        ItemEntity drop = p.createItemStackToDrop(worn, true, false);
        if (drop == null || !p.level().addFreshEntity(drop)) {
            LumenBackpacks.LOGGER.warn("Could not drop {}'s backpack, keeping it worn", p.getGameProfile().name());
            WornBackpack.set(p, worn); // could not drop: keep it rather than lose it
        }
    }
}
