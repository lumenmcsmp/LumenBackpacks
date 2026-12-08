package dev.lumenmc.backpacks;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The container behind the chest window: {@code rows} storage rows followed by one control row. Storage view slots and the tool/power
 * slots map straight to the backpack's own {@link StackContainer} (so every change is written through at once); every other slot of the
 * control row is a vanilla filler item (named glass, a chest...) that cannot be taken or changed. Clicks on those are intercepted by
 * {@link BackpackMenu#clicked}.
 */
public final class BackpackView implements Container {
    public static final int C_SKIN = 0, C_WEAR = 1, C_TOOL_LABEL = 2, C_TOOL = 3, C_POWER_LABEL = 4, C_POWER = 5, C_ONOFF = 6, C_ENDER = 7, C_INFO = 8;

    private final StackContainer backing;
    private final int storage;
    private final boolean toolSlot;
    private final boolean powerSlot;
    private final ItemStack[] fillers = new ItemStack[BackpackLayout.COLUMNS];

    BackpackView(StackContainer backing, OpenData data) {
        this.backing = backing;
        this.storage = data.storageSlots();
        this.toolSlot = data.toolSlot();
        this.powerSlot = data.powerSlot();
        java.util.Arrays.fill(fillers, ItemStack.EMPTY);
    }

    public int storageSlots() {
        return storage;
    }

    /** Index in the backpack's saved layout for a view slot, or -1 when the slot is a filler. */
    public int backingIndex(int view) {
        if (view < storage) return view;
        int c = view - storage;
        if (c == C_TOOL && toolSlot) return BackpackLayout.TOOL_SLOT;
        if (c == C_POWER && powerSlot) return BackpackLayout.POWER_SLOT;
        return -1;
    }

    void setFiller(int control, ItemStack stack) {
        fillers[control] = stack;
    }

    @Override
    public int getContainerSize() {
        return storage + BackpackLayout.COLUMNS;
    }

    @Override
    public boolean isEmpty() {
        return backing.isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        int b = backingIndex(slot);
        if (b >= 0) return backing.getItem(b);
        return slot >= storage && slot < getContainerSize() ? fillers[slot - storage] : ItemStack.EMPTY;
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
