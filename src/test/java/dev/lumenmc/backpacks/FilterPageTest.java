package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import dev.lumenmc.backpacks.BackpackFilters.Fn;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FilterPageTest {
    @Test
    void everyCellIsUniqueAndInsideTheWindow() {
        for (int rows = 3; rows <= 5; rows++) {
            Set<Integer> used = new HashSet<>();
            for (Fn f : Fn.values()) {
                assertTrue(used.add(FilterPage.toggleSlot(f, rows)));
                assertTrue(used.add(FilterPage.modeSlot(f, rows)));
                for (int i = 0; i < FilterPage.capacity(rows); i++) assertTrue(used.add(FilterPage.ghostSlot(f, rows, i)), "rows " + rows + " f " + f + " i " + i);
            }
            for (int s : used) assertTrue(s >= 0 && s < rows * 9, "slot " + s + " outside " + rows + " rows");
        }
    }

    @Test
    void capacityGrowsWithTheWindow() {
        assertEquals(7, FilterPage.capacity(3));
        assertEquals(16, FilterPage.capacity(5));
    }

    @Test
    void atIsTheInverseOfTheSlotFunctions() {
        for (int rows = 3; rows <= 5; rows++) {
            for (Fn f : Fn.values()) {
                assertEquals(FilterPage.Kind.TOGGLE, FilterPage.at(FilterPage.toggleSlot(f, rows), rows).kind());
                assertEquals(f, FilterPage.at(FilterPage.modeSlot(f, rows), rows).fn());
                for (int i = 0; i < FilterPage.capacity(rows); i++) {
                    var c = FilterPage.at(FilterPage.ghostSlot(f, rows, i), rows);
                    assertEquals(new FilterPage.Cell(f, FilterPage.Kind.GHOST, i), c);
                }
            }
        }
        assertNull(FilterPage.at(FilterPage.ghostSlot(Fn.VOID, 3, 6) + 1, 3));
    }
}
