package dev.lumenmc.backpacks;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

/**
 * Caps how many bytes a backpack's contents take on the network. A carried, held or dropped backpack is sent WHOLE in one packet, and a
 * packet over 2,097,151 compressed bytes kicks whoever receives it (on every join, for good). Items with very heavy components (books,
 * custom heads) can pass that inside 108 slots, so an insert that would take the contents over {@link #MAX_BYTES} is refused. Nothing
 * already stored is ever touched: a backpack over the cap can still be emptied and rearranged.
 */
public final class BackpackSize {
    /** Uncompressed network bytes. Two full backpacks carried together still fit in one packet. */
    public static final int MAX_BYTES = 1_000_000;

    private static RegistryAccess registries; // null outside a server (unit tests): nothing is refused then
    private record Cached(DataComponentPatch patch, int count, int bytes) {}
    private static final Map<ItemStack, Cached> CACHE = new WeakHashMap<>();

    private BackpackSize() {}

    static void use(RegistryAccess access) {
        registries = access;
        CACHE.clear();
    }

    /** Network size of one stack. */
    public static synchronized int of(ItemStack stack) {
        if (stack.isEmpty() || registries == null) return 0;
        DataComponentPatch patch = stack.getComponentsPatch();
        Cached c = CACHE.get(stack);
        if (c != null && c.count == stack.getCount() && c.patch.equals(patch)) return c.bytes;
        int bytes;
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
            bytes = buf.readableBytes();
        } catch (RuntimeException e) {
            LumenBackpacks.LOGGER.warn("Could not measure {}", stack.getItem(), e);
            bytes = MAX_BYTES + 1; // cannot be sent either: keep it out
        } finally {
            buf.release();
        }
        CACHE.put(stack, new Cached(patch, stack.getCount(), bytes));
        return bytes;
    }

    public static long total(List<ItemStack> contents) {
        long n = 0;
        for (ItemStack s : contents) n += of(s);
        return n;
    }

    /**
     * Whether {@code incoming} may be put in {@code slot}: merging into the same item (only the count changes), replacing something at
     * least as heavy, or staying within the cap.
     */
    public static boolean fits(List<ItemStack> contents, int slot, ItemStack incoming) {
        if (incoming.isEmpty()) return true;
        ItemStack old = slot >= 0 && slot < contents.size() ? contents.get(slot) : ItemStack.EMPTY;
        if (!old.isEmpty() && ItemStack.isSameItemSameComponents(old, incoming)) return true;
        int in = of(incoming), out = of(old);
        return in <= out || total(contents) - out + in <= MAX_BYTES;
    }
}
