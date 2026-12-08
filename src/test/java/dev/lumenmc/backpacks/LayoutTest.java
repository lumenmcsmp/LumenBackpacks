package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LayoutTest {
    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    @Test
    void slotNumbersAreStable() {
        // changing these would move players' items: this test is the alarm
        assertEquals(45, BackpackLayout.STORAGE_MAX);
        assertEquals(45, BackpackLayout.POWER_SLOT);
        assertEquals(46, BackpackLayout.TOOL_SLOT);
        assertEquals(47, BackpackLayout.TOTAL);
    }

    @Test
    void rowsAreClamped() {
        assertEquals(1, BackpackLayout.clampRows(0));
        assertEquals(5, BackpackLayout.clampRows(10), "a vanilla chest window has 6 rows, one is the control row");
        assertEquals(3, BackpackLayout.clampRows(3));
    }

    @Test
    void lowerRowsNeverHideItems() {
        NonNullList<ItemStack> items = NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY);
        assertEquals(3, BackpackLayout.effectiveRows(3, items));
        items.set(40, new ItemStack(Items.DIAMOND)); // row 5 (slots 36-44)
        assertEquals(5, BackpackLayout.effectiveRows(3, items), "row 5 holds an item, so it stays visible");
        assertEquals(5, BackpackLayout.effectiveRows(5, items));
        assertEquals(5, BackpackLayout.effectiveRows(9, items));
        items.set(BackpackLayout.POWER_SLOT, new ItemStack(Items.BEACON));
        assertEquals(5, BackpackLayout.effectiveRows(1, items), "the power slot does not count as a storage row");
    }

    @Test
    void tooltipTotalsAreBiggestFirstAndIgnoreExtraSlots() {
        List<ItemStack> items = new ArrayList<>(NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY));
        items.set(0, new ItemStack(Items.DIAMOND, 3));
        items.set(1, new ItemStack(Items.COBBLESTONE, 64));
        items.set(2, new ItemStack(Items.DIAMOND, 4));
        items.set(BackpackLayout.POWER_SLOT, new ItemStack(Items.BEACON));
        var t = BackpackTooltip.totals(items);
        assertEquals(2, t.size());
        assertEquals(Items.COBBLESTONE, t.get(0).item());
        assertEquals(7, t.get(1).count());
    }
}
