package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.api.Backpacks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Taking back what an allay holds ignores a refused add and would void a second backpack: the allay keeps it instead. */
@Mixin(Allay.class)
public abstract class AllayMixin {
    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$onlyOne(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        ItemStack carried = ((Allay) (Object) this).getItemInHand(InteractionHand.MAIN_HAND);
        if (hand == InteractionHand.MAIN_HAND && player.getItemInHand(hand).isEmpty() && player instanceof ServerPlayer sp
                && !Backpacks.mayAcquire(sp, carried)) {
            Backpacks.refused(sp);
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
