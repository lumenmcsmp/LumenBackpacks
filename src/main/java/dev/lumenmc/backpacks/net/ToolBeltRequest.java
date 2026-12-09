package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S, only from clients with the mod: "send me my five tool slots" (the key was pressed). Answered with {@link ToolBeltPayload}. */
public record ToolBeltRequest() implements CustomPacketPayload {
    public static final ToolBeltRequest INSTANCE = new ToolBeltRequest();
    public static final Type<ToolBeltRequest> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "toolbelt_open_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ToolBeltRequest> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<ToolBeltRequest> type() {
        return TYPE;
    }
}
