package dev.lumenmc.backpacks.client;

/**
 * Where the slots of the wide backpack window go, in pixels from the window's top left. Pure arithmetic (unit tested).
 *
 * <p>The server menu always has the same slots: storage {@code 0..S-1}, the control row {@code S..S+8} and the player's 36 (27 main
 * rows, then the hotbar). Here they are drawn as: storage in {@code cols} columns, the control row as grouped buttons at the right,
 * the player's inventory below. On the upgrades and filters pages the first 45 storage slots are shown as 9 columns (those pages are
 * laid out in rows of 9) and the rest are hidden.
 *
 * <p>With {@code five} (the server sent {@code wide_v2}) the row has all five tool slots: cell 2 is tool 4 and cell 7 is tool 5 (see
 * {@code BackpackView.MODE_WIDE5}); the capacity read-out is only drawn by the screen.
 *
 * <p>Control row slots (see {@code BackpackView.C_*}): 0 look, 1 wear, 2 scroll up, 3..5 tools, 6 upgrades/back, 7 scroll down or the
 * capacity read-out, 8 ender chest or the page hop. The wide window never scrolls on the server, so slot 2 is hidden and the rest
 * are grouped: identity (look, wear), tools, then capacity / pages / ender. When the screen is too short for every row, only
 * {@code visRows} rows show and the wheel scrolls them on the client (hidden slots are inactive, nothing moves in the menu).
 */
public final class WideLayout {
    public static final int CELL = 18;
    public static final int LEFT = 8;
    public static final int TOP = 18;
    public static final int GAP = 10;
    /** Space between button groups of a single column. */
    public static final int GROUP_GAP = 4;
    /** Slots the pages other than storage use (5 rows of 9). */
    public static final int PAGE_SLOTS = 45;
    /** Fewest storage rows a window shows (the other pages need five). */
    public static final int MIN_ROWS = 5;
    private static final int BELOW = 14 + 76 + 7;
    /** Control row slots in drawing order, by group. Slot 2 (scroll up) is not drawn. */
    private static final int[][] GROUPS = {{0, 1}, {3, 4, 5}, {7, 6, 8}};
    private static final int[][] GROUPS_FIVE = {{0, 1}, {3, 4, 5, 2, 7}, {6, 8}};
    private static final int HIDDEN = 2;

    public record Pos(int x, int y, boolean active) {}

    private final int storage;
    private final int cols;
    private final int page;
    private final int visRows;
    private final int scroll;
    private final boolean five;

    public WideLayout(int storage, int cols, int page) {
        this(storage, cols, page, Integer.MAX_VALUE, 0);
    }

    public WideLayout(int storage, int cols, int page, int visRows, int scroll) {
        this(storage, cols, page, visRows, scroll, false);
    }

    public WideLayout(int storage, int cols, int page, int visRows, int scroll, boolean five) {
        this.five = five;
        this.storage = storage;
        this.cols = Math.max(1, cols);
        this.page = page;
        int rows = (storage + this.cols - 1) / this.cols;
        this.visRows = Math.max(Math.min(MIN_ROWS, rows), Math.min(rows, visRows));
        this.scroll = Math.max(0, Math.min(rows - this.visRows, scroll));
    }

    public WideLayout withPage(int newPage) {
        return new WideLayout(storage, cols, newPage, visRows, 0, five);
    }

    public WideLayout withScroll(int row) {
        return new WideLayout(storage, cols, page, visRows, row, five);
    }

    /** Fits the grid to a screen: shows only as many rows as the GUI-scaled height leaves room for (never fewer than {@link #MIN_ROWS}). */
    public WideLayout fitted(int availHeight) {
        return new WideLayout(storage, cols, page, Math.max(MIN_ROWS, (availHeight - TOP - BELOW - 4) / CELL), scroll, five);
    }

    /** The same layout with the five-tool control row (or not). */
    public WideLayout withFive(boolean on) {
        return new WideLayout(storage, cols, page, visRows, scroll, on);
    }

    /** Whether the control row has all five tool slots. */
    public boolean five() {
        return five;
    }

    private int[][] groups() {
        return five ? GROUPS_FIVE : GROUPS;
    }

    /** Tool slot (0..4) of control cell {@code k}, or -1 when the cell is not a tool. */
    public int toolOf(int k) {
        for (int n = 0; n < 5; n++) if (dev.lumenmc.backpacks.BackpackView.toolCell(five ? dev.lumenmc.backpacks.BackpackView.MODE_WIDE5 : dev.lumenmc.backpacks.BackpackView.MODE_CLASSIC, n) == k) return n;
        return -1;
    }

    public int cols() {
        return cols;
    }

    public int page() {
        return page;
    }

    public int gridRows() {
        return (storage + cols - 1) / cols;
    }

    /** Storage rows visible at once on the storage page. */
    public int visibleRows() {
        return visRows;
    }

    /** First storage row shown. */
    public int scroll() {
        return scroll;
    }

    public int maxScroll() {
        return gridRows() - visRows;
    }

    /** Rows of 18 px the box reserves above the player's inventory. */
    private int boxRows() {
        return Math.max(visRows, MIN_ROWS);
    }

    /** Button columns: one tall column when the window has the height, else two short ones. */
    public int controlCols() {
        return boxRows() >= 9 ? 1 : 2;
    }

    public int width() {
        return Math.max(LEFT * 2 + 9 * CELL, controlX() + controlCols() * CELL + LEFT);
    }

    public int height() {
        return TOP + boxRows() * CELL + BELOW;
    }

    /** X of the first button column. */
    public int controlX() {
        return LEFT + cols * CELL + GAP;
    }

    /** Right edge of the storage grid (where the scroll bar goes). */
    public int gridRight() {
        return LEFT + cols * CELL;
    }

    /** Y of the band between the grid and the player's inventory (capacity bar, labels). */
    public int bandY() {
        return TOP + boxRows() * CELL;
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
        int row = i / cols;
        boolean shown = row >= scroll && row < scroll + visRows;
        return new Pos(LEFT + (i % cols) * CELL, TOP + (row - scroll) * CELL, shown);
    }

    /** Index of control slot {@code k} in drawing order, or -1 when it is not drawn. */
    private int order(int k) {
        int n = 0;
        for (int[] g : groups()) {
            for (int c : g) {
                if (c == k) return n;
                n++;
            }
        }
        return -1;
    }

    /** Group (0..2) of control slot {@code k}. */
    private int group(int k) {
        for (int g = 0; g < groups().length; g++) for (int c : groups()[g]) if (c == k) return g;
        return -1;
    }

    /** Control row slot {@code k} (0..8): grouped buttons right of the grid; slot 2 (scroll up) is not drawn. */
    public Pos control(int k) {
        int n = order(k);
        if (n < 0 || (!five && k == HIDDEN)) return new Pos(controlX(), TOP, false);
        if (controlCols() == 1) return new Pos(controlX(), TOP + n * CELL + group(k) * GROUP_GAP, true);
        int perCol = five ? 5 : 4;
        return new Pos(controlX() + (n / perCol) * CELL, TOP + (n % perCol) * CELL, true);
    }

    /** Y of the thin dividers between button groups (single column only). */
    public int[] groupDividers() {
        if (controlCols() != 1) return new int[0];
        int y1 = TOP + groups()[0].length * CELL + GROUP_GAP / 2;
        int y2 = TOP + (groups()[0].length + groups()[1].length) * CELL + GROUP_GAP + GROUP_GAP / 2;
        return new int[]{y1, y2};
    }

    /** The player's slot {@code j} in menu order: 0..26 main inventory, 27..35 hotbar. */
    public Pos player(int j) {
        int left = (width() - 9 * CELL) / 2;
        int top = bandY() + 14;
        if (j >= 27) return new Pos(left + (j - 27) * CELL, top + 3 * CELL + 4, true);
        return new Pos(left + (j % 9) * CELL, top + (j / 9) * CELL, true);
    }

    /** Tool slot (0..4) behind menu slot {@code index}, or -1 when it is not a tool cell of the control row. */
    public int toolAt(int index) {
        return index >= storage && index < storage + 9 ? toolOf(index - storage) : -1;
    }

    /** Position of menu slot {@code index} of a menu with this layout. */
    public Pos of(int index) {
        if (index < storage) return storage(index);
        if (index < storage + 9) return control(index - storage);
        return player(index - storage - 9);
    }
}
