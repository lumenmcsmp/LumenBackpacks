package dev.lumenmc.backpacks;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The container behind the chest window: up to {@link BackpackLayout#VISIBLE_ROWS} rows followed by one control row. It has two pages.
 * <ul>
 * <li><b>Storage</b> (0): the rows are a <b>scrolling window</b> over the backpack's whole storage, view slot {@code i} is the real slot
 * {@code scrollRow * 9 + i};</li>
 * <li><b>Upgrades</b> (1): row 1 holds the five upgrade slots (labels above, switches below) and the ability slot at its right end.</li>
 * </ul>
 * Real slots map straight to the backpack's own {@link StackContainer} (so every change is written through at once); every other slot
 * is a vanilla filler item (named glass, a chest...) that cannot be taken or changed. Clicks on those are intercepted by
 * {@link BackpackMenu#clicked}.
 */
public final class BackpackView implements Container {
    /** Control row: look, wear, scroll up, TOOL x3, upgrades / back, scroll down, ender chest. */
    public static final int C_SKIN = 0, C_WEAR = 1, C_UP = 2, C_TOOL = 3, C_UPGRADES = 6, C_DOWN = 7, C_ENDER = 8;
    /** Upgrades page, view slots: labels, upgrade slots and switches (five each, in {@code Upgrade} order), then the ability column. */
    public static final int U_LABEL = 2, U_SLOT = 11, U_SWITCH = 20, U_ABILITY_LABEL = 8, U_ABILITY = 17, U_LEFTOVER = 26;
    /** Upgrades page, view slot of the straw bed button (top left, free). */
    public static final int U_BED = 0;
    /** Upgrades page, view slot of the button that opens the filters page. */
    public static final int U_FILTERS = 1;
    /** Upgrades page, view slots of tool slots 4 and 5 (left of the upgrade slots). */
    public static final int U_TOOL = 9;

    private final StackContainer backing;
    private final int visible;
    private final int total;
    private final boolean toolSlot;
    private final boolean powerSlot;
    private int scrollRow;
    private int page;
    /** Decided when the page is shown: the retired slot is only real while it holds something to take back. */
    private boolean leftoverReal;
    private final ItemStack[] fillers;

    BackpackView(StackContainer backing, OpenData data) {
        this.backing = backing;
        this.visible = data.visibleStorageSlots();
        this.total = data.totalStorageSlots();
        this.toolSlot = data.toolSlot();
        this.powerSlot = data.powerSlot();
        this.fillers = new ItemStack[visible + BackpackLayout.COLUMNS];
        java.util.Arrays.fill(fillers, ItemStack.EMPTY);
    }

    /** The backpack's whole saved layout (live). */
    java.util.List<ItemStack> contents() {
        return backing.getItems();
    }

    /** Storage slots the window shows at once (menu slots {@code 0..n-1}). */
    public int visibleStorageSlots() {
        return visible;
    }

    /** Storage slots the backpack holds (27, 54, 81 or 108), shown or not. */
    public int totalStorageSlots() {
        return total;
    }

    public int scrollRow() {
        return scrollRow;
    }

    public int maxScroll() {
        return Math.max(0, total / BackpackLayout.COLUMNS - visible / BackpackLayout.COLUMNS);
    }

    /** 0 = storage, 1 = upgrades, 2 = filters. */
    public int page() {
        return page;
    }

    /** Shows a page (the upgrades one only when the server has upgrade slots). Returns whether it changed. The caller resyncs. */
    @SuppressWarnings("deprecation")
    boolean setPage(int p) {
        if (p == page || (p != 0 && (p != 1 || !powerSlot) && p != 2)) return false;
        page = p;
        leftoverReal = !backing.getItem(BackpackLayout.POWER_SLOT).isEmpty();
        return true;
    }

    /** Sets the first shown row (clamped). Returns whether it changed. The caller resyncs the window. */
    boolean setScrollRow(int row) {
        int r = Math.max(0, Math.min(maxScroll(), row));
        if (r == scrollRow) return false;
        scrollRow = r;
        return true;
    }

    /** Index in the backpack's saved layout for a view slot, or -1 when the slot is a filler. */
    @SuppressWarnings("deprecation")
    public int backingIndex(int view) {
        if (view >= 0 && view < visible) {
            if (page == 0) return scrollRow * BackpackLayout.COLUMNS + view;
            if (page == 2) return -1; // the filters page has no real slots
            if (view >= U_SLOT && view < U_SLOT + BackpackLayout.UPGRADE_SLOTS) return BackpackLayout.UPGRADE_SLOT + view - U_SLOT;
            if (toolSlot && view >= U_TOOL && view < U_TOOL + BackpackLayout.TOOL_SLOTS - BackpackLayout.BASE_TOOL_SLOTS)
                return BackpackLayout.toolSlot(BackpackLayout.BASE_TOOL_SLOTS + view - U_TOOL);
            if (view == U_ABILITY) return BackpackLayout.ABILITY_SLOT;
            if (view == U_LEFTOVER && leftoverReal) return BackpackLayout.POWER_SLOT;
            return -1;
        }
        int tool = view - visible - C_TOOL;
        return toolSlot && tool >= 0 && tool < BackpackLayout.BASE_TOOL_SLOTS ? BackpackLayout.TOOL_SLOT + tool : -1;
    }

    /** Sets what a filler view slot shows. */
    void setFiller(int view, ItemStack stack) {
        fillers[view] = stack;
    }

    @Override
    public int getContainerSize() {
        return visible + BackpackLayout.COLUMNS;
    }

    @Override
    public boolean isEmpty() {
        return backing.isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        int b = backingIndex(slot);
        if (b >= 0) return backing.getItem(b);
        return slot >= 0 && slot < getContainerSize() ? fillers[slot] : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        int b = backingIndex(slot);
        return b >= 0 ? backing.removeItem(b, count) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        int b = backingIndex(slot);
        return b >= 0 ? backing.removeItemNoUpdate(b) : ItemStack.EMPTY;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        int b = backingIndex(slot);
        if (b >= 0) backing.setItem(b, stack);
    }

    @Override
    public void setChanged() {
        backing.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return backing.stillValid(player);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        int b = backingIndex(slot);
        return b >= 0 && BackpackRules.canPlace(b, stack);
    }

    @Override
    public void clearContent() {
        // the window never clears the backpack
    }
}
