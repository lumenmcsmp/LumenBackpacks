package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.ModItems;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The wide backpack window: every storage row at once in a grid (12 x 9 by default), the buttons of the control row as one stacked
 * column at the right, then your inventory. Same menu, same clicks as the chest window; only the drawing and the slot positions differ.
 * Colors mirror the LumenUI dark palette, so the window matches the other Lumen screens with or without LumenUI installed.
 */
final class WideBackpackScreen extends AbstractContainerScreen<WideMenu> {
    private static final int PANEL = 0xFF2A2A2A;
    private static final int CELL_BG = 0xFF202020;
    private static final int BUTTON_BG = 0xFF404060;
    private static final int BORDER = 0xFF6C6CFF;

    WideBackpackScreen(WideMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.layout().width(), menu.layout().height());
        this.titleLabelX = WideLayout.LEFT;
        this.titleLabelY = 6;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        g.outline(x, y, imageWidth, imageHeight, BORDER);
        for (Slot s : menu.slots) {
            if (!s.isActive()) continue;
            boolean button = ModItems.isUiFiller(s.getItem());
            g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, button ? BUTTON_BG : CELL_BG);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        g.text(this.font, this.title, titleLabelX, titleLabelY, 0xFFFFFFFF, false);
    }
}
