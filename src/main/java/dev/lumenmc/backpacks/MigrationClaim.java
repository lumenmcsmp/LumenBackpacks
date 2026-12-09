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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Claims the backpack contents another tool prepared offline for a player (a migration from another backpack mod).
 *
 * <p>File {@code <world>/lumenbackpacks/migration/<uuid>.nbt}, compressed NBT:
 * {@code { version:1, source:string, type:string, items:[ItemStack...], claimed:false }}. The items are the game's own ItemStack codec,
 * a flat list without slots. When that player joins, the items are put into LumenBackpacks backpacks (108 slots each) and delivered; the
 * file is kept as a backup with {@code claimed:true}. A player may only get one backpack: with one already, the claim waits; an overflow
 * stays in the file ({@code items} = what is left, {@code originalItems} = the full list, {@code claimed:false}) until they have none.
 *
 * <p>Safety: the file is marked claimed (atomic write) BEFORE anything is given, and un-marked again if the delivery throws, so a
 * restart in the middle can never hand it out twice (worst case after a hard crash: marked but not given; the log lists every item
 * and an admin can set {@code claimed:false}). Invalid items are logged and skipped; the rest is still delivered.
 */
public final class MigrationClaim {
    public static final int VERSION = 1;
    public static final long MAX_FILE_BYTES = 8L * 1024 * 1024;
    public static final int MAX_ITEMS = 20_000;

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
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tryClaim(handler.getPlayer()));
        // a player who joined on the death screen is served once they respawn
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> tryClaim(newPlayer));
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

        // one backpack per player: with one already, the whole claim waits; an overflow stays in the file for another time
        if (Backpacks.count(player) > 0) {
            player.sendSystemMessage(Component.literal(Lang.tr(player.clientInformation().language(), "lumenbackpacks.msg.claim_waiting")), false);
            return new Outcome(Result.DEFERRED, 0, 0, skipped);
        }
        List<ItemStack> waiting = new ArrayList<>(backpacks.subList(1, backpacks.size()));
        List<ItemStack> now = new ArrayList<>(backpacks.subList(0, 1));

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
        LumenBackpacks.LOGGER.info("Migration claim for {} delivered ({} backpack(s), {} waiting in the file)", who, now.size(), waiting.size());
        String language = player.clientInformation().language();
        player.sendSystemMessage(Component.literal(Lang.tr(language, "lumenbackpacks.msg.claim_done", now.size())), false);
        if (!waiting.isEmpty()) player.sendSystemMessage(Component.literal(Lang.tr(language, "lumenbackpacks.msg.claim_more", waiting.size())), false);
        return new Outcome(Result.DELIVERED, now.size(), decoded.size(), skipped);
    }

    /**
     * Stacks the items at their real maximum and fills backpacks of {@link BackpackLayout#STORAGE_MAX} slots in order. Items a backpack
     * may not hold (a shulker carrying a backpack...) go to {@code loose}. Totals per item are preserved.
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
        List<ItemStack> out = new ArrayList<>();
        List<ItemStack> contents = new ArrayList<>();
        long bytes = 0;
        for (ItemStack s : stacks) {
            int size = BackpackSize.of(s);
            if (BackpackRules.holdsBackpack(s, 0) || size > BackpackSize.MAX_BYTES) {
                loose.add(s);
                continue;
            }
            if (contents.size() >= BackpackLayout.STORAGE_MAX || bytes + size > BackpackSize.MAX_BYTES) {
                out.add(finish(contents, type));
                contents = new ArrayList<>();
                bytes = 0;
            }
            contents.add(s);
            bytes += size;
        }
        if (!contents.isEmpty() || out.isEmpty()) out.add(finish(contents, type));
        return out;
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

    private static void write(Path file, CompoundTag root) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        NbtIo.writeCompressed(root, tmp);
        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
