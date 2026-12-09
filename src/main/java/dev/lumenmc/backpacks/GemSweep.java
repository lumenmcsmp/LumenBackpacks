package dev.lumenmc.backpacks;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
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
        // the callbacks only queue the work: touching containers or entities while a chunk is still loading is not safe
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            List<BlockEntity> boxes = new ArrayList<>();
            for (BlockEntity be : chunk.getBlockEntities().values()) if (be instanceof Container) boxes.add(be);
            if (boxes.isEmpty()) return;
            level.getServer().execute(() -> {
                for (BlockEntity be : boxes) if (!be.isRemoved()) sweepContainer(be);
            });
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity item && Gems.has(item.getItem())) level.getServer().execute(() -> sweepItem(item));
        });
    }

    /** Cleans a block entity that is a container. Public for the headless test. */
    public static boolean sweepContainer(BlockEntity be) {
        return be instanceof Container c && Gems.cleanContainer(c);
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
