package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.BackpackAccess;
import dev.lumenmc.backpacks.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A backpack is a chest item, and a chest item places a chest (taking the backpack and its contents with it). Right clicking a block
 * with one never places anything: the server treats it like right clicking in the air (wear or open). A vanilla client may show the
 * chest for a moment; the server's block update takes it back.
 */
@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    @Inject(method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$noPlace(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (!ModItems.isOurs(context.getItemInHand())) return;
        if (context.getPlayer() instanceof ServerPlayer sp && ModItems.isBackpack(context.getItemInHand())) {
            BackpackAccess.useInHand(sp, context.getHand());
            cir.setReturnValue(InteractionResult.SUCCESS_SERVER);
        } else {
            cir.setReturnValue(context.getLevel().isClientSide() ? InteractionResult.SUCCESS : InteractionResult.FAIL);
        }
    }
}
