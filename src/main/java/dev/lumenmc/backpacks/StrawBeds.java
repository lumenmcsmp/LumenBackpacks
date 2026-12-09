package dev.lumenmc.backpacks;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The straw bed button: puts a vanilla straw bed (one use, Overworld only) in the free space next to the player, uses it with the
 * game's own bed code (so every sleeping rule is vanilla's) and takes it away again. The bed never replaces a block, never drops and is
 * never an item. Every bed placed is written to {@code <world>/lumenbackpacks/strawbeds.json} first and removed from there once its
 * blocks are gone, so a crash, a disconnect, a death or a stopped server can never leave one behind: the file is swept at start, when
 * a chunk loads and by a tick check.
 */
public final class StrawBeds {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** A bed that is not slept in after this many ticks is removed anyway (a night takes about 100 once asleep). */
    private static final int MAX_AGE = 20 * 60 * 5;
    private static final double MAX_DISTANCE_SQ = 6 * 6;

    /** One deployed bed. Positions are the two blocks of the bed. */
    static final class Entry {
        String player;
        String dimension;
        int footX, footY, footZ, headX, headY, headZ;
        long placedAt;
        /** In memory only: the player object that placed it (a fallback when the player list does not know it, never for a removed one). */
        transient ServerPlayer who;

        BlockPos foot() {
            return new BlockPos(footX, footY, footZ);
        }

        BlockPos head() {
            return new BlockPos(headX, headY, headZ);
        }
    }

    private static final List<Entry> ACTIVE = new ArrayList<>();
    private static final Map<UUID, Long> LAST_USE = new HashMap<>();
    private static Path file;

    private StrawBeds() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(StrawBeds::sweepAll);
        ServerLifecycleEvents.SERVER_STOPPING.register(StrawBeds::sweepAll);
        ServerTickEvents.END_SERVER_TICK.register(StrawBeds::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            removeFor(server, handler.getPlayer().getUUID());
            LAST_USE.remove(handler.getPlayer().getUUID());
        });
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            if (ACTIVE.isEmpty()) return;
            var cp = chunk.getPos();
            for (Entry e : new ArrayList<>(ACTIVE)) {
                if (e.dimension.equals(level.dimension().identifier().toString())
                        && (new ChunkPosKey(e.foot()).matches(cp.x(), cp.z()) || new ChunkPosKey(e.head()).matches(cp.x(), cp.z()))) {
                    remove(level.getServer(), e);
                }
            }
        });
    }

    private record ChunkPosKey(BlockPos pos) {
        boolean matches(int cx, int cz) {
            return (pos.getX() >> 4) == cx && (pos.getZ() >> 4) == cz;
        }
    }

    // ---- the button ----

    /** Result of {@link #deploy}, for the caller and the tests. */
    public enum Result { OK, DISABLED, COOLDOWN, NO_HAY, NO_SPACE, FORBIDDEN, NOT_NOW }

    /**
     * The button's action. {@code from} is the open backpack's container (searched for hay when the config asks for it), may be null.
     * Messages are sent here.
     */
    public static Result deploy(ServerPlayer player, StackContainer from) {
        Config.StrawBed cfg = Config.INSTANCE.strawBed;
        if (!cfg.enabled) return fail(player, Result.DISABLED, "lumenbackpacks.msg.bed_disabled");
        if (!player.isAlive() || player.isSleeping() || player.isPassenger() || player.isSpectator()) return fail(player, Result.NOT_NOW, "lumenbackpacks.msg.bed_not_now");
        ServerLevel level = player.level();
        long now = level.getGameTime();
        Long last = LAST_USE.get(player.getUUID());
        long cooldown = cfg.cooldownSeconds * 20L;
        if (last != null && now >= last && now - last < cooldown) {
            BackpackAccess.msg(player, "lumenbackpacks.msg.bed_cooldown", (cooldown - (now - last) + 19) / 20);
            return Result.COOLDOWN;
        }
        if (!player.mayBuild()) return fail(player, Result.FORBIDDEN, "lumenbackpacks.msg.bed_forbidden");
        Hay hay = null;
        if (cfg.requireHayBale) {
            hay = findHay(player, from);
            if (hay == null) return fail(player, Result.NO_HAY, "lumenbackpacks.msg.bed_no_hay");
        }
        Entry spot = findSpot(player, level);
        if (spot == null) return fail(player, Result.NO_SPACE, "lumenbackpacks.msg.bed_no_space");
        if (level.getServer().isUnderSpawnProtection(level, spot.foot(), player) || level.getServer().isUnderSpawnProtection(level, spot.head(), player)) {
            return fail(player, Result.FORBIDDEN, "lumenbackpacks.msg.bed_forbidden");
        }

        LAST_USE.put(player.getUUID(), now);
        spot.player = player.getUUID().toString();
        spot.placedAt = now;
        spot.who = player;
        Direction dir = directionOf(spot);
        ACTIVE.add(spot);
        save(level.getServer()); // written BEFORE the blocks exist: whatever happens next, the sweep knows about this bed
        BlockState base = Blocks.STRAW_BED.defaultBlockState().setValue(AbstractBedBlock.FACING, dir);
        level.setBlock(spot.foot(), base.setValue(AbstractBedBlock.PART, BedPart.FOOT), 18);
        level.setBlock(spot.head(), base.setValue(AbstractBedBlock.PART, BedPart.HEAD), 18);
        boolean slept = false;
        try {
            BlockState headState = level.getBlockState(spot.head());
            if (headState.is(Blocks.STRAW_BED)) {
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(spot.head()), Direction.UP, spot.head(), false);
                InteractionResult r = headState.useWithoutItem(level, player, hit);
                slept = player.isSleeping() && r.consumesAction();
            }
        } finally {
            if (!slept) remove(level.getServer(), spot); // vanilla said no (daytime, monsters, Nether...): nothing stays
        }
        if (!slept) return Result.NOT_NOW;
        if (hay != null) hay.take();
        return Result.OK;
    }

    private static Result fail(ServerPlayer player, Result r, String key) {
        BackpackAccess.msg(player, key);
        return r;
    }

    // ---- hay ----

    private record Hay(ServerPlayer player, StackContainer container, int slot, int invSlot) {
        void take() {
            if (container != null && slot >= 0) {
                container.removeItem(slot, 1);
                container.setChanged();
                container.save();
            } else if (invSlot >= 0) {
                player.getInventory().getItem(invSlot).shrink(1);
                player.getInventory().setChanged();
            }
        }
    }

    private static Hay findHay(ServerPlayer player, StackContainer from) {
        if (from != null) {
            for (int i = 0; i < BackpackLayout.STORAGE_MAX && i < from.getContainerSize(); i++) {
                if (from.getItem(i).is(Items.HAY_BLOCK)) return new Hay(player, from, i, -1);
            }
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(Items.HAY_BLOCK) && !ModItems.isUiFiller(inv.getItem(i))) return new Hay(player, null, -1, i);
        }
        return null;
    }

    // ---- where ----

    private static Direction directionOf(Entry e) {
        int dx = Integer.signum(e.headX - e.footX), dz = Integer.signum(e.headZ - e.footZ);
        return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Two free blocks in a row on solid floor next to the player (facing first), or null. Never a block that is not air. */
    static Entry findSpot(ServerPlayer player, ServerLevel level) {
        BlockPos feet = player.blockPosition();
        Direction facing = player.getDirection();
        Direction[] order = {facing, facing.getClockWise(), facing.getCounterClockWise(), facing.getOpposite()};
        for (int dy : new int[]{0, 1, -1}) {
            for (Direction dir : order) {
                BlockPos foot = feet.relative(dir).above(dy);
                BlockPos head = foot.relative(dir);
                if (!free(level, foot, player) || !free(level, head, player)) continue;
                Entry e = new Entry();
                e.dimension = level.dimension().identifier().toString();
                e.footX = foot.getX();
                e.footY = foot.getY();
                e.footZ = foot.getZ();
                e.headX = head.getX();
                e.headY = head.getY();
                e.headZ = head.getZ();
                return e;
            }
        }
        return null;
    }

    private static boolean free(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)) return false;
        if (!level.getBlockState(pos).isAir() || !level.getFluidState(pos).isEmpty()) return false;
        if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        // no creature standing in the bed's space (the player themselves is fine: sleeping moves them onto the bed)
        AABB box = new AABB(pos);
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player).isEmpty();
    }

    // ---- cleanup ----

    /** Every server tick (public for the tests). */
    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        long now = server.overworld().getGameTime();
        for (Entry e : new ArrayList<>(ACTIVE)) {
            ServerPlayer who = playerOf(server, e);
            boolean keep = who != null && who.isAlive() && who.isSleeping()
                    && who.level().dimension().identifier().toString().equals(e.dimension)
                    && who.distanceToSqr(Vec3.atCenterOf(e.foot())) <= MAX_DISTANCE_SQ
                    && now - e.placedAt < MAX_AGE;
            if (!keep) remove(server, e);
        }
    }

    private static ServerPlayer playerOf(MinecraftServer server, Entry e) {
        try {
            ServerPlayer listed = server.getPlayerList().getPlayer(UUID.fromString(e.player));
            if (listed != null) return listed;
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return e.who != null && !e.who.isRemoved() ? e.who : null;
    }

    public static void removeFor(MinecraftServer server, UUID id) {
        for (Entry e : new ArrayList<>(ACTIVE)) if (id.toString().equals(e.player)) remove(server, e);
    }

    /** The entry's blocks are removed only where they are still a straw bed; anything else there is somebody's and stays. */
    static void remove(MinecraftServer server, Entry e) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(e.dimension)));
        if (level != null && level.hasChunkAt(e.foot()) && level.hasChunkAt(e.head())) {
            ServerPlayer who = playerOf(server, e);
            if (who != null && who.isSleeping() && who.getSleepingPos().filter(p -> p.equals(e.foot()) || p.equals(e.head())).isPresent()) {
                who.stopSleepInBed(false, true); // wakes them while the bed still exists, so they stand up in a sane place
            }
            for (BlockPos pos : new BlockPos[]{e.foot(), e.head()}) {
                if (level.getBlockState(pos).is(Blocks.STRAW_BED)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
            }
        } else if (level != null) {
            return; // chunk not loaded: stays in the file, the chunk load event finishes it
        }
        ACTIVE.remove(e);
        save(server);
    }

    /** Server start, stop: every bed of the file goes (chunks are loaded for it when needed). */
    public static void sweepAll(MinecraftServer server) {
        if (!loaded) load(server);
        for (Entry e : new ArrayList<>(ACTIVE)) {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(e.dimension)));
            if (level != null) {
                level.getChunk(e.foot().getX() >> 4, e.foot().getZ() >> 4);
                level.getChunk(e.head().getX() >> 4, e.head().getZ() >> 4);
            }
            remove(server, e);
        }
        // a dimension that no longer exists: nothing to clean there
        ACTIVE.removeIf(e -> server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(e.dimension))) == null);
        save(server);
    }

    // ---- the file ----

    private static boolean loaded;

    public static Path path(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("lumenbackpacks").resolve("strawbeds.json");
    }

    private static void load(MinecraftServer server) {
        loaded = true;
        Path p = path(server);
        ACTIVE.clear();
        try {
            if (Files.exists(p)) {
                List<Entry> list = GSON.fromJson(Files.readString(p), new TypeToken<List<Entry>>() {}.getType());
                if (list != null) for (Entry e : list) if (e != null && e.dimension != null) ACTIVE.add(e);
            }
        } catch (Exception ex) {
            LumenBackpacks.LOGGER.error("Could not read {}", p, ex);
        }
    }

    static void save(MinecraftServer server) {
        Path p = path(server);
        try {
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling("strawbeds.json.tmp");
            Files.writeString(tmp, GSON.toJson(ACTIVE));
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception ex) {
            LumenBackpacks.LOGGER.error("Could not save {}", p, ex);
        }
    }

    // ---- for the tests ----

    /** Beds that are deployed and not yet cleaned. */
    public static int activeCount() {
        return ACTIVE.size();
    }

    /** Forgets everything in memory (the file stays), like a crashed server would. */
    public static void forgetMemory() {
        ACTIVE.clear();
        loaded = false;
    }

    public static void forgetCooldown(UUID id) {
        LAST_USE.remove(id);
    }
}
