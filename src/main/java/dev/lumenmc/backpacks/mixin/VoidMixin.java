package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.Pickups;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Void: an item on the ground that this player could pick up right now, and whose type is on their Void list, is discarded instead of
 * being picked up. Only a real pickup (delay over, not reserved for someone else) and only the picker's own list. Nothing is kept.
 */
@Mixin(ItemEntity.class)
public abstract class VoidMixin {
    @Shadow
    private int pickupDelay;
    @Shadow
    private UUID target;

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void lumenbackpacks$void(Player player, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (!(player instanceof ServerPlayer sp) || self.level().isClientSide() || pickupDelay != 0) return;
        if (target != null && !target.equals(player.getUUID())) return;
        // what ANOTHER player threw (a gift, a trade, their death drops) is never destroyed on their behalf: it is picked up as usual
        if (self.getOwner() instanceof Player thrower && !thrower.getUUID().equals(player.getUUID())) return;
        ItemStack stack = self.getItem();
        if (!Pickups.wouldVoid(sp, stack)) return;
        Pickups.voided(sp, stack);
        self.discard();
        ci.cancel();
    }
}
