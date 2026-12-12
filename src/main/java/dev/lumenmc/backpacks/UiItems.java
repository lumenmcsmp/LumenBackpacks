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
            List<Component> lines = new java.util.ArrayList<>();
            for (Component c : lore) wrapInto(c, lines);
            s.set(DataComponents.LORE, new ItemLore(lines.stream()
                    .map(c -> (Component) c.copy().withStyle(st -> st.withItalic(false).withColor(st.getColor() != null ? st.getColor() : net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.GRAY)))).toList()));
        }
        return s;
    }

    /** Longest lore line before it is wrapped (a tooltip line never wraps by itself, a long one runs off the screen). */
    static final int WRAP = 38;

    /**
     * Adds a lore line; a translatable one longer than {@link #WRAP} characters is cut at spaces into several. Its fallback text (already
     * in the viewer's language) is the source, so the cut lines are plain text; short lines stay translatable.
     */
    static void wrapInto(Component c, List<Component> out) {
        if (c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getFallback() != null && t.getFallback().length() > WRAP) {
            String text = t.getFallback();
            if (t.getArgs().length > 0) {
                Object[] args = new Object[t.getArgs().length];
                for (int i = 0; i < args.length; i++) args[i] = t.getArgs()[i] instanceof Component a ? a.getString() : t.getArgs()[i];
                try {
                    text = String.format(java.util.Locale.ROOT, text, args);
                } catch (java.util.IllegalFormatException e) {
                    out.add(c);
                    return;
                }
            }
            for (String line : wrap(text, WRAP)) out.add(Component.literal(line));
        } else {
            out.add(c);
        }
    }

    /** Greedy word wrap at {@code width} characters (a word longer than that stays whole). */
    static List<String> wrap(String text, int width) {
        List<String> lines = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            if (cur.length() > 0 && cur.length() + 1 + word.length() > width) {
                lines.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(word);
        }
        if (cur.length() > 0) lines.add(cur.toString());
        return lines;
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

    /** How full a backpack is: free storage slots and the share in use (slots or the 1 MB network cap, whichever is fuller). */
    record Fill(int free, int total, int percent) {
        ChatFormatting color() {
            return percent >= 90 ? ChatFormatting.RED : percent >= 70 ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
        }
    }

    /** One line: the capacity in use (yellow from 70 %, red from 90 %, when heavy items start to be refused). */
    static Component[] fillLines(String lang, Fill f) {
        return new Component[]{text(lang, "lumenbackpacks.ui.info.data", f.percent() + "%").copy().withStyle(f.color())};
    }

    /** The capacity button that takes the place of the scroll-down button when there is nothing to scroll (and in the wide window). */
    static ItemStack info(String lang, Fill f) {
        Component[] lines = fillLines(lang, f);
        Component[] lore = new Component[lines.length + (f.percent() >= 90 ? 1 : 0)];
        System.arraycopy(lines, 0, lore, 0, lines.length);
        if (f.percent() >= 90) lore[lines.length] = text(lang, "lumenbackpacks.ui.info.full");
        return make(Items.BARREL, text(lang, "lumenbackpacks.ui.info"), lore);
    }

    /** Scroll button of the control row: an arrow-like item when it can move, a gray pane when it cannot. Both name the rows shown. */
    static ItemStack scroll(String lang, boolean up, boolean enabled, int first, int last, int total, Fill fill) {
        Component rows = text(lang, "lumenbackpacks.ui.rows", first, last, total);
        Component[] f = fillLines(lang, fill);
        if (!enabled) return make(Items.STAINED_GLASS_PANE.gray(), text(lang, up ? "lumenbackpacks.ui.up_off" : "lumenbackpacks.ui.down_off"), rows, f[0]);
        return make(up ? Items.SPECTRAL_ARROW : Items.ARROW, text(lang, up ? "lumenbackpacks.ui.up" : "lumenbackpacks.ui.down"), rows, f[0],
                text(lang, "lumenbackpacks.ui.scroll.tip"));
    }

    static ItemStack upgrades(String lang) {
        return make(Items.BOOK, text(lang, "lumenbackpacks.ui.upgrades"), text(lang, "lumenbackpacks.ui.upgrades.tip"),
                text(lang, "lumenbackpacks.ui.upgrades.tip2"));
    }

    /** Page names, the same words in the buttons and in the lore ({@code page}: 0 storage, 1 upgrades, 2 filters). */
    static String pageName(String lang, int page) {
        return Lang.tr(lang, page == 0 ? "lumenbackpacks.ui.page.storage" : page == 1 ? "lumenbackpacks.ui.upgrades" : "lumenbackpacks.ui.filters");
    }

    /** The way back from the upgrades or filters page; it names where you are. */
    static ItemStack back(String lang, int page, boolean hop) {
        return hop ? make(Items.BARRIER, text(lang, "lumenbackpacks.ui.back"), text(lang, "lumenbackpacks.ui.back.tip", pageName(lang, page)),
                text(lang, "lumenbackpacks.ui.back.hop"))
                : make(Items.BARRIER, text(lang, "lumenbackpacks.ui.back"), text(lang, "lumenbackpacks.ui.back.tip", pageName(lang, page)));
    }

    /** The one scroll button of the five-tool chest window: left click down, right click up, Shift to the end; gray on the other pages. */
    static ItemStack scrollBoth(String lang, boolean enabled, int first, int last, int total, Fill fill) {
        Component rows = text(lang, "lumenbackpacks.ui.rows", first, last, total);
        Component[] f = fillLines(lang, fill);
        if (!enabled) return make(Items.STAINED_GLASS_PANE.gray(), text(lang, "lumenbackpacks.ui.scroll_off"), rows, f[0]);
        return make(Items.ARROW, text(lang, "lumenbackpacks.ui.scroll"), rows, f[0], text(lang, "lumenbackpacks.ui.scroll.both.tip"));
    }

    /** The button next to the back button that jumps to the other page (filters from the upgrades page and the other way round). */
    static ItemStack otherPage(String lang, int target) {
        return target == 1 ? make(Items.BOOK, text(lang, "lumenbackpacks.ui.upgrades"), text(lang, "lumenbackpacks.ui.upgrades.short"))
                : make(Items.HOPPER, text(lang, "lumenbackpacks.ui.filters"), text(lang, "lumenbackpacks.ui.filters.tip"));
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

    /** "ON" in bold green or "OFF" in bold red, the same words everywhere a switch shows. */
    static Component state(String lang, boolean on) {
        return text(lang, on ? "lumenbackpacks.ui.state_on" : "lumenbackpacks.ui.state_off").copy()
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED, ChatFormatting.BOLD);
    }

    /** A switch: lime pane with a glint and a green ON, or red pane and a red OFF (the glint tells them apart without colors too). */
    static ItemStack onOff(String lang, boolean on, Component label, Component... lore) {
        Component name = Component.empty().append(state(lang, on)).append(Component.literal(" ")).append(label.copy().withStyle(ChatFormatting.WHITE));
        Component[] all = new Component[lore.length + 1];
        System.arraycopy(lore, 0, all, 0, lore.length);
        all[lore.length] = text(lang, on ? "lumenbackpacks.ui.click_off" : "lumenbackpacks.ui.click_on");
        ItemStack s = make(on ? Items.STAINED_GLASS_PANE.lime() : Items.STAINED_GLASS_PANE.red(), name, all);
        if (on) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return s;
    }

    /**
     * The switch of one power or ability: its vanilla icon with a glint and a green ON, or a red OFF (the glint tells them apart without
     * colors too). When the server turned it off for everybody it is a barrier saying so.
     */
    static ItemStack toggle(String lang, Item icon, Component name, Component tip, boolean on, boolean serverOff) {
        if (serverOff) return make(Items.BARRIER, name, text(lang, "lumenbackpacks.ui.fn.server_off"));
        Component label = Component.empty().append(state(lang, on)).append(Component.literal(" ")).append(name.copy().withStyle(ChatFormatting.WHITE));
        ItemStack s = make(icon, label, tip, text(lang, on ? "lumenbackpacks.ui.click_off" : "lumenbackpacks.ui.click_on"));
        if (on) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return s;
    }

    static ItemStack powerToggle(String lang, dev.lumenmc.backpacks.api.Upgrade u, boolean on, boolean serverOff) {
        return toggle(lang, u.icon(), text(lang, u.nameKey()), text(lang, u.tipKey()), on, serverOff);
    }

    static ItemStack filters(String lang) {
        return make(Items.HOPPER, text(lang, "lumenbackpacks.ui.filters"), text(lang, "lumenbackpacks.ui.filters.tip"));
    }

    private static Component fnName(String lang, BackpackFilters.Fn f) {
        return text(lang, "lumenbackpacks.ui.fn." + f.key);
    }

    /** The on/off switch of Save or Void; {@code serverOff} = the server config turned the function off. */
    static ItemStack fnSwitch(String lang, BackpackFilters.Fn f, boolean on, boolean serverOff, boolean emptyList) {
        if (serverOff) return make(Items.BARRIER, fnName(lang, f), text(lang, "lumenbackpacks.ui.fn.server_off"));
        if (f == BackpackFilters.Fn.VOID && on && emptyList) {
            return onOff(lang, true, fnName(lang, f), text(lang, "lumenbackpacks.ui.fn.void.tip"), text(lang, "lumenbackpacks.ui.fn.void.empty"));
        }
        return onOff(lang, on, fnName(lang, f), text(lang, "lumenbackpacks.ui.fn." + f.key + ".tip"));
    }

    static ItemStack fnMode(String lang, BackpackFilters.Fn f, boolean white) {
        return make(white ? Items.STAINED_GLASS_PANE.white() : Items.STAINED_GLASS_PANE.black(),
                text(lang, white ? "lumenbackpacks.ui.mode.white" : "lumenbackpacks.ui.mode.black"),
                text(lang, white ? "lumenbackpacks.ui.mode.white.tip" : "lumenbackpacks.ui.mode.black.tip"), text(lang, "lumenbackpacks.ui.mode.tip"));
    }

    /** A filter entry: the real item (vanilla, with custom_data so it cannot be taken out) and what a click does. */
    static ItemStack ghost(String lang, Item item) {
        return make(item, new ItemStack(item).getItemName(), text(lang, "lumenbackpacks.ui.ghost.tip"));
    }

    static ItemStack ghostEmpty(String lang) {
        return make(Items.STAINED_GLASS_PANE.lightGray(), text(lang, "lumenbackpacks.ui.ghost.empty"), text(lang, "lumenbackpacks.ui.ghost.empty.tip"));
    }

    static ItemStack strawBed(String lang, boolean needsHay) {
        return needsHay ? make(Items.STRAW_BED, text(lang, "lumenbackpacks.ui.bed"), text(lang, "lumenbackpacks.ui.bed.tip"), text(lang, "lumenbackpacks.ui.bed.hay"))
                : make(Items.STRAW_BED, text(lang, "lumenbackpacks.ui.bed"), text(lang, "lumenbackpacks.ui.bed.tip"));
    }

    static ItemStack hide(String lang, boolean hidden) {
        return make(hidden ? Items.ENDER_EYE : Items.ENDER_PEARL, text(lang, hidden ? "lumenbackpacks.ui.hide.off" : "lumenbackpacks.ui.hide"), text(lang, "lumenbackpacks.ui.hide.tip"));
    }

    static ItemStack craftingTable(String lang) {
        return make(Items.CRAFTING_TABLE, text(lang, "lumenbackpacks.ui.craft"), text(lang, "lumenbackpacks.ui.craft.tip"));
    }

    static ItemStack stonecutter(String lang) {
        return make(Items.STONECUTTER, text(lang, "lumenbackpacks.ui.stone"), text(lang, "lumenbackpacks.ui.stone.tip"));
    }

    static ItemStack furnace(String lang) {
        return make(Items.FURNACE, text(lang, "lumenbackpacks.ui.furnace"), text(lang, "lumenbackpacks.ui.furnace.tip"));
    }

    static ItemStack ender(String lang, boolean available) {
        if (!available) return pad(Items.STAINED_GLASS_PANE.gray());
        return make(Items.ENDER_CHEST, text(lang, "lumenbackpacks.button.ender"), text(lang, "lumenbackpacks.button.ender.tip"));
    }
}
