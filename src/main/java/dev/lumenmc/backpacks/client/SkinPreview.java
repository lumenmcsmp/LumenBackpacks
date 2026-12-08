package dev.lumenmc.backpacks.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Draws a flat preview of a skin from its texture: the back of the bag with flap and pocket, the way someone behind you sees it. */
public final class SkinPreview {
    public static final int WIDTH_PX = 8;
    public static final int HEIGHT_PX = 11;
    private static final int TEX = 64;

    private SkinPreview() {}

    public static void draw(GuiGraphicsExtractor g, Identifier texture, int x, int y, int scale) {
        part(g, texture, x, y + scale, 16, 4, 8, 10, scale, 0);          // main bag, back face
        part(g, texture, x, y, 18, 21, 8, 3, scale, 0);                  // flap, back face
        part(g, texture, x + scale, y + 5 * scale, 10, 28, 6, 4, scale, 0); // pocket, back face
    }

    private static void part(GuiGraphicsExtractor g, Identifier tex, int x, int y, int u, int v, int w, int h, int scale, int unused) {
        g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, u, v, w * scale, h * scale, w, h, TEX, TEX);
    }
}
