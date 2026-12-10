package dev.lumenmc.backpacks;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.lumenmc.backpacks.api.Upgrade;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ItemsTest {
    @BeforeAll
    static void boot() {
        McBootstrap.init();
    }

    @Test
    void backpackIsAVanillaChestIdentifiedByCustomData() {
        ItemStack bag = ModItems.backpack();
        assertTrue(bag.is(Items.CHEST));
        assertTrue(BackpackData.isBackpack(bag));
        assertFalse(BackpackData.isBackpack(new ItemStack(Items.CHEST)), "a plain chest is not a backpack");
        assertEquals(1, bag.get(DataComponents.MAX_STACK_SIZE));
        assertNull(BackpackData.skin(bag));
        BackpackData.setSkin(bag, Identifier.parse("lumenbackpacks:ember"));
        assertEquals(Identifier.parse("lumenbackpacks:ember"), BackpackData.skin(bag));
        assertEquals("lumenbackpacks:ember", bag.get(DataComponents.CUSTOM_MODEL_DATA).getString(0), "the skin is the model selector");
        assertTrue(BackpackData.isBackpack(bag), "custom_data edits keep the identity");
    }

    @Test
    void oldGemsAreRecognisedByTheirMarkAloneAndNothingElseIs() {
        for (String k : List.of("core", "magnet", "autofeed", "enderchest", "totem", "autoswitch")) {
            ItemStack gem = Gems.legacy(k);
            assertTrue(Gems.isGem(gem) && Gems.has(gem), k);
            assertTrue(ModItems.isOurs(gem), "still protected from recipes until it is deleted");
            assertFalse(BackpackData.isBackpack(gem));
            assertFalse(Gems.isGem(new ItemStack(gem.getItem())), "the bare base item is not a gem: " + k);
        }
        assertFalse(Gems.isGem(ModItems.backpack()));
        assertFalse(Gems.isGem(new ItemStack(Items.HEART_OF_THE_SEA)));
        assertFalse(Gems.isGem(new ItemStack(Items.SHULKER_BOX)));
        ItemStack other = new ItemStack(Items.HEART_OF_THE_SEA);
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        t.putString("lumenbackpacks", "power_something_else");
        other.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(t));
        assertFalse(Gems.isGem(other), "only the six kinds ever given out");
    }

    @Test
    void contentsRoundTripThroughTheContainerComponent() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        items.set(3, new ItemStack(Items.DIAMOND, 5));
        items.set(BackpackLayout.toolSlot(4), new ItemStack(Items.IRON_AXE));
        BackpackData.write(bag, items);
        var back = BackpackData.read(bag);
        assertTrue(back.get(3).is(Items.DIAMOND) && back.get(3).getCount() == 5);
        assertTrue(back.get(BackpackLayout.toolSlot(4)).is(Items.IRON_AXE));
        assertNotNull(bag.get(DataComponents.CONTAINER));
        assertFalse(bag.get(DataComponents.LORE).lines().isEmpty(), "the tooltip lives in the lore");
    }

    @Test
    void nestingRulesSeeBackpacksInsideShulkersAndBundles() {
        ItemStack bag = ModItems.backpack();
        assertFalse(BackpackRules.canPlace(0, bag));
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        assertTrue(BackpackRules.canPlace(0, box));
        box.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(ModItems.backpack())));
        assertFalse(BackpackRules.canPlace(0, box), "a shulker holding a backpack stays out");
    }

    @Test
    void theRetiredSlotsAcceptNothingAndStorageStillTakesItems() {
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        for (int slot : new int[]{BackpackLayout.POWER_SLOT, BackpackLayout.UPGRADE_SLOT, BackpackLayout.UPGRADE_SLOT + 1, BackpackLayout.UPGRADE_SLOT + 2, BackpackLayout.UPGRADE_SLOT + 3, BackpackLayout.UPGRADE_SLOT + 4, BackpackLayout.TOTAL}) {
            assertFalse(BackpackRules.canPlace(slot, pick), "slot " + slot + " is retired");
            assertFalse(BackpackRules.canPlace(slot, new ItemStack(Items.SWEET_BERRIES)), "slot " + slot + " is retired");
            assertFalse(BackpackRules.canPlace(slot, Gems.legacy("magnet")), "slot " + slot + " is retired");
        }
        assertTrue(BackpackRules.canPlace(0, new ItemStack(Items.DIRT)));
    }

    @Test
    void theAbilitySlotStillTakesOneItemPerAbilityAndNothingElse() {
        for (var a : dev.lumenmc.backpacks.ability.Ability.values()) {
            ItemStack item = new ItemStack(a.item(), 5);
            assertEquals(a, dev.lumenmc.backpacks.ability.Ability.of(item), a.id());
            assertTrue(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, item), a.id());
            assertEquals(1, BackpackRules.maxStack(BackpackLayout.ABILITY_SLOT, item));
        }
        assertEquals(Items.SWEET_BERRIES, dev.lumenmc.backpacks.ability.Ability.FOX.item());
        assertEquals(Items.SCULK_CATALYST, dev.lumenmc.backpacks.ability.Ability.WARDEN.item());
        assertFalse(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, new ItemStack(Items.DIRT)));
        assertFalse(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, Gems.legacy("magnet")), "a gem never goes in");
        var cfg = dev.lumenmc.backpacks.ability.Ability.FOX.config();
        cfg.addProperty("item", "minecraft:apple");
        assertTrue(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, new ItemStack(Items.APPLE)), "the item is configurable");
        assertFalse(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, new ItemStack(Items.SWEET_BERRIES)));
        cfg.addProperty("item", "nope:nothing");
        assertEquals(Items.SWEET_BERRIES, dev.lumenmc.backpacks.ability.Ability.FOX.item(), "a bad id falls back to the default");
        cfg.addProperty("enabled", false);
        assertFalse(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, new ItemStack(Items.SWEET_BERRIES)));
        cfg.addProperty("enabled", true);
        cfg.addProperty("item", "minecraft:sweet_berries");
        for (Upgrade u : Upgrade.values()) assertNotEquals(Items.AIR, u.icon(), u.name());
    }

    @Test
    void theBackpackRecipeResultIsExactlyTheStackTheCodeBuilds() throws Exception {
        var ops = RegistryOps.create(JsonOps.INSTANCE, net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        JsonElement json = JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/lumenbackpacks/recipe/backpack.json")))
                .getAsJsonObject().get("result");
        ItemStack parsed = ItemStack.CODEC.parse(ops, json).getOrThrow();
        ItemStack built = ModItems.backpack();
        assertTrue(ItemStack.matches(parsed, built), "recipe result differs from the code stack\n recipe=" + parsed.getComponents() + "\n code=" + built.getComponents());
    }

    @Test
    void theBucketRecipeResultIsExactlyTheStackTheCodeBuilds() throws Exception {
        var ops = RegistryOps.create(JsonOps.INSTANCE, net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        JsonElement json = JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/lumenbackpacks/recipe/backpack_bucket.json")))
                .getAsJsonObject().get("result");
        ItemStack parsed = ItemStack.CODEC.parse(ops, json).getOrThrow();
        ItemStack built = dev.lumenmc.backpacks.bucket.BackpackBucket.create();
        assertTrue(ItemStack.matches(parsed, built), "bucket recipe differs from the code stack\n recipe=" + parsed.getComponents() + "\n code=" + built.getComponents());
    }

    @Test
    void tanksClampAndCount() {
        ItemStack bag = ModItems.backpack();
        var w = dev.lumenmc.backpacks.bucket.Tanks.Fluid.WATER;
        assertEquals(0, dev.lumenmc.backpacks.bucket.Tanks.get(bag, w));
        assertFalse(dev.lumenmc.backpacks.bucket.Tanks.use(bag, w));
        dev.lumenmc.backpacks.bucket.Tanks.set(bag, w, 9999);
        assertEquals(dev.lumenmc.backpacks.bucket.Tanks.capacity(w), dev.lumenmc.backpacks.bucket.Tanks.get(bag, w));
        assertFalse(dev.lumenmc.backpacks.bucket.Tanks.fill(bag, w));
        assertTrue(dev.lumenmc.backpacks.bucket.Tanks.use(bag, w));
        assertTrue(BackpackData.isBackpack(bag));
    }

    @Test
    void noOwnEntriesInTheVanillaRegistries() {
        for (var reg : List.of(BuiltInRegistries.ITEM, BuiltInRegistries.MENU, BuiltInRegistries.DATA_COMPONENT_TYPE)) {
            for (Identifier key : reg.keySet()) assertNotEquals("lumenbackpacks", key.getNamespace(), "registered: " + key);
        }
    }

    @Test
    void englishFallbacksMatchTheEnglishLangFile() {
        var en = Lang.load("en_us");
        assertEquals(en.get("item.lumenbackpacks.backpack"), ModItems.BACKPACK_NAME);
        assertEquals(en.get("lumenbackpacks.tooltip.empty"), BackpackTooltip.EMPTY);
        assertEquals(en.get("lumenbackpacks.tooltip.entry"), BackpackTooltip.ENTRY);
        assertEquals(en.get("lumenbackpacks.tooltip.more"), BackpackTooltip.MORE);
        assertEquals(en.get("lumenbackpacks.tooltip.upgrade"), BackpackTooltip.UPGRADE);
        assertEquals(en.get("lumenbackpacks.tooltip.ability"), BackpackTooltip.ABILITY);
        for (Upgrade u : Upgrade.values()) assertEquals(en.get(u.nameKey()), u.englishName(), u.name());
        for (var a : dev.lumenmc.backpacks.ability.Ability.values()) {
            assertEquals(en.get(a.nameKey()), a.englishName(), a.id());
            assertEquals(en.get(a.tipKey()), a.englishTip(), a.id());
        }
    }

    @Test
    void onlyTheBackpackKeepsAnItemDefinitionAndNoGemModelsOrTexturesRemain() throws Exception {
        String chest = Files.readString(Path.of("src/main/resources/assets/minecraft/items/chest.json"));
        for (String skin : List.of("forest", "ocean", "ember", "sand", "violet", "slate", "rose", "midnight")) {
            assertTrue(chest.contains("lumenbackpacks:item/backpack/" + skin), skin);
            assertTrue(Files.exists(Path.of("src/main/resources/assets/lumenbackpacks/models/item/backpack/" + skin + ".json")));
        }
        assertTrue(chest.contains("minecraft:item/chest"), "falls back to the vanilla chest model");
        try (var files = Files.list(Path.of("src/main/resources/assets/minecraft/items"))) {
            assertEquals(List.of("chest.json"), files.map(f -> f.getFileName().toString()).toList(), "no gem item definitions");
        }
        try (var files = Files.walk(Path.of("src/main/resources/assets/lumenbackpacks"))) {
            assertTrue(files.map(f -> f.getFileName().toString()).noneMatch(n -> n.startsWith("power_")), "no gem models or textures");
        }
    }
}
