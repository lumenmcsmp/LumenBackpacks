package dev.lumenmc.backpacks.client;

/**
 * Where the slots of the wide backpack window go, in pixels from the window's top left. Pure arithmetic (unit tested).
 *
 * <p>The server menu always has the same slots: storage {@code 0..S-1}, the control row {@code S..S+8} and the player's 36 (27 main
 * rows, then the hotbar). Here they are drawn as: storage in {@code cols} columns, the control row as a stacked column of buttons at
 * the right, the player's inventory below. On the upgrades and filters pages the first 45 storage slots are shown as 9 columns (those
 * pages are laid out in rows of 9) and the rest are hidden.
 */
public final class WideLayout {
    public static final int CELL = 18;
    public static final int LEFT = 8;
    public static final int TOP = 18;
    public static final int GAP = 10;
    /** Slots the pages other than storage use (5 rows of 9). */
    public static final int PAGE_SLOTS = 45;
    private static final int BELOW = 14 + 76 + 7;

    public record Pos(int x, int y, boolean active) {}

    private final int storage;
    private final int cols;
    private final int page;

    public WideLayout(int storage, int cols, int page) {
        this.storage = storage;
        this.cols = Math.max(1, cols);
        this.page = page;
    }

    public WideLayout withPage(int newPage) {
        return new WideLayout(storage, cols, newPage);
    }

    public int cols() {
        return cols;
    }

    public int gridRows() {
        return (storage + cols - 1) / cols;
    }

    public int width() {
        return Math.max(LEFT * 2 + 9 * CELL, LEFT + cols * CELL + GAP + CELL + LEFT);
    }

    public int height() {
        return TOP + Math.max(gridRows(), 9) * CELL + BELOW;
    }

    /**
     * Columns to use for {@code storage} slots: the wanted ones, more when the wanted rows would not hold them or the screen is too short
     * (never fewer, never over 18).
     *
     * @param wantCols configured columns (default 12)
     * @param wantRows configured rows (default 9)
     * @param availHeight GUI-scaled height of the screen
     */
    public static int chooseCols(int wantCols, int wantRows, int storage, int availHeight) {
        int cols = Math.max(6, Math.min(18, wantCols));
        int rows = Math.max(1, wantRows);
        int fit = Math.max(1, (availHeight - TOP - BELOW - 8) / CELL);
        rows = Math.min(rows, fit);
        int need = (storage + rows - 1) / rows;
        return Math.min(18, Math.max(cols, need));
    }

    public Pos storage(int i) {
        if (page != 0) return new Pos(LEFT + (i % 9) * CELL, TOP + (i / 9) * CELL, i < PAGE_SLOTS);
        return new Pos(LEFT + (i % cols) * CELL, TOP + (i / cols) * CELL, true);
    }

    /** Control row slot {@code k} (0..8): a stacked column right of the grid. */
    public Pos control(int k) {
        return new Pos(LEFT + cols * CELL + GAP, TOP + k * CELL, true);
    }

    /** The player's slot {@code j} in menu order: 0..26 main inventory, 27..35 hotbar. */
    public Pos player(int j) {
        int left = (width() - 9 * CELL) / 2;
        int top = TOP + Math.max(gridRows(), 9) * CELL + 14;
        if (j >= 27) return new Pos(left + (j - 27) * CELL, top + 3 * CELL + 4, true);
        return new Pos(left + (j % 9) * CELL, top + (j / 9) * CELL, true);
    }

    /** Position of menu slot {@code index} of a menu with this layout. */
    public Pos of(int index) {
        if (index < storage) return storage(index);
        if (index < storage + 9) return control(index - storage);
        return player(index - storage - 9);
    }
}
