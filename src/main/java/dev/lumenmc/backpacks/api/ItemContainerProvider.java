package dev.lumenmc.backpacks.api;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Teaches {@link ItemContainers} about one kind of item that holds items. Register it with {@link ItemContainers#register}. */
public interface ItemContainerProvider {
    Identifier kind();

    /** Whether this stack is a container of this kind right now (e.g. a shulker box with a count of 1). */
    boolean matches(ItemStack stack);

    /**
     * Opens a view of the stack. {@code afterCommit} must run after every save (it is how a shulker inside a backpack makes the backpack
     * save too); it is never null.
     */
    ItemContainerView open(ItemStack stack, Runnable afterCommit);
}
