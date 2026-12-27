package com.echovoid.cinematic.client.render;

import com.echovoid.cinematic.entity.CinematicNpc;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Дополнения к скину NPC, которые включаются наличием файлов рядом с ним:
 * name_glow.png — светящиеся в темноте глаза и знаки, name_armor.png — корона, наплечники и плащ,
 * name_crown.png — только корона, name_halo.png — нимб над головой (к ним есть пары _glow).
 */
final class CostumeLayer extends RenderLayer<CinematicNpc, PlayerModel<CinematicNpc>> {
    private static final Map<ResourceLocation, Optional<ResourceLocation>> FOUND = new HashMap<>();
    private final ModelPart head;
    private final ModelPart body;
    private final ModelPart cloak;
    private final ModelPart halo;
    private final ModelPart[] wings = new ModelPart[2];

    CostumeLayer(RenderLayerParent<CinematicNpc, PlayerModel<CinematicNpc>> parent) {
        super(parent);
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        CubeListBuilder crown = CubeListBuilder.create().texOffs(0, 0).addBox(-4.75F, -8.9F, -4.75F, 9.5F, 2, 9.5F);
        int[][] spikes = {{-5, 7}, {-2, 5}, {1, 5}, {4, 7}};
        for (int[] s : spikes) crown.texOffs(40, 0).addBox(s[0], -8.5F - s[1], -5, 1, s[1], 1);
        for (int s : new int[] {-5, 4}) crown.texOffs(40, 0).addBox(s, -18.5F, -1, 1, 10, 2).texOffs(40, 0).addBox(s, -14.5F, 3.5F, 1, 6, 1);
        root.addOrReplaceChild("head", crown, PartPose.ZERO);
        root.addOrReplaceChild("body", CubeListBuilder.create()
            .texOffs(0, 14).addBox(-9.5F, -2.2F, -3.5F, 5.5F, 3, 7).texOffs(0, 14).mirror().addBox(4, -2.2F, -3.5F, 5.5F, 3, 7)
            .texOffs(40, 0).addBox(-9.8F, -6.2F, -0.5F, 1, 5, 1).texOffs(40, 0).addBox(8.8F, -6.2F, -0.5F, 1, 5, 1)
            .texOffs(0, 26).addBox(-4.5F, 1, -3.1F, 9, 7, 1), PartPose.ZERO);
        root.addOrReplaceChild("cloak", CubeListBuilder.create().texOffs(28, 20).addBox(-8, 0, 0, 16, 24, 1), PartPose.ZERO);
        PartDefinition ring = root.addOrReplaceChild("halo", CubeListBuilder.create(), PartPose.ZERO);
        for (int i = 0; i < 16; i++)
            ring.addOrReplaceChild("s" + i, CubeListBuilder.create().texOffs(0, 0).addBox(-1.15F, -0.4F, 4.9F, 2.3F, 0.8F, 0.9F),
                PartPose.offsetAndRotation(0, -11.5F, 0, 0, (float) (i * Math.PI / 8), 0));
        ModelPart baked = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        head = baked.getChild("head");
        body = baked.getChild("body");
        cloak = baked.getChild("cloak");
        halo = baked.getChild("halo");
    }

    private void wings(PoseStack pose, MultiBufferSource buffers, RenderType type, int light, float age) {
        var out = buffers.getBuffer(type);
        for (int i = 0; i < 2; i++) {
            if (wings[i] == null) {
                MeshDefinition mesh = new MeshDefinition();
                CubeListBuilder wing = CubeListBuilder.create().texOffs(0, 0);
                if (i == 1) wing = wing.mirror();
                mesh.getRoot().addOrReplaceChild("wing", wing.addBox(i == 0 ? 0 : -30, -16, 0, 30, 32, 0.01F), PartPose.ZERO);
                wings[i] = LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("wing");
            }
            int side = i == 0 ? 1 : -1;
            pose.pushPose();
            body.translateAndRotate(pose);
            pose.translate(side * 1.5F / 16, 3F / 16, 2.3F / 16);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-side * (24 + 13 * (float) Math.sin(age * 0.16F))));
            pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-side * (10 + 6 * (float) Math.sin(age * 0.16F + 0.7F))));
            wings[i].render(pose, out, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    private static ResourceLocation extra(ResourceLocation skin, String suffix) {
        ResourceLocation id = skin.withPath(p -> p.endsWith(".png") ? p.substring(0, p.length() - 4) + suffix + ".png" : p + suffix);
        return FOUND.computeIfAbsent(id, k -> Minecraft.getInstance().getResourceManager().getResource(k).isPresent() ? Optional.of(k) : Optional.empty()).orElse(null);
    }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, CinematicNpc npc, float limb, float limbAmount, float partial, float age, float yaw, float pitch) {
        PlayerModel<CinematicNpc> m = getParentModel();
        ResourceLocation skin = Skins.resolve(npc.skin());
        ResourceLocation armor = extra(skin, "_armor");
        if (armor != null) {
            head.copyFrom(m.head);
            body.copyFrom(m.body);
            cloak.copyFrom(m.body);
            parts(pose, buffers, RenderType.entityCutoutNoCull(armor), light, age);
            ResourceLocation lit = extra(skin, "_armor_glow");
            if (lit != null) parts(pose, buffers, RenderType.eyes(lit), 15728640, age);
        }
        onHead(head, extra(skin, "_crown"), extra(skin, "_crown_glow"), m, pose, buffers, light);
        onHead(halo, extra(skin, "_halo"), extra(skin, "_halo_glow"), m, pose, buffers, light);
        ResourceLocation wing = extra(skin, "_wings");
        if (wing != null) {
            body.copyFrom(m.body);
            wings(pose, buffers, RenderType.entityCutoutNoCull(wing), light, age);
            ResourceLocation lit = extra(skin, "_wings_glow");
            if (lit != null) wings(pose, buffers, RenderType.eyes(lit), 15728640, age);
        }
        ResourceLocation glow = extra(skin, "_glow");
        if (glow != null) m.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(glow)), 15728640, OverlayTexture.NO_OVERLAY);
    }

    private static void onHead(ModelPart part, ResourceLocation base, ResourceLocation lit, PlayerModel<CinematicNpc> m, PoseStack pose, MultiBufferSource buffers, int light) {
        if (base == null) return;
        part.copyFrom(m.head);
        part.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(base)), light, OverlayTexture.NO_OVERLAY);
        if (lit != null) part.render(pose, buffers.getBuffer(RenderType.eyes(lit)), 15728640, OverlayTexture.NO_OVERLAY);
    }

    private void parts(PoseStack pose, MultiBufferSource buffers, RenderType type, int light, float age) {
        var out = buffers.getBuffer(type);
        head.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        body.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        pose.pushPose();
        body.translateAndRotate(pose);
        pose.translate(0, 0, 2.4F / 16);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(7 + 3 * (float) Math.sin(age * 0.06F)));
        cloak.loadPose(PartPose.ZERO);
        cloak.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
