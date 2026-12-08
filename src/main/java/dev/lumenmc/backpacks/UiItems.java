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

    static ItemStack toolLabel(String lang) {
        return make(Items.STAINED_GLASS_PANE.lightBlue(), text(lang, "lumenbackpacks.ui.tool"), text(lang, "lumenbackpacks.ui.tool.tip"));
    }

    static ItemStack powerLabel(String lang) {
        return make(Items.STAINED_GLASS_PANE.purple(), text(lang, "lumenbackpacks.ui.power"), text(lang, "lumenbackpacks.ui.power.tip"));
    }

    static ItemStack disabled(String lang) {
        return make(Items.BARRIER, text(lang, "lumenbackpacks.ui.disabled"));
    }

    static ItemStack switchItem(String lang, ItemStack power, boolean on) {
        if (power.isEmpty()) return make(Items.STAINED_GLASS_PANE.gray(), text(lang, "lumenbackpacks.ui.no_power"));
        return make(on ? Items.STAINED_GLASS_PANE.lime() : Items.STAINED_GLASS_PANE.red(),
                text(lang, on ? "lumenbackpacks.button.power_on" : "lumenbackpacks.button.power_off"), power.getHoverName(),
                text(lang, "lumenbackpacks.button.power.tip"));
    }

    static ItemStack ender(String lang, boolean available) {
        if (!available) return pad(Items.STAINED_GLASS_PANE.gray());
        return make(Items.ENDER_CHEST, text(lang, "lumenbackpacks.button.ender"), text(lang, "lumenbackpacks.button.ender.tip"));
    }
}
