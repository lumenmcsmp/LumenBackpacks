package dev.lumenmc.backpacks.net;

import dev.lumenmc.backpacks.LumenBackpacks;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: whether the spider ability is on (movement is the client's job). Only sent to clients that declare it. */
public record ClimbPayload(boolean climb) implements CustomPacketPayload {
    public static final Type<ClimbPayload> TYPE = new Type<>(LumenBackpacks.id("climb_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClimbPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, ClimbPayload::climb, ClimbPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
