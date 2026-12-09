package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MigrationPackTest {
    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    private static Map<String, Integer> totals(List<ItemStack> bags, List<ItemStack> loose) {
        Map<String, Integer> m = new TreeMap<>();
        for (ItemStack bag : bags) for (ItemStack s : BackpackData.read(bag)) if (!s.isEmpty() && !ModItems.isPower(s, "x")) m.merge(s.getItem().toString(), s.getCount(), Integer::sum);
        for (ItemStack s : loose) m.merge(s.getItem().toString(), s.getCount(), Integer::sum);
        return m;
    }

    @Test
    void smallClaimGoesInOneBackpackAndStacksAreMerged() {
        List<ItemStack> in = new ArrayList<>();
        for (int i = 0; i < 10; i++) in.add(new ItemStack(Items.COBBLESTONE, 30));
        in.add(new ItemStack(Items.DIAMOND_SWORD));
        List<ItemStack> loose = new ArrayList<>();
        var bags = MigrationClaim.pack(in, "standard", loose);
        assertEquals(1, bags.size());
        assertTrue(loose.isEmpty());
        assertEquals(300, totals(bags, loose).get(Items.COBBLESTONE.toString()));
        assertEquals(5, BackpackData.read(bags.get(0)).stream().filter(s -> s.is(Items.COBBLESTONE)).count(), "300 = 4 full stacks + 44");
    }

    private static long boxes(ItemStack bag) {
        return BackpackData.read(bag).stream().filter(s -> s.is(Items.SHULKER_BOX)).count();
    }

    private static List<ItemStack> swords(int n) {
        List<ItemStack> in = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ItemStack s = new ItemStack(Items.DIAMOND_SWORD);
            s.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1); // plain tests do not load the real item components
            in.add(s);
        }
        return in;
    }

    @Test
    void a156StackClaimFitsOneBackpackUsingGiftShulkers() {
        List<ItemStack> in = swords(156);
        List<ItemStack> loose = new ArrayList<>();
        var bags = MigrationClaim.pack(in, "", loose);
        assertEquals(1, bags.size());
        assertTrue(loose.isEmpty());
        var stored = BackpackData.read(bags.get(0));
        for (int i = MigrationClaim.CLAIM_SLOTS; i < BackpackLayout.STORAGE_MAX; i++) assertTrue(stored.get(i).isEmpty(), "only 54 slots");
        assertEquals(4, boxes(bags.get(0)));
        assertTrue(MigrationClaim.balances(in, bags, loose));
        assertFalse(MigrationClaim.balances(swords(157), bags, loose), "a missing item is noticed");
    }

    @Test
    void ownShulkersKeepTheirSlotAndAreNeverNested() {
        List<ItemStack> in = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ItemStack box = new ItemStack(Items.SHULKER_BOX);
            box.set(net.minecraft.core.component.DataComponents.CONTAINER,
                    net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.APPLE, i + 1))));
            in.add(box);
        }
        in.addAll(swords(100));
        List<ItemStack> loose = new ArrayList<>();
        var bags = MigrationClaim.pack(in, "", loose);
        assertEquals(1, bags.size());
        assertTrue(MigrationClaim.balances(in, bags, loose));
        int own = 0;
        for (ItemStack s : BackpackData.read(bags.get(0))) {
            var inner = s.get(net.minecraft.core.component.DataComponents.CONTAINER);
            if (inner == null || !s.is(Items.SHULKER_BOX)) continue;
            assertTrue(inner.nonEmptyItemCopyStream().noneMatch(x -> x.is(Items.SHULKER_BOX)), "no shulker inside a shulker");
            if (inner.nonEmptyItemCopyStream().allMatch(x -> x.is(Items.APPLE))) own++;
        }
        assertEquals(10, own);
    }

    @Test
    void whatNotEvenShulkersHoldWaitsInAnotherLoad() {
        List<ItemStack> in = swords(54 * 27 + 5);
        List<ItemStack> loose = new ArrayList<>();
        var bags = MigrationClaim.pack(in, "", loose);
        assertEquals(2, bags.size());
        assertTrue(MigrationClaim.balances(in, bags, loose));
        for (ItemStack bag : bags) assertTrue(BackpackData.isBackpack(bag));
    }

    @Test
    void anItemCarryingABackpackIsNeverPutInsideOne() {
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(net.minecraft.core.component.DataComponents.CONTAINER,
                net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(ModItems.backpack())));
        List<ItemStack> loose = new ArrayList<>();
        var bags = MigrationClaim.pack(List.of(shulker, new ItemStack(Items.APPLE, 3)), "", loose);
        assertEquals(1, loose.size());
        assertEquals(1, bags.size());
    }

    @Test
    void emptyClaimStillGivesOneEmptyBackpack() {
        assertEquals(1, MigrationClaim.pack(List.of(), "standard", new ArrayList<>()).size());
    }
}
