package dev.lumenmc.backpacks.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** The client's state of the wide window: what the server announced and the helpers the two mixins call. */
public final class WideClient {
    private static final long EXPIRES_MS = 3000;
    private static int announcedRows;
    private static boolean announcedFive;
    private static long announcedAt;

    private WideClient() {}

    /** The server's announcement (0 = cancelled). Forgotten after a few seconds so a lost window cannot leak into another chest. */
    public static void announce(int rows) {
        announce(rows, false);
    }

    /** Same, saying whether the window's control row has all five tool slots (wide_v2). */
    public static void announce(int rows, boolean five) {
        announcedRows = rows;
        announcedFive = five;
        announcedAt = System.currentTimeMillis();
    }

    public static void reset() {
        announcedRows = 0;
    }

    /** Whether the next generic_9x6 window is the wide one. */
    public static boolean pending() {
        return announcedRows > 0 && System.currentTimeMillis() - announcedAt < EXPIRES_MS;
    }

    /** Builds the wide menu and its screen for the announced window and shows it. Called by the MenuScreens mixin. */
    public static void open(Minecraft mc, int containerId, Component title) {
        int rows = announcedRows;
        boolean five = announcedFive;
        reset();
        Inventory inv = mc.player.getInventory();
        int storage = (rows - 1) * 9;
        ClientConfig c = ClientConfig.get();
        int cols = WideLayout.chooseCols(c.wideColumns, c.wideRows, storage, mc.getWindow().getGuiScaledHeight());
        WideMenu menu = WideMenu.create(containerId, inv, rows, new WideLayout(storage, cols, 0).withFive(five).fitted(mc.getWindow().getGuiScaledHeight()));
        Screen screen = new WideBackpackScreen(menu, inv, title);
        mc.player.containerMenu = menu;
        mc.gui.setScreen(screen);
    }

    /** The server says the open wide window moved to another page. */
    public static void page(Minecraft mc, int containerId, int page) {
        AbstractContainerMenu m = mc.player == null ? null : mc.player.containerMenu;
        if (m instanceof WideMenu w && w.containerId == containerId) w.showPage(page);
    }
}
