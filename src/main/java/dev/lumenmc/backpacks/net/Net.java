package dev.lumenmc.backpacks.net;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.power.EnderChestPower;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Server side of the client requests. Each one is handled on the server thread and validated there. */
public final class Net {
    private Net() {}

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(OpenRequest.TYPE, OpenRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WearRequest.TYPE, WearRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AppearanceRequest.TYPE, AppearanceRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PowerRequest.TYPE, PowerRequest.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(OpenRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> {
                    if (!EnderChestPower.openFromKey(ctx.player())) BackpackAccess.openPreferred(ctx.player());
                }));
        ServerPlayNetworking.registerGlobalReceiver(PowerRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.powerAction(ctx.player(), p.action())));
        ServerPlayNetworking.registerGlobalReceiver(WearRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.toggleWear(ctx.player())));
        ServerPlayNetworking.registerGlobalReceiver(AppearanceRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.setAppearance(ctx.player(), p.skin(), p.name())));
    }
}
