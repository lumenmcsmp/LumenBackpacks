package dev.lumenmc.backpacks;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.MenuType;

public final class ModMenus {
    public static final MenuType<BackpackMenu> BACKPACK = Registry.register(BuiltInRegistries.MENU, LumenBackpacks.id("backpack"),
            new ExtendedMenuType<BackpackMenu, OpenData>(BackpackMenu::new, OpenData.CODEC));

    private ModMenus() {}

    public static void init() {}
}
