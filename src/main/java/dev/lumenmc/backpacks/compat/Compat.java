package dev.lumenmc.backpacks.compat;

import dev.lumenmc.backpacks.LumenBackpacks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

/** Optional integrations. Each one lives in its own class and is only touched after its mod is known to be loaded. */
public final class Compat {
    private Compat() {}

    private static boolean totemDone;

    public static void init() {
        // At server start, not at mod init: LumenTotemRefill rebuilds its source list in its own initializer, which may run after ours.
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (!totemDone && FabricLoader.getInstance().isModLoaded("lumentotemrefill")) {
                totemDone = true;
                TotemBridge.register();
                LumenBackpacks.LOGGER.info("LumenTotemRefill found: backpack totem source registered");
            }
        });
    }
}
