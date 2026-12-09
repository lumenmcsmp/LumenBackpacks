package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.ModItems;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The wide backpack window: every storage row at once in a grid (12 x 9 by default), the buttons of the control row grouped in a column
 * at the right, then your inventory. Same menu, same clicks as the chest window; only the drawing and the slot positions differ.
 * Colors mirror the LumenUI dark palette, so the window matches the other Lumen screens with or without LumenUI installed.
 *
 * <p>Besides the layout it adds what the chest window cannot show: the name of the page next to the title, a free-slots bar (storage page),
 * a scroll bar and wheel scrolling when the screen is too short for every row, and a highlight on the button under the mouse.
 */
final class WideBackpackScreen extends AbstractContainerScreen<WideMenu> {
    // LumenUI dark palette
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xFFAAAAAA;
    private static final int PANEL = 0xFF2A2A2A;
    private static final int CELL_BG = 0xFF202020;
    private static final int PAD_BG = 0xFF181818;
    private static final int BUTTON_BG = 0xFF404060;
    private static final int BORDER = 0xFF6C6CFF;
    private static final int OK = 0xFF55FF55;
    private static final int WARN = 0xFFFFAA00;
    private static final int ERR = 0xFFFF5555;

    WideBackpackScreen(WideMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.layout().width(), menu.layout().height());
        this.titleLabelX = WideLayout.LEFT;
        this.titleLabelY = 6;
    }

    private int storageSlots() {
        return menu.slots.size() - 9 - 36;
    }

    /** A decorative filler (blank name): drawn quieter than a button you can click. */
    private static boolean isPad(ItemStack s) {
        return s.getHoverName().getString().isBlank();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x = leftPos, y = topPos;
        WideLayout l = menu.layout();
        g.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        g.outline(x, y, imageWidth, imageHeight, BORDER);
        for (int dy : l.groupDividers()) g.fill(x + l.controlX() + 2, y + dy, x + l.controlX() + WideLayout.CELL - 2, y + dy + 1, BUTTON_BG);
        int storage = storageSlots();
        for (Slot s : menu.slots) {
            if (!s.isActive()) continue;
            int sx = x + s.x - 1, sy = y + s.y - 1;
            ItemStack item = s.getItem();
            boolean filler = s.index < storage + 9 && ModItems.isUiFiller(item);
            if (!filler) {
                g.fill(sx, sy, sx + 18, sy + 18, CELL_BG);
            } else if (isPad(item)) {
                g.fill(sx, sy, sx + 18, sy + 18, PAD_BG);
            } else {
                g.fill(sx, sy, sx + 18, sy + 18, BUTTON_BG);
                if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) g.outline(sx, sy, 18, 18, BORDER);
            }
        }
        if (l.page() == 0) {
            if (l.maxScroll() > 0) scrollBar(g, l, x, y);
            capacity(g, l, x, y, storage);
        }
    }

    /** A thin track right of the grid with a thumb for the visible rows. */
    private void scrollBar(GuiGraphicsExtractor g, WideLayout l, int x, int y) {
        int bx = x + l.gridRight() + 2, top = y + WideLayout.TOP, h = l.visibleRows() * WideLayout.CELL;
        g.fill(bx, top, bx + 4, top + h, CELL_BG);
        int thumb = Math.max(8, h * l.visibleRows() / l.gridRows());
        int at = top + (h - thumb) * l.scroll() / l.maxScroll();
        g.fill(bx, at, bx + 4, at + thumb, BORDER);
    }

    /** The free-slots bar and its text between the grid and your inventory. */
    private void capacity(GuiGraphicsExtractor g, WideLayout l, int x, int y, int storage) {
        int free = 0;
        for (int i = 0; i < storage; i++) if (menu.getSlot(i).getItem().isEmpty()) free++;
        int used = storage - free, w = l.gridRight() - WideLayout.LEFT;
        int bx = x + WideLayout.LEFT, by = y + l.bandY() + 1;
        g.fill(bx, by, bx + w, by + 3, CELL_BG);
        int pct = storage == 0 ? 0 : used * 100 / storage;
        g.fill(bx, by, bx + w * used / Math.max(1, storage), by + 3, pct >= 90 ? ERR : pct >= 70 ? WARN : OK);
        g.text(this.font, Component.translatable("lumenbackpacks.ui.info.free", free, storage), bx, by + 3, MUTED, false);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        g.text(this.font, this.title, titleLabelX, titleLabelY, TEXT, false);
        int page = menu.layout().page();
        if (page != 0) {
            String name = Component.translatable(page == 1 ? "lumenbackpacks.ui.upgrades" : "lumenbackpacks.ui.filters").getString();
            g.text(this.font, Component.literal("> " + name), titleLabelX + this.font.width(this.title) + 6, titleLabelY, MUTED, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (menu.layout().page() == 0 && scrollY != 0 && menu.scrollRows(scrollY > 0 ? -1 : 1)) return true;
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }
}
