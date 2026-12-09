package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S, only from clients with the mod: "put tool slot {@code slot} (0..4) in my hand". The server validates everything. */
public record ToolBeltPick(int slot) implements CustomPacketPayload {
    public static final Type<ToolBeltPick> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "toolbelt_pick_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ToolBeltPick> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ToolBeltPick::slot,
            ToolBeltPick::new);

    @Override
    public Type<ToolBeltPick> type() {
        return TYPE;
    }
}
