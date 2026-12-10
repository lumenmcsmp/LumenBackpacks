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
        // the SAVED order never changes (items already in players' backpacks): this test is the alarm for it
        assertEquals(108, BackpackLayout.SAVED_BASE_STORAGE);
        assertEquals(120, BackpackLayout.SAVED_EXTRA_START);
        assertEquals(109, BackpackLayout.savedIndex(BackpackLayout.TOOL_SLOT));
        assertEquals(118, BackpackLayout.savedIndex(BackpackLayout.toolSlot(3)));
        assertEquals(119, BackpackLayout.savedIndex(BackpackLayout.toolSlot(4)));
        assertEquals(java.util.List.of(112, 113, 114, 115, 116),
                java.util.Arrays.stream(dev.lumenmc.backpacks.api.Upgrade.values()).map(u -> BackpackLayout.savedIndex(u.slot())).toList());
        assertEquals(117, BackpackLayout.savedIndex(BackpackLayout.ABILITY_SLOT));
        assertEquals(108, BackpackLayout.savedIndex(BackpackLayout.POWER_SLOT));
        assertEquals(107, BackpackLayout.savedIndex(107));
        assertEquals(120, BackpackLayout.savedIndex(108)); // the first slot added in 0.16
        assertEquals(227, BackpackLayout.savedIndex(215));
        // the logical layout the code uses
        assertEquals(216, BackpackLayout.STORAGE_MAX);
        assertEquals(217, BackpackLayout.TOOL_SLOT);
        assertEquals(5, BackpackLayout.TOOL_SLOTS);
        assertEquals(226, BackpackLayout.toolSlot(3));
        assertEquals(227, BackpackLayout.toolSlot(4));
        assertEquals(java.util.List.of(220, 221, 222, 223, 224),
                java.util.Arrays.stream(dev.lumenmc.backpacks.api.Upgrade.values()).map(dev.lumenmc.backpacks.api.Upgrade::slot).toList());
        assertEquals("[MAGNET, AUTOFEED, TOTEM, ENDERCHEST, AUTOSWITCH]", java.util.Arrays.toString(dev.lumenmc.backpacks.api.Upgrade.values()));
        assertEquals(225, BackpackLayout.ABILITY_SLOT);
        assertEquals(228, BackpackLayout.TOTAL);
        assertEquals(162, BackpackLayout.DEFAULT_STORAGE);
    }

    @Test
    void savedAndLogicalIndexesAreABijection() {
        var seen = new java.util.HashSet<Integer>();
        for (int i = 0; i < BackpackLayout.TOTAL; i++) {
            int s = BackpackLayout.savedIndex(i);
            assertTrue(s >= 0 && s < BackpackLayout.TOTAL && seen.add(s), "saved " + s);
            assertEquals(i, BackpackLayout.logicalIndex(s));
        }
    }

    @Test
    void anItemInTheAddedStorageIsSavedAfterTheOldSlotsAndComesBack() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        items.set(108, new ItemStack(Items.DIAMOND, 7));
        items.set(215, new ItemStack(Items.APPLE, 2));
        items.set(BackpackLayout.TOOL_SLOT, new ItemStack(Items.IRON_PICKAXE));
        BackpackData.write(bag, items);
        var c = bag.get(net.minecraft.core.component.DataComponents.CONTAINER);
        var saved = NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY);
        c.copyInto(saved);
        assertTrue(saved.get(120).is(Items.DIAMOND) && saved.get(227).is(Items.APPLE), "the new storage is saved after the old slots");
        assertTrue(saved.get(109).is(Items.IRON_PICKAXE), "the first tool slot is where 0.15 had it");
        assertTrue(saved.get(108).isEmpty(), "the retired slot stays empty");
        var back = BackpackData.read(bag);
        assertTrue(back.get(108).is(Items.DIAMOND) && back.get(215).is(Items.APPLE) && back.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE));
        assertEquals(216, BackpackLayout.effectiveSize(27, back));
    }

    @Test
    void configRoundsToTheNearestMultipleOf27InRange() {
        assertEquals(27, BackpackLayout.roundConfig(-5));
        assertEquals(27, BackpackLayout.roundConfig(0));
        assertEquals(27, BackpackLayout.roundConfig(40));
        assertEquals(54, BackpackLayout.roundConfig(41));
        assertEquals(54, BackpackLayout.roundConfig(54));
        assertEquals(81, BackpackLayout.roundConfig(80));
        assertEquals(216, BackpackLayout.roundConfig(500));
        assertEquals(162, BackpackLayout.roundConfig(160));
        for (int n : new int[]{27, 54, 81, 108, 135, 162, 189, 216}) assertTrue(BackpackLayout.isValidSize(n));
        assertFalse(BackpackLayout.isValidSize(45));
        assertFalse(BackpackLayout.isValidSize(243));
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
    void layoutOneBackpackKeepsItsToolAndLosesOnlyItsGemWhenRead() {
        ItemStack bag = ModItems.backpack();
        List<ItemStack> old = new ArrayList<>(NonNullList.withSize(47, ItemStack.EMPTY));
        old.set(3, new ItemStack(Items.DIAMOND, 5));
        old.set(44, new ItemStack(Items.APPLE, 2));
        old.set(45, Gems.legacy("magnet"));
        old.set(46, new ItemStack(Items.IRON_PICKAXE));
        bag.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(old));
        var read = BackpackData.read(bag);
        assertTrue(read.get(112).isEmpty(), "the old gem is deleted");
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
        assertTrue(BackpackData.read(bag).get(112).isEmpty());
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
