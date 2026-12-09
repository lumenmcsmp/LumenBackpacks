package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import dev.lumenmc.backpacks.BackpackFilters.Fn;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FiltersTest {
    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    @Test
    void defaultsAreSaveOnBlackListAndVoidOffWhiteList() {
        ItemStack bag = ModItems.backpack();
        assertTrue(BackpackFilters.on(bag, Fn.SAVE));
        assertFalse(BackpackFilters.white(bag, Fn.SAVE));
        assertFalse(BackpackFilters.on(bag, Fn.VOID));
        assertTrue(BackpackFilters.white(bag, Fn.VOID));
        assertTrue(BackpackData.isBackpack(bag), "filters live in custom_data and keep the identity");
    }

    @Test
    void emptySaveBlackListSavesEverythingAndEmptyWhiteListNothing() {
        ItemStack bag = ModItems.backpack();
        assertTrue(BackpackFilters.matches(bag, Fn.SAVE, new ItemStack(Items.DIAMOND)));
        BackpackFilters.setWhite(bag, Fn.SAVE, true);
        assertFalse(BackpackFilters.matches(bag, Fn.SAVE, new ItemStack(Items.DIAMOND)));
    }

    @Test
    void emptyVoidFilterNeverMatchesInEitherMode() {
        ItemStack bag = ModItems.backpack();
        assertFalse(BackpackFilters.matches(bag, Fn.VOID, new ItemStack(Items.DIRT)));
        BackpackFilters.setWhite(bag, Fn.VOID, false);
        assertFalse(BackpackFilters.matches(bag, Fn.VOID, new ItemStack(Items.DIRT)), "black list with nothing listed must not void everything");
    }

    @Test
    void listsRoundTripAndModesFlip() {
        ItemStack bag = ModItems.backpack();
        assertTrue(BackpackFilters.put(bag, Fn.VOID, 0, Items.DIRT, 7));
        assertTrue(BackpackFilters.put(bag, Fn.VOID, 1, Items.GRAVEL, 7));
        assertFalse(BackpackFilters.put(bag, Fn.VOID, 2, Items.DIRT, 7), "no repeats");
        assertEquals(List.of(Identifier.parse("minecraft:dirt"), Identifier.parse("minecraft:gravel")), BackpackFilters.items(bag, Fn.VOID));
        assertTrue(BackpackFilters.matches(bag, Fn.VOID, new ItemStack(Items.DIRT, 5)));
        assertFalse(BackpackFilters.matches(bag, Fn.VOID, new ItemStack(Items.STONE)));
        BackpackFilters.setWhite(bag, Fn.VOID, false);
        assertFalse(BackpackFilters.matches(bag, Fn.VOID, new ItemStack(Items.DIRT)));
        assertTrue(BackpackFilters.matches(bag, Fn.VOID, new ItemStack(Items.STONE)));
        assertTrue(BackpackFilters.remove(bag, Fn.VOID, 0));
        assertEquals(1, BackpackFilters.items(bag, Fn.VOID).size());
        assertFalse(BackpackFilters.remove(bag, Fn.VOID, 5));
        // the two functions never share a list
        assertTrue(BackpackFilters.items(bag, Fn.SAVE).isEmpty());
    }

    @Test
    void capacityAndCopies() {
        ItemStack bag = ModItems.backpack();
        assertTrue(BackpackFilters.put(bag, Fn.SAVE, 0, Items.DIRT, 1));
        assertFalse(BackpackFilters.put(bag, Fn.SAVE, 1, Items.STONE, 1), "capacity of the page is respected");
        assertTrue(BackpackFilters.put(bag, Fn.SAVE, 0, Items.STONE, 1), "replacing an entry is always fine");
        ItemStack copy = bag.copy();
        assertEquals(BackpackFilters.items(bag, Fn.SAVE), BackpackFilters.items(copy, Fn.SAVE), "filters move with the backpack");
        BackpackFilters.setOn(bag, Fn.SAVE, false);
        assertTrue(BackpackFilters.on(copy, Fn.SAVE), "copies are independent");
        BackpackFilters.setOn(bag, Fn.SAVE, true);
        assertTrue(BackpackFilters.on(bag, Fn.SAVE));
    }
}
