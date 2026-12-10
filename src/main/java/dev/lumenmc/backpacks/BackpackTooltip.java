package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.ability.Ability;
import dev.lumenmc.backpacks.api.Upgrade;
import dev.lumenmc.backpacks.power.Powers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The summary shown in the backpack tooltip: the biggest item totals, then "and N more", then the installed upgrades. */
public final class BackpackTooltip {
    public record Entry(Item item, int count) {}

    private BackpackTooltip() {}

    /** Totals per item type (storage slots only), biggest first. Shulker contents are not unpacked. */
    public static List<Entry> totals(List<ItemStack> contents) {
        Map<Item, Integer> sums = new LinkedHashMap<>();
        for (int i = 0; i < Math.min(contents.size(), BackpackLayout.STORAGE_MAX); i++) {
            ItemStack s = contents.get(i);
            if (!s.isEmpty()) sums.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        List<Entry> out = new ArrayList<>();
        sums.forEach((k, v) -> out.add(new Entry(k, v)));
        out.sort(Comparator.comparingInt(Entry::count).reversed());
        return out;
    }

    /** English fallbacks, used by clients without the mod. Must match en_us.json. */
    public static final String EMPTY = "Empty", ENTRY = "%1$s x %2$s", MORE = "and %1$s more kinds", UPGRADE = "Power: %1$s", ABILITY = "Ability: %1$s";

    private static Component gray(String key, String fallback, boolean dark, Object... args) {
        return Component.translatableWithFallback(key, fallback, args)
                .withStyle(s -> s.withItalic(false).withColor(dark ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY));
    }

    /** The lore of a backpack: item totals, "and N more", then one line per switch that is on. Translatable with an English fallback (vanilla clients). */
    public static List<Component> lines(ItemStack backpack, int maxLines) {
        List<Component> out = new ArrayList<>();
        NonNullList<ItemStack> items = BackpackData.read(backpack);
        List<Entry> totals = totals(items);
        if (totals.isEmpty()) {
            out.add(gray("lumenbackpacks.tooltip.empty", EMPTY, false));
        } else {
            int shown = Math.min(maxLines, totals.size());
            for (int i = 0; i < shown; i++) {
                Entry e = totals.get(i);
                out.add(gray("lumenbackpacks.tooltip.entry", ENTRY, false, e.count(), e.item().getDefaultInstance().getHoverName()));
            }
            if (totals.size() > shown) out.add(gray("lumenbackpacks.tooltip.more", MORE, true, totals.size() - shown));
        }
        // the powers switched on (all start off), then the ability of the ability slot
        ItemStack bag = backpack;
        for (Upgrade u : Upgrade.values()) {
            if (!Powers.isOn(bag, u.id())) continue;
            out.add(Component.translatableWithFallback("lumenbackpacks.tooltip.upgrade", UPGRADE,
                            Component.translatableWithFallback(u.nameKey(), u.englishName()))
                    .withStyle(s -> s.withItalic(false).withColor(ChatFormatting.AQUA)));
        }
        Ability ability = Ability.of(items.get(BackpackLayout.ABILITY_SLOT));
        if (ability != null) {
            out.add(Component.translatableWithFallback("lumenbackpacks.tooltip.ability", ABILITY,
                            Component.translatableWithFallback(ability.nameKey(), ability.englishName()))
                    .withStyle(s -> s.withItalic(false).withColor(ChatFormatting.LIGHT_PURPLE)));
        }
        dev.lumenmc.backpacks.bucket.Tanks.addLines(backpack, out);
        return out;
    }
}
