package dev.lumenmc.backpacks.net;

import dev.lumenmc.backpacks.BackpackAccess;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Server side of the three client requests. Each one is handled on the server thread and validated there. */
public final class Net {
    private Net() {}

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(OpenRequest.TYPE, OpenRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WearRequest.TYPE, WearRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AppearanceRequest.TYPE, AppearanceRequest.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(OpenRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.openPreferred(ctx.player())));
        ServerPlayNetworking.registerGlobalReceiver(WearRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.toggleWear(ctx.player())));
        ServerPlayNetworking.registerGlobalReceiver(AppearanceRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.setAppearance(ctx.player(), p.skin(), p.name())));
    }
}
