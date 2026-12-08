package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import dev.lumenmc.backpacks.api.ItemContainerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.Map;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The default methods of the public API (insert, extract, find) on an in-memory view. The real views are covered by runServerTest. */
class ViewTest {
    /** 9 slots; no pickaxes allowed so refusals are testable. */
    static final class Fake implements ItemContainerView {
        final NonNullList<ItemStack> slots = NonNullList.withSize(9, ItemStack.EMPTY);
        int commits;

        @Override public Identifier kind() { return Identifier.parse("test:fake"); }
        @Override public ItemStack owner() { return ItemStack.EMPTY; }
        @Override public int size() { return slots.size(); }
        @Override public ItemStack get(int slot) { return slots.get(slot); }
        @Override public boolean canPlace(int slot, ItemStack s) { return s.isEmpty() || !s.is(Items.IRON_PICKAXE); }
        @Override public void set(int slot, ItemStack s) {
            if (!canPlace(slot, s)) throw new IllegalArgumentException();
            slots.set(slot, s);
            commits++;
        }
        @Override public void commit() { commits++; }

        Map<String, Integer> totals() {
            Map<String, Integer> m = new TreeMap<>();
            for (ItemStack s : slots) if (!s.isEmpty()) m.merge(s.getItem().toString(), s.getCount(), Integer::sum);
            return m;
        }
    }

    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    @Test
    void insertMergesThenFillsEmptySlotsAndReturnsTheRemainder() {
        Fake v = new Fake();
        v.slots.set(2, new ItemStack(Items.COBBLESTONE, 60));
        ItemStack rest = v.insert(new ItemStack(Items.COBBLESTONE, 10));
        assertTrue(rest.isEmpty());
        assertEquals(64, v.get(2).getCount());
        assertEquals(6, v.get(0).getCount(), "the overflow went to the first empty slot");
        ItemStack big = new ItemStack(Items.COBBLESTONE, 64);
        for (int i = 0; i < 20; i++) v.insert(big);
        assertEquals(9 * 64, v.totals().get("minecraft:cobblestone"), "the view is full");
        assertEquals(5, v.insert(new ItemStack(Items.COBBLESTONE, 5)).getCount());
    }

    @Test
    void insertDoesNotTouchItsArgumentAndRefusedItemsStayOut() {
        Fake v = new Fake();
        ItemStack arg = new ItemStack(Items.DIAMOND, 5);
        v.insert(arg);
        assertEquals(5, arg.getCount());
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        assertEquals(1, v.insert(pick).getCount(), "refused item comes back whole");
        assertThrows(IllegalArgumentException.class, () -> v.set(0, pick));
        assertNull(v.totals().get("minecraft:iron_pickaxe"));
    }

    @Test
    void extractTakesExactlyWhatIsAsked() {
        Fake v = new Fake();
        v.slots.set(0, new ItemStack(Items.DIAMOND, 3));
        v.slots.set(4, new ItemStack(Items.DIAMOND, 4));
        v.slots.set(5, new ItemStack(Items.APPLE, 9));
        List<ItemStack> got = v.extract(s -> s.is(Items.DIAMOND), 5);
        assertEquals(5, got.stream().mapToInt(ItemStack::getCount).sum());
        assertEquals(2, v.count(s -> s.is(Items.DIAMOND)));
        assertEquals(9, v.count(s -> s.is(Items.APPLE)));
        assertTrue(v.extract(s -> s.is(Items.EGG), 3).isEmpty());
    }

    @Test
    void randomInsertAndExtractNeverCreateOrDestroyItems() {
        Fake v = new Fake();
        Random rnd = new Random(7);
        Item[] pool = {Items.DIAMOND, Items.APPLE, Items.COBBLESTONE, Items.EGG, Items.IRON_PICKAXE};
        long offered = 0, returned = 0, extracted = 0;
        for (int i = 0; i < 5000; i++) {
            Item it = pool[rnd.nextInt(pool.length)];
            if (rnd.nextBoolean()) {
                int n = 1 + rnd.nextInt(it.getDefaultMaxStackSize());
                offered += n;
                returned += v.insert(new ItemStack(it, n)).getCount();
            } else {
                for (ItemStack s : v.extract(st -> st.is(it), 1 + rnd.nextInt(40))) extracted += s.getCount();
            }
        }
        long inside = v.totals().values().stream().mapToInt(Integer::intValue).sum();
        // every item offered is inside, handed back as a remainder, or was extracted; never lost, never duplicated
        assertEquals(offered, inside + returned + extracted);
    }
}
