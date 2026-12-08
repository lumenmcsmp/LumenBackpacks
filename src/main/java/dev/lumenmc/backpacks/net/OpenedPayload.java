package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C, only to clients that declared the channel: "the chest window with this container id is a backpack". The window itself is a plain
 * vanilla chest menu; a client with the mod adds its extra buttons (look picker) on top of it. Others just see the vanilla window.
 */
public record OpenedPayload(int containerId, boolean worn, Identifier skin, String name) implements CustomPacketPayload {
    public static final Type<OpenedPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "opened_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenedPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenedPayload::containerId,
            ByteBufCodecs.BOOL, OpenedPayload::worn,
            Identifier.STREAM_CODEC, OpenedPayload::skin,
            ByteBufCodecs.stringUtf8(256), OpenedPayload::name,
            OpenedPayload::new);

    public OpenedPayload {
        if (name.length() > 256) name = name.substring(0, 256); // a /give name longer than the codec limit must not kick the player
    }

    @Override
    public Type<OpenedPayload> type() {
        return TYPE;
    }
}
