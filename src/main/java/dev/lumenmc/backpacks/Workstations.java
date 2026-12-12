package dev.lumenmc.backpacks;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.StonecutterMenu;

/**
 * Portable crafting table and stonecutter: the vanilla windows, opened from the powers page. Vanilla menus close themselves when the
 * block they were opened on is missing, so these two answer {@code stillValid} with true; what is left in the grid goes back to the
 * player when the window closes (the vanilla {@code removed} code), so nothing is lost or kept.
 */
public final class Workstations {
    private Workstations() {}

    private static final class PortableCrafting extends CraftingMenu {
        PortableCrafting(int id, Inventory inv, ContainerLevelAccess access) { super(id, inv, access); }

        @Override
        public boolean stillValid(Player player) { return true; }
    }

    private static final class PortableStonecutter extends StonecutterMenu {
        PortableStonecutter(int id, Inventory inv, ContainerLevelAccess access) { super(id, inv, access); }

        @Override
        public boolean stillValid(Player player) { return true; }
    }

    public static void openCrafting(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new PortableCrafting(id, inv, ContainerLevelAccess.create(p.level(), p.blockPosition())),
                Component.translatable("container.crafting")));
    }

    public static void openStonecutter(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new PortableStonecutter(id, inv, ContainerLevelAccess.create(p.level(), p.blockPosition())),
                Component.translatable("container.stonecutter")));
    }
}
