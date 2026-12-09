package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.net.ToolBeltPick;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * The tool belt wheel: the five tool slots of the worn backpack around the cursor. Hold the key, move towards a tool and let go (or
 * click) to put it in your hand; Esc cancels. It only sends the slot number: the server does the exchange and decides if it is allowed.
 */
final class ToolWheelScreen extends Screen {
    private static final int RADIUS = 56;
    private static final int DEAD = 22;
    private static final int CELL = 26;

    private final List<ItemStack> tools;
    private final KeyMapping key;
    private int hover = -1;

    ToolWheelScreen(List<ItemStack> tools, KeyMapping key) {
        super(Component.translatable("lumenbackpacks.toolbelt.title"));
        this.tools = tools;
        this.key = key;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int cx() {
        return this.width / 2;
    }

    private int cy() {
        return this.height / 2;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float a) {
        hover = RadialWheel.sectorAt(mx - cx(), my - cy(), tools.size(), DEAD);
        g.fill(cx() - RADIUS - CELL, cy() - RADIUS - CELL, cx() + RADIUS + CELL, cy() + RADIUS + CELL, 0x99000000);
        g.centeredText(this.font, this.title, cx(), cy() - 4, 0xFFFFFFFF);
        for (int i = 0; i < tools.size(); i++) {
            int[] off = RadialWheel.centerOf(i, tools.size(), RADIUS);
            int x = cx() + off[0] - CELL / 2, y = cy() + off[1] - CELL / 2;
            boolean on = i == hover;
            // the same sunken light slot as the backpack window; the one under the cursor turns green and gets a frame
            VanillaStyle.sunken(g, x, y, CELL, CELL, on ? 0xFFA6E0BE : VanillaStyle.SLOT_FILL);
            if (on) g.outline(x - 1, y - 1, CELL + 2, CELL + 2, VanillaStyle.TOOL_FRAME);
            ItemStack s = tools.get(i);
            if (!s.isEmpty()) g.item(s, x + (CELL - 16) / 2, y + (CELL - 16) / 2);
            g.text(this.font, String.valueOf(i + 1), x + 3, y + 3, s.isEmpty() ? 0xFF404040 : 0xFFFFFFFF, !s.isEmpty());
        }
        if (hover >= 0) {
            ItemStack s = tools.get(hover);
            Component name = s.isEmpty() ? Component.translatable("lumenbackpacks.toolbelt.empty") : s.getHoverName();
            int w = this.font.width(name), ty = cy() + RADIUS + CELL + 6;
            g.fill(cx() - w / 2 - 4, ty - 3, cx() + w / 2 + 4, ty + 11, 0xCC000000);
            g.centeredText(this.font, name, cx(), ty, 0xFFFFFFFF);
        }
    }

    private void pick() {
        if (hover >= 0 && ClientPlayNetworking.canSend(ToolBeltPick.TYPE)) ClientPlayNetworking.send(new ToolBeltPick(hover));
        onClose();
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (key.matches(event)) {
            pick();
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        pick();
        return true;
    }
}
