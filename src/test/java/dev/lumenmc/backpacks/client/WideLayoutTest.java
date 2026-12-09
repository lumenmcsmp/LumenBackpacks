package dev.lumenmc.backpacks.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WideLayoutTest {
    private static void noOverlapInside(WideLayout l, int storage) {
        Set<Long> used = new HashSet<>();
        for (int i = 0; i < storage + 9 + 36; i++) {
            WideLayout.Pos p = l.of(i);
            if (!p.active()) continue;
            assertTrue(p.x() >= 0 && p.y() >= 0 && p.x() + 16 <= l.width() && p.y() + 16 <= l.height(), "slot " + i + " outside the window: " + p);
            assertTrue(used.add(((long) p.x() << 32) | p.y()), "slot " + i + " overlaps another at " + p);
        }
    }

    @Test
    void defaultIsTwelveByNineAndExactForOneHundredEight() {
        int cols = WideLayout.chooseCols(12, 9, 108, 1080 / 3);
        assertEquals(12, cols);
        WideLayout l = new WideLayout(108, cols, 0);
        assertEquals(9, l.gridRows(), "108 slots in 12 columns are exactly 9 rows");
        noOverlapInside(l, 108);
        assertEquals(new WideLayout.Pos(WideLayout.LEFT + 11 * 18, WideLayout.TOP + 8 * 18, true), l.of(107), "the last storage slot is the bottom right cell");
    }

    @Test
    void everySizeAndPageFits() {
        for (int storage : new int[]{27, 54, 81, 108}) {
            for (int page = 0; page < 3; page++) {
                for (int cols : new int[]{6, 9, 12, 18}) noOverlapInside(new WideLayout(storage, cols, page), storage);
            }
        }
    }

    @Test
    void otherPagesShowNineColumnsAndHideTheRest() {
        WideLayout l = new WideLayout(108, 12, 1);
        assertTrue(l.of(44).active() && !l.of(45).active());
        assertEquals(l.of(9).y(), l.of(0).y() + WideLayout.CELL, "page rows are 9 wide");
        assertEquals(l.of(0).x(), l.of(9).x());
    }

    @Test
    void fewerRowsOrAShortScreenWidenTheGrid() {
        assertEquals(18, WideLayout.chooseCols(12, 6, 108, 1080 / 3), "6 rows of 12 hold 72: widen to 18");
        assertEquals(12, WideLayout.chooseCols(12, 9, 108, 1080 / 3));
        int shortScreen = WideLayout.chooseCols(12, 9, 108, 240); // 240 high: fewer rows fit
        assertTrue(shortScreen > 12 && shortScreen <= 18);
        assertEquals(6, WideLayout.chooseCols(2, 9, 27, 1080 / 3), "columns are clamped to 6..18 (27 slots in 9 rows need 3)");
        assertEquals(18, WideLayout.chooseCols(99, 9, 27, 1080 / 3));
    }

    @Test
    void controlButtonsAreGroupedAndScrollUpIsHidden() {
        WideLayout l = new WideLayout(108, 12, 0);
        assertEquals(1, l.controlCols());
        assertFalse(l.control(2).active(), "the wide window never scrolls on the server: no scroll-up button");
        for (int k = 0; k < 9; k++) {
            if (k == 2) continue;
            assertTrue(l.control(k).active());
            assertEquals(WideLayout.LEFT + 12 * 18 + WideLayout.GAP, l.control(k).x());
        }
        // order: look, wear | tools | capacity, pages, ender; a small gap between groups
        assertTrue(l.control(0).y() < l.control(1).y() && l.control(1).y() < l.control(3).y() && l.control(5).y() < l.control(7).y()
                && l.control(7).y() < l.control(6).y() && l.control(6).y() < l.control(8).y());
        assertEquals(l.control(1).y() + 18 + WideLayout.GROUP_GAP, l.control(3).y());
        assertEquals(l.control(5).y() + 18 + WideLayout.GROUP_GAP, l.control(7).y());
        assertEquals(2, l.groupDividers().length);
        assertTrue(l.control(8).y() + 16 <= l.height());
    }

    @Test
    void aShortScreenShowsFewerRowsAndScrollsOnTheClient() {
        int cols = WideLayout.chooseCols(12, 9, 108, 200);
        WideLayout l = new WideLayout(108, cols, 0).fitted(200);
        assertTrue(l.visibleRows() >= WideLayout.MIN_ROWS && l.visibleRows() < l.gridRows(), "rows " + l.visibleRows() + " of " + l.gridRows());
        assertTrue(l.height() <= 220, "the window fits a 200 px screen: " + l.height());
        assertEquals(2, l.controlCols(), "short windows use two button columns");
        noOverlapInside(l, 108);
        int shown = 0;
        for (int i = 0; i < 108; i++) if (l.storage(i).active()) shown++;
        assertEquals(l.visibleRows() * cols, shown);
        WideLayout down = l.withScroll(99);
        assertEquals(l.maxScroll(), down.scroll(), "scroll is clamped");
        assertTrue(down.storage(107).active() && !down.storage(0).active());
        assertEquals(WideLayout.TOP + (l.visibleRows() - 1) * 18, down.storage(107).y(), "the last row sits at the bottom of the view");
        noOverlapInside(down, 108);
        assertEquals(0, down.withPage(1).scroll(), "other pages never scroll");
    }

    @Test
    void aTallScreenKeepsEveryRowAndNineRowsTall() {
        WideLayout l = new WideLayout(108, 12, 0).fitted(1080 / 3);
        assertEquals(9, l.visibleRows());
        assertEquals(0, l.maxScroll());
        assertEquals(1, l.controlCols());
    }

    @Test
    void fiveToolRowShowsAllNineCellsGroupedAndInsideTheWindow() {
        for (int page = 0; page < 3; page++) {
            for (int cols : new int[]{6, 9, 12, 18}) noOverlapInside(new WideLayout(108, cols, page).withFive(true), 108);
        }
        WideLayout l = new WideLayout(108, 12, 0).withFive(true);
        for (int k = 0; k < 9; k++) assertTrue(l.control(k).active(), "cell " + k + " is drawn with five tools");
        // tools 1..5 are consecutive in the middle group: cells 3, 4, 5, 2, 7
        int[] order = {3, 4, 5, 2, 7};
        for (int i = 0; i < 5; i++) {
            assertEquals(i, l.toolOf(order[i]));
            if (i > 0) assertEquals(l.control(order[i - 1]).y() + 18, l.control(order[i]).y(), "tool " + (i + 1) + " follows tool " + i);
        }
        assertEquals(-1, l.toolOf(0));
        assertEquals(-1, l.toolOf(6));
        assertEquals(-1, l.toolOf(8));
        assertEquals(2, l.groupDividers().length);
        assertEquals(l.control(1).y() + 18 + WideLayout.GROUP_GAP, l.control(3).y());
        assertTrue(l.control(8).y() + 16 <= l.height(), "the last button stays inside the window");
        assertEquals(0, l.toolAt(108 + 3), "menu slot of control cell 3 is tool 1");
        assertEquals(3, l.toolAt(108 + 2), "control cell 2 is tool 4");
        assertEquals(-1, l.toolAt(5), "a storage slot is no tool");
    }

    @Test
    void theOldLayoutHasThreeToolCellsAndNoFiveToolCells() {
        WideLayout l = new WideLayout(108, 12, 0);
        assertFalse(l.five());
        assertEquals(0, l.toolOf(3));
        assertEquals(2, l.toolOf(5));
        assertEquals(-1, l.toolOf(2));
        assertEquals(-1, l.toolOf(7));
        assertFalse(l.control(2).active(), "scroll up stays hidden for wide clients that only know wide_v1");
    }

    @Test
    void fiveToolRowKeepsEveryCellOnAShortScreen() {
        int cols = WideLayout.chooseCols(12, 9, 108, 200);
        WideLayout l = new WideLayout(108, cols, 0).withFive(true).fitted(200);
        assertEquals(2, l.controlCols());
        for (int k = 0; k < 9; k++) assertTrue(l.control(k).active());
        noOverlapInside(l, 108);
        assertTrue(l.withScroll(99).five() && l.withPage(1).five(), "the flag survives scrolling and page changes");
    }
}
