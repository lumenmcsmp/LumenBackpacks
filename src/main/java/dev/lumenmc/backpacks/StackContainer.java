package dev.lumenmc.backpacks;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A {@link SimpleContainer} that lives inside an item stack: it loads the stack's contents once and writes them back to the SAME stack
 * instance on every change. Because the stack is written on every change (never only on close), a crash, a disconnect or a menu that
 * is closed by force cannot lose or duplicate anything.
 */
public class StackContainer extends SimpleContainer {
    private final ItemStack owner;
    private final BiConsumer<ItemStack, List<ItemStack>> saver;
    private final Runnable afterSave;
    private boolean loading = true;

    public StackContainer(ItemStack owner, int size, Function<ItemStack, List<ItemStack>> loader,
                          BiConsumer<ItemStack, List<ItemStack>> saver, Runnable afterSave) {
        super(size);
        this.owner = owner;
        this.saver = saver;
        this.afterSave = afterSave;
        List<ItemStack> loaded = loader.apply(owner);
        for (int i = 0; i < size && i < loaded.size(); i++) getItems().set(i, loaded.get(i));
        loading = false;
    }

    public ItemStack owner() {
        return owner;
    }

    /** Writes the current contents to the owner stack (and tells whoever contains it). Safe to call any time. */
    public void save() {
        saver.accept(owner, getItems());
        afterSave.run();
    }

    @Override
    public void setChanged() {
        super.setChanged();
        if (!loading) save();
    }

    @Override
    public boolean stillValid(Player player) {
        return !owner.isEmpty();
    }
}
