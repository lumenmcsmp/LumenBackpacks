package dev.lumenmc.backpacks.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Applies the attributes of a just swapped item right away, so mining speed and damage are right on this very action. */
@Mixin(LivingEntity.class)
public interface LivingEntityInvoker {
    @Invoker("detectEquipmentUpdates")
    void lumenbackpacks$detectEquipmentUpdates();
}
