package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: "wear / take off the backpack I have open". No fields. */
public record WearRequest() implements CustomPacketPayload {
    public static final WearRequest INSTANCE = new WearRequest();
    public static final Type<WearRequest> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "wear_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WearRequest> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<WearRequest> type() {
        return TYPE;
    }
}
