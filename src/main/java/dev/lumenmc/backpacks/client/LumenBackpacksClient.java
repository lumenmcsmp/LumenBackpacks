package dev.lumenmc.backpacks.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModMenus;
import dev.lumenmc.backpacks.mixin.AbstractContainerScreenAccessor;
import dev.lumenmc.backpacks.net.OpenRequest;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;

/** Client side: the screen, the worn render layer, the key (no default) and the inventory button. All of them only send requests. */
public final class LumenBackpacksClient implements ClientModInitializer {
    private static final int BUTTON_SIZE = 20;
    private static KeyMapping openKey;

    @Override
    public void onInitializeClient() {
        ClientConfig.load();
        MenuScreens.register(ModMenus.BACKPACK, BackpackScreen::new);

        ModelLayerRegistry.registerModelLayer(BackpackLayer.MODEL, BackpackModel::createLayer);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (type == EntityTypes.PLAYER && renderer instanceof AvatarRenderer<?> avatar) {
                @SuppressWarnings({"unchecked", "rawtypes"})
                var layer = new BackpackLayer((net.minecraft.client.renderer.entity.RenderLayerParent) avatar, context.getModelSet());
                helper.register(layer);
            }
        });

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(LumenBackpacks.MODID, "main"));
        // No default key: players pick one in Controls so it never collides with anything.
        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lumenbackpacks.open",
                InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.consumeClick()) if (client.player != null) request(client);
        });

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof InventoryScreen) || !ClientConfig.get().showInventoryButton) return;
            Component tip = Component.translatable("lumenbackpacks.button.open");
            if (!openKey.isUnbound()) tip = Component.translatable("lumenbackpacks.button.open_key", openKey.getTranslatedKeyMessage());
            SpriteIconButton button = SpriteIconButton.builder(tip, b -> request(client), true).size(BUTTON_SIZE, BUTTON_SIZE)
                    .sprite(Identifier.fromNamespaceAndPath(LumenBackpacks.MODID, "open"), 16, 16).build();
            button.setTooltip(Tooltip.create(tip));
            AbstractContainerScreenAccessor win = (AbstractContainerScreenAccessor) screen;
            UiBridge.addScreenButton(screen, "lumenbackpacks:open", "lumenbackpacks.button.open", button,
                    () -> new int[]{Math.max(2, win.lumenbackpacks$leftPos() - BUTTON_SIZE - 2), win.lumenbackpacks$topPos() + BUTTON_SIZE + 2});
        });
    }

    private static void request(Minecraft client) {
        if (!ClientPlayNetworking.canSend(OpenRequest.TYPE)) {
            if (client.player != null) client.player.sendOverlayMessage(Component.translatable("lumenbackpacks.no_server"));
            return;
        }
        ClientPlayNetworking.send(OpenRequest.INSTANCE);
    }
}
