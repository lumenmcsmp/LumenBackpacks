package dev.lumenmc.backpacks.mixin;

import dev.lumenmc.backpacks.BackpackData;
import dev.lumenmc.backpacks.WornBackpack;
import dev.lumenmc.backpacks.client.BackpackLayer;
import dev.lumenmc.backpacks.client.ClientConfig;
import dev.lumenmc.backpacks.client.ClientSkins;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies "this player wears a backpack with this texture" into the render state, where the layer (which only sees the state) reads it. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void lumenbackpacks$extract(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        Identifier texture = null;
        if (entity instanceof Player player && ClientConfig.get().showWornBackpacks) {
            ItemStack worn = WornBackpack.get(player);
            Identifier skin = worn.isEmpty() ? null : BackpackData.skin(worn);
            if (!worn.isEmpty() && !BackpackData.HIDDEN_MARK.equals(skin)) texture = ClientSkins.textureFor(skin);
        }
        state.setData(BackpackLayer.TEXTURE, texture);
    }
}
