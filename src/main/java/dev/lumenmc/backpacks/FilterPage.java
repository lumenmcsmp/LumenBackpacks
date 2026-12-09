package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.BackpackFilters.Fn;

/**
 * Where the filter page puts things, in view slots (rows of 9). Pure arithmetic, so it is unit tested.
 * <pre>
 * 4+ rows: row 0 [save on/off][save list mode][7 ghost slots]   row 1: 9 more ghost slots
 *          row 2 [void on/off][void list mode][7 ghost slots]   row 3: 9 more ghost slots   (16 entries each)
 * 3 rows : row 0 the save line, row 1 the void line (7 entries each); the rest is padding
 * </pre>
 */
public final class FilterPage {
    public enum Kind { TOGGLE, MODE, GHOST }

    /** What sits at a view slot: the function, what it is and, for a ghost slot, its entry index. */
    public record Cell(Fn fn, Kind kind, int index) {}

    private static final int FIRST_ROW_GHOSTS = 7;

    private FilterPage() {}

    /** Enough rows for two lines per function. */
    public static boolean tall(int rows) {
        return rows >= 4;
    }

    public static int capacity(int rows) {
        return tall(rows) ? FIRST_ROW_GHOSTS + BackpackLayout.COLUMNS : FIRST_ROW_GHOSTS;
    }

    private static int firstRow(Fn f, int rows) {
        return f == Fn.SAVE ? 0 : tall(rows) ? 2 : 1;
    }

    public static int toggleSlot(Fn f, int rows) {
        return firstRow(f, rows) * BackpackLayout.COLUMNS;
    }

    public static int modeSlot(Fn f, int rows) {
        return toggleSlot(f, rows) + 1;
    }

    /** View slot of entry {@code i} (0 .. capacity-1). */
    public static int ghostSlot(Fn f, int rows, int i) {
        int base = firstRow(f, rows) * BackpackLayout.COLUMNS;
        return i < FIRST_ROW_GHOSTS ? base + 2 + i : base + BackpackLayout.COLUMNS + (i - FIRST_ROW_GHOSTS);
    }

    /** The cell at a view slot, or null for padding. */
    public static Cell at(int slot, int rows) {
        for (Fn f : Fn.values()) {
            if (slot == toggleSlot(f, rows)) return new Cell(f, Kind.TOGGLE, 0);
            if (slot == modeSlot(f, rows)) return new Cell(f, Kind.MODE, 0);
            for (int i = 0; i < capacity(rows); i++) if (slot == ghostSlot(f, rows, i)) return new Cell(f, Kind.GHOST, i);
        }
        return null;
    }
}
