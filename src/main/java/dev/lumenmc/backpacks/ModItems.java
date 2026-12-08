package dev.lumenmc.backpacks;

import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public final class ModItems {
    public static final Item BACKPACK = register("backpack",
            p -> new BackpackItem(p.stacksTo(1).rarity(Rarity.UNCOMMON).fireResistant()));
    /** The example power's item. A real power item is just any item some {@code BackpackPower} accepts. */
    public static final Item POWER_CORE = register("power_core", p -> new PowerItem(p.stacksTo(1).rarity(Rarity.RARE), "core"));
    public static final Item POWER_MAGNET = register("power_magnet", p -> new PowerItem(p.stacksTo(1).rarity(Rarity.RARE), "magnet"));
    public static final Item POWER_AUTOFEED = register("power_autofeed", p -> new PowerItem(p.stacksTo(1).rarity(Rarity.RARE), "autofeed"));
    public static final Item POWER_ENDERCHEST = register("power_enderchest", p -> new PowerItem(p.stacksTo(1).rarity(Rarity.RARE), "enderchest"));
    public static final Item POWER_TOTEM = register("power_totem", p -> new PowerItem(p.stacksTo(1).rarity(Rarity.RARE), "totem"));

    private ModItems() {}

    private static Item register(String path, Function<Item.Properties, Item> factory) {
        Identifier id = LumenBackpacks.id(path);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    public static void init() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(e -> {
            e.accept(BACKPACK);
            e.accept(POWER_MAGNET);
            e.accept(POWER_AUTOFEED);
            e.accept(POWER_ENDERCHEST);
            e.accept(POWER_TOTEM);
            e.accept(POWER_CORE);
        });
    }
}
