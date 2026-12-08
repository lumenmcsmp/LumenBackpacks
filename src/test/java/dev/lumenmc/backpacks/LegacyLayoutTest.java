package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Layout 1 -> 2 conversion (0.4.0): never loses an item, even when the marker is missing or wrong. */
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
        assertTrue(ModItems.isPower(read.get(BackpackLayout.POWER_SLOT), ModItems.MAGNET));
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
        raw[BackpackLayout.POWER_SLOT] = ModItems.power(ModItems.TOTEM);
        var read = BackpackData.read(legacyBag(List.of(raw)));
        assertTrue(read.get(45).is(Items.STONE) && read.get(45).getCount() == 7, "storage slot 45 stays where it is");
        assertTrue(read.get(107).is(Items.DIAMOND));
        assertTrue(ModItems.isPower(read.get(BackpackLayout.POWER_SLOT), ModItems.TOTEM), "the power slot keeps its power item");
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
        raw[45] = ModItems.power(ModItems.AUTOFEED);
        ItemStack bag = legacyBag(List.of(raw));
        CompoundTag t = bag.get(DataComponents.CUSTOM_DATA).copyTag();
        t.putString(BackpackData.LAYOUT_KEY, "two"); // not a number
        bag.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        assertTrue(ModItems.isPower(BackpackData.read(bag).get(BackpackLayout.POWER_SLOT), ModItems.AUTOFEED));
    }

    @Test
    void writeStampsTheMarkerSoTheConversionRunsOnce() {
        ItemStack[] raw = slots(47);
        raw[45] = ModItems.power(ModItems.MAGNET);
        ItemStack bag = legacyBag(List.of(raw));
        BackpackData.write(bag, BackpackData.read(bag));
        assertEquals(BackpackLayout.LAYOUT_VERSION, bag.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr(BackpackData.LAYOUT_KEY, 0));
        var again = BackpackData.read(bag);
        assertTrue(ModItems.isPower(again.get(BackpackLayout.POWER_SLOT), ModItems.MAGNET) && again.get(45).isEmpty());
    }
}
