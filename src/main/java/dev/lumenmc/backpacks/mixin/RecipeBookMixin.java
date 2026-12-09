package dev.lumenmc.backpacks.mixin;

import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.stats.ServerRecipeBook;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Saved recipe books still list the recipes of the retired power gems ({@code lumenbackpacks:power_*}); vanilla logs an error for every
 * one of them each time the player joins and then drops them. They are dropped here, quietly, before vanilla looks them up.
 */
@Mixin(ServerRecipeBook.class)
public abstract class RecipeBookMixin {
    @ModifyVariable(method = "loadRecipes", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private List<ResourceKey<Recipe<?>>> lumenbackpacks$dropRetired(List<ResourceKey<Recipe<?>>> keys) {
        if (keys.stream().noneMatch(RecipeBookMixin::retired)) return keys;
        return keys.stream().filter(k -> !retired(k)).toList();
    }

    private static boolean retired(ResourceKey<Recipe<?>> key) {
        return key.identifier().getNamespace().equals("lumenbackpacks") && key.identifier().getPath().startsWith("power_");
    }
}
