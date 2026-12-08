package dev.lumenmc.backpacks.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;

/**
 * Opens the player's ender chest. With LumenEnderChest installed (and the power option on) it goes through that mod's API so its rules
 * apply; otherwise it opens the vanilla ender chest inventory itself. The LumenEnderChest classes live only in {@link EnderChestBridge},
 * which is never loaded unless the mod is present.
 */
public final class EnderAccess {
    private EnderAccess() {}

    public static boolean hasLumenEnderChest() {
        return FabricLoader.getInstance().isModLoaded("lumenenderchest");
    }

    /** Opens the chest; false when a rule of LumenEnderChest refused (it tells the player why). */
    public static boolean open(ServerPlayer player, boolean followLumenEnderChest) {
        if (followLumenEnderChest && hasLumenEnderChest()) return EnderChestBridge.open(player);
        openPlain(player);
        return true;
    }

    public static void openPlain(ServerPlayer player) {
        var chest = player.getEnderChestInventory();
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, chest), Component.translatable("container.enderchest")));
    }
}
