package dev.lumenmc.backpacks.bucket;

import dev.lumenmc.backpacks.Config;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * The two tanks of a backpack: how many water and lava sources it holds. Stored on the backpack stack itself, in
 * {@code minecraft:custom_data} (keys {@code lumenbackpacks_tank_water} / {@code lumenbackpacks_tank_lava}), so they travel with it
 * like the skin does. The capacity is the same for both and comes from the config.
 */
public final class Tanks {
    /** The two liquids a tank can hold. */
    public enum Fluid {
        WATER, LAVA;

        public String key() {
            return "lumenbackpacks_tank_" + name().toLowerCase(Locale.ROOT);
        }

        public String nameKey() {
            return "lumenbackpacks.fluid." + name().toLowerCase(Locale.ROOT);
        }

        public String englishName() {
            return this == WATER ? "Water" : "Lava";
        }

        public Fluid other() {
            return this == WATER ? LAVA : WATER;
        }
    }

    private Tanks() {}

    /** One tank's size. */
    public static int capacity() {
        return Math.max(1, Config.INSTANCE.bucket.capacity);
    }

    /** What the tank of this liquid holds in all: water is {@code waterTanks} (1 or 2) tanks, lava one. */
    public static int capacity(Fluid f) {
        return f == Fluid.WATER ? capacity() * Math.max(1, Math.min(2, Config.INSTANCE.bucket.waterTanks)) : capacity();
    }

    public static int get(ItemStack backpack, Fluid f) {
        CustomData d = backpack.get(DataComponents.CUSTOM_DATA);
        return d == null ? 0 : Math.max(0, Math.min(capacity(f), d.copyTag().getIntOr(f.key(), 0)));
    }

    /** Sets the amount (clamped to 0..capacity). Only the data changes: the caller refreshes the tooltip. */
    public static void set(ItemStack backpack, Fluid f, int amount) {
        CustomData d = backpack.get(DataComponents.CUSTOM_DATA);
        CompoundTag t = d == null ? new CompoundTag() : d.copyTag();
        int v = Math.max(0, Math.min(capacity(f), amount));
        if (v == 0) t.remove(f.key());
        else t.putInt(f.key(), v);
        backpack.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    /** Adds one source if there is room. Returns false when the tank is full. */
    public static boolean fill(ItemStack backpack, Fluid f) {
        int n = get(backpack, f);
        if (n >= capacity(f)) return false;
        set(backpack, f, n + 1);
        return true;
    }

    /** Takes one source. Returns false when the tank is empty. */
    public static boolean use(ItemStack backpack, Fluid f) {
        int n = get(backpack, f);
        if (n <= 0) return false;
        set(backpack, f, n - 1);
        return true;
    }

    /** English fallback for clients without the mod. Must match en_us.json. */
    public static final String TANKS = "Tanks: %1$s %2$s/%3$s, %4$s %5$s/%6$s";

    /** One tooltip line with both tanks, only when at least one holds something. */
    public static void addLines(ItemStack backpack, List<Component> out) {
        int w = get(backpack, Fluid.WATER);
        int l = get(backpack, Fluid.LAVA);
        if (w == 0 && l == 0) return;
        out.add(Component.translatableWithFallback("lumenbackpacks.tooltip.tanks", TANKS,
                        Component.translatableWithFallback(Fluid.WATER.nameKey(), Fluid.WATER.englishName()), w, capacity(Fluid.WATER),
                        Component.translatableWithFallback(Fluid.LAVA.nameKey(), Fluid.LAVA.englishName()), l, capacity(Fluid.LAVA))
                .withStyle(s -> s.withItalic(false).withColor(ChatFormatting.DARK_AQUA)));
    }
}
