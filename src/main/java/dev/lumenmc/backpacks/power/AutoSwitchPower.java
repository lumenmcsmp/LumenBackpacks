package dev.lumenmc.backpacks.power;

import dev.lumenmc.backpacks.LumenBackpacks;
import dev.lumenmc.backpacks.ModItems;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** AutoSwitch: for now only the item, its slot, its switch and its config section. The logic comes in a later version. */
public final class AutoSwitchPower implements BackpackPower {
    public static final Identifier ID = LumenBackpacks.id("autoswitch");

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean accepts(ItemStack item) {
        return ModItems.isPower(item, ModItems.AUTOSWITCH);
    }

    @Override
    public int tickInterval() {
        return 200;
    }
}
