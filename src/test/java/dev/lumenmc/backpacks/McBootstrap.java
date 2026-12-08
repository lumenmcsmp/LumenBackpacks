package dev.lumenmc.backpacks;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;

/** Boots the vanilla registries once so plain unit tests can build ItemStacks. */
final class McBootstrap {
    private static boolean done;

    private McBootstrap() {}

    static synchronized void init() {
        if (done) return;
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Item components are normally bound when a data pack loads; give every item the common ones so stacks work in plain tests.
        for (var item : BuiltInRegistries.ITEM) item.builtInRegistryHolder().bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
        done = true;
    }
}
