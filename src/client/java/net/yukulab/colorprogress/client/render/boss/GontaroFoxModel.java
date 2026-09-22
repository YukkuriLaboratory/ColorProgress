package net.yukulab.colorprogress.client.render.boss;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;

/** Static fox geometry exported from Blockbench 5.1.6, using its original 112x40 UVs. */
public class GontaroFoxModel<T extends EntityRenderState> extends EntityModel<T> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
            Identifier.fromNamespaceAndPath("colorprogress", "gontaro"), "main");

    public static final ModelLayerLocation ARMOR_LAYER_LOCATION = new ModelLayerLocation(
            Identifier.fromNamespaceAndPath("colorprogress", "gontaro"), "armor");

    public GontaroFoxModel(ModelPart root) {
        super(root);
    }

    public static LayerDefinition createBodyLayer() {
        return createBodyLayer(CubeDeformation.NONE);
    }

    public static LayerDefinition createArmorLayer() {
        return createBodyLayer(new CubeDeformation(0.5F));
    }

    private static LayerDefinition createBodyLayer(CubeDeformation deformation) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition fox = mesh.getRoot().addOrReplaceChild("fox", CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 1.0F));

        PartDefinition face = fox.addOrReplaceChild("face", CubeListBuilder.create().texOffs(0, 0).addBox(-10.5F, -3.55F, 3.25F, 5.0F, 6.0F, 5.0F, deformation), PartPose.offset(8.0F, -11.0F, -9.0F));
        face.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(20, 0).addBox(-1.5F, -1.025F, -4.0F, 3.0F, 2.0F, 5.0F, deformation), PartPose.offsetAndRotation(-8.0F, 0.975F, 4.75F, 0.4363F, 0.0F, 0.0F));
        face.addOrReplaceChild("ear", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, 0.45F, -1.8F, 1.0F, 3.0F, 1.0F, deformation)
                .texOffs(16, 0).addBox(5.5F, 0.45F, -1.8F, 1.0F, 3.0F, 1.0F, deformation)
                .texOffs(36, 0).addBox(0.5F, -1.55F, -1.8F, 2.0F, 6.0F, 1.0F, deformation)
                .texOffs(42, 0).addBox(3.5F, -1.55F, -1.8F, 2.0F, 6.0F, 1.0F, deformation), PartPose.offset(-11.0F, -6.0F, 10.05F));

        PartDefinition body = fox.addOrReplaceChild("body", CubeListBuilder.create().texOffs(48, 18).addBox(-6.5F, 7.0F, -4.0F, 4.0F, 1.0F, 2.0F, deformation)
                .texOffs(19, 17).addBox(-8.5F, 7.0F, -2.0F, 2.0F, 1.0F, 4.0F, deformation)
                .texOffs(33, 17).addBox(-2.5F, 7.0F, -2.0F, 2.0F, 1.0F, 4.0F, deformation), PartPose.offset(4.5F, -8.0F, -4.0F));
        body.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(32, 7).addBox(-1.5F, -4.0F, 0.0F, 2.0F, 5.0F, 5.0F, deformation), PartPose.offsetAndRotation(-0.9F, 6.25F, 0.0F, -0.1298F, 0.017F, 0.1298F));
        body.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(18, 7).addBox(-0.5F, -4.0F, 0.0F, 2.0F, 5.0F, 5.0F, deformation), PartPose.offsetAndRotation(-8.1F, 6.25F, 0.0F, -0.1298F, -0.017F, -0.1298F));
        body.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(54, 10).addBox(1.25F, -6.0F, -1.0F, 2.0F, 6.0F, 2.0F, deformation), PartPose.offsetAndRotation(-5.85F, 7.25F, -2.0F, -0.2608F, 0.0226F, 0.0843F));
        body.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(46, 10).addBox(-3.25F, -6.0F, -1.0F, 2.0F, 6.0F, 2.0F, deformation), PartPose.offsetAndRotation(-3.15F, 7.25F, -2.0F, -0.2608F, -0.0226F, -0.0843F));
        body.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(0, 11).addBox(-2.5F, 2.0F, -2.5F, 5.0F, 8.0F, 4.0F, deformation), PartPose.offsetAndRotation(-4.5F, -1.75F, 0.0F, 0.5236F, 0.0F, 0.0F));

        PartDefinition tail = fox.addOrReplaceChild("tail", CubeListBuilder.create(), PartPose.offset(0.0F, -1.75F, 2.0F));
        tail.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(0, 23).addBox(-2.0F, -15.0F, 0.0F, 5.0F, 12.0F, 5.0F, deformation), PartPose.offsetAndRotation(-0.5F, 2.75F, -1.0F, -0.3491F, 0.0F, 0.0F));
        return LayerDefinition.create(mesh, 112, 40);
    }
}
