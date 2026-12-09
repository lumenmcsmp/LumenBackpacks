package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.skin.Skin;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** One skin in the picker: a preview and a name. Click to choose. */
final class SkinCell extends AbstractWidget {
    static final int W = 64;
    static final int H = 80;
    private static final int SCALE = 4;

    private final Identifier id;
    private final Skin skin;
    private final BooleanSupplier selected;
    private final Runnable onPick;

    SkinCell(int x, int y, Identifier id, Skin skin, BooleanSupplier selected, Runnable onPick) {
        super(x, y, W, H, label(id, skin));
        this.id = id;
        this.skin = skin;
        this.selected = selected;
        this.onPick = onPick;
    }

    static Component label(Identifier id, Skin skin) {
        return skin.name().<Component>map(Component::literal)
                .orElseGet(() -> Component.translatableWithFallback(skin.langKey(id), id.getPath()));
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
        boolean sel = selected.getAsBoolean();
        int x = getX(), y = getY();
        g.fill(x, y, x + W, y + H, sel ? 0xFF2F5F4A : isHoveredOrFocused() ? 0xFF3A3A44 : 0xFF26262E);
        g.outline(x, y, W, H, sel ? 0xFF6FE0A8 : isHoveredOrFocused() ? 0xFFAAAAAA : 0xFF55555F);
        int px = x + (W - SkinPreview.WIDTH_PX * SCALE) / 2;
        int py = y + 6;
        g.fill(px, py, px + SkinPreview.WIDTH_PX * SCALE, py + SkinPreview.HEIGHT_PX * SCALE, skin.color() | 0xFF000000);
        SkinPreview.draw(g, skin.textureFor(id), px, py, SCALE);
        Component name = getMessage();
        var font = Minecraft.getInstance().font;
        g.centeredText(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(name, W - 6)), x + W / 2, y + H - 14, 0xFFFFFFFF); // long names are cut, not spilled over the next cell
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        onPick.run();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        out.add(NarratedElementType.TITLE, getMessage());
    }
}
