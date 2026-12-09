package dev.lumenmc.backpacks.net;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.power.EnderChestPower;
import dev.lumenmc.backpacks.skin.Skins;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Server side of the client requests. Each one is handled on the server thread and validated there. */
public final class Net {
    private Net() {}

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(OpenRequest.TYPE, OpenRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WearRequest.TYPE, WearRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AppearanceRequest.TYPE, AppearanceRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PowerRequest.TYPE, PowerRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ScrollRequest.TYPE, ScrollRequest.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SkinsPayload.TYPE, SkinsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenedPayload.TYPE, OpenedPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ClimbPayload.TYPE, ClimbPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenLookPayload.TYPE, OpenLookPayload.CODEC);
        // optional channels: only clients that declared them (the mod installed) are ever sent anything
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendSkins(handler.getPlayer()));
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) sendSkins(p);
        });
        ServerPlayNetworking.registerGlobalReceiver(OpenRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> {
                    if (!EnderChestPower.openFromKey(ctx.player())) BackpackAccess.openPreferred(ctx.player());
                }));
        ServerPlayNetworking.registerGlobalReceiver(PowerRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.powerAction(ctx.player(), p.action())));
        ServerPlayNetworking.registerGlobalReceiver(ScrollRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> {
                    var m = BackpackAccess.openMenu(ctx.player());
                    if (m != null) m.handleWheel(ctx.player(), p.containerId(), p.delta());
                }));
        ServerPlayNetworking.registerGlobalReceiver(WearRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.toggleWear(ctx.player())));
        ServerPlayNetworking.registerGlobalReceiver(AppearanceRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.setAppearance(ctx.player(), p.skin(), p.name())));
    }

    /** The skin list for a client that has the mod; nothing for any other client. */
    public static void sendSkins(ServerPlayer p) {
        if (ServerPlayNetworking.canSend(p, SkinsPayload.TYPE)) ServerPlayNetworking.send(p, new SkinsPayload(Skins.all()));
    }
}
