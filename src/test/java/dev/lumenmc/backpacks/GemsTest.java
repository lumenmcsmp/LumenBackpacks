package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import dev.lumenmc.backpacks.ability.Ability;
import dev.lumenmc.backpacks.api.Backpacks;
import dev.lumenmc.backpacks.api.Upgrade;
import dev.lumenmc.backpacks.power.Powers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The retired gems are deleted wherever they are found, and exactly nothing else is lost, moved or changed. */
class GemsTest {
    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    /** Item + components + count of every stack, shulker boxes, bundles and backpacks opened at any depth; gems listed under "GEM". */
    private static void census(ItemStack s, Map<String, Integer> out) {
        if (s.isEmpty()) return;
        String key = Gems.isGem(s) ? "GEM" : s.getItem() + "/" + s.get(DataComponents.CUSTOM_DATA);
        out.merge(key, s.getCount(), Integer::sum);
        if (Gems.isGem(s)) return;
        ItemContainerContents c = s.get(DataComponents.CONTAINER);
        if (c != null) c.nonEmptyItemCopyStream().forEach(i -> census(i, out));
        BundleContents b = s.get(DataComponents.BUNDLE_CONTENTS);
        if (b != null) b.itemCopies().forEach(i -> census(i, out));
    }

    private static Map<String, Integer> census(List<ItemStack> items) {
        Map<String, Integer> m = new TreeMap<>();
        for (ItemStack s : items) census(s, m);
        return m;
    }

    private static Map<String, Integer> withoutGems(Map<String, Integer> m) {
        Map<String, Integer> out = new TreeMap<>(m);
        out.remove("GEM");
        return out;
    }

    private static ItemStack box(ItemStack... inside) {
        ItemStack b = new ItemStack(Items.SHULKER_BOX);
        NonNullList<ItemStack> l = NonNullList.withSize(27, ItemStack.EMPTY);
        for (int i = 0; i < inside.length; i++) l.set(i * 2, inside[i]); // gaps on purpose: positions must survive
        b.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(l));
        return b;
    }

    private static List<ItemStack> inBox(ItemStack box) {
        NonNullList<ItemStack> l = NonNullList.withSize(27, ItemStack.EMPTY);
        box.get(DataComponents.CONTAINER).copyInto(l);
        return l;
    }

    @Test
    void aGemInEveryRetiredSlotIsDeletedAndNothingElseMoves() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        items.set(0, new ItemStack(Items.DIAMOND, 5));
        items.set(107, new ItemStack(Items.APPLE, 3));
        items.set(BackpackLayout.TOOL_SLOT, new ItemStack(Items.IRON_PICKAXE));
        items.set(BackpackLayout.toolSlot(4), new ItemStack(Items.IRON_AXE));
        List<ItemStack> raw = new ArrayList<>(items);
        for (Upgrade u : Upgrade.values()) raw.set(u.slot(), Gems.legacy(u.kind()));
        raw.set(BackpackLayout.ABILITY_SLOT, Gems.legacy("core"));
        raw.set(108, Gems.legacy("magnet"));
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(raw));
        var before = census(raw);
        assertEquals(7, before.get("GEM"));

        var read = BackpackData.read(bag);
        assertEquals(BackpackLayout.TOTAL, read.size());
        for (int i = 108; i < BackpackLayout.TOTAL; i++) {
            if (i == BackpackLayout.TOOL_SLOT || i == BackpackLayout.toolSlot(4)) continue;
            assertTrue(read.get(i).isEmpty(), "slot " + i);
        }
        assertTrue(read.get(0).is(Items.DIAMOND) && read.get(0).getCount() == 5 && read.get(107).is(Items.APPLE));
        assertTrue(read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE) && read.get(BackpackLayout.toolSlot(4)).is(Items.IRON_AXE));
        assertEquals(withoutGems(before), census(read), "exact conservation: only the gems are gone");
    }

    @Test
    void aGemInsideAShulkerBoxInsideTheBackpackLeavesTheRestInPlace() {
        ItemStack bag = ModItems.backpack();
        ItemStack shulker = box(new ItemStack(Items.GOLD_INGOT, 12), Gems.legacy("totem"), new ItemStack(Items.COMPASS), Gems.legacy("autofeed"), new ItemStack(Items.BREAD, 4));
        ItemStack plain = box(new ItemStack(Items.IRON_INGOT, 2));
        var items = BackpackData.read(bag);
        items.set(3, shulker);
        items.set(4, plain);
        items.set(5, Gems.legacy("enderchest"));
        BackpackData.write(bag, items);
        // write goes through the same component: put the gems back on disk as 0.13 would have
        List<ItemStack> raw = new ArrayList<>(NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY));
        raw.set(3, shulker.copy());
        raw.set(4, plain.copy());
        raw.set(5, Gems.legacy("enderchest"));
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(raw));
        var before = census(raw);
        assertEquals(3, before.get("GEM"));
        assertTrue(Gems.has(bag));

        var read = BackpackData.read(bag);
        assertTrue(read.get(5).isEmpty());
        List<ItemStack> cleanedBox = inBox(read.get(3));
        assertTrue(cleanedBox.get(0).is(Items.GOLD_INGOT) && cleanedBox.get(0).getCount() == 12, "slot 0 stays");
        assertTrue(cleanedBox.get(2).isEmpty() && cleanedBox.get(6).isEmpty(), "gem slots are empty, not shifted");
        assertTrue(cleanedBox.get(4).is(Items.COMPASS), "slot 4 stays");
        assertTrue(cleanedBox.get(8).is(Items.BREAD) && cleanedBox.get(8).getCount() == 4, "slot 8 stays");
        assertEquals(withoutGems(before), census(read));
        assertTrue(read.get(4).is(Items.SHULKER_BOX) && ItemStack.matches(read.get(4), plain), "a clean box is untouched");

        // and what is saved is clean too
        assertTrue(Gems.purge(bag));
        assertFalse(Gems.has(bag));
        assertFalse(Gems.purge(bag), "nothing left to do");
        assertEquals(withoutGems(before), census(BackpackData.read(bag)));
    }

    @Test
    void gemsInBundlesAndInBoxesInBoxesAreRemovedToo() {
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.STICK, 7)),
                net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(Gems.legacy("magnet")),
                net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.COAL, 2)))));
        ItemStack outer = box(box(new ItemStack(Items.EMERALD, 3), Gems.legacy("autoswitch"), new ItemStack(Items.GOLD_NUGGET)), bundle);
        var before = census(List.of(outer));
        assertEquals(2, before.get("GEM"));
        assertTrue(Gems.has(outer));
        assertFalse(Gems.isGem(outer));
        assertTrue(Gems.cleanInside(outer));
        assertFalse(Gems.has(outer));
        assertEquals(withoutGems(before), census(List.of(outer)));
        assertFalse(Gems.cleanInside(outer), "second pass changes nothing");
        List<ItemStack> top = inBox(outer);
        List<ItemStack> inner = inBox(top.get(0));
        assertTrue(inner.get(0).is(Items.EMERALD) && inner.get(2).isEmpty() && inner.get(4).is(Items.GOLD_NUGGET), "inner box keeps its positions");
        assertEquals(2, top.get(2).get(DataComponents.BUNDLE_CONTENTS).size(), "the bundle keeps its two other items");
    }

    @Test
    void aChestFullOfGemsLosesOnlyTheGems() {
        SimpleContainer chest = new SimpleContainer(27);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 64));
        chest.setItem(1, Gems.legacy("magnet"));
        chest.setItem(5, box(new ItemStack(Items.APPLE, 9), Gems.legacy("totem")));
        chest.setItem(26, Gems.legacy("core"));
        ItemStack bag = ModItems.backpack();
        List<ItemStack> raw = new ArrayList<>(NonNullList.withSize(BackpackLayout.TOTAL, ItemStack.EMPTY));
        raw.set(10, new ItemStack(Items.OAK_LOG, 32));
        raw.set(11, Gems.legacy("autofeed"));
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(raw));
        chest.setItem(7, bag);
        var before = census(chest.getItems());
        assertEquals(4, before.get("GEM"));
        assertTrue(Gems.cleanContainer(chest));
        assertEquals(withoutGems(before), census(chest.getItems()));
        assertTrue(chest.getItem(1).isEmpty() && chest.getItem(26).isEmpty());
        assertTrue(chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 64);
        assertTrue(BackpackData.isBackpack(chest.getItem(7)) && BackpackData.read(chest.getItem(7)).get(10).getCount() == 32, "a backpack in a chest keeps its items");
        assertFalse(Gems.cleanContainer(chest), "second pass changes nothing");
    }

    @Test
    void aCleanStackIsNeverTouched() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        items.set(2, box(new ItemStack(Items.IRON_INGOT, 5)));
        items.set(0, new ItemStack(Items.HEART_OF_THE_SEA)); // a plain one: not a gem
        BackpackData.write(bag, items);
        ItemStack copy = bag.copy();
        assertFalse(Gems.has(bag));
        assertFalse(Gems.cleanInside(bag));
        assertTrue(ItemStack.matches(copy, bag));
        assertTrue(BackpackData.read(bag).get(0).is(Items.HEART_OF_THE_SEA));
    }

    @Test
    void theSwitchesStartOffTurnOnAndOffAndDoNotTouchTheItems() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        items.set(0, new ItemStack(Items.DIAMOND, 2));
        BackpackData.write(bag, items);
        for (Upgrade u : Upgrade.values()) assertFalse(Powers.isOn(bag, u.id()), u + " starts off");
        for (Ability a : Ability.values()) assertFalse(Powers.isOn(bag, a.stateId()), a + " starts off");
        assertTrue(Backpacks.upgrades(bag).isEmpty());
        for (Upgrade u : Upgrade.values()) {
            Powers.setOn(bag, u.id(), true);
            assertTrue(Powers.isOn(bag, u.id()), u + " on");
            for (Upgrade other : Upgrade.values()) if (other != u) assertFalse(Powers.isOn(bag, other.id()), other + " independent of " + u);
            assertEquals(java.util.EnumSet.of(u), Backpacks.upgrades(bag));
            Powers.setOn(bag, u.id(), false);
            assertFalse(Powers.isOn(bag, u.id()), u + " off again");
        }
        for (Ability a : Ability.values()) {
            Powers.setOn(bag, a.stateId(), true);
            assertTrue(Powers.isOn(bag, a.stateId()), a + " on");
            for (Upgrade u : Upgrade.values()) assertFalse(Powers.isOn(bag, u.id()), "an ability never turns a power on");
            Powers.setOn(bag, a.stateId(), false);
            assertFalse(Powers.isOn(bag, a.stateId()));
        }
        assertEquals(2, BackpackData.read(bag).get(0).getCount());
        assertTrue(BackpackData.powerState(bag).isEmpty(), "off is the default: nothing stored once everything is off");
    }

    @Test
    void theTooltipListsOnlyTheSwitchesThatAreOn() {
        ItemStack bag = ModItems.backpack();
        int base = BackpackTooltip.lines(bag, 5).size();
        Powers.setOn(bag, Upgrade.MAGNET.id(), true);
        Powers.setOn(bag, Ability.FOX.stateId(), true);
        assertEquals(base + 2, BackpackTooltip.lines(bag, 5).size());
        Powers.setOn(bag, Upgrade.MAGNET.id(), false);
        Powers.setOn(bag, Ability.FOX.stateId(), false);
        assertEquals(base, BackpackTooltip.lines(bag, 5).size());
    }

    @Test
    void anOldSwitchStoredAsOffStaysOffAndNeverTurnsOnByItself() {
        // 0.13 stored only the OFF state (missing = on); in 0.14 missing = off and only ON is stored
        ItemStack bag = ModItems.backpack();
        net.minecraft.nbt.CompoundTag all = new net.minecraft.nbt.CompoundTag();
        net.minecraft.nbt.CompoundTag mine = new net.minecraft.nbt.CompoundTag();
        mine.putBoolean("enabled", false);
        all.put(Upgrade.TOTEM.id().toString(), mine);
        BackpackData.setPowerState(bag, all);
        for (Upgrade u : Upgrade.values()) assertFalse(Powers.isOn(bag, u.id()), u.name());
        Powers.setOn(bag, Upgrade.TOTEM.id(), true);
        assertTrue(Powers.isOn(bag, Upgrade.TOTEM.id()));
    }
}
