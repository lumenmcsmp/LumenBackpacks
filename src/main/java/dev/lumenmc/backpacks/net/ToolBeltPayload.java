package dev.lumenmc.backpacks.net;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * S2C, only to clients that declared the channel: the five tool slots of the worn backpack (empty stacks included, slot order), for the
 * radial wheel. Display only: choosing sends {@link ToolBeltPick} and the server decides.
 */
public record ToolBeltPayload(List<ItemStack> tools) implements CustomPacketPayload {
    public static final Type<ToolBeltPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("lumenbackpacks", "toolbelt_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ToolBeltPayload> CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, ToolBeltPayload::tools,
            ToolBeltPayload::new);

    public ToolBeltPayload {
        tools = List.copyOf(tools);
    }

    @Override
    public Type<ToolBeltPayload> type() {
        return TYPE;
    }
}
