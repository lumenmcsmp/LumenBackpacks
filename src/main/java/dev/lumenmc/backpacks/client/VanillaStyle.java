package dev.lumenmc.backpacks.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The light "vanilla inventory" look of the Lumen Backpacks screens: gray panel, sunken slots (dark top/left, white bottom/right), dark
 * text like a vanilla chest. One place for the colors so the wide window and the tool wheel match.
 */
final class VanillaStyle {
    static final int PANEL = 0xFFC6C6C6;
    static final int SLOT_DARK = 0xFF373737;
    static final int SLOT_LIGHT = 0xFFFFFFFF;
    static final int SLOT_FILL = 0xFF8B8B8B;
    static final int SHADE = 0xFF555555;
    static final int BLACK = 0xFF000000;
    /** Titles and labels (as in a vanilla chest). */
    static final int TEXT = 0xFF404040;
    static final int MUTED = 0xFF606060;
    /** A clickable control button: raised, a bit lighter than the panel so it reads as a button. */
    static final int BUTTON = 0xFFD8D8D8;
    static final int BUTTON_HOVER = 0xFFE9EEFF;
    /** A decorative filler: flat, quieter than a button. */
    static final int PAD = 0xFFB4B4B4;
    static final int FOCUS = 0xFF3C4CC8;
    /** Tool slot frame. */
    static final int TOOL_FRAME = 0xFF2F7F6F;
    static final int OK = 0xFF3FA83F;
    static final int WARN = 0xFFE0A000;
    static final int ERR = 0xFFD03030;

    private VanillaStyle() {}

    /** The window background: black edge, white top/left bevel, dark bottom/right bevel. */
    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, BLACK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL);
        g.fill(x + 1, y + 1, x + w - 2, y + 3, SLOT_LIGHT);
        g.fill(x + 1, y + 1, x + 3, y + h - 2, SLOT_LIGHT);
        g.fill(x + 2, y + h - 3, x + w - 1, y + h - 1, SHADE);
        g.fill(x + w - 3, y + 2, x + w - 1, y + h - 1, SHADE);
        g.fill(x + 3, y + 3, x + w - 3, y + h - 3, PANEL);
    }

    /** A vanilla slot: 18x18 sunken (dark top/left line, white bottom/right line). */
    static void slot(GuiGraphicsExtractor g, int x, int y) {
        sunken(g, x, y, 18, 18, SLOT_FILL);
    }

    static void sunken(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, SLOT_LIGHT);
        g.fill(x, y, x + w - 1, y + h - 1, SLOT_DARK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    /** A raised control button (white top/left, dark bottom/right). */
    static void button(GuiGraphicsExtractor g, int x, int y, int fill) {
        g.fill(x, y, x + 18, y + 18, SHADE);
        g.fill(x, y, x + 17, y + 17, SLOT_LIGHT);
        g.fill(x + 1, y + 1, x + 17, y + 17, fill);
    }
}
