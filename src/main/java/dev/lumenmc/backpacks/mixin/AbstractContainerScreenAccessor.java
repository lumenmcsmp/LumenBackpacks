package dev.lumenmc.backpacks.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads where the inventory window is (it moves with the recipe book). */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int lumenbackpacks$leftPos();

    @Accessor("imageWidth")
    int lumenbackpacks$imageWidth();

    @Accessor("imageHeight")
    int lumenbackpacks$imageHeight();

    @Accessor("topPos")
    int lumenbackpacks$topPos();

    @Accessor("hoveredSlot")
    net.minecraft.world.inventory.Slot lumenbackpacks$hoveredSlot();
}
