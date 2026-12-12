package dev.lumenmc.backpacks;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The worn backpack. It is not a vanilla equipment slot: it lives in a player data attachment, so it never competes with armor, an
 * elytra or the offhand, needs no slot library, and is saved with the player. Other players with the mod get a light copy (the skin) for
 * rendering (Fabric's attachment sync only talks to clients that have this attachment; vanilla clients are never sent it); the contents never leave the server and the owner's open menu.
 */
public final class WornBackpack {
    /** Persistent: the full stack. Synced to everyone nearby: only the skin. */
    public static final AttachmentType<ItemStack> TYPE = AttachmentRegistry.create(LumenBackpacks.id("worn"), b -> b
            .persistent(ItemStack.CODEC)
            .syncWith(lightCodec(), AttachmentSyncPredicate.all()));

    private WornBackpack() {}

    public static void init() {}

    private static StreamCodec<RegistryFriendlyByteBuf, ItemStack> lightCodec() {
        return StreamCodec.of((buf, stack) -> {
            Identifier skin = BackpackData.hidden(stack) ? BackpackData.HIDDEN_MARK : BackpackData.skin(stack);
            buf.writeUtf(skin == null ? "" : skin.toString());
        }, buf -> {
            ItemStack stack = ModItems.backpack();
            Identifier skin = Identifier.tryParse(buf.readUtf(256));
            if (skin != null) BackpackData.setSkin(stack, skin);
            return stack;
        });
    }

    /** The worn backpack (live), or EMPTY. On a remote client it is only the light copy. */
    public static ItemStack get(Player player) {
        return player.getAttachedOrElse(TYPE, ItemStack.EMPTY);
    }

    public static boolean has(Player player) {
        return !get(player).isEmpty();
    }

    /** Wears the stack (the same instance, nothing is copied) and syncs it to the clients that see the player. */
    public static void set(Player player, ItemStack stack) {
        if (stack.isEmpty()) player.removeAttached(TYPE);
        else player.setAttached(TYPE, stack);
    }

    public static ItemStack take(Player player) {
        ItemStack s = get(player);
        player.removeAttached(TYPE);
        return s;
    }
}
