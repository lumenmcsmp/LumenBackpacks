package dev.lumenmc.backpacks;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

/**
 * The portable furnace: a real vanilla furnace (its recipes, fuel, speed, experience) that lives in the backpack's {@code custom_data}
 * and not in the world. It is a detached {@link FurnaceBlockEntity} placed far below the world, so the block changes its tick would
 * make (lit / unlit) never reach a real block. The window is the vanilla furnace window.
 *
 * <p>While the window is open the furnace ticks; while it is closed it does not tick, but when it is opened again the time that
 * passed is played back (up to {@link #CATCH_UP_MAX} ticks), so it behaves as if it had kept smelting. Everything is saved on the
 * backpack stack, which is part of the player's own data: the items and the progress are always saved together with the inventory
 * (no crash can leave an item in both places). The stack is updated whenever a slot changes and once a second for the progress.
 */
public final class PortableFurnaces {
    private PortableFurnaces() {}

    public static final String KEY = "lumenbackpacks_furnace";
    /** Longest stretch played back when the window is opened again: 30 minutes. */
    public static final long CATCH_UP_MAX = 20L * 60 * 30;
    private static final String AT = "lumenbackpacks_at";
    private static final BlockPos POS = new BlockPos(0, -30000, 0);
    private static final BlockState STATE = Blocks.FURNACE.defaultBlockState();

    /** A furnace that is not in the world: always valid for whoever holds it, and it tells its owner when a slot changes. */
    public static final class Furnace extends FurnaceBlockEntity {
        private Runnable onItemsChanged = () -> {};

        Furnace() { super(POS, STATE); }

        ContainerData data() { return this.dataAccess; }

        @Override
        public boolean stillValid(Player player) { return true; }

        @Override
        public void setChanged() {
            super.setChanged();
            onItemsChanged.run();
        }

        /** True when it is burning or has something it could still smelt: the only time a tick changes anything. */
        boolean active() {
            return dataAccess.get(AbstractFurnaceBlockEntity.DATA_LIT_TIME) > 0 || !getItem(0).isEmpty() || dataAccess.get(AbstractFurnaceBlockEntity.DATA_COOKING_PROGRESS) > 0;
        }
    }

    private static final class Menu extends FurnaceMenu {
        private final Session session;

        Menu(int id, Inventory inv, Session s) {
            super(id, inv, s.furnace, s.furnace.data());
            this.session = s;
        }

        @Override
        public void removed(Player player) {
            super.removed(player);
            session.save();
            SESSIONS.remove(player.getUUID(), session);
        }
    }

    private static final class Session {
        final ServerPlayer player;
        final ServerLevel level;
        final Furnace furnace;
        final ItemStack bag;
        Menu menu;

        Session(ServerPlayer player, ServerLevel level, Furnace furnace, ItemStack bag) {
            this.player = player;
            this.level = level;
            this.furnace = furnace;
            this.bag = bag;
            furnace.onItemsChanged = this::save;
        }

        void save() {
            if (!BackpackData.isBackpack(bag)) return;
            CompoundTag tag = furnace.saveWithoutMetadata(level.registryAccess());
            tag.putLong(AT, level.getGameTime());
            BackpackData.setTag(bag, KEY, tag);
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(PortableFurnaces::tick);
    }

    /** Loads the furnace saved on this backpack (a new empty one when none) and plays back the time that passed. */
    public static Furnace load(ServerLevel level, ItemStack bag) {
        Furnace f = new Furnace();
        f.setLevel(level);
        CompoundTag tag = BackpackData.tag(bag, KEY);
        if (!tag.isEmpty()) {
            f.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
            long then = tag.getLongOr(AT, level.getGameTime());
            catchUp(level, f, Math.min(CATCH_UP_MAX, Math.max(0, level.getGameTime() - then)));
        }
        return f;
    }

    /** Ticks the furnace {@code ticks} times (stops early when it has nothing left to do). */
    public static void catchUp(ServerLevel level, Furnace f, long ticks) {
        for (long i = 0; i < ticks && f.active(); i++) AbstractFurnaceBlockEntity.serverTick(level, POS, STATE, f);
    }

    public static void open(ServerPlayer player, ItemStack bag) {
        if (!(player.level() instanceof ServerLevel level) || !BackpackData.isBackpack(bag)) return;
        Session old = SESSIONS.remove(player.getUUID());
        if (old != null) old.save();
        Session s = new Session(player, level, load(level, bag), bag);
        SESSIONS.put(player.getUUID(), s);
        s.save();
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> {
            s.menu = new Menu(id, inv, s);
            return s.menu;
        }, Component.translatable("container.furnace")));
        if (s.menu == null) SESSIONS.remove(player.getUUID(), s); // the window did not open
    }

    /** One tick of every furnace whose window is open; once a second the progress is written to the backpack. */
    public static void tick(MinecraftServer server) {
        if (SESSIONS.isEmpty()) return;
        for (var it = SESSIONS.entrySet().iterator(); it.hasNext();) {
            var e = it.next();
            Session s = e.getValue();
            ServerPlayer p = s.player;
            if (p.isRemoved() || s.menu == null || p.containerMenu != s.menu) {
                s.save();
                it.remove();
                continue;
            }
            if (s.furnace.active()) AbstractFurnaceBlockEntity.serverTick(s.level, POS, STATE, s.furnace);
            if (server.getTickCount() % 20 == 0) s.save();
        }
    }

    /** Number of open furnace windows (for tests). */
    public static int openCount() { return SESSIONS.size(); }
}
