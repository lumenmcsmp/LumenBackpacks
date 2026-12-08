package dev.lumenmc.backpacks;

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

/** The summary shown in the backpack tooltip: the biggest item totals, then "and N more", then the power. */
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

    public static List<Component> lines(ItemStack backpack, int maxLines) {
        List<Component> out = new ArrayList<>();
        NonNullList<ItemStack> items = BackpackData.read(backpack);
        List<Entry> totals = totals(items);
        if (totals.isEmpty()) {
            out.add(Component.translatable("lumenbackpacks.tooltip.empty").withStyle(ChatFormatting.GRAY));
        } else {
            int shown = Math.min(maxLines, totals.size());
            for (int i = 0; i < shown; i++) {
                Entry e = totals.get(i);
                out.add(Component.translatable("lumenbackpacks.tooltip.entry", e.count(), e.item().getDefaultInstance().getHoverName()).withStyle(ChatFormatting.GRAY));
            }
            if (totals.size() > shown) {
                out.add(Component.translatable("lumenbackpacks.tooltip.more", totals.size() - shown).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        ItemStack power = items.get(BackpackLayout.POWER_SLOT);
        if (!power.isEmpty()) out.add(Component.translatable("lumenbackpacks.tooltip.power", power.getHoverName()).withStyle(ChatFormatting.AQUA));
        return out;
    }
}
