package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C, only to clients that declared this channel (0.13+), sent just BEFORE the window opens, instead of {@link WidePayload}: "the next
 * generic_9x6 window is the wide backpack with this many storage rows AND its control row shaped for {@code tools} tool slots" (five:
 * tool slots 4 and 5 sit in the cells that the first wide channel left for scroll-up and the capacity read-out). Clients that only know
 * {@code wide_v1} keep getting that one, with the three-tool row, so nothing breaks or moves for them.
 */
public record WideV2Payload(int storageRows, int tools) implements CustomPacketPayload {
    public static final Type<WideV2Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "wide_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WideV2Payload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WideV2Payload::storageRows,
            ByteBufCodecs.VAR_INT, WideV2Payload::tools,
            WideV2Payload::new);

    @Override
    public Type<WideV2Payload> type() {
        return TYPE;
    }
}
