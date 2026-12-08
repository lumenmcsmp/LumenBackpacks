package dev.lumenmc.backpacks;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.component.ItemContainerContents;

/** Data components stored on the backpack item. */
public final class ModComponents {
    /** All slots (see {@link BackpackLayout}). Synced to clients so the tooltip can summarise it. */
    public static final DataComponentType<ItemContainerContents> CONTENTS = register("contents",
            DataComponentType.<ItemContainerContents>builder().persistent(ItemContainerContents.CODEC)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC).cacheEncoding().build());
    /** Skin id (an entry of the lumenbackpacks:skin registry). Absent = the default skin. */
    public static final DataComponentType<Identifier> SKIN = register("skin",
            DataComponentType.<Identifier>builder().persistent(Identifier.CODEC)
                    .networkSynchronized(Identifier.STREAM_CODEC).build());
    /** Persistent state of the power in the power slot, one sub-tag per power id. Server side only. */
    public static final DataComponentType<CompoundTag> POWER_STATE = register("power_state",
            DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC).build());

    private ModComponents() {}

    private static <T> DataComponentType<T> register(String path, DataComponentType<T> type) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LumenBackpacks.id(path), type);
    }

    public static void init() {}
}
