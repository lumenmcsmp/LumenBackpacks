package dev.lumenmc.backpacks;

import net.minecraft.resources.Identifier;

/**
 * What the server needs to build the backpack window (nothing is sent to clients: the window is a vanilla chest menu).
 *
 * @param rows        storage rows shown
 * @param powerSlot   whether the power slot exists
 * @param toolSlot    whether the tool slot exists
 * @param lockedSlot  inventory slot holding this very backpack (it cannot be touched while open), or -1 when worn
 * @param worn        the backpack is worn (so the window offers "take off"), not carried
 * @param skin        the skin shown now
 * @param name        the custom name ("" when none)
 */
public record OpenData(int rows, boolean powerSlot, boolean toolSlot, int lockedSlot, boolean worn, Identifier skin, String name) {
    public int storageSlots() {
        return rows * BackpackLayout.COLUMNS;
    }
}
