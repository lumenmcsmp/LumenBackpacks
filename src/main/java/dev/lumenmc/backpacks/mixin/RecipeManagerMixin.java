package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.ModItems;
import java.util.Optional;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Our items are vanilla items (a chest, a heart of the sea...) that every vanilla recipe would happily accept: a backpack in a hopper
 * recipe would destroy its contents. No recipe matches while one of our items is in the input (our own recipes use plain items).
 */
@Mixin(RecipeManager.class)
public abstract class RecipeManagerMixin {
    @Inject(method = "getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;",
            at = @At("HEAD"), cancellable = true)
    private <I extends RecipeInput, T extends Recipe<I>> void lumenbackpacks$guard(RecipeType<T> type, I input, Level level,
            CallbackInfoReturnable<Optional<RecipeHolder<T>>> cir) {
        if (hasOurs(input)) cir.setReturnValue(Optional.empty());
    }

    @Inject(method = "getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;",
            at = @At("HEAD"), cancellable = true)
    private <I extends RecipeInput, T extends Recipe<I>> void lumenbackpacks$guardHinted(RecipeType<T> type, I input, Level level,
            RecipeHolder<T> hint, CallbackInfoReturnable<Optional<RecipeHolder<T>>> cir) {
        if (hasOurs(input)) cir.setReturnValue(Optional.empty());
    }

    private static boolean hasOurs(RecipeInput input) {
        for (int i = 0; i < input.size(); i++) if (ModItems.isOurs(input.getItem(i))) return true;
        return false;
    }
}
