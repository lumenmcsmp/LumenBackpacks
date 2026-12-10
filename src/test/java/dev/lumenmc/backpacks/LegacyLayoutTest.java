package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import dev.lumenmc.backpacks.api.Upgrade;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Layout 1/2 -> 3 conversion: never loses an item, even when the marker is missing or wrong. */
class LegacyLayoutTest {
    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    /** A backpack as 0.3.0 saved it: contents at 0..46, no layout marker. */
    private static ItemStack legacyBag(List<ItemStack> raw) {
        ItemStack bag = ModItems.backpack();
        bag.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(raw));
        return bag;
    }

    private static ItemStack[] slots(int size) {
        ItemStack[] a = new ItemStack[size];
        java.util.Arrays.fill(a, ItemStack.EMPTY);
        return a;
    }

    @Test
    void layoutOnePowerGemIsDeletedAndTheToolMoves() {
        ItemStack[] raw = slots(47);
        raw[0] = new ItemStack(Items.DIAMOND, 3);
        raw[44] = new ItemStack(Items.APPLE, 2);
        raw[45] = Gems.legacy("magnet");
        raw[46] = new ItemStack(Items.IRON_PICKAXE);
        var read = BackpackData.read(legacyBag(List.of(raw)));
        assertEquals(5, total(read) - 1, "only the gem is gone");
        assertTrue(read.stream().noneMatch(Gems::isGem));
        assertTrue(read.get(BackpackLayout.POWER_SLOT).isEmpty() && read.get(Upgrade.MAGNET.slot()).isEmpty());
        assertTrue(read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE));
        assertTrue(read.get(45).isEmpty() && read.get(46).isEmpty());
        assertTrue(read.get(0).is(Items.DIAMOND) && read.get(44).is(Items.APPLE));
    }

    @Test
    void missingMarkerOnALayoutTwoBackpackNeverLosesStorage() {
        // a layout 2 backpack whose marker got lost: stone in storage slot 45, a diamond in 107, a gem in the power slot (108)
        ItemStack[] raw = slots(110);
        raw[45] = new ItemStack(Items.STONE, 7);
        raw[107] = new ItemStack(Items.DIAMOND);
        raw[108] = Gems.legacy("totem");
        var read = BackpackData.read(legacyBag(List.of(raw)));
        assertTrue(read.get(45).is(Items.STONE) && read.get(45).getCount() == 7, "storage slot 45 stays where it is");
        assertTrue(read.get(107).is(Items.DIAMOND));
        assertTrue(read.get(BackpackLayout.POWER_SLOT).isEmpty() && read.get(Upgrade.TOTEM.slot()).isEmpty(), "the gem is just deleted");
        assertEquals(8, total(read));
    }

    @Test
    void aNonPowerItemAt45IsStorageEvenWithoutMarker() {
        ItemStack[] raw = slots(47);
        raw[45] = new ItemStack(Items.COBBLESTONE, 64);
        var read = BackpackData.read(legacyBag(List.of(raw)));
        assertTrue(read.get(45).is(Items.COBBLESTONE) && read.get(BackpackLayout.POWER_SLOT).isEmpty());
    }

    @Test
    void corruptMarkerCountsAsLegacyAndStillConverts() {
        ItemStack[] raw = slots(47);
        raw[45] = Gems.legacy("autofeed");
        raw[46] = new ItemStack(Items.IRON_PICKAXE);
        ItemStack bag = legacyBag(List.of(raw));
        CompoundTag t = bag.get(DataComponents.CUSTOM_DATA).copyTag();
        t.putString(BackpackData.LAYOUT_KEY, "two"); // not a number
        bag.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        var read = BackpackData.read(bag);
        assertTrue(read.stream().noneMatch(Gems::isGem));
        assertTrue(read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE), "the tool still moves");
    }

    @Test
    void writeStampsTheMarkerSoTheConversionRunsOnce() {
        ItemStack[] raw = slots(47);
        raw[45] = Gems.legacy("magnet");
        raw[0] = new ItemStack(Items.DIAMOND);
        ItemStack bag = legacyBag(List.of(raw));
        BackpackData.write(bag, BackpackData.read(bag));
        assertEquals(BackpackLayout.LAYOUT_VERSION, bag.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr(BackpackData.LAYOUT_KEY, 0));
        assertFalse(Gems.has(bag), "the gem is gone from the saved component");
        var again = BackpackData.read(bag);
        assertEquals(1, total(again));
    }

    /** A backpack as 0.4.x saved it: 110 slots, marker 2, one power at 108 and one tool at 109. */
    private static ItemStack layoutTwo(ItemStack[] raw) {
        ItemStack bag = legacyBag(List.of(raw));
        CompoundTag t = bag.get(DataComponents.CUSTOM_DATA).copyTag();
        t.putInt(BackpackData.LAYOUT_KEY, 2);
        bag.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return bag;
    }

    private static int total(List<ItemStack> items) {
        return items.stream().mapToInt(ItemStack::getCount).sum();
    }

    @Test
    void everyLayoutTwoGemIsDeletedAndNothingElseMoves() {
        for (String kind : List.of("magnet", "autofeed", "totem", "enderchest", "autoswitch", "core")) {
            ItemStack[] raw = slots(110);
            raw[0] = new ItemStack(Items.DIAMOND, 9);
            raw[107] = new ItemStack(Items.APPLE, 3);
            raw[108] = Gems.legacy(kind);
            raw[109] = new ItemStack(Items.IRON_PICKAXE);
            ItemStack bag = layoutTwo(raw);
            var read = BackpackData.read(bag);
            assertTrue(read.get(BackpackLayout.POWER_SLOT).isEmpty() && read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE), kind);
            assertEquals(13, total(read), "only the gem is gone: " + kind);
            BackpackData.write(bag, read);
            assertEquals(3, bag.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr(BackpackData.LAYOUT_KEY, 0));
            var again = BackpackData.read(bag);
            for (int i = 0; i < again.size(); i++) assertTrue(ItemStack.matches(read.get(i), again.get(i)), "stable at " + i);
        }
    }

    @Test
    void aDevelopersItemInTheRetiredPowerSlotGoesToStorage() {
        ItemStack[] raw = slots(110);
        raw[0] = new ItemStack(Items.DIAMOND);
        raw[108] = new ItemStack(Items.BEACON);
        var read = BackpackData.read(layoutTwo(raw));
        assertTrue(read.get(1).is(Items.BEACON) && read.get(BackpackLayout.POWER_SLOT).isEmpty());
    }

    @Test
    void withTheOldStorageFullTheOddItemGoesToTheNewStorageAndSurvivesAWrite() {
        ItemStack[] raw = slots(110);
        for (int i = 0; i < 108; i++) raw[i] = new ItemStack(Items.STONE, 64);
        raw[108] = new ItemStack(Items.BEACON);
        ItemStack bag = layoutTwo(raw);
        BackpackData.write(bag, BackpackData.read(bag));
        var read = BackpackData.read(bag);
        // 0.16 has storage past the old 108 slots: the item no longer has to stay in the retired slot, it goes to the first free storage slot
        assertTrue(read.get(BackpackLayout.POWER_SLOT).isEmpty() && read.get(108).is(Items.BEACON));
        assertEquals(108 * 64 + 1, total(read));
    }

    @Test
    void theAbilityItemStaysInSlot117AndAnOddItemInAGemSlotMovesToStorage() {
        ItemStack[] raw = slots(120);
        raw[0] = new ItemStack(Items.DIAMOND);
        raw[BackpackLayout.savedIndex(BackpackLayout.ABILITY_SLOT)] = new ItemStack(Items.SWEET_BERRIES);
        raw[BackpackLayout.savedIndex(Upgrade.MAGNET.slot())] = new ItemStack(Items.EMERALD);
        raw[BackpackLayout.savedIndex(Upgrade.TOTEM.slot())] = Gems.legacy("totem");
        var read = BackpackData.read(layoutTwo(raw));
        assertEquals(3, total(read), "the gem is gone, the other two survive");
        assertTrue(read.get(BackpackLayout.ABILITY_SLOT).is(Items.SWEET_BERRIES), "slot 117 is untouched");
        assertTrue(read.get(Upgrade.MAGNET.slot()).isEmpty());
        assertTrue(read.subList(0, BackpackLayout.STORAGE_MAX).stream().anyMatch(i -> i.is(Items.EMERALD)));
    }

    @Test
    void theRetiredSlotsStayInTheSavedLayoutAndSwitchesAreReported() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        for (int i = 0; i < 3; i++) items.set(BackpackLayout.TOOL_SLOT + i, new ItemStack(Items.IRON_PICKAXE));
        BackpackData.write(bag, items);
        assertEquals(BackpackLayout.TOTAL, BackpackData.read(bag).size());
        assertEquals(228, BackpackLayout.TOTAL);
        assertTrue(dev.lumenmc.backpacks.api.Backpacks.upgrades(bag).isEmpty(), "every power starts off");
        for (Upgrade u : Upgrade.values()) dev.lumenmc.backpacks.power.Powers.setOn(bag, u.id(), true);
        assertEquals(java.util.EnumSet.allOf(Upgrade.class), dev.lumenmc.backpacks.api.Backpacks.upgrades(bag));
        assertEquals(3, total(BackpackData.read(bag)), "switches are not items");
    }
}
