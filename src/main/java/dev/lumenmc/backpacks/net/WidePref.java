package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S, only from clients with the mod: whether this player wants the wide backpack window (sent on join and when the option changes). */
public record WidePref(boolean wide) implements CustomPacketPayload {
    public static final Type<WidePref> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "wide_pref_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WidePref> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, WidePref::wide,
            WidePref::new);

    @Override
    public Type<WidePref> type() {
        return TYPE;
    }
}
