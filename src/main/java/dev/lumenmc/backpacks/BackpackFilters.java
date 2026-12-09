package dev.lumenmc.backpacks;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The player's switches and item filters of the two pickup functions, saved on the backpack ({@code custom_data} key
 * {@code lumenbackpacks_filters}, so they move with it and need no player data). Filters list item TYPES (their registry ids).
 *
 * <ul>
 * <li>{@link Fn#SAVE}: on by default, black list by default (empty = everything is saved);</li>
 * <li>{@link Fn#VOID}: off by default, white list by default. An EMPTY void filter never matches, in either mode, so switching it on
 * with nothing listed (or a black list with nothing listed) cannot destroy everything you pick up.</li>
 * </ul>
 */
public final class BackpackFilters {
    public static final String KEY = "lumenbackpacks_filters";
    /** Filter entries kept per function. */
    public static final int MAX_ENTRIES = 16;

    public enum Fn {
        SAVE("save", true, false),
        VOID("void", false, true);

        public final String key;
        public final boolean defaultOn;
        public final boolean defaultWhite;

        Fn(String key, boolean defaultOn, boolean defaultWhite) {
            this.key = key;
            this.defaultOn = defaultOn;
            this.defaultWhite = defaultWhite;
        }
    }

    private BackpackFilters() {}

    private static CompoundTag fn(ItemStack bag, Fn f) {
        return BackpackData.tag(bag, KEY).getCompoundOrEmpty(f.key);
    }

    private static void store(ItemStack bag, Fn f, CompoundTag mine) {
        CompoundTag all = BackpackData.tag(bag, KEY);
        if (mine.isEmpty()) all.remove(f.key);
        else all.put(f.key, mine);
        BackpackData.setTag(bag, KEY, all);
    }

    public static boolean on(ItemStack bag, Fn f) {
        return fn(bag, f).getBooleanOr("on", f.defaultOn);
    }

    public static void setOn(ItemStack bag, Fn f, boolean on) {
        CompoundTag t = fn(bag, f);
        if (on == f.defaultOn) t.remove("on");
        else t.putBoolean("on", on);
        store(bag, f, t);
    }

    /** True = white list (only the listed items), false = black list (everything but the listed). */
    public static boolean white(ItemStack bag, Fn f) {
        return fn(bag, f).getBooleanOr("white", f.defaultWhite);
    }

    public static void setWhite(ItemStack bag, Fn f, boolean white) {
        CompoundTag t = fn(bag, f);
        if (white == f.defaultWhite) t.remove("white");
        else t.putBoolean("white", white);
        store(bag, f, t);
    }

    /** The listed items, in order (unknown ids, e.g. of a removed mod, are kept as they are but never match anything). */
    public static List<Identifier> items(ItemStack bag, Fn f) {
        List<Identifier> out = new ArrayList<>();
        ListTag list = fn(bag, f).getListOrEmpty("items");
        for (int i = 0; i < list.size() && out.size() < MAX_ENTRIES; i++) {
            Identifier id = Identifier.tryParse(list.getStringOr(i, ""));
            if (id != null && !out.contains(id)) out.add(id);
        }
        return out;
    }

    public static void setItems(ItemStack bag, Fn f, List<Identifier> ids) {
        CompoundTag t = fn(bag, f);
        ListTag list = new ListTag();
        for (Identifier id : ids) if (list.size() < MAX_ENTRIES) list.add(StringTag.valueOf(id.toString()));
        if (list.isEmpty()) t.remove("items");
        else t.put("items", list);
        store(bag, f, t);
    }

    public static Identifier idOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    /** Whether the stack is listed (by item type). */
    public static boolean listed(ItemStack bag, Fn f, ItemStack stack) {
        return items(bag, f).contains(idOf(stack.getItem()));
    }

    /**
     * Whether the filter says yes to this stack. For {@link Fn#VOID} an empty list says no; for {@link Fn#SAVE} an empty list is
     * "no restriction" as a black list and "nothing" as a white list.
     */
    public static boolean matches(ItemStack bag, Fn f, ItemStack stack) {
        List<Identifier> ids = items(bag, f);
        if (f == Fn.VOID && ids.isEmpty()) return false;
        boolean in = ids.contains(idOf(stack.getItem()));
        return white(bag, f) ? in : !in;
    }

    /** Sets entry {@code index} to the item (appends when index is past the end). No repeats; returns whether something changed. */
    public static boolean put(ItemStack bag, Fn f, int index, Item item, int capacity) {
        List<Identifier> ids = new ArrayList<>(items(bag, f));
        Identifier id = idOf(item);
        int at = ids.indexOf(id);
        if (at >= 0 && at != index) return false;
        if (index < ids.size()) {
            if (ids.get(index).equals(id)) return false;
            ids.set(index, id);
        } else {
            if (ids.size() >= Math.min(capacity, MAX_ENTRIES)) return false;
            ids.add(id);
        }
        setItems(bag, f, ids);
        return true;
    }

    /** Removes entry {@code index}; returns whether something was there. */
    public static boolean remove(ItemStack bag, Fn f, int index) {
        List<Identifier> ids = new ArrayList<>(items(bag, f));
        if (index < 0 || index >= ids.size()) return false;
        ids.remove(index);
        setItems(bag, f, ids);
        return true;
    }
}
