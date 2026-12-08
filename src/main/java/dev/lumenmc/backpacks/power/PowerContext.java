package dev.lumenmc.backpacks.power;

import com.google.gson.JsonObject;
import dev.lumenmc.backpacks.api.ItemContainerView;
import dev.lumenmc.backpacks.api.ItemContainers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** What a power gets on each call. Valid only during that call. */
public record PowerContext(ServerPlayer player, ItemStack backpack, ItemStack powerItem, PowerState state, JsonObject config) {
    /** The backpack's storage, as a safe view (for powers that read or move the backpack's items). */
    public ItemContainerView contents() {
        return ItemContainers.viewOf(backpack).orElseThrow();
    }
}
