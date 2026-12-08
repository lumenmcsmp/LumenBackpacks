package dev.lumenmc.backpacks.mixin;

import java.util.UUID;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads who an item entity is reserved for (vanilla keeps it private), so the magnet never pulls items another player may pick up. */
@Mixin(ItemEntity.class)
public interface ItemEntityAccessor {
    @Accessor("target")
    UUID lumenbackpacks$target();
}
