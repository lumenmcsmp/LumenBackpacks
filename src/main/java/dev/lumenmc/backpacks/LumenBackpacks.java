package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.api.ItemContainers;
import dev.lumenmc.backpacks.net.Net;
import dev.lumenmc.backpacks.power.PowerRegistry;
import dev.lumenmc.backpacks.power.PowerTicker;
import dev.lumenmc.backpacks.skin.Skins;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LumenBackpacks implements ModInitializer {
    public static final String MODID = "lumenbackpacks";
    public static final Logger LOGGER = LoggerFactory.getLogger(MODID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }

    @Override
    public void onInitialize() {
        Config.load();
        ModComponents.init();
        ModItems.init();
        Skins.init();
        ModMenus.init();
        WornBackpack.init();
        ItemContainers.init();
        PowerRegistry.init();
        PowerTicker.init();
        Net.init();
        dev.lumenmc.backpacks.compat.Compat.init();
        BackpackEvents.init();
    }
}
