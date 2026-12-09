package dev.lumenmc.backpacks;

import net.minecraft.resources.Identifier;

/**
 * What the server needs to build the backpack window (nothing is sent to clients: the window is a vanilla chest menu).
 *
 * @param size        the backpack's effective storage size (27, 54, 81 or 108); the window shows at most 5 rows of it
 * @param powerSlot   whether the upgrades page exists
 * @param toolSlot    whether the tool slots exist
 * @param lockedSlot  inventory slot holding this very backpack (it cannot be touched while open), or -1 when worn
 * @param worn        the backpack is worn (so the window offers "take off"), not carried
 * @param skin        the skin shown now
 * @param name        the custom name ("" when none)
 * @param wide        the wide window: every storage row at once, no scrolling (only for clients with the mod, see {@link WideUi})
 * @param controlMode how the control row is laid out, see {@link BackpackView#MODE_CLASSIC}, {@link BackpackView#MODE_ROW} and {@link BackpackView#MODE_WIDE5}
 */
public record OpenData(int size, boolean powerSlot, boolean toolSlot, int lockedSlot, boolean worn, Identifier skin, String name, boolean wide, int controlMode) {
    /** The classic control row (three tool slots). */
    public OpenData(int size, boolean powerSlot, boolean toolSlot, int lockedSlot, boolean worn, Identifier skin, String name, boolean wide) {
        this(size, powerSlot, toolSlot, lockedSlot, worn, skin, name, wide, BackpackView.MODE_CLASSIC);
    }

    /** Storage slots the backpack holds. */
    public int totalStorageSlots() {
        return size;
    }

    /** Storage rows the window shows at once. */
    public int visibleRows() {
        return wide ? size / BackpackLayout.COLUMNS : BackpackLayout.visibleRows(size);
    }

    /** Storage slots the window shows at once (menu slots 0..n-1). */
    public int visibleStorageSlots() {
        return visibleRows() * BackpackLayout.COLUMNS;
    }
}
