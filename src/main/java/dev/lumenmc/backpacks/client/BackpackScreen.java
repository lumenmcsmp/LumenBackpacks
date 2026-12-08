package dev.lumenmc.backpacks.client;

import dev.lumenmc.backpacks.BackpackLayout;
import dev.lumenmc.backpacks.BackpackMenu;
import dev.lumenmc.backpacks.net.AppearanceRequest;
import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.net.PowerRequest;
import dev.lumenmc.backpacks.net.WearRequest;
import dev.lumenmc.backpacks.power.BackpackPower;
import dev.lumenmc.backpacks.power.EnderChestPower;
import dev.lumenmc.backpacks.power.PowerRegistry;
import net.minecraft.client.gui.components.Tooltip;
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
    private Button powerToggle;
    private Button enderButton;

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
        powerToggle = Button.builder(Component.translatable("lumenbackpacks.button.power_on"), b -> ClientPlayNetworking.send(new PowerRequest(BackpackAccess.POWER_TOGGLE)))
                .bounds(bx, topPos + 66, 70, 20).tooltip(Tooltip.create(Component.translatable("lumenbackpacks.button.power.tip"))).build();
        enderButton = Button.builder(Component.translatable("lumenbackpacks.button.ender"), b -> ClientPlayNetworking.send(new PowerRequest(BackpackAccess.POWER_ENDER)))
                .bounds(bx, topPos + 88, 70, 20).tooltip(Tooltip.create(Component.translatable("lumenbackpacks.button.ender.tip"))).build();
        placePowerButton(powerToggle, new AbstractWidgetPos("lumenbackpacks:power", "lumenbackpacks.button.power_name", 66));
        placePowerButton(enderButton, new AbstractWidgetPos("lumenbackpacks:ender", "lumenbackpacks.button.ender", 88));
        containerTick();
    }

    /** The power in the power slot, or null. Same registry as the server: the item decides. */
    private BackpackPower power() {
        return PowerRegistry.forItem(menu.powerItem());
    }

    private void placePowerButton(Button b, AbstractWidgetPos pos) {
        // plain buttons in the right column; with LumenUI they can be moved or hidden like the inventory button
        if (UiBridge.hasLumenUi()) UiBridge.addScreenButton(this, pos.id, pos.nameKey, b, () -> new int[]{leftPos + imageWidth + 4, topPos + pos.dy});
        else {
            b.setX(leftPos + imageWidth + 4);
            b.setY(topPos + pos.dy);
            addRenderableWidget(b);
        }
    }

    private record AbstractWidgetPos(String id, String nameKey, int dy) {}

    @Override
    protected void containerTick() {
        super.containerTick();
        BackpackPower power = power();
        boolean has = power != null;
        powerToggle.visible = has;
        powerToggle.setMessage(Component.translatable(menu.powerOn() ? "lumenbackpacks.button.power_on" : "lumenbackpacks.button.power_off"));
        enderButton.visible = has && power.id().equals(EnderChestPower.ID) && menu.data().worn();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x = leftPos, y = topPos;
        BackpackPower power = power();
        if (power != null) {
            g.text(this.font, Component.translatable("lumenbackpacks.power.active"), x + imageWidth + 6, y + 46, 0xFFAAAAAA, true);
            g.text(this.font, menu.powerItem().getHoverName(), x + imageWidth + 6, y + 56, menu.powerOn() ? 0xFF55FFFF : 0xFF888888, true);
        }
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
