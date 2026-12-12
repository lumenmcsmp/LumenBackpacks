package dev.lumenmc.backpacks;

import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;

/**
 * Reads and writes what a backpack item stack holds. Pure data, no player or menu involved.
 * <ul>
 * <li>contents: vanilla {@code minecraft:container} (an {@link ItemContainerContents}, up to 256 slots, synced like a shulker box);</li>
 * <li>skin and power state: inside {@code minecraft:custom_data} (keys {@code lumenbackpacks_skin}, {@code lumenbackpacks_state});</li>
 * <li>look for clients with the mod: {@code minecraft:custom_model_data} string = the skin id;</li>
 * <li>tooltip for everybody: {@code minecraft:lore}, rebuilt on every write.</li>
 * </ul>
 */
public final class BackpackData {
    public static final String SKIN_KEY = "lumenbackpacks_skin";
    public static final String STATE_KEY = "lumenbackpacks_state";
    public static final String LAYOUT_KEY = "lumenbackpacks_layout";

    private BackpackData() {}

    public static boolean isBackpack(ItemStack stack) {
        return ModItems.isBackpack(stack);
    }

    /**
     * A fresh list of {@link BackpackLayout#TOTAL} copies of the stored stacks, converted to the current layout (saved by the next
     * write): layout 1 (no marker) power/tool at 45/46 move out of the storage. The retired power slots (108, the five old gem slots
     * 112..116) are emptied into free storage slots. Old power gems ({@link Gems}) are dropped wherever
     * they are, shulker boxes and bundles inside included, and nothing else changes. Nothing else is ever lost.
     */
    public static NonNullList<ItemStack> read(ItemStack backpack) {
        NonNullList<ItemStack> items = NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY);
        ItemContainerContents c = backpack.get(DataComponents.CONTAINER);
        if (c != null) {
            // `raw` is in the SAVED order (see BackpackLayout#savedIndex); only the final placement converts to the logical one
            NonNullList<ItemStack> raw = NonNullList.withSize(Math.max(BackpackLayout.TOTAL, c.size()), ItemStack.EMPTY);
            c.copyInto(raw);
            Gems.cleanList(raw); // old power gems are deleted, silently, the moment they are read (saved by the next write)
            boolean legacy = data(backpack).getIntOr(LAYOUT_KEY, 1) < 2 && !reachesPastLegacy(raw);
            for (int i = 0; i < raw.size(); i++) {
                ItemStack s = raw.get(i);
                if (s.isEmpty()) continue;
                int to = i;
                // Only a real layout 1 power/tool item moves. A missing or corrupt marker on a layout 2 backpack must never push a
                // storage item into the power/tool slot (or over what is already there): that item stays where it is.
                if (legacy && i == BackpackLayout.LEGACY_POWER_SLOT && ModItems.isOurs(s) && !ModItems.isBackpack(s)
                        && raw.get(BackpackLayout.SAVED_BASE_STORAGE).isEmpty()) to = BackpackLayout.SAVED_BASE_STORAGE;
                else if (legacy && i == BackpackLayout.LEGACY_TOOL_SLOT && !ModItems.isOurs(s)
                        && raw.get(BackpackLayout.SAVED_BASE_STORAGE + 1).isEmpty()) to = BackpackLayout.SAVED_BASE_STORAGE + 1;
                if (to < BackpackLayout.TOTAL) items.set(BackpackLayout.logicalIndex(to), s);
            }
            relocateRetired(items);
        }
        return items;
    }

    /**
     * The retired slots hold nothing any more: what a backpack of an older version left in one (a developers' item in 108, a vanilla
     * anything in a gem slot) goes to the first free storage slot. With the storage completely full it stays
     * where it is, and the upgrades page of the window offers it back.
     */
    @SuppressWarnings("deprecation")
    private static void relocateRetired(NonNullList<ItemStack> items) {
        for (int from : RETIRED) {
            ItemStack old = items.get(from);
            if (old.isEmpty()) continue;
            for (int i = 0; i < BackpackLayout.STORAGE_MAX; i++) {
                if (!items.get(i).isEmpty()) continue;
                items.set(i, old);
                items.set(from, ItemStack.EMPTY);
                break;
            }
        }
    }

    /** The retired slots, in the order the window offers their leftovers back. */
    @SuppressWarnings("deprecation")
    public static final int[] RETIRED = {BackpackLayout.POWER_SLOT, BackpackLayout.UPGRADE_SLOT,
            BackpackLayout.UPGRADE_SLOT + 1, BackpackLayout.UPGRADE_SLOT + 2, BackpackLayout.UPGRADE_SLOT + 3, BackpackLayout.UPGRADE_SLOT + 4};

    /** Layout 1 never stored anything past its tool slot (46): a stack beyond it proves the list is layout 2 whatever the marker says. */
    private static boolean reachesPastLegacy(List<ItemStack> raw) {
        for (int i = BackpackLayout.LEGACY_TOOL_SLOT + 1; i < raw.size(); i++) if (!raw.get(i).isEmpty()) return true;
        return false;
    }

    /** Stores the stacks (copied) on the backpack and stamps the layout version. Slots past {@link BackpackLayout#TOTAL} are ignored. */
    public static void write(ItemStack backpack, List<ItemStack> items) {
        NonNullList<ItemStack> saved = NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY);
        for (int i = 0; i < items.size() && i < BackpackLayout.TOTAL; i++) saved.set(BackpackLayout.savedIndex(i), items.get(i));
        backpack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(saved));
        if (data(backpack).getIntOr(LAYOUT_KEY, 1) < BackpackLayout.LAYOUT_VERSION) edit(backpack, t -> t.putInt(LAYOUT_KEY, BackpackLayout.LAYOUT_VERSION));
        refreshLore(backpack);
    }

    /** Rebuilds the tooltip lines (a summary of the contents), so a client without the mod sees them too. */
    public static void refreshLore(ItemStack backpack) {
        List<net.minecraft.network.chat.Component> lines = BackpackTooltip.lines(backpack, Config.INSTANCE.tooltipLines);
        backpack.set(DataComponents.LORE, new ItemLore(lines));
    }

    // ---- custom_data helpers ----

    private static CompoundTag data(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d == null ? new CompoundTag() : d.copyTag();
    }

    private static void edit(ItemStack stack, java.util.function.Consumer<CompoundTag> change) {
        CompoundTag t = data(stack);
        change.accept(t);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    private static final String HIDDEN_KEY = "lumenbackpacks_hidden";
    /** Skin id the others receive instead of the real one when the wearer hides the backpack (a client that does not know it draws the default look). */
    public static final Identifier HIDDEN_MARK = Identifier.fromNamespaceAndPath("lumenbackpacks", "hidden");

    /** True when the wearer chose not to draw this backpack on the back (it stays worn and works as usual). */
    public static boolean hidden(ItemStack backpack) {
        return data(backpack).getBooleanOr(HIDDEN_KEY, false);
    }

    public static void setHidden(ItemStack backpack, boolean hidden) {
        edit(backpack, t -> {
            if (hidden) t.putBoolean(HIDDEN_KEY, true);
            else t.remove(HIDDEN_KEY);
        });
    }

    /** The skin id stored on the backpack, or null when it has none (the default applies). */
    public static Identifier skin(ItemStack backpack) {
        String s = data(backpack).getStringOr(SKIN_KEY, "");
        return s.isEmpty() ? null : Identifier.tryParse(s);
    }

    /** Stores the skin (custom_data) and the model selector (custom_model_data); null clears it. */
    public static void setSkin(ItemStack backpack, Identifier skin) {
        edit(backpack, t -> {
            if (skin == null) t.remove(SKIN_KEY);
            else t.putString(SKIN_KEY, skin.toString());
        });
        backpack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(),
                List.of(skin == null ? ModItems.DEFAULT_MODEL : skin.toString()), List.of()));
    }

    /** A sub-tag of the backpack's custom_data (a copy, empty when missing). */
    public static CompoundTag tag(ItemStack backpack, String key) {
        return backpack.isEmpty() ? new CompoundTag() : data(backpack).getCompoundOrEmpty(key).copy();
    }

    /** Stores (or, when empty, removes) a sub-tag of the backpack's custom_data. */
    public static void setTag(ItemStack backpack, String key, CompoundTag value) {
        if (backpack.isEmpty()) return;
        edit(backpack, t -> {
            if (value.isEmpty()) t.remove(key);
            else t.put(key, value);
        });
    }

    private static final String SWAP_KEY = "lumenbackpacks_swap";

    /** The pending AutoSwitch exchange noted on this backpack (empty when none), a copy. */
    public static CompoundTag swap(ItemStack backpack) {
        return backpack.isEmpty() ? new CompoundTag() : data(backpack).getCompoundOrEmpty(SWAP_KEY).copy();
    }

    public static void setSwap(ItemStack backpack, CompoundTag note) {
        edit(backpack, t -> {
            if (note.isEmpty()) t.remove(SWAP_KEY);
            else t.put(SWAP_KEY, note);
        });
    }

    /** All persistent power state (one sub-tag per power id), a copy. */
    public static CompoundTag powerState(ItemStack backpack) {
        return data(backpack).getCompoundOrEmpty(STATE_KEY).copy();
    }

    public static void setPowerState(ItemStack backpack, CompoundTag state) {
        edit(backpack, t -> {
            if (state.isEmpty()) t.remove(STATE_KEY);
            else t.put(STATE_KEY, state);
        });
    }
}
