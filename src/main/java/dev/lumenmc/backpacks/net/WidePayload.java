package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C, only to clients that declared the channel, sent just BEFORE the window opens: "the next generic_9x6 window is a backpack that
 * 
 * {@code storageRows == 0} cancels (the window did not open). A client without the mod never gets this and sees the scrolling chest.
 */
public record WidePayload(int storageRows) implements CustomPacketPayload {
    public static final Type<WidePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "wide_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WidePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WidePayload::storageRows,
            WidePayload::new);

    @Override
    public Type<WidePayload> type() {
        return TYPE;
    }
}
