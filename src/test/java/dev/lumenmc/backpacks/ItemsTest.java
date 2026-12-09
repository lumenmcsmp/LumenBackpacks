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
    void powerItemsAreVanillaItemsWithDistinctBases() {
        var bases = new java.util.HashSet<>();
        for (String k : ModItems.POWER_BASES.keySet()) {
            ItemStack p = ModItems.power(k);
            assertTrue(ModItems.isPower(p, k));
            assertTrue(ModItems.isOurs(p));
            assertFalse(BackpackData.isBackpack(p));
            assertTrue(bases.add(p.getItem()), "bases are distinct: " + k);
            assertFalse(ModItems.isPower(new ItemStack(p.getItem()), k), "the bare base item is not a power");
            assertEquals("lumenbackpacks:power_" + k, p.get(DataComponents.CUSTOM_MODEL_DATA).getString(0));
        }
    }

    @Test
    void contentsRoundTripThroughTheContainerComponent() {
        ItemStack bag = ModItems.backpack();
        var items = BackpackData.read(bag);
        items.set(3, new ItemStack(Items.DIAMOND, 5));
        items.set(Upgrade.MAGNET.slot(), ModItems.power(ModItems.MAGNET));
        BackpackData.write(bag, items);
        var back = BackpackData.read(bag);
        assertTrue(back.get(3).is(Items.DIAMOND) && back.get(3).getCount() == 5);
        assertTrue(ModItems.isPower(BackpackData.upgradeItem(bag, Upgrade.MAGNET), ModItems.MAGNET));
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
    void everySlotAcceptsOnlyWhatBelongsThere() {
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        for (Upgrade u : Upgrade.values()) {
            for (String kind : ModItems.POWER_BASES.keySet()) {
                assertEquals(kind.equals(u.kind()), BackpackRules.canPlace(u.slot(), ModItems.power(kind)), u + " / " + kind);
            }
            assertFalse(BackpackRules.canPlace(u.slot(), pick));
        }
        for (int slot : new int[]{108, BackpackLayout.ABILITY_SLOT, BackpackLayout.TOTAL}) {
            assertFalse(BackpackRules.canPlace(slot, pick), "slot " + slot + " is locked");
            assertFalse(BackpackRules.canPlace(slot, ModItems.power(ModItems.MAGNET)), "slot " + slot + " is locked");
        }
    }

    @Test
    void theAbilitySlotTakesOneItemPerAbilityAndNothingElse() {
        for (var a : dev.lumenmc.backpacks.ability.Ability.values()) {
            ItemStack item = new ItemStack(a.item(), 5);
            assertEquals(a, dev.lumenmc.backpacks.ability.Ability.of(item), a.id());
            assertTrue(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, item), a.id());
            assertEquals(1, BackpackRules.maxStack(BackpackLayout.ABILITY_SLOT, item));
        }
        assertEquals(Items.SWEET_BERRIES, dev.lumenmc.backpacks.ability.Ability.FOX.item());
        assertEquals(Items.SCULK_CATALYST, dev.lumenmc.backpacks.ability.Ability.WARDEN.item());
        assertFalse(BackpackRules.canPlace(BackpackLayout.ABILITY_SLOT, new ItemStack(Items.DIRT)));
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
    }

    @Test
    void recipeResultsAreExactlyTheStacksTheCodeBuilds() throws Exception {
        var ops = RegistryOps.create(JsonOps.INSTANCE, net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        for (String id : List.of("backpack", "power_magnet", "power_autofeed", "power_enderchest", "power_totem", "power_autoswitch")) {
            JsonElement json = JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/lumenbackpacks/recipe/" + id + ".json")))
                    .getAsJsonObject().get("result");
            ItemStack parsed = ItemStack.CODEC.parse(ops, json).getOrThrow();
            ItemStack built = id.equals("backpack") ? ModItems.backpack() : ModItems.power(id.substring("power_".length()));
            assertTrue(ItemStack.matches(parsed, built), id + ": recipe result differs from the code stack\n recipe=" + parsed.getComponents() + "\n code=" + built.getComponents());
        }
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
        assertEquals(en.get("lumenbackpacks.power.hint"), ModItems.POWER_HINT);
        assertEquals(en.get("lumenbackpacks.tooltip.empty"), BackpackTooltip.EMPTY);
        assertEquals(en.get("lumenbackpacks.tooltip.entry"), BackpackTooltip.ENTRY);
        assertEquals(en.get("lumenbackpacks.tooltip.more"), BackpackTooltip.MORE);
        assertEquals(en.get("lumenbackpacks.tooltip.upgrade"), BackpackTooltip.UPGRADE);
        for (String k : ModItems.POWER_BASES.keySet()) {
            assertEquals(en.get("item.lumenbackpacks.power_" + k), ModItems.POWER_NAMES.get(k), k);
            assertEquals(en.get("lumenbackpacks.power." + k + ".tip"), ModItems.POWER_TIPS.get(k), k);
        }
    }

    @Test
    void itemDefinitionsExistForTheBackpackSkinsAndEveryPowerBase() throws Exception {
        String chest = Files.readString(Path.of("src/main/resources/assets/minecraft/items/chest.json"));
        for (String skin : List.of("forest", "ocean", "ember", "sand", "violet", "slate", "rose", "midnight")) {
            assertTrue(chest.contains("lumenbackpacks:item/backpack/" + skin), skin);
            assertTrue(Files.exists(Path.of("src/main/resources/assets/lumenbackpacks/models/item/backpack/" + skin + ".json")));
        }
        assertTrue(chest.contains("minecraft:item/chest"), "falls back to the vanilla chest model");
        for (var e : ModItems.POWER_BASES.entrySet()) {
            String base = e.getValue().builtInRegistryHolder().key().identifier().getPath();
            String def = Files.readString(Path.of("src/main/resources/assets/minecraft/items/" + base + ".json"));
            assertTrue(def.contains("lumenbackpacks:power_" + e.getKey()) && def.contains("minecraft:item/" + base), base);
        }
    }
}
