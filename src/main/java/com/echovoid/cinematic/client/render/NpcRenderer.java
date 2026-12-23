package com.echovoid.cinematic.client.render;

import com.echovoid.cinematic.core.anim.Animation;
import com.echovoid.cinematic.entity.CinematicNpc;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;

public final class NpcRenderer extends LivingEntityRenderer<CinematicNpc, PlayerModel<CinematicNpc>> {
    private final NpcModel wide;
    private final NpcModel slim;

    public NpcRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new NpcModel(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        wide = (NpcModel) model;
        slim = new NpcModel(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new ItemInHandLayer<>(this, ctx.getItemInHandRenderer()));
        addLayer(new CostumeLayer(this));
    }

    @Override public void render(CinematicNpc npc, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        model = npc.slim() ? slim : wide;
        super.render(npc, yaw, partial, pose, buffers, light);
    }

    /** Скрытый актёр (vanish) не рисуется целиком, вместе с предметами в руках. */
    @Override public boolean shouldRender(CinematicNpc npc, Frustum frustum, double x, double y, double z) {
        return !npc.isInvisible() && super.shouldRender(npc, frustum, x, y, z);
    }

    @Override public ResourceLocation getTextureLocation(CinematicNpc npc) { return Skins.resolve(npc.skin()); }
    @Override protected void scale(CinematicNpc npc, PoseStack pose, float partial) { pose.scale(0.9375F, 0.9375F, 0.9375F); }
    @Override protected boolean shouldShowName(CinematicNpc npc) { return npc.isCustomNameVisible() && super.shouldShowName(npc); }

    @Override protected void setupRotations(CinematicNpc npc, PoseStack pose, float bob, float bodyYaw, float partial, float scale) {
        super.setupRotations(npc, pose, bob, bodyYaw, partial, scale);
        Animation a = Animations.get(npc.animation());
        if (a == null) return;
        double[] v = a.sample(Animation.Bone.ROOT, npc.animationTime(partial));
        if (v == null) return;
        float w = (float) Math.min(1, npc.animationAge(partial) / 4);
        pose.translate(v[3] / 16 * w, v[4] / 16 * w, v[5] / 16 * w);
        pose.mulPose(Axis.XP.rotationDegrees((float) v[0] * w));
        pose.mulPose(Axis.YP.rotationDegrees((float) v[1] * w));
        pose.mulPose(Axis.ZP.rotationDegrees((float) v[2] * w));
    }
}
