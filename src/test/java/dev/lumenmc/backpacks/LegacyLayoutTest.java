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
    void layoutOnePowerAndToolMoveToTheNewSlots() {
        ItemStack[] raw = slots(47);
        raw[0] = new ItemStack(Items.DIAMOND, 3);
        raw[44] = new ItemStack(Items.APPLE, 2);
        raw[45] = ModItems.power(ModItems.MAGNET);
        raw[46] = new ItemStack(Items.IRON_PICKAXE);
        var read = BackpackData.read(legacyBag(List.of(raw)));
        assertTrue(ModItems.isPower(read.get(Upgrade.MAGNET.slot()), ModItems.MAGNET));
        assertTrue(read.get(108).isEmpty());
        assertTrue(read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE));
        assertTrue(read.get(45).isEmpty() && read.get(46).isEmpty());
        assertTrue(read.get(0).is(Items.DIAMOND) && read.get(44).is(Items.APPLE));
    }

    @Test
    void missingMarkerOnALayoutTwoBackpackNeverLosesStorage() {
        // a layout 2 backpack whose marker got lost: stone in storage slot 45, a diamond in 107, a power item in the power slot (108)
        ItemStack[] raw = slots(110);
        raw[45] = new ItemStack(Items.STONE, 7);
        raw[107] = new ItemStack(Items.DIAMOND);
        raw[108] = ModItems.power(ModItems.TOTEM);
        var read = BackpackData.read(legacyBag(List.of(raw)));
        assertTrue(read.get(45).is(Items.STONE) && read.get(45).getCount() == 7, "storage slot 45 stays where it is");
        assertTrue(read.get(107).is(Items.DIAMOND));
        assertTrue(ModItems.isPower(read.get(Upgrade.TOTEM.slot()), ModItems.TOTEM), "the power moves to its upgrade slot");
    }

    @Test
    void aNonPowerItemAt45IsStorageEvenWithoutMarker() {
        ItemStack[] raw = slots(47);
        raw[45] = new ItemStack(Items.COBBLESTONE, 64);
        var read = BackpackData.read(legacyBag(List.of(raw)));
        assertTrue(read.get(45).is(Items.COBBLESTONE) && read.get(108).isEmpty());
    }

    @Test
    void corruptMarkerCountsAsLegacyAndStillConverts() {
        ItemStack[] raw = slots(47);
        raw[45] = ModItems.power(ModItems.AUTOFEED);
        ItemStack bag = legacyBag(List.of(raw));
        CompoundTag t = bag.get(DataComponents.CUSTOM_DATA).copyTag();
        t.putString(BackpackData.LAYOUT_KEY, "two"); // not a number
        bag.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        assertTrue(ModItems.isPower(BackpackData.read(bag).get(Upgrade.AUTOFEED.slot()), ModItems.AUTOFEED));
    }

    @Test
    void writeStampsTheMarkerSoTheConversionRunsOnce() {
        ItemStack[] raw = slots(47);
        raw[45] = ModItems.power(ModItems.MAGNET);
        ItemStack bag = legacyBag(List.of(raw));
        BackpackData.write(bag, BackpackData.read(bag));
        assertEquals(BackpackLayout.LAYOUT_VERSION, bag.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr(BackpackData.LAYOUT_KEY, 0));
        var again = BackpackData.read(bag);
        assertTrue(ModItems.isPower(again.get(Upgrade.MAGNET.slot()), ModItems.MAGNET) && again.get(45).isEmpty());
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
    void everyLayoutTwoPowerLandsInItsUpgradeSlot() {
        for (Upgrade u : List.of(Upgrade.MAGNET, Upgrade.AUTOFEED, Upgrade.TOTEM, Upgrade.ENDERCHEST)) {
            ItemStack[] raw = slots(110);
            raw[0] = new ItemStack(Items.DIAMOND, 9);
            raw[107] = new ItemStack(Items.APPLE, 3);
            raw[108] = ModItems.power(u.kind());
            raw[109] = new ItemStack(Items.IRON_PICKAXE);
            ItemStack bag = layoutTwo(raw);
            var read = BackpackData.read(bag);
            assertTrue(u.accepts(read.get(u.slot())), u.name());
            assertTrue(read.get(108).isEmpty() && read.get(BackpackLayout.TOOL_SLOT).is(Items.IRON_PICKAXE));
            assertEquals(14, total(read), "nothing lost, nothing duplicated");
            BackpackData.write(bag, read);
            assertEquals(3, bag.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr(BackpackData.LAYOUT_KEY, 0));
            var again = BackpackData.read(bag);
            for (int i = 0; i < again.size(); i++) assertTrue(ItemStack.matches(read.get(i), again.get(i)), "stable at " + i);
        }
    }

    @Test
    void aPowerWithNoUpgradeSlotGoesToStorage() {
        ItemStack[] raw = slots(110);
        raw[0] = new ItemStack(Items.DIAMOND);
        raw[108] = ModItems.power(ModItems.CORE);
        var read = BackpackData.read(layoutTwo(raw));
        assertTrue(ModItems.isPower(read.get(1), ModItems.CORE) && read.get(108).isEmpty());
    }

    @Test
    void withTheStorageFullItStaysAndSurvivesAWrite() {
        ItemStack[] raw = slots(110);
        for (int i = 0; i < 108; i++) raw[i] = new ItemStack(Items.STONE, 64);
        raw[108] = ModItems.power(ModItems.CORE);
        ItemStack bag = layoutTwo(raw);
        BackpackData.write(bag, BackpackData.read(bag));
        var read = BackpackData.read(bag);
        assertTrue(ModItems.isPower(read.get(108), ModItems.CORE));
        assertEquals(108 * 64 + 1, total(read));
    }

    @Test
    void anOccupiedUpgradeSlotIsNeverOverwritten() {
        ItemStack[] raw = slots(118);
        raw[108] = ModItems.power(ModItems.MAGNET);
        raw[Upgrade.MAGNET.slot()] = ModItems.power(ModItems.MAGNET);
        var read = BackpackData.read(layoutTwo(raw));
        assertTrue(Upgrade.MAGNET.accepts(read.get(Upgrade.MAGNET.slot())) && Upgrade.MAGNET.accepts(read.get(0)));
        assertEquals(2, total(read));
    }

    @Test
    void theNewSlotsRoundTrip() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        for (int i = 0; i < 3; i++) items.set(BackpackLayout.TOOL_SLOT + i, new ItemStack(Items.IRON_PICKAXE));
        for (Upgrade u : Upgrade.values()) items.set(u.slot(), ModItems.power(u.kind()));
        items.set(BackpackLayout.ABILITY_SLOT, new ItemStack(Items.SWEET_BERRIES));
        BackpackData.write(bag, items);
        var read = BackpackData.read(bag);
        assertEquals(9, total(read));
        assertTrue(read.get(BackpackLayout.ABILITY_SLOT).is(Items.SWEET_BERRIES), "the ability slot is saved");
        assertEquals(java.util.EnumSet.allOf(Upgrade.class), dev.lumenmc.backpacks.api.Backpacks.upgrades(bag));
    }
}
