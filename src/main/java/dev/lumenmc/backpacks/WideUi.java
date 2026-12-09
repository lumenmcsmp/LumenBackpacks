package dev.lumenmc.backpacks;

import dev.lumenmc.backpacks.net.WidePagePayload;
import dev.lumenmc.backpacks.net.WidePayload;
import dev.lumenmc.backpacks.net.WideV2Payload;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/**
 * The wide window: for a player whose client has the mod and asked for it, the backpack opens with ALL its storage rows in one window
 * (still a vanilla chest menu, id generic_9x6, only bigger; the client builds the matching menu and its own screen). Everybody else gets
 * the scrolling vanilla window. Server side this only decides, announces and reports the page.
 */
public final class WideUi {
    private static final Set<UUID> WANT = new HashSet<>();

    /** Whether this player gets the wide window. Replaceable by the headless test (a detached connection has no channels). */
    public static Predicate<ServerPlayer> wants = p ->
            Config.INSTANCE.wideWindow && WANT.contains(p.getUUID()) && ServerPlayNetworking.canSend(p, WidePayload.TYPE);

    /** Whether this player's client knows the second wide channel (five tool slots in the control row). Replaceable by the headless test. */
    public static Predicate<ServerPlayer> five = p -> ServerPlayNetworking.canSend(p, WideV2Payload.TYPE);

    private WideUi() {}

    public static void prefer(ServerPlayer p, boolean wide) {
        if (wide) WANT.add(p.getUUID());
        else WANT.remove(p.getUUID());
    }

    public static void forget(ServerPlayer p) {
        WANT.remove(p.getUUID());
    }

    private static boolean canSend(ServerPlayer p) {
        return ServerPlayNetworking.canSend(p, WidePayload.TYPE);
    }

    /** Just before the window opens: tells the client how many rows the next generic_9x6 window has (and, with {@code five}, its five-tool row). */
    public static void announce(ServerPlayer p, int storageRows, boolean five) {
        if (five && ServerPlayNetworking.canSend(p, WideV2Payload.TYPE)) ServerPlayNetworking.send(p, new WideV2Payload(storageRows, BackpackLayout.TOOL_SLOTS));
        else if (canSend(p)) ServerPlayNetworking.send(p, new WidePayload(storageRows));
    }

    /** Which page the open wide window shows (the client lays the slots out again). */
    public static void page(ServerPlayer p, int containerId, int page) {
        if (canSend(p)) ServerPlayNetworking.send(p, new WidePagePayload(containerId, page));
    }
}
