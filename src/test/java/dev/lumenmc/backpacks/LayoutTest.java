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
        assertEquals(108, BackpackLayout.STORAGE_MAX);
        assertEquals(109, BackpackLayout.TOOL_SLOT);
        assertEquals(5, BackpackLayout.TOOL_SLOTS);
        assertEquals(118, BackpackLayout.toolSlot(3));
        assertEquals(119, BackpackLayout.toolSlot(4));
        assertEquals(java.util.List.of(112, 113, 114, 115, 116),
                java.util.Arrays.stream(dev.lumenmc.backpacks.api.Upgrade.values()).map(dev.lumenmc.backpacks.api.Upgrade::slot).toList());
        assertEquals("[MAGNET, AUTOFEED, TOTEM, ENDERCHEST, AUTOSWITCH]", java.util.Arrays.toString(dev.lumenmc.backpacks.api.Upgrade.values()));
        assertEquals(117, BackpackLayout.ABILITY_SLOT);
        assertEquals(120, BackpackLayout.TOTAL);
        assertEquals(108, BackpackLayout.DEFAULT_STORAGE);
    }

    @Test
    void configRoundsToTheNearestMultipleOf27InRange() {
        assertEquals(27, BackpackLayout.roundConfig(-5));
        assertEquals(27, BackpackLayout.roundConfig(0));
        assertEquals(27, BackpackLayout.roundConfig(40));
        assertEquals(54, BackpackLayout.roundConfig(41));
        assertEquals(54, BackpackLayout.roundConfig(54));
        assertEquals(81, BackpackLayout.roundConfig(80));
        assertEquals(108, BackpackLayout.roundConfig(500));
        for (int n : new int[]{27, 54, 81, 108}) assertTrue(BackpackLayout.isValidSize(n));
        assertFalse(BackpackLayout.isValidSize(45));
    }

    @Test
    void windowRowsAndScrollForTheFourSizes() {
        assertEquals(3, BackpackLayout.visibleRows(27));
        assertEquals(5, BackpackLayout.visibleRows(54));
        assertEquals(5, BackpackLayout.visibleRows(81));
        assertEquals(5, BackpackLayout.visibleRows(108));
        assertEquals(0, BackpackLayout.maxScroll(27));
        assertEquals(1, BackpackLayout.maxScroll(54));
        assertEquals(4, BackpackLayout.maxScroll(81));
        assertEquals(7, BackpackLayout.maxScroll(108));
    }

    @Test
    void loweringTheConfigNeverTrimsAFullBackpack() {
        NonNullList<ItemStack> items = NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY);
        assertEquals(27, BackpackLayout.effectiveSize(27, items));
        assertEquals(108, BackpackLayout.effectiveSize(108, items));
        items.set(26, new ItemStack(Items.DIAMOND));
        assertEquals(27, BackpackLayout.effectiveSize(27, items));
        items.set(27, new ItemStack(Items.DIAMOND)); // first slot of the second 27
        assertEquals(54, BackpackLayout.effectiveSize(27, items), "slot 27 needs 54");
        items.set(100, new ItemStack(Items.DIAMOND));
        assertEquals(108, BackpackLayout.effectiveSize(27, items));
        assertEquals(108, BackpackLayout.effectiveSize(54, items));
        for (int i = BackpackLayout.STORAGE_MAX; i < BackpackLayout.TOTAL; i++) items.set(i, new ItemStack(Items.BEACON));
        items.set(100, ItemStack.EMPTY);
        assertEquals(54, BackpackLayout.effectiveSize(27, items), "the power slot does not count as storage");
    }

    @Test
    void layoutOneBackpackKeepsItsPowerAndToolWhenRead() {
        ItemStack bag = ModItems.backpack();
        List<ItemStack> old = new ArrayList<>(NonNullList.withSize(47, ItemStack.EMPTY));
        old.set(3, new ItemStack(Items.DIAMOND, 5));
        old.set(44, new ItemStack(Items.APPLE, 2));
        old.set(45, ModItems.power(ModItems.MAGNET));
        old.set(46, new ItemStack(Items.IRON_PICKAXE));
        bag.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(old));
        var read = BackpackData.read(bag);
        assertTrue(ModItems.isPower(read.get(112), ModItems.MAGNET));
        assertTrue(read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE));
        assertTrue(read.get(45).isEmpty() && read.get(46).isEmpty());
        assertEquals(5, read.get(3).getCount());
        assertEquals(2, read.get(44).getCount());
        BackpackData.write(bag, read);
        // after one write the marker is set: slots 45/46 are ordinary storage now
        var again = BackpackData.read(bag);
        again.set(45, new ItemStack(Items.STONE));
        BackpackData.write(bag, again);
        assertTrue(BackpackData.read(bag).get(45).is(Items.STONE));
        assertTrue(ModItems.isPower(BackpackData.read(bag).get(112), ModItems.MAGNET));
    }

    @Test
    void tooltipTotalsAreBiggestFirstAndIgnoreExtraSlots() {
        List<ItemStack> items = new ArrayList<>(NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY));
        items.set(0, new ItemStack(Items.DIAMOND, 3));
        items.set(1, new ItemStack(Items.COBBLESTONE, 64));
        items.set(2, new ItemStack(Items.DIAMOND, 4));
        for (int i = BackpackLayout.STORAGE_MAX; i < BackpackLayout.TOTAL; i++) items.set(i, new ItemStack(Items.BEACON));
        var t = BackpackTooltip.totals(items);
        assertEquals(2, t.size());
        assertEquals(Items.COBBLESTONE, t.get(0).item());
        assertEquals(7, t.get(1).count());
    }
}
