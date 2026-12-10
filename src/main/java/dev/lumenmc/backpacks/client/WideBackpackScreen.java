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
 * The look is the light vanilla inventory one ({@link VanillaStyle}): gray panel, sunken slots, dark title text like a chest.
 *
 * <p>Besides the layout it adds what the chest window cannot show: the name of the page next to the title, a capacity bar with the
 * percentage in use (green, amber from 70 %, red from 90 %, with a "full" notice), a scroll bar and wheel scrolling when the screen is
 * too short for every row, a faint tool icon in each empty tool slot, and a highlight on the button under the mouse.
 */
final class WideBackpackScreen extends AbstractContainerScreen<WideMenu> {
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
        VanillaStyle.panel(g, x, y, imageWidth, imageHeight);
        for (int dy : l.groupDividers()) g.fill(x + l.controlX() + 2, y + dy, x + l.controlX() + WideLayout.CELL - 2, y + dy + 1, VanillaStyle.SHADE);
        int storage = storageSlots();
        for (Slot s : menu.slots) {
            if (!s.isActive()) continue;
            int sx = x + s.x - 1, sy = y + s.y - 1;
            ItemStack item = s.getItem();
            boolean filler = s.index < storage + 9 && ModItems.isUiFiller(item);
            if (!filler) {
                VanillaStyle.slot(g, sx, sy);
                if (l.toolAt(s.index) >= 0) g.outline(sx + 1, sy + 1, 16, 16, VanillaStyle.TOOL_FRAME);
            } else if (isPad(item)) {
                g.fill(sx, sy, sx + 18, sy + 18, VanillaStyle.PAD);
            } else {
                boolean hover = mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
                VanillaStyle.button(g, sx, sy, hover ? VanillaStyle.BUTTON_HOVER : VanillaStyle.BUTTON);
                if (hover) g.outline(sx, sy, 18, 18, VanillaStyle.FOCUS);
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
        VanillaStyle.sunken(g, bx, top, 6, h, VanillaStyle.SLOT_FILL);
        int thumb = Math.max(8, h * l.visibleRows() / l.gridRows());
        int at = top + (h - thumb) * l.scroll() / l.maxScroll();
        g.fill(bx, at, bx + 6, at + thumb, VanillaStyle.SHADE);
        g.fill(bx, at, bx + 5, at + thumb - 1, VanillaStyle.SLOT_LIGHT);
        g.fill(bx + 1, at + 1, bx + 5, at + thumb - 1, VanillaStyle.BUTTON);
    }

    /** Capacity bar between the grid and your inventory: percentage of the storage in use, with a notice when it is full or nearly. */
    private void capacity(GuiGraphicsExtractor g, WideLayout l, int x, int y, int storage) {
        int free = 0;
        for (int i = 0; i < storage; i++) if (menu.getSlot(i).getItem().isEmpty()) free++;
        int used = storage - free, w = l.gridRight() - WideLayout.LEFT;
        int pct = storage == 0 ? 0 : used * 100 / storage;
        int bx = x + WideLayout.LEFT, by = y + l.bandY() + 1;
        VanillaStyle.sunken(g, bx, by, w, 11, VanillaStyle.SLOT_FILL);
        int color = pct >= 90 ? VanillaStyle.ERR : pct >= 70 ? VanillaStyle.WARN : VanillaStyle.OK;
        int fillW = (w - 2) * used / Math.max(1, storage);
        if (fillW > 0) g.fill(bx + 1, by + 1, bx + 1 + fillW, by + 10, color);
        Component label = Component.translatable("lumenbackpacks.ui.cap", pct);
        if (free == 0 && storage > 0) label = label.copy().append(" - ").append(Component.translatable("lumenbackpacks.ui.cap.full"));
        else if (pct >= 90) label = label.copy().append(" - ").append(Component.translatable("lumenbackpacks.ui.cap.almost"));
        g.centeredText(this.font, label, bx + w / 2, by + 2, 0xFFFFFFFF);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        g.text(this.font, this.title, titleLabelX, titleLabelY, VanillaStyle.TEXT, false);
        int page = menu.layout().page();
        if (page != 0) {
            String name = Component.translatable(page == 1 ? "lumenbackpacks.ui.upgrades" : "lumenbackpacks.ui.filters").getString();
            g.text(this.font, Component.literal("> " + name), titleLabelX + this.font.width(this.title) + 6, titleLabelY, VanillaStyle.MUTED, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (menu.layout().page() == 0 && scrollY != 0 && !ScrollYield.itemWantsTheWheel(this) && menu.scrollRows(scrollY > 0 ? -1 : 1)) return true;
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }
}
