package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.BackpackMenu;
import dev.lumenmc.backpacks.net.AppearanceRequest;
import dev.lumenmc.backpacks.net.WearRequest;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The backpack window. Drawn with plain rectangles (no texture to maintain), in the vanilla look. */
public class BackpackScreen extends AbstractContainerScreen<BackpackMenu> {
    private static final int PANEL = 0xFFC6C6C6;
    private static final int LIGHT = 0xFFFFFFFF;
    private static final int DARK = 0xFF555555;
    private static final int SLOT_BG = 0xFF8B8B8B;
    private static final int SLOT_DARK = 0xFF373737;

    /** What the backpack looks like now (the open data plus any change made from this screen). */
    private Identifier skin;
    private String customName;

    public BackpackScreen(BackpackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, menu.imageHeight());
        this.inventoryLabelY = menu.imageHeight() - 94 + 2;
        this.skin = menu.data().skin();
        this.customName = menu.data().name();
    }

    public Identifier skin() {
        return skin;
    }

    public String customName() {
        return customName;
    }

    /** Remembers and sends a new look. */
    public void applyLook(Identifier newSkin, String newName) {
        this.skin = newSkin;
        this.customName = newName;
        ClientPlayNetworking.send(new AppearanceRequest(newSkin, newName));
    }

    @Override
    protected void init() {
        super.init();
        int bx = leftPos + imageWidth + 4;
        addRenderableWidget(Button.builder(Component.translatable("lumenbackpacks.button.look"), b -> UiBridge.openLook(this))
                .bounds(bx, topPos, 70, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("lumenbackpacks.button.look.tip"))).build());
        Component wear = Component.translatable(menu.data().worn() ? "lumenbackpacks.button.take_off" : "lumenbackpacks.button.wear");
        addRenderableWidget(Button.builder(wear, b -> ClientPlayNetworking.send(WearRequest.INSTANCE))
                .bounds(bx, topPos + 22, 70, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable(menu.data().worn() ? "lumenbackpacks.button.take_off.tip" : "lumenbackpacks.button.wear.tip"))).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF000000);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, LIGHT);
        g.fill(x + 2, y + 2, x + imageWidth - 1, y + imageHeight - 1, DARK);
        g.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, PANEL);
        for (Slot s : menu.slots) {
            int sx = x + s.x - 1, sy = y + s.y - 1;
            g.fill(sx, sy, sx + 18, sy + 18, SLOT_DARK);
            g.fill(sx + 1, sy + 1, sx + 18, sy + 18, LIGHT);
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, SLOT_BG);
            if (menu.isLockedSlot(s)) g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x99AA3030);
            if (s.container == menu.container() && s.getContainerSlot() >= BackpackLayout.STORAGE_MAX && !s.hasItem()) {
                ItemStack ghost = new ItemStack(s.getContainerSlot() == BackpackLayout.POWER_SLOT ? Items.BEACON : Items.IRON_PICKAXE);
                g.fakeItem(ghost, sx + 1, sy + 1);
                g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xAA8B8B8B);
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        g.text(this.font, this.title, titleLabelX, titleLabelY, 0xFF404040, false);
        g.text(this.font, this.playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF404040, false);
    }
}
