package dev.lumenmc.backpacks;

import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * Slot layout of the backpack's saved contents. One fixed list, so changing {@code rows} in the config never moves or loses an item:
 * indexes 0..44 are storage (up to 5 rows), 45 is the power slot, 46 the tool slot.
 * The window is a vanilla chest window: at most 6 rows, and one of them is the control row, so storage tops out at 5 rows.
 */
public final class BackpackLayout {
    public static final int COLUMNS = 9;
    public static final int MIN_ROWS = 1;
    public static final int MAX_ROWS = 5;
    public static final int STORAGE_MAX = COLUMNS * MAX_ROWS;
    public static final int POWER_SLOT = STORAGE_MAX;
    public static final int TOOL_SLOT = STORAGE_MAX + 1;
    public static final int TOTAL = STORAGE_MAX + 2;

    private BackpackLayout() {}

    public static int clampRows(int rows) {
        return Math.max(MIN_ROWS, Math.min(MAX_ROWS, rows));
    }

    /** Rows to show: the configured rows, or more when items sit in rows the config would hide (so nothing is ever hidden). */
    public static int effectiveRows(int configuredRows, List<ItemStack> contents) {
        int rows = clampRows(configuredRows);
        for (int i = STORAGE_MAX - 1; i >= rows * COLUMNS; i--) {
            if (i < contents.size() && !contents.get(i).isEmpty()) return i / COLUMNS + 1;
        }
        return rows;
    }
}
