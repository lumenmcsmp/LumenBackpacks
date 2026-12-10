package dev.lumenmc.backpacks.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.mixin.AbstractContainerScreenAccessor;
import dev.lumenmc.backpacks.net.OpenRequest;
import dev.lumenmc.backpacks.net.OpenedPayload;
import dev.lumenmc.backpacks.net.ScrollRequest;
import dev.lumenmc.backpacks.net.SkinsPayload;
import dev.lumenmc.backpacks.net.WearRequest;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ChestMenu;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;

/** Client side: the screen, the worn render layer, the key (no default) and the inventory button. All of them only send requests. */
public final class LumenBackpacksClient implements ClientModInitializer {
    private static final int BUTTON_SIZE = 20;
    private static KeyMapping openKey;
    private static KeyMapping toolKey;

    /** The chest window the server announced as a backpack, with its current look. */
    private record Opened(int containerId, BackpackLook look) {}

    private static Opened opened;

    /** Whether this screen is a backpack window: the wide screen, or the chest window the server announced as a backpack. */
    public static boolean isBackpackScreen(net.minecraft.client.gui.screens.Screen screen) {
        if (screen instanceof WideBackpackScreen) return true;
        Opened o = opened;
        return o != null && screen instanceof AbstractContainerScreen<?> acs && acs.getMenu().containerId == o.containerId();
    }

    /** Adds the mouse wheel scrolling to the announced backpack window (any chest screen with that container id). */
    private static void decorate(net.minecraft.client.gui.screens.Screen screen) {
        Opened o = opened;
        if (o == null || !(screen instanceof AbstractContainerScreen<?> acs) || !(acs.getMenu() instanceof ChestMenu)
                || acs.getMenu().containerId != o.containerId()) return;
        AbstractContainerScreenAccessor win = (AbstractContainerScreenAccessor) screen;
        // mouse wheel over the window scrolls the backpack rows (server validated); other clients use the control row buttons.
        // The look picker opens from the control row icon (OpenLookPayload).
        net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseScroll(screen).register((sc, mx, my, dx, dy) -> {
            if (dy == 0 || !ClientPlayNetworking.canSend(ScrollRequest.TYPE) || ScrollYield.itemWantsTheWheel(acs)) return true;
            int l = win.lumenbackpacks$leftPos(), t = win.lumenbackpacks$topPos();
            if (mx < l || mx > l + win.lumenbackpacks$imageWidth() || my < t || my > t + win.lumenbackpacks$imageHeight()) return true;
            ClientPlayNetworking.send(new ScrollRequest(o.containerId(), dy > 0 ? -1 : 1));
            return false;
        });
        ScreenEvents.remove(screen).register(sc -> {
            if (opened == o) opened = null;
        });
    }

    private static void sendWear(Minecraft client) {
        if (!ClientPlayNetworking.canSend(WearRequest.TYPE)) {
            if (client.player != null) client.player.sendOverlayMessage(Component.translatable("lumenbackpacks.no_server"));
            return;
        }
        ClientPlayNetworking.send(WearRequest.INSTANCE);
    }

    @Override
    public void onInitializeClient() {
        ClientConfig.load();
        // The backpack window is a vanilla chest window; the mod only adds buttons on top of it (see decorate) when the server says so.
        ClientPlayNetworking.registerGlobalReceiver(SkinsPayload.TYPE, (payload, ctx) -> ctx.client().execute(() -> ClientSkins.set(payload.skins())));
        ClientPlayNetworking.registerGlobalReceiver(OpenedPayload.TYPE, (payload, ctx) -> ctx.client().execute(() -> {
            opened = new Opened(payload.containerId(), new BackpackLook(payload.skin(), payload.name()));
            if (Minecraft.getInstance().gui.screen() != null) decorate(Minecraft.getInstance().gui.screen());
        }));
        ClientPlayNetworking.registerGlobalReceiver(dev.lumenmc.backpacks.net.OpenLookPayload.TYPE, (payload, ctx) -> ctx.client().execute(() -> {
            var screen = Minecraft.getInstance().gui.screen();
            if (!(screen instanceof AbstractContainerScreen<?> acs) || acs.getMenu().containerId != payload.containerId()) return;
            BackpackLook look = new BackpackLook(payload.skin(), payload.name());
            UiBridge.openLook(screen, look);
            opened = new Opened(payload.containerId(), look); // so coming back to the window keeps its wheel scrolling
        }));
        // the tool belt wheel: the server answers the key press with the five tool slots
        ClientPlayNetworking.registerGlobalReceiver(dev.lumenmc.backpacks.net.ToolBeltPayload.TYPE, (payload, ctx) -> ctx.client().execute(() -> {
            if (toolKey != null && toolKey.isDown() && Minecraft.getInstance().gui.screen() == null) {
                Minecraft.getInstance().setScreenAndShow(new ToolWheelScreen(payload.tools(), toolKey));
            }
        }));
        // the wide window: announced just before the open packet, then told which page it shows
        ClientPlayNetworking.registerGlobalReceiver(dev.lumenmc.backpacks.net.WidePayload.TYPE,
                (payload, ctx) -> ctx.client().execute(() -> WideClient.announce(payload.storageRows())));
        ClientPlayNetworking.registerGlobalReceiver(dev.lumenmc.backpacks.net.WideV2Payload.TYPE,
                (payload, ctx) -> ctx.client().execute(() -> WideClient.announce(payload.storageRows(), payload.tools() >= dev.lumenmc.backpacks.BackpackLayout.TOOL_SLOTS)));
        ClientPlayNetworking.registerGlobalReceiver(dev.lumenmc.backpacks.net.WidePagePayload.TYPE,
                (payload, ctx) -> ctx.client().execute(() -> WideClient.page(Minecraft.getInstance(), payload.containerId(), payload.page())));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (ClientPlayNetworking.canSend(dev.lumenmc.backpacks.net.WidePref.TYPE)) {
                ClientPlayNetworking.send(new dev.lumenmc.backpacks.net.WidePref(ClientConfig.get().wideWindow));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(dev.lumenmc.backpacks.net.ClimbPayload.TYPE,
                (payload, ctx) -> ctx.client().execute(() -> ClientClimb.active = payload.climb()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientSkins.clear();
            ClientClimb.active = false;
            opened = null;
            WideClient.reset();
        });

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
        toolKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lumenbackpacks.toolbelt",
                InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toolKey.consumeClick()) {
                if (client.player != null && client.gui.screen() == null && ClientPlayNetworking.canSend(dev.lumenmc.backpacks.net.ToolBeltRequest.TYPE)) {
                    ClientPlayNetworking.send(dev.lumenmc.backpacks.net.ToolBeltRequest.INSTANCE);
                }
            }
            while (openKey.consumeClick()) if (client.player != null) request(client);
        });

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            decorate(screen);
            if (!(screen instanceof InventoryScreen) || !ClientConfig.get().showInventoryButton) return;
            Component tip = Component.translatable("lumenbackpacks.button.open");
            if (!openKey.isUnbound()) tip = Component.translatable("lumenbackpacks.button.open_key", openKey.getTranslatedKeyMessage());
            SpriteIconButton button = SpriteIconButton.builder(tip, b -> request(client), true).size(BUTTON_SIZE, BUTTON_SIZE)
                    .sprite(Identifier.fromNamespaceAndPath(LumenBackpacks.MODID, "open"), 16, 16).build();
            button.setTooltip(Tooltip.create(tip));
            AbstractContainerScreenAccessor win = (AbstractContainerScreenAccessor) screen;
            UiBridge.addScreenButton(screen, "lumenbackpacks:open", "lumenbackpacks.button.open", button,
                    () -> new int[]{Math.max(2, win.lumenbackpacks$leftPos() - BUTTON_SIZE - 2), win.lumenbackpacks$topPos() + BUTTON_SIZE + 2});
            // second button: wear / take off the backpack without opening it (the server decides which)
            Component wearTip = Component.translatableWithFallback("lumenbackpacks.button.wear_toggle", "Wear / take off the backpack");
            Button wear = Button.builder(Component.literal("W"), b -> sendWear(client)).size(BUTTON_SIZE, BUTTON_SIZE).tooltip(Tooltip.create(wearTip)).build();
            UiBridge.addScreenButton(screen, "lumenbackpacks:wear", "lumenbackpacks.button.wear_toggle", wear,
                    () -> new int[]{Math.max(2, win.lumenbackpacks$leftPos() - BUTTON_SIZE - 2), win.lumenbackpacks$topPos() + 2 * BUTTON_SIZE + 4});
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
