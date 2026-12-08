package dev.lumenmc.backpacks.compat;

import dev.lumenmc.enderchest.EnderChestAccess;
import dev.lumenmc.enderchest.Gate;
import net.minecraft.server.level.ServerPlayer;

/** The only class that touches LumenEnderChest. Call it only after {@code isModLoaded("lumenenderchest")}. */
final class EnderChestBridge {
    private EnderChestBridge() {}

    static boolean open(ServerPlayer player) {
        return EnderChestAccess.open(player) == Gate.Result.OPENED;
    }
}
