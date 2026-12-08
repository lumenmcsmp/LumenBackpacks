package dev.lumenmc.backpacks.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: a power button of the open backpack window. {@code action}: 0 = switch the power on/off, 1 = open the ender chest. Validated on the server. */
public record PowerRequest(int action) implements CustomPacketPayload {
    public static final Type<PowerRequest> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "power_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PowerRequest> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PowerRequest::action, PowerRequest::new);

    @Override
    public Type<PowerRequest> type() {
        return TYPE;
    }
}
