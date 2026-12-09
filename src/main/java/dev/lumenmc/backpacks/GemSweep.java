package dev.lumenmc.backpacks;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Finds the retired power gems ({@link Gems}) where they can turn up and deletes them, silently. Players: on joining and every half
 * second (inventory, ender chest, cursor, the worn backpack, whatever window is open: a chest opened by a player is cleaned within
 * ten ticks). Containers in the world: when their chunk loads. Items on the ground: when they load or spawn. A gem inside a shulker box,
 * bundle or backpack is removed from there and every other item stays in its own slot.
 */
public final class GemSweep {
    private static final int EVERY = 10;

    private GemSweep() {}

    public static void init() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sweep(handler.getPlayer()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % EVERY != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                try {
                    sweep(p);
                } catch (RuntimeException e) {
                    LumenBackpacks.LOGGER.error("Gem sweep failed for {}", p.getGameProfile().name(), e);
                }
            }
        });
        // The load callbacks only QUEUE the work; the queue is drained at the end of a tick. MinecraftServer.execute() is NOT a deferral:
        // on the server thread, outside a running task, it runs the task immediately, i.e. inside the chunk/entity load.
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            for (BlockEntity be : chunk.getBlockEntities().values()) if (sweepable(be)) BOXES.add(be);
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity item && Gems.has(item.getItem())) ITEMS.add(item);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> drain());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            BOXES.clear();
            ITEMS.clear();
        });
    }

    private static final java.util.ArrayDeque<BlockEntity> BOXES = new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<ItemEntity> ITEMS = new java.util.ArrayDeque<>();
    /** At most this many queued containers per tick: a world that loads thousands of chests at once is cleaned over a few ticks. */
    static final int BUDGET = 64;

    /** A container block entity whose items can be read without side effects (an unopened loot chest rolls its loot on first read). */
    static boolean sweepable(BlockEntity be) {
        return be instanceof Container c && !Gems.unrolled(c);
    }

    /** Works through the queues (server thread, end of tick). Public for the headless test. */
    public static void drain() {
        for (int n = 0; n < BUDGET && !BOXES.isEmpty(); n++) {
            BlockEntity be = BOXES.poll();
            try {
                // never loads anything: a block entity whose chunk is gone since is skipped
                if (!be.isRemoved() && be.getLevel() != null && be.getLevel().hasChunkAt(be.getBlockPos())) sweepContainer(be);
            } catch (RuntimeException e) {
                LumenBackpacks.LOGGER.error("Gem sweep failed for a container", e);
            }
        }
        for (int n = 0; n < BUDGET && !ITEMS.isEmpty(); n++) {
            ItemEntity item = ITEMS.poll();
            try {
                sweepItem(item);
            } catch (RuntimeException e) {
                LumenBackpacks.LOGGER.error("Gem sweep failed for an item", e);
            }
        }
    }

    /** Test hook: how many containers wait in the queue. */
    public static int queuedBoxes() {
        return BOXES.size();
    }

    /** Test hook: queue a block entity exactly as a chunk load would. */
    public static void queue(BlockEntity be) {
        if (sweepable(be)) BOXES.add(be);
    }

    /** Cleans a block entity that is a container. Public for the headless test. */
    public static boolean sweepContainer(BlockEntity be) {
        return be instanceof Container c && !Gems.unrolled(c) && Gems.cleanContainer(c);
    }

    /** An item on the ground: a gem is discarded, anything else loses the gems it holds. Public for the headless test. */
    public static boolean sweepItem(ItemEntity item) {
        if (item.isRemoved()) return false;
        ItemStack s = item.getItem();
        if (Gems.isGem(s)) {
            item.discard();
            return true;
        }
        if (!Gems.has(s)) return false;
        ItemStack copy = s.copy();
        Gems.cleanInside(copy);
        item.setItem(copy);
        return true;
    }

    /** One pass over everything a player carries or has open. Returns whether anything was removed. Public for the headless test. */
    public static boolean sweep(ServerPlayer p) {
        boolean changed = Gems.cleanContainer(p.getInventory());
        changed |= Gems.cleanContainer(p.getEnderChestInventory());
        AbstractContainerMenu menu = p.containerMenu;
        ItemStack carried = menu.getCarried();
        if (Gems.isGem(carried)) {
            menu.setCarried(ItemStack.EMPTY);
            changed = true;
        } else if (Gems.has(carried)) {
            Gems.cleanInside(carried);
            changed = true;
        }
        for (Slot slot : menu.slots) {
            if (slot.container instanceof net.minecraft.world.entity.player.Inventory) continue; // done above
            ItemStack s = slot.getItem();
            if (s.isEmpty() || !Gems.has(s)) continue;
            if (Gems.isGem(s)) slot.set(ItemStack.EMPTY);
            else {
                Gems.cleanInside(s);
                slot.set(s);
            }
            changed = true;
        }
        changed |= Gems.purge(WornBackpack.get(p));
        if (changed) {
            menu.broadcastChanges();
            p.inventoryMenu.broadcastChanges();
        }
        return changed;
    }
}
