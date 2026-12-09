package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** The control row shapes: every tool slot has exactly one cell, no cell has two roles, the old row is unchanged. */
class ControlRowTest {
    @Test
    void classicRowIsTheOldOne() {
        int m = BackpackView.MODE_CLASSIC;
        assertEquals(BackpackView.Cell.UP, BackpackView.cellAt(m, BackpackView.C_UP));
        assertEquals(BackpackView.Cell.DOWN, BackpackView.cellAt(m, BackpackView.C_DOWN));
        assertEquals(BackpackView.Cell.ENDER, BackpackView.cellAt(m, BackpackView.C_ENDER));
        assertEquals(BackpackView.Cell.UPGRADES, BackpackView.cellAt(m, BackpackView.C_UPGRADES));
        for (int n = 0; n < 3; n++) assertEquals(BackpackView.C_TOOL + n, BackpackView.toolCell(m, n));
        assertEquals(-1, BackpackView.toolCell(m, 3));
        assertEquals(-1, BackpackView.toolCell(m, 4));
    }

    @Test
    void fiveToolModesGiveEachToolItsOwnToolCell() {
        for (int m : new int[]{BackpackView.MODE_ROW, BackpackView.MODE_WIDE5}) {
            java.util.Set<Integer> cells = new java.util.HashSet<>();
            for (int n = 0; n < BackpackLayout.TOOL_SLOTS; n++) {
                int c = BackpackView.toolCell(m, n);
                assertTrue(c >= 0 && c < 9, "mode " + m + " tool " + n);
                assertEquals(BackpackView.Cell.TOOL, BackpackView.cellAt(m, c));
                assertTrue(cells.add(c), "two tools in cell " + c);
            }
            int tools = 0;
            for (int c = 0; c < 9; c++) if (BackpackView.cellAt(m, c) == BackpackView.Cell.TOOL) tools++;
            assertEquals(5, tools, "exactly five tool cells in mode " + m);
            assertEquals(BackpackView.Cell.SKIN, BackpackView.cellAt(m, 0));
            assertEquals(BackpackView.Cell.WEAR, BackpackView.cellAt(m, 1));
            assertTrue(BackpackView.cellOf(m, BackpackView.Cell.UPGRADES) >= 0);
        }
        assertEquals(BackpackView.C_SCROLL, BackpackView.cellOf(BackpackView.MODE_ROW, BackpackView.Cell.SCROLL));
        assertEquals(-1, BackpackView.cellOf(BackpackView.MODE_ROW, BackpackView.Cell.ENDER), "the chest row moves the ender chest to the upgrades page");
        assertEquals(8, BackpackView.cellOf(BackpackView.MODE_WIDE5, BackpackView.Cell.ENDER), "the wide row keeps the ender cell");
        assertEquals(6, BackpackView.cellOf(BackpackView.MODE_WIDE5, BackpackView.Cell.UPGRADES));
    }

    @Test
    void wideFiveKeepsTheOldToolCellsForToolsOneToThree() {
        for (int n = 0; n < 3; n++) assertEquals(BackpackView.toolCell(BackpackView.MODE_CLASSIC, n), BackpackView.toolCell(BackpackView.MODE_WIDE5, n),
                "tools 1..3 stay where old wide clients show them");
    }
}
