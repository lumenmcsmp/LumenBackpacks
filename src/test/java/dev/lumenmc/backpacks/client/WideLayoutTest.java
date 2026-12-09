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
    void controlColumnStacksAtTheRightOfTheGrid() {
        WideLayout l = new WideLayout(108, 12, 0);
        for (int k = 0; k < 9; k++) {
            assertEquals(WideLayout.LEFT + 12 * 18 + WideLayout.GAP, l.control(k).x());
            assertEquals(WideLayout.TOP + k * 18, l.control(k).y());
        }
    }
}
