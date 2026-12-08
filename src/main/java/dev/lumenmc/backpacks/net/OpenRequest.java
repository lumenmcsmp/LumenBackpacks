package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: "open my backpack" (the worn one, else the first carried). No fields; the server decides. Bump the _v2 suffix if a field is ever added. */
public record OpenRequest() implements CustomPacketPayload {
    public static final OpenRequest INSTANCE = new OpenRequest();
    public static final Type<OpenRequest> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "open_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenRequest> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<OpenRequest> type() {
        return TYPE;
    }
}
