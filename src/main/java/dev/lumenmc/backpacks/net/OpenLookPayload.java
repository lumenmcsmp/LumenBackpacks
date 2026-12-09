package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C, only to clients with the mod: the look icon of the backpack window was clicked, open the skin and name picker. */
public record OpenLookPayload(int containerId, Identifier skin, String name) implements CustomPacketPayload {
    public static final Type<OpenLookPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "open_look_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenLookPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenLookPayload::containerId,
            Identifier.STREAM_CODEC, OpenLookPayload::skin,
            ByteBufCodecs.stringUtf8(256), OpenLookPayload::name,
            OpenLookPayload::new);

    public OpenLookPayload {
        if (name.length() > 256) name = name.substring(0, 256);
    }

    @Override
    public Type<OpenLookPayload> type() {
        return TYPE;
    }
}
