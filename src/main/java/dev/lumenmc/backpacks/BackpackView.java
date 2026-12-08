package dev.lumenmc.backpacks;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The container behind the chest window: up to {@link BackpackLayout#VISIBLE_ROWS} storage rows followed by one control row. The
 * storage rows are a <b>scrolling window</b> over the backpack's whole storage: view slot {@code i} is the real slot
 * {@code scrollRow * 9 + i}. Storage view slots and the tool/power slots map straight to the backpack's own {@link StackContainer} (so
 * every change is written through at once); every other slot of the control row is a vanilla filler item (named glass, a chest...)
 * that cannot be taken or changed. Clicks on those are intercepted by {@link BackpackMenu#clicked}.
 */
public final class BackpackView implements Container {
    /** Control row: look, wear, scroll up, "rows X-Y of Z", scroll down, TOOL, POWER, power on/off, ender chest. */
    public static final int C_SKIN = 0, C_WEAR = 1, C_UP = 2, C_INFO = 3, C_DOWN = 4, C_TOOL = 5, C_POWER = 6, C_ONOFF = 7, C_ENDER = 8;

    private final StackContainer backing;
    private final int visible;
    private final int total;
    private final boolean toolSlot;
    private final boolean powerSlot;
    private int scrollRow;
    private final ItemStack[] fillers = new ItemStack[BackpackLayout.COLUMNS];

    BackpackView(StackContainer backing, OpenData data) {
        this.backing = backing;
        this.visible = data.visibleStorageSlots();
        this.total = data.totalStorageSlots();
        this.toolSlot = data.toolSlot();
        this.powerSlot = data.powerSlot();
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
        return BackpackLayout.maxScroll(total);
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
        if (view >= 0 && view < visible) return scrollRow * BackpackLayout.COLUMNS + view;
        int c = view - visible;
        if (c == C_TOOL && toolSlot) return BackpackLayout.TOOL_SLOT;
        if (c == C_POWER && powerSlot) return BackpackLayout.POWER_SLOT;
        return -1;
    }

    void setFiller(int control, ItemStack stack) {
        fillers[control] = stack;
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
        return slot >= visible && slot < getContainerSize() ? fillers[slot - visible] : ItemStack.EMPTY;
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
