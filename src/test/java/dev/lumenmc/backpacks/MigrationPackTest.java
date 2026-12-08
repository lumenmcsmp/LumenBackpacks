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

    @Test
    void overflowGoesToMoreBackpacksAndNothingIsLost() {
        List<ItemStack> in = new ArrayList<>();
        for (int i = 0; i < 250; i++) in.add(new ItemStack(Items.COBBLESTONE, 64)); // 250 full stacks = 3 backpacks
        in.add(new ItemStack(Items.DIAMOND, 64 * 3 + 5));
        Map<String, Integer> before = new TreeMap<>();
        in.forEach(s -> before.merge(s.getItem().toString(), s.getCount(), Integer::sum));
        List<ItemStack> loose = new ArrayList<>();
        var bags = MigrationClaim.pack(in, "", loose);
        assertEquals(3, bags.size(), "254 stacks over 108-slot backpacks");
        assertEquals(before, totals(bags, loose));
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
