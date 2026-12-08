package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: "give the backpack I have open this skin and name". The server validates the skin and trims the name. */
public record AppearanceRequest(Identifier skin, String name) implements CustomPacketPayload {
    public static final Type<AppearanceRequest> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "appearance_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AppearanceRequest> CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, AppearanceRequest::skin,
            ByteBufCodecs.stringUtf8(256), AppearanceRequest::name,
            AppearanceRequest::new);

    @Override
    public Type<AppearanceRequest> type() {
        return TYPE;
    }
}
