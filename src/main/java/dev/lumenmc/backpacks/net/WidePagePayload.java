package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C, only to clients that declared the channel: the wide window with this id now shows page 0 (storage), 1 (upgrades) or 2 (filters). */
public record WidePagePayload(int containerId, int page) implements CustomPacketPayload {
    public static final Type<WidePagePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "wide_page_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WidePagePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WidePagePayload::containerId,
            ByteBufCodecs.VAR_INT, WidePagePayload::page,
            WidePagePayload::new);

    @Override
    public Type<WidePagePayload> type() {
        return TYPE;
    }
}
