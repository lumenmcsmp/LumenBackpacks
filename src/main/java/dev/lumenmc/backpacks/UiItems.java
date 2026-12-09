package dev.lumenmc.backpacks;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import dev.lumenmc.backpacks.ability.Ability;
import dev.lumenmc.backpacks.skin.Skin;
import dev.lumenmc.backpacks.skin.Skins;

/**
 * The vanilla filler items of the backpack window's control row. Names are translatable with a fallback in the viewer's language
 * (chosen by the server), so a client without the mod reads them too; a client with the mod translates them itself.
 */
final class UiItems {
    private UiItems() {}

    private static Component text(String lang, String key, Object... args) {
        return Component.translatableWithFallback(key, Lang.tr(lang, key), args);
    }

    static ItemStack make(Item base, Component name, Component... lore) {
        ItemStack s = new ItemStack(base);
        CompoundTag t = new CompoundTag();
        t.putBoolean(ModItems.UI_KEY, true);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        s.set(DataComponents.ITEM_NAME, name);
        s.set(DataComponents.MAX_STACK_SIZE, 1);
        if (lore.length > 0) {
            s.set(DataComponents.LORE, new ItemLore(List.of(lore).stream()
                    .map(c -> (Component) c.copy().withStyle(st -> st.withItalic(false).withColor(ChatFormatting.GRAY))).toList()));
        }
        return s;
    }

    static ItemStack pad(Item pane) {
        return make(pane, Component.literal(" "));
    }

    static Component skinName(String lang, Identifier id) {
        Skin s = Skins.all().get(id);
        if (s != null && s.name().isPresent()) return Component.literal(s.name().get());
        String key = "lumenbackpacks.skin." + id.getNamespace() + "." + id.getPath();
        String tr = Lang.tr(lang, key);
        return Component.translatableWithFallback(key, tr.equals(key) ? id.getPath() : tr);
    }

    static ItemStack skin(String lang, Identifier skin) {
        ItemStack s = make(Items.CHEST, text(lang, "lumenbackpacks.ui.look", skinName(lang, skin)), text(lang, "lumenbackpacks.ui.look.tip"));
        s.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(skin.toString()), List.of()));
        return s;
    }

    static ItemStack wear(String lang, boolean worn) {
        return worn ? make(Items.ARMOR_STAND, text(lang, "lumenbackpacks.button.take_off"), text(lang, "lumenbackpacks.button.take_off.tip"))
                : make(Items.ARMOR_STAND, text(lang, "lumenbackpacks.button.wear"), text(lang, "lumenbackpacks.button.wear.tip"));
    }

    /** Scroll button of the control row: an arrow-like item when it can move, a gray pane when it cannot. Both name the rows shown. */
    static ItemStack scroll(String lang, boolean up, boolean enabled, int first, int last, int total) {
        Component rows = text(lang, "lumenbackpacks.ui.rows", first, last, total);
        if (!enabled) return make(Items.STAINED_GLASS_PANE.gray(), text(lang, up ? "lumenbackpacks.ui.up_off" : "lumenbackpacks.ui.down_off"), rows);
        return make(up ? Items.SPECTRAL_ARROW : Items.ARROW, text(lang, up ? "lumenbackpacks.ui.up" : "lumenbackpacks.ui.down"), rows,
                text(lang, "lumenbackpacks.ui.scroll.tip"));
    }

    static ItemStack upgrades(String lang) {
        return make(Items.BOOK, text(lang, "lumenbackpacks.ui.upgrades"), text(lang, "lumenbackpacks.ui.upgrades.tip"));
    }

    static ItemStack back(String lang) {
        return make(Items.BARRIER, text(lang, "lumenbackpacks.ui.back"));
    }

    static ItemStack upgradeLabel(String lang, String kind) {
        Component name = Component.translatableWithFallback("item.lumenbackpacks.power_" + kind, Lang.tr(lang, "item.lumenbackpacks.power_" + kind));
        return make(Items.STAINED_GLASS_PANE.lightBlue(), text(lang, "lumenbackpacks.ui.upgrade_slot", name),
                text(lang, "lumenbackpacks.power." + kind + ".tip"));
    }

    /** What the ability slot does now or, when empty, which item gives which ability. */
    static ItemStack abilityLabel(String lang, ItemStack current) {
        Ability a = Ability.of(current);
        Item pane = Items.STAINED_GLASS_PANE.purple();
        if (a != null) {
            return make(pane, text(lang, "lumenbackpacks.ui.ability.on", text(lang, a.nameKey())), text(lang, a.tipKey()),
                    text(lang, "lumenbackpacks.ui.ability.tip"));
        }
        java.util.List<Component> lore = new java.util.ArrayList<>();
        lore.add(text(lang, "lumenbackpacks.ui.ability.tip"));
        for (Ability each : Ability.values()) {
            if (each.enabled()) lore.add(text(lang, "lumenbackpacks.ui.ability.entry", new ItemStack(each.item()).getHoverName(), text(lang, each.nameKey())));
        }
        return make(pane, text(lang, "lumenbackpacks.ui.ability"), lore.toArray(Component[]::new));
    }

    static ItemStack disabled(String lang) {
        return make(Items.BARRIER, text(lang, "lumenbackpacks.ui.disabled"));
    }

    static ItemStack switchItem(String lang, ItemStack power, boolean on) {
        if (power.isEmpty()) return make(Items.STAINED_GLASS_PANE.gray(), text(lang, "lumenbackpacks.ui.no_upgrade"));
        return make(on ? Items.STAINED_GLASS_PANE.lime() : Items.STAINED_GLASS_PANE.red(),
                text(lang, on ? "lumenbackpacks.button.power_on" : "lumenbackpacks.button.power_off"), power.getHoverName(),
                text(lang, "lumenbackpacks.button.power.tip"));
    }

    static ItemStack strawBed(String lang, boolean needsHay) {
        return needsHay ? make(Items.STRAW_BED, text(lang, "lumenbackpacks.ui.bed"), text(lang, "lumenbackpacks.ui.bed.tip"), text(lang, "lumenbackpacks.ui.bed.hay"))
                : make(Items.STRAW_BED, text(lang, "lumenbackpacks.ui.bed"), text(lang, "lumenbackpacks.ui.bed.tip"));
    }

    static ItemStack ender(String lang, boolean available) {
        if (!available) return pad(Items.STAINED_GLASS_PANE.gray());
        return make(Items.ENDER_CHEST, text(lang, "lumenbackpacks.button.ender"), text(lang, "lumenbackpacks.button.ender.tip"));
    }
}
