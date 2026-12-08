package dev.lumenmc.backpacks.api;

import dev.lumenmc.backpacks.StackContainer;
import java.util.function.BiPredicate;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** An {@link ItemContainerView} over a {@link StackContainer}: the one implementation behind every built-in provider. */
final class StackContainerView implements ItemContainerView {
    private final Identifier kind;
    private final StackContainer container;
    private final int size;
    private final BiPredicate<Integer, ItemStack> rules;

    StackContainerView(Identifier kind, StackContainer container, int size, BiPredicate<Integer, ItemStack> rules) {
        this.kind = kind;
        this.container = container;
        this.size = size;
        this.rules = rules;
    }

    @Override
    public Identifier kind() {
        return kind;
    }

    @Override
    public ItemStack owner() {
        return container.owner();
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public ItemStack get(int slot) {
        return slot >= 0 && slot < size ? container.getItem(slot) : ItemStack.EMPTY;
    }

    @Override
    public boolean canPlace(int slot, ItemStack stack) {
        return slot >= 0 && slot < size && rules.test(slot, stack);
    }

    @Override
    public void set(int slot, ItemStack stack) {
        if (!canPlace(slot, stack)) throw new IllegalArgumentException("Slot " + slot + " of " + kind + " does not accept " + stack);
        container.setItem(slot, stack);
    }

    @Override
    public void commit() {
        container.save();
    }
}
