package dev.lumenmc.backpacks;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The container behind the chest window: up to {@link BackpackLayout#VISIBLE_ROWS} rows followed by one control row. It has two pages.
 * <ul>
 * <li><b>Storage</b> (0): the rows are a <b>scrolling window</b> over the backpack's whole storage, view slot {@code i} is the real slot
 * {@code scrollRow * 9 + i};</li>
 * <li><b>Powers</b> (1): the switches of the five powers (row 0) and of the eleven abilities (from the middle of row 1); no real slots
 * except the leftovers of the retired slots, see {@link #U_LEFTOVER};</li>
 * <li><b>Filters</b> (2).</li>
 * </ul>
 * Real slots map straight to the backpack's own {@link StackContainer} (so every change is written through at once); every other slot
 * is a vanilla filler item (named glass, a chest...) that cannot be taken or changed. Clicks on those are intercepted by
 * {@link BackpackMenu#clicked}.
 */
public final class BackpackView implements Container {
    /** Control row (classic): look, wear, scroll up, TOOL x3, upgrades / back, scroll down, ender chest. */
    public static final int C_SKIN = 0, C_WEAR = 1, C_UP = 2, C_TOOL = 3, C_UPGRADES = 6, C_DOWN = 7, C_ENDER = 8;
    /**
     * Control row shapes. {@code MODE_CLASSIC}: three tool slots (cells 3..5), the layout of 0.12 and older, still sent to wide clients that
     * only know the first wide channel. {@code MODE_ROW}: the chest window with all FIVE tools: [look][wear][scroll][T1..T5][upgrades]; one
     * scroll button (click = down, right click = up) and the ender chest moved to the upgrades page. {@code MODE_WIDE5}: the wide window with
     * five tools: [look][wear][T4][T1][T2][T3][upgrades][T5][ender] (it never scrolls, so the up and capacity cells are free).
     */
    public static final int MODE_CLASSIC = 0, MODE_ROW = 1, MODE_WIDE5 = 2;
    /** MODE_ROW: the one scroll button. */
    public static final int C_SCROLL = 2;
    /** What a control cell does. */
    public enum Cell { SKIN, WEAR, UP, DOWN, SCROLL, TOOL, UPGRADES, ENDER }

    /** The role of control cell {@code c} (0..8) in a row of this mode. */
    public static Cell cellAt(int mode, int c) {
        if (c == C_SKIN) return Cell.SKIN;
        if (c == C_WEAR) return Cell.WEAR;
        return switch (mode) {
            case MODE_ROW -> c == C_SCROLL ? Cell.SCROLL : c == 8 ? Cell.UPGRADES : Cell.TOOL;
            case MODE_WIDE5 -> c == 6 ? Cell.UPGRADES : c == 8 ? Cell.ENDER : Cell.TOOL;
            default -> c == 2 ? Cell.UP : c >= 3 && c <= 5 ? Cell.TOOL : c == 6 ? Cell.UPGRADES : c == 7 ? Cell.DOWN : Cell.ENDER;
        };
    }

    /** Control cell of tool slot {@code n} (0..4) in a row of this mode, or -1 when the row has no cell for it. */
    public static int toolCell(int mode, int n) {
        return switch (mode) {
            case MODE_ROW -> 3 + n;
            case MODE_WIDE5 -> n < 3 ? 3 + n : n == 3 ? 2 : 7;
            default -> n < BackpackLayout.BASE_TOOL_SLOTS ? 3 + n : -1;
        };
    }

    /** Control cell of the first cell with this role in a row of this mode, or -1. */
    public static int cellOf(int mode, Cell role) {
        for (int c = 0; c < BackpackLayout.COLUMNS; c++) if (cellAt(mode, c) == role) return c;
        return -1;
    }
    /**
     * Powers page, view slots. Row 0: straw bed, filters, the five power switches ({@link #U_POWER}, in {@code Upgrade} order), the ender
     * chest button (five-tool chest window only), the ability label. Row 1: tool slots 4 and 5 in the old control row shape (cells 9, 10)
     * and the ability slot ({@link #U_ABILITY}, a real slot: one vanilla item gives its ability). The last cells ({@link #U_LEFTOVER}
     * downwards) give back what a backpack of an older version left in a retired slot (108, 112..116) and could not move.
     */
    public static final int U_BED = 0, U_FILTERS = 1, U_POWER = 2, U_ABILITY_LABEL = 8, U_ABILITY = 17, U_LEFTOVER = 26, LEFTOVER_CELLS = 5;
    /** Powers page, view slots of the portable workstation buttons (third row, left): crafting table, stonecutter. */
    public static final int U_CRAFT = 18, U_STONE = 19, U_FURNACE = 20, U_HIDE = 21;
    /** Powers page (five-tool chest window), view slot of the ender chest button. */
    public static final int U_ENDER = 7;
    /** Powers page, view slots of tool slots 4 and 5 (left of the abilities, old control row shape only). */
    public static final int U_TOOL = 9;

    private final StackContainer backing;
    private final int visible;
    private final int total;
    private final boolean toolSlot;
    private final boolean powerSlot;
    private final int mode;
    private int scrollRow;
    private int page;
    /** Decided when the page is shown: the retired slots that hold something to take back (only those are real slots). */
    private int[] leftovers = new int[0];
    private final ItemStack[] fillers;

    BackpackView(StackContainer backing, OpenData data) {
        this.backing = backing;
        this.visible = data.visibleStorageSlots();
        this.total = data.totalStorageSlots();
        this.toolSlot = data.toolSlot();
        this.powerSlot = data.powerSlot();
        this.mode = data.controlMode();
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

    /** Control row shape ({@code MODE_*}). */
    public int mode() {
        return mode;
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
    boolean setPage(int p) {
        if (p == page || (p != 0 && (p != 1 || !powerSlot) && p != 2)) return false;
        page = p;
        leftovers = java.util.Arrays.stream(BackpackData.RETIRED).filter(i -> !backing.getItem(i).isEmpty()).limit(LEFTOVER_CELLS).toArray();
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
    public int backingIndex(int view) {
        if (view >= 0 && view < visible) {
            if (page == 0) return scrollRow * BackpackLayout.COLUMNS + view;
            if (page == 2) return -1; // the filters page has no real slots
            if (toolSlot && mode == MODE_CLASSIC && view >= U_TOOL && view < U_TOOL + BackpackLayout.TOOL_SLOTS - BackpackLayout.BASE_TOOL_SLOTS)
                return BackpackLayout.toolSlot(BackpackLayout.BASE_TOOL_SLOTS + view - U_TOOL);
            if (view == U_ABILITY) return BackpackLayout.ABILITY_SLOT;
            int k = U_LEFTOVER - view;
            if (k >= 0 && k < leftovers.length) return leftovers[k];
            return -1;
        }
        int cell = view - visible;
        if (!toolSlot) return -1;
        for (int n = 0; n < BackpackLayout.TOOL_SLOTS; n++) if (toolCell(mode, n) == cell) return BackpackLayout.toolSlot(n);
        return -1;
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
