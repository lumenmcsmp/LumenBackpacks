package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.api.Backpacks;
import dev.lumenmc.backpacks.skin.Skins;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Claims the backpack contents another tool prepared offline for a player (a migration from another backpack mod).
 *
 * <p>File {@code <world>/lumenbackpacks/migration/<uuid>.nbt}, compressed NBT:
 * {@code { version:1, source:string, type:string, items:[ItemStack...], claimed:false }}. The items are the game's own ItemStack codec,
 * a flat list without slots. When that player joins, the items are put into ONE LumenBackpacks backpack of 54 slots (what does not fit
 * goes into new shulker boxes inside it) and delivered; the file is kept as a backup with {@code claimed:true}. A player may only get one
 * backpack: with one already, the claim waits; what not even shulker boxes can hold
 * stays in the file ({@code items} = what is left, {@code originalItems} = the full list, {@code claimed:false}) until they have none.
 * With {@code overflow:"chest"} in the file the overflow is not kept: it goes into chests placed just above the player (or, with no room,
 * on the ground without despawning).
 *
 * <p>Safety: the file is marked claimed (atomic write) BEFORE anything is given, and un-marked again if the delivery throws, so a
 * restart in the middle can never hand it out twice (worst case after a hard crash: marked but not given; the log lists every item
 * and an admin can set {@code claimed:false}). Invalid items are logged and skipped; the rest is still delivered.
 */
public final class MigrationClaim {
    public static final int VERSION = 1;
    public static final long MAX_FILE_BYTES = 8L * 1024 * 1024;
    public static final int MAX_ITEMS = 20_000;
    /** Storage slots of the backpack a claim delivers. */
    public static final int CLAIM_SLOTS = BackpackLayout.DEFAULT_STORAGE;
    private static final int BOX_SLOTS = 27;
    private static final String OLD_MOD = "travelersbackpack";

    /** Gives the finished backpacks (and any item that cannot go in one) to the player. Replaceable so tests can make it fail. */
    @FunctionalInterface
    public interface Delivery {
        void give(ServerPlayer player, List<ItemStack> backpacks, List<ItemStack> loose);
    }

    public enum Result { NO_FILE, DELIVERED, ALREADY_CLAIMED, INVALID, FAILED, DEFERRED }

    /** Items that were skipped (invalid) are reported here and in the log. */
    public record Outcome(Result result, int backpacks, int items, int skipped) {}

    private MigrationClaim() {}

    public static void init() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (!FabricLoader.getInstance().isModLoaded(OLD_MOD)) dropOldModifiers(handler.getPlayer());
            tryClaim(handler.getPlayer());
        });
        // a player who joined on the death screen is served once they respawn
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> tryClaim(newPlayer));
    }

    /**
     * Traveler's Backpack saves its ability bonuses (reach, armor, speed) as permanent attribute modifiers in the player data, so they
     * would stay forever once that mod is removed. Removes every modifier of its namespace.
     */
    public static int dropOldModifiers(ServerPlayer player) {
        int removed = 0;
        for (var attribute : BuiltInRegistries.ATTRIBUTE.asHolderIdMap()) {
            var instance = player.getAttribute(attribute);
            if (instance == null) continue;
            for (var modifier : List.copyOf(instance.getModifiers())) {
                if (!modifier.id().getNamespace().equals(OLD_MOD)) continue;
                instance.removeModifier(modifier.id());
                removed++;
            }
        }
        if (removed > 0) LumenBackpacks.LOGGER.info("Removed {} leftover attribute modifier(s) of {} from {}", removed, OLD_MOD, player.getGameProfile().name());
        return removed;
    }

    private static void tryClaim(ServerPlayer player) {
        try {
            claim(player);
        } catch (Throwable t) {
            LumenBackpacks.LOGGER.error("Migration claim crashed for {}", player.getGameProfile().name(), t);
        }
    }

    public static Path fileFor(ServerPlayer player) {
        return player.level().getServer().getWorldPath(LevelResource.ROOT).resolve("lumenbackpacks").resolve("migration")
                .resolve(player.getUUID() + ".nbt");
    }

    public static Outcome claim(ServerPlayer player) {
        return claim(player, fileFor(player), MigrationClaim::deliver);
    }

    public static Outcome claim(ServerPlayer player, Path file, Delivery delivery) {
        String who = player.getGameProfile().name() + " (" + player.getUUID() + ")";
        if (!Files.isRegularFile(file)) return new Outcome(Result.NO_FILE, 0, 0, 0);
        // a dead player's inventory is thrown away by the respawn: giving anything now would lose it
        if (!player.isAlive()) return new Outcome(Result.DEFERRED, 0, 0, 0);
        CompoundTag root;
        try {
            if (Files.size(file) > MAX_FILE_BYTES) throw new IOException("file is larger than " + MAX_FILE_BYTES + " bytes");
            root = NbtIo.readCompressed(file, NbtAccounter.create(MAX_FILE_BYTES * 8));
        } catch (Exception e) {
            LumenBackpacks.LOGGER.error("Migration file {} for {} is unreadable, nothing delivered", file, who, e);
            return new Outcome(Result.INVALID, 0, 0, 0);
        }
        int version = root.getIntOr("version", -1);
        if (version != VERSION) {
            LumenBackpacks.LOGGER.error("Migration file {}: unsupported version {} (expected {}), nothing delivered", file, version, VERSION);
            return new Outcome(Result.INVALID, 0, 0, 0);
        }
        if (root.getBooleanOr("claimed", false)) return new Outcome(Result.ALREADY_CLAIMED, 0, 0, 0);
        ListTag list = root.getList("items").orElse(null);
        if (list == null || list.size() > MAX_ITEMS) {
            LumenBackpacks.LOGGER.error("Migration file {}: items missing or more than {}, nothing delivered", file, MAX_ITEMS);
            return new Outcome(Result.INVALID, 0, 0, 0);
        }

        // decode, skipping what the game cannot read
        var ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        List<ItemStack> decoded = new ArrayList<>();
        int skipped = 0;
        for (int i = 0; i < list.size(); i++) {
            Tag t = list.get(i);
            var parsed = ItemStack.CODEC.parse(ops, t);
            // the partial result keeps everything readable (a shulker box minus the one item of a removed mod), like vanilla does on load
            var readable = parsed.resultOrPartial().filter(s -> !s.isEmpty());
            if (readable.isEmpty()) {
                skipped++;
                LumenBackpacks.LOGGER.warn("Migration {}: item #{} is invalid and was skipped: {}", who, i, parsed.error().map(Object::toString).orElse("empty"));
            } else {
                if (parsed.error().isPresent()) {
                    LumenBackpacks.LOGGER.warn("Migration {}: item #{} was only partly readable; the original stays in the claim file: {}",
                            who, i, parsed.error().get());
                }
                decoded.add(readable.get());
            }
        }

        String type = root.getStringOr("type", "");
        List<ItemStack> loose = new ArrayList<>();
        List<ItemStack> backpacks = pack(decoded, type, loose);
        Map<String, Integer> audit = new LinkedHashMap<>();
        for (ItemStack s : decoded) audit.merge(s.getItem().toString(), s.getCount(), Integer::sum);
        LumenBackpacks.LOGGER.info("Migration claim for {}: source={} type={} items={} skipped={} -> {} backpack(s), {} loose stack(s). Per item: {}",
                who, root.getStringOr("source", "?"), type, decoded.size(), skipped, backpacks.size(), loose.size(), audit);

        if (!balances(decoded, backpacks, loose)) {
            LumenBackpacks.LOGGER.error("Migration {}: the packed backpacks do not hold exactly the claim's items; delivering nothing", who);
            return new Outcome(Result.FAILED, 0, 0, skipped);
        }

        // one backpack per player: with one already, the whole claim waits; an overflow stays in the file for another time
        if (Backpacks.count(player) > 0) {
            player.sendSystemMessage(Component.literal(Lang.tr(player.clientInformation().language(), "lumenbackpacks.msg.claim_waiting")), false);
            return new Outcome(Result.DEFERRED, 0, 0, skipped);
        }
        List<ItemStack> waiting = new ArrayList<>(backpacks.subList(1, backpacks.size()));
        List<ItemStack> now = new ArrayList<>(backpacks.subList(0, 1));
        List<ItemStack> spill = new ArrayList<>();
        if ("chest".equals(root.getStringOr("overflow", ""))) {
            for (ItemStack bag : waiting) for (ItemStack s : BackpackData.read(bag)) if (!s.isEmpty()) spill.add(s.copy());
            waiting.clear();
        }

        // mark first (atomic), give second, revert when giving fails
        CompoundTag before = root.copy();
        try {
            if (!waiting.isEmpty()) {
                ListTag rest = new ListTag();
                for (ItemStack bag : waiting) {
                    for (ItemStack s : BackpackData.read(bag)) if (!s.isEmpty()) rest.add(ItemStack.CODEC.encodeStart(ops, s).getOrThrow());
                }
                if (!root.contains("originalItems")) root.put("originalItems", list.copy());
                root.put("items", rest);
            }
            root.putBoolean("claimed", waiting.isEmpty());
            root.putString("claimedAt", Instant.now().toString());
            root.putLong("claimedAtMillis", System.currentTimeMillis());
            write(file, root);
        } catch (Exception e) {
            LumenBackpacks.LOGGER.error("Migration {}: could not mark {} as claimed, delivering nothing", who, file, e);
            return new Outcome(Result.FAILED, 0, 0, skipped);
        }
        try {
            delivery.give(player, now, loose);
        } catch (Throwable t) {
            LumenBackpacks.LOGGER.error("Migration {}: delivery failed, un-marking the claim", who, t);
            try {
                write(file, before);
            } catch (Exception e) {
                LumenBackpacks.LOGGER.error("Migration {}: could NOT un-mark {}; set claimed to false by hand", who, file, e);
            }
            player.sendSystemMessage(Component.literal(Lang.tr(player.clientInformation().language(), "lumenbackpacks.msg.claim_failed")), false);
            return new Outcome(Result.FAILED, 0, 0, skipped);
        }
        // after the delivery the claim is never un-marked again: this cannot throw
        if (!spill.isEmpty()) spillIntoChests(player, spill);
        LumenBackpacks.LOGGER.info("Migration claim for {} delivered ({} backpack(s), {} waiting in the file)", who, now.size(), waiting.size());
        String language = player.clientInformation().language();
        player.sendSystemMessage(Component.literal(Lang.tr(language, "lumenbackpacks.msg.claim_done", now.size())), false);
        if (!waiting.isEmpty()) player.sendSystemMessage(Component.literal(Lang.tr(language, "lumenbackpacks.msg.claim_more", waiting.size())), false);
        return new Outcome(Result.DELIVERED, now.size(), decoded.size(), skipped);
    }

    /**
     * Stacks the items at their real maximum and packs them into backpack loads of {@link #CLAIM_SLOTS} slots in order. What does not
     * fit in the slots goes into NEW shulker boxes (a gift) inside the backpack; shulker boxes the player already had keep a slot of
     * their own. Only what does not fit even so (or is over {@link BackpackSize#MAX_BYTES}) makes another load, which waits in the claim
     * file. Items a backpack may not hold (a shulker carrying a backpack...) go to {@code loose}. Nothing is lost.
     */
    public static List<ItemStack> pack(List<ItemStack> items, String type, List<ItemStack> loose) {
        Map<Integer, List<ItemStack>> buckets = new HashMap<>();
        List<ItemStack> stacks = new ArrayList<>();
        for (ItemStack in : items) {
            ItemStack rest = in.copy();
            List<ItemStack> bucket = buckets.computeIfAbsent(ItemStack.hashItemAndComponents(rest), k -> new ArrayList<>());
            for (ItemStack have : bucket) {
                if (rest.isEmpty()) break;
                if (have.getCount() < have.getMaxStackSize() && ItemStack.isSameItemSameComponents(have, rest)) {
                    int moved = Math.min(have.getMaxStackSize() - have.getCount(), rest.getCount());
                    have.grow(moved);
                    rest.shrink(moved);
                }
            }
            while (!rest.isEmpty()) {
                ItemStack part = rest.split(Math.min(rest.getCount(), rest.getMaxStackSize()));
                bucket.add(part);
                stacks.add(part);
            }
        }
        List<ItemStack> queue = new ArrayList<>();
        for (ItemStack s : stacks) {
            if (BackpackRules.holdsBackpack(s, 0) || BackpackSize.of(s) > BackpackSize.MAX_BYTES) loose.add(s);
            else queue.add(s);
        }
        List<ItemStack> out = new ArrayList<>();
        int from = 0;
        while (from < queue.size()) {
            int n = fitting(queue, from);
            List<ItemStack> contents = load(queue.subList(from, from + n));
            while (n > 1 && BackpackSize.total(contents) > BackpackSize.MAX_BYTES) contents = load(queue.subList(from, from + --n));
            out.add(finish(contents, type));
            from += n;
        }
        if (out.isEmpty()) out.add(finish(List.of(), type));
        return out;
    }

    /** How many stacks from {@code from} one backpack can take, counting the gift boxes (at least 1). */
    private static int fitting(List<ItemStack> queue, int from) {
        int own = 0, others = 0, n = 0;
        long bytes = 0;
        for (int i = from; i < queue.size(); i++) {
            ItemStack s = queue.get(i);
            if (s.getItem().canFitInsideContainerItems()) others++;
            else own++;
            bytes += BackpackSize.of(s);
            boolean fits = own + others <= CLAIM_SLOTS || (own < CLAIM_SLOTS && others <= (CLAIM_SLOTS - own) * BOX_SLOTS);
            if (n > 0 && (!fits || bytes > BackpackSize.MAX_BYTES)) break;
            n++;
        }
        return n;
    }

    /** The storage of one backpack: loose stacks, the player's own shulker boxes, then as few gift boxes as hold the rest. */
    private static List<ItemStack> load(List<ItemStack> stacks) {
        List<ItemStack> own = new ArrayList<>(), others = new ArrayList<>();
        for (ItemStack s : stacks) (s.getItem().canFitInsideContainerItems() ? others : own).add(s);
        int free = CLAIM_SLOTS - own.size();
        int boxes = others.size() <= free ? 0 : (others.size() - free + BOX_SLOTS - 2) / (BOX_SLOTS - 1); // each box frees 26 slots
        int direct = Math.min(others.size(), free - boxes);
        List<ItemStack> out = new ArrayList<>(others.subList(0, direct));
        out.addAll(own);
        for (int i = direct; i < others.size(); i += BOX_SLOTS) {
            ItemStack box = new ItemStack(Items.SHULKER_BOX);
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(others.subList(i, Math.min(others.size(), i + BOX_SLOTS))));
            out.add(box);
        }
        return out;
    }

    /** Totals per item, looking inside containers and bundles. */
    private static void census(ItemStack s, Map<Item, Long> into) {
        if (s.isEmpty()) return;
        into.merge(s.getItem(), (long) s.getCount(), Long::sum);
        var inner = s.get(DataComponents.CONTAINER);
        if (inner != null) inner.nonEmptyItemCopyStream().forEach(c -> census(c, into));
        var bundle = s.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) bundle.itemCopies().forEach(c -> census(c, into));
    }

    /** True when the packed backpacks hold exactly the items that went in (plus, at most, the gift shulker boxes). */
    static boolean balances(List<ItemStack> in, List<ItemStack> backpacks, List<ItemStack> loose) {
        Map<Item, Long> before = new HashMap<>(), after = new HashMap<>();
        in.forEach(s -> census(s, before));
        for (ItemStack bag : backpacks) BackpackData.read(bag).forEach(s -> census(s, after));
        loose.forEach(s -> census(s, after));
        long gifts = after.getOrDefault(Items.SHULKER_BOX, 0L) - before.getOrDefault(Items.SHULKER_BOX, 0L);
        if (gifts < 0) return false;
        if (gifts > 0) after.merge(Items.SHULKER_BOX, -gifts, Long::sum);
        after.values().removeIf(v -> v == 0);
        return before.equals(after);
    }

    private static ItemStack finish(List<ItemStack> contents, String type) {
        ItemStack bag = ModItems.backpack();
        BackpackData.write(bag, contents);
        Identifier skin = skinFor(type);
        if (skin != null) BackpackData.setSkin(bag, skin);
        return bag;
    }

    /** A skin whose name is the claim's type ({@code enderman} -> {@code <any ns>:enderman}), or null for the default. */
    static Identifier skinFor(String type) {
        if (type == null || type.isBlank()) return null;
        String t = type.toLowerCase(java.util.Locale.ROOT).strip();
        Identifier direct = Identifier.tryParse(t.contains(":") ? t : LumenBackpacks.MODID + ":" + t);
        if (direct != null && Skins.all().containsKey(direct)) return direct;
        for (Identifier id : Skins.all().keySet()) if (id.getPath().equals(t)) return id;
        return null;
    }

    /** Equip the first backpack when nothing is worn (config), everything else to the inventory, what does not fit to the feet. */
    public static void deliver(ServerPlayer player, List<ItemStack> backpacks, List<ItemStack> loose) {
        List<ItemStack> toGive = new ArrayList<>(backpacks);
        if (Config.INSTANCE.claimEquip && !WornBackpack.has(player) && !toGive.isEmpty() && Backpacks.mayAcquire(player, toGive.get(0))) {
            WornBackpack.set(player, toGive.remove(0));
        }
        toGive.addAll(loose);
        boolean dropped = false;
        for (ItemStack s : toGive) {
            if (!player.getInventory().add(s) && !s.isEmpty()) { // full, or a backpack the player may not get
                var e = new net.minecraft.world.entity.item.ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), s);
                e.setPickUpDelay(0);
                e.setUnlimitedLifetime(); // a big claim must not despawn after 5 minutes if the player logs off
                if (!player.level().addFreshEntity(e)) LumenBackpacks.LOGGER.error("Could not drop a claimed stack at {}'s feet: {}", player.getGameProfile().name(), s);
                dropped = true;
            }
        }
        player.getInventory().setChanged();
        if (dropped) player.sendSystemMessage(Component.literal(Lang.tr(player.clientInformation().language(), "lumenbackpacks.msg.claim_dropped")), false);
    }

    /** Chests two blocks above the player's feet (and around that spot), filled in order; what finds no chest is dropped at their feet. */
    private static void spillIntoChests(ServerPlayer player, List<ItemStack> spill) {
        var level = player.level();
        var base = player.blockPosition().above(2);
        int next = 0;
        List<String> placed = new ArrayList<>();
        try {
            for (int dy = 0; dy <= 3 && next < spill.size(); dy += 2) {
                List<BlockPos> ring = new ArrayList<>();
                for (BlockPos p : BlockPos.betweenClosed(base.offset(-3, dy, -3), base.offset(3, dy, 3))) ring.add(p.immutable());
                BlockPos middle = base.above(dy);
                ring.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(middle))); // straight above first
                for (BlockPos pos : ring) {
                    if (next >= spill.size()) break;
                    if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.getBlockState(pos).canBeReplaced()
                            || !level.getFluidState(pos).isEmpty() || level.getBlockState(pos.above()).isRedstoneConductor(level, pos.above())) continue;
                    BlockPos at = pos;
                    if (!level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState()) || !(level.getBlockEntity(at) instanceof ChestBlockEntity chest)) continue;
                    for (int slot = 0; slot < chest.getContainerSize() && next < spill.size(); slot++) chest.setItem(slot, spill.get(next++).copy());
                    chest.setChanged();
                    placed.add(at.toShortString());
                }
            }
        } catch (Throwable t) {
            LumenBackpacks.LOGGER.error("Migration: placing overflow chests for {} failed, dropping the rest", player.getGameProfile().name(), t);
        }
        for (; next < spill.size(); next++) {
            var e = new net.minecraft.world.entity.item.ItemEntity(level, player.getX(), player.getY(), player.getZ(), spill.get(next).copy());
            e.setUnlimitedLifetime();
            if (!level.addFreshEntity(e)) LumenBackpacks.LOGGER.error("Could not drop a claimed stack at {}'s feet: {}", player.getGameProfile().name(), spill.get(next));
        }
        LumenBackpacks.LOGGER.info("Migration: {} overflow stack(s) for {}, chests at {}", spill.size(), player.getGameProfile().name(), placed);
        String first = placed.isEmpty() ? player.blockPosition().toShortString() : placed.get(0);
        player.sendSystemMessage(Component.literal(Lang.tr(player.clientInformation().language(), "lumenbackpacks.msg.claim_chest", spill.size(), first)), false);
    }

    private static void write(Path file, CompoundTag root) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        NbtIo.writeCompressed(root, tmp);
        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
