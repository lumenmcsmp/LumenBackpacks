package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S, sent only by clients with the mod: "scroll the backpack window with this container id by one row" (mouse wheel). The server
 * checks that this menu is the player's open backpack, that delta is exactly +1 or -1 and rate limits it. Vanilla clients scroll with
 * the control row buttons instead. Bump the _v3 suffix if a field is ever added.
 */
public record ScrollRequest(int containerId, int delta) implements CustomPacketPayload {
    public static final Type<ScrollRequest> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "scroll_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ScrollRequest> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ScrollRequest::containerId,
            ByteBufCodecs.VAR_INT, ScrollRequest::delta,
            ScrollRequest::new);

    @Override
    public Type<ScrollRequest> type() {
        return TYPE;
    }
}
