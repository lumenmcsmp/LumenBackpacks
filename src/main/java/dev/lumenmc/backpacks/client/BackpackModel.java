package dev.lumenmc.backpacks.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;

/**
 * The backpack on the back: a body (8x10x4), a flap, a front pocket and two side pockets. It is built on the player model's body part,
 * so it follows sneaking and leaning like the cape does. Texture 64x64; see art/make_textures.py for the unwrap layout.
 */
public class BackpackModel extends PlayerModel {
    public BackpackModel(ModelPart root) {
        super(root, false);
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
        PartDefinition root = mesh.getRoot().clearRecursively();
        PartDefinition body = root.getChild("body");
        CubeListBuilder cubes = CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.0F, 1.0F, 2.0F, 8.0F, 10.0F, 4.0F)       // main bag
                .texOffs(0, 16).addBox(-4.0F, 0.0F, 2.0F, 8.0F, 3.0F, 5.0F)       // flap
                .texOffs(0, 26).addBox(-3.0F, 5.0F, 6.0F, 6.0F, 4.0F, 2.0F)       // front pocket
                .texOffs(0, 34).addBox(-6.0F, 5.0F, 3.0F, 2.0F, 5.0F, 3.0F)       // side pocket (left)
                .texOffs(0, 34).mirror().addBox(4.0F, 5.0F, 3.0F, 2.0F, 5.0F, 3.0F); // side pocket (right)
        body.addOrReplaceChild("pack", cubes, PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }
}
