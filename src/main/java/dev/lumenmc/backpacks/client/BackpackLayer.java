package dev.lumenmc.backpacks.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;

/** Draws the worn backpack. The texture comes from the render state (set by AvatarRendererMixin); null means no backpack. */
public class BackpackLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public static final RenderStateDataKey<Identifier> TEXTURE = RenderStateDataKey.create(() -> "lumenbackpacks texture");
    public static final ModelLayerLocation MODEL = new ModelLayerLocation(Identifier.fromNamespaceAndPath("lumenbackpacks", "backpack"), "main");

    private final BackpackModel model;

    public BackpackLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer, EntityModelSet modelSet) {
        super(renderer);
        this.model = new BackpackModel(modelSet.bakeLayer(MODEL));
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        Identifier texture = state.getData(TEXTURE);
        if (texture == null || state.isInvisible) return;
        poseStack.pushPose();
        // armor on the chest is 1 px thicker, an elytra sits a little further out: keep the backpack outside both
        float out = 0.0F;
        if (!state.chestEquipment.isEmpty()) out += 0.0625F;
        if (state.chestEquipment.has(DataComponents.GLIDER)) out += 0.0625F;
        if (out > 0.0F) poseStack.translate(0.0F, 0.0F, out);
        collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(texture), light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }
}
