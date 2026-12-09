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
        PayloadTypeRegistry.serverboundPlay().register(ToolBeltRequest.TYPE, ToolBeltRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ToolBeltPick.TYPE, ToolBeltPick.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ToolBeltPayload.TYPE, ToolBeltPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WidePref.TYPE, WidePref.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WidePayload.TYPE, WidePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WideV2Payload.TYPE, WideV2Payload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WidePagePayload.TYPE, WidePagePayload.CODEC);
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
        ServerPlayNetworking.registerGlobalReceiver(ToolBeltRequest.TYPE, (p, ctx) -> ctx.server().execute(() -> {
            if (belt(ctx.player())) sendToolBelt(ctx.player());
        }));
        ServerPlayNetworking.registerGlobalReceiver(ToolBeltPick.TYPE, (p, ctx) ->
                ctx.server().execute(() -> {
                    if (belt(ctx.player())) dev.lumenmc.backpacks.power.AutoSwitch.takeTool(ctx.player(), p.slot());
                }));
        ServerPlayNetworking.registerGlobalReceiver(WidePref.TYPE, (p, ctx) -> ctx.server().execute(() -> dev.lumenmc.backpacks.WideUi.prefer(ctx.player(), p.wide())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            dev.lumenmc.backpacks.WideUi.forget(handler.getPlayer());
            BELT_LAST.remove(handler.getPlayer().getUUID());
        });
        ServerPlayNetworking.registerGlobalReceiver(WearRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.toggleWear(ctx.player())));
        ServerPlayNetworking.registerGlobalReceiver(AppearanceRequest.TYPE, (p, ctx) ->
                ctx.server().execute(() -> BackpackAccess.setAppearance(ctx.player(), p.skin(), p.name())));
    }

    private static final java.util.Map<java.util.UUID, Integer> BELT_LAST = new java.util.HashMap<>();

    /** At most one tool belt request per player every 4 ticks: a forged packet flood cannot make the server rewrite the backpack all the time. */
    static boolean belt(ServerPlayer p) {
        int now = p.level().getServer().getTickCount();
        Integer last = BELT_LAST.get(p.getUUID());
        if (last != null && now >= last && now - last < 4) return false;
        BELT_LAST.put(p.getUUID(), now);
        return true;
    }

    /** The tool slots of the worn backpack for the wheel; nothing when the client has no wheel, nothing is worn or tools are off. */
    public static boolean sendToolBelt(ServerPlayer p) {
        if (!ServerPlayNetworking.canSend(p, ToolBeltPayload.TYPE)) return false;
        net.minecraft.world.item.ItemStack bag = dev.lumenmc.backpacks.WornBackpack.get(p);
        if (bag.isEmpty() || !dev.lumenmc.backpacks.BackpackData.isBackpack(bag) || !dev.lumenmc.backpacks.Config.INSTANCE.toolSlot) {
            BackpackAccess.msg(p, "lumenbackpacks.msg.no_toolbelt");
            return false;
        }
        ServerPlayNetworking.send(p, new ToolBeltPayload(dev.lumenmc.backpacks.api.Backpacks.tools(bag)));
        return true;
    }

    /** The skin list for a client that has the mod; nothing for any other client. */
    public static void sendSkins(ServerPlayer p) {
        if (ServerPlayNetworking.canSend(p, SkinsPayload.TYPE)) ServerPlayNetworking.send(p, new SkinsPayload(Skins.all()));
    }
}
