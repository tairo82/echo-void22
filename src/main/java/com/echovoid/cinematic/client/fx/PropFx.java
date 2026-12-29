package com.echovoid.cinematic.client.fx;

import com.echovoid.cinematic.client.ClientSession;
import com.echovoid.cinematic.client.render.Skins;
import com.echovoid.cinematic.core.eval.FrameEffects.Prop;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/** Съёмка от первого лица: руки перед камерой и предметы, летающие по ключам. */
public final class PropFx {
    private static final Map<String, ItemStack> STACKS = new HashMap<>();
    private static final Map<String, Optional<ResourceLocation>> GLOW = new HashMap<>();
    private static PlayerModel<Player> model;

    private PropFx() {}

    /** Свои 3D-модели (меч, камертон) крупнее обычных предметов — в руке их уменьшаем, чтобы не закрывали кадр. */
    private static float heldScale(String id) {
        return id.contains("void_blade") || id.contains("tuning_fork") ? 0.62F : 0.85F;
    }

    private static ItemStack stack(String id) {
        return STACKS.computeIfAbsent(id, s -> {
            ResourceLocation r = s.isBlank() ? null : ResourceLocation.tryParse(s);
            return r == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(r));
        });
    }

    /** camera = false: предметы в мире, до полупрозрачного слоя. camera = true: руки и предметы перед камерой, поверх мира. */
    public static void render(ClientSession s, Matrix4f view, Camera camera, boolean front) {
        if (s.fx.props.stream().noneMatch(p -> p.camera() == front)) return;
        Minecraft mc = Minecraft.getInstance();
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.set(view);
        RenderSystem.applyModelViewMatrix();
        if (front) RenderSystem.clear(256, Minecraft.ON_OSX); // руки не проваливаются в блоки
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 cam = camera.getPosition();
        int eye = LevelRenderer.getLightColor(mc.level, BlockPos.containing(cam));
        for (Prop p : s.fx.props) {
            if (p.camera() != front) continue;
            double[] v = p.v();
            PoseStack pose = new PoseStack();
            int light = eye;
            if (front) {
                pose.mulPose(camera.rotation());
                pose.translate(v[0], v[1], -v[2]);
            } else {
                double x = s.origin.x + v[0], y = s.origin.y + v[1], z = s.origin.z + v[2];
                light = brightest(mc, x, y, z);
                pose.translate(x - cam.x, y - cam.y, z - cam.z);
            }
            pose.mulPose(Axis.YP.rotationDegrees((float) v[4]));
            pose.mulPose(Axis.XP.rotationDegrees((float) v[3]));
            pose.mulPose(Axis.ZP.rotationDegrees((float) v[5]));
            if (p.bright()) light = LightTexture.FULL_BRIGHT;
            if (p.hand()) hand(mc, p, pose, buffers, light);
            else {
                float k = (float) v[6];
                if (k <= 0.001F) continue;
                pose.scale(k, k, k);
                mc.getItemRenderer().renderStatic(stack(p.item()), ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
                if (p.crack() > 0) crack(pose, buffers, Math.min(9, p.crack() - 1));
            }
        }
        buffers.endBatch();
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** Блок стоит внутри собственной клетки, где темно: берём самый светлый из соседей. */
    private static int brightest(Minecraft mc, double x, double y, double z) {
        BlockPos at = BlockPos.containing(x, y, z);
        int block = 0, sky = 0;
        for (int i = -1; i < 6; i++) {
            int l = LevelRenderer.getLightColor(mc.level, i < 0 ? at : at.relative(net.minecraft.core.Direction.values()[i]));
            block = Math.max(block, LightTexture.block(l));
            sky = Math.max(sky, LightTexture.sky(l));
        }
        return LightTexture.pack(block, sky);
    }

    private static void hand(Minecraft mc, Prop p, PoseStack pose, MultiBufferSource buffers, int light) {
        if (model == null) model = new PlayerModel<>(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        float side = p.left() ? 1 : -1;
        pose.mulPose(Axis.ZP.rotationDegrees(180)); // модель перевёрнута: её верх — это −Y
        pose.mulPose(Axis.XP.rotationDegrees(-90)); // рука модели висит вниз, а нам нужна вытянутая вперёд
        pose.translate(-side / 16F, -9 / 16F, 0);    // начало координат — в кулаке
        ResourceLocation skin = Skins.resolve(p.skin());
        ModelPart arm = p.left() ? model.leftArm : model.rightArm, sleeve = p.left() ? model.leftSleeve : model.rightSleeve;
        for (ModelPart part : new ModelPart[] {arm, sleeve}) {
            part.setPos(0, 0, 0);
            part.setRotation(0, 0, 0);
            part.visible = true;
            part.render(pose, buffers.getBuffer(RenderType.entityTranslucent(skin)), light, OverlayTexture.NO_OVERLAY);
        }
        if (p.glow() > 0.01) glow(mc, skin).ifPresent(g -> {
            int c = (int) (255 * Math.min(1, p.glow()));
            arm.render(pose, buffers.getBuffer(RenderType.eyes(g)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFF000000 | c << 16 | c << 8 | c);
        });
        if (p.item().isBlank()) return;
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate(side / -16F, 0.125F, -0.625F);
        float held = heldScale(p.item());
        pose.scale(held, held, held);
        ItemDisplayContext ctx = p.left() ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        ItemStack st = stack(p.item());
        mc.getItemRenderer().render(st, ctx, p.left(), pose, buffers, light, OverlayTexture.NO_OVERLAY, mc.getItemRenderer().getModel(st, mc.level, null, 0));
    }

    private static Optional<ResourceLocation> glow(Minecraft mc, ResourceLocation skin) {
        return GLOW.computeIfAbsent(skin.toString(), k -> {
            ResourceLocation g = skin.withPath(q -> q.replace(".png", "_glow.png"));
            return mc.getResourceManager().getResource(g).isPresent() ? Optional.of(g) : Optional.empty();
        });
    }

    /** Трещины поверх куба, как при ломании блока. */
    private static void crack(PoseStack pose, MultiBufferSource buffers, int stage) {
        VertexConsumer b = buffers.getBuffer(RenderType.crumbling(ResourceLocation.withDefaultNamespace("textures/block/destroy_stage_" + stage + ".png")));
        for (int f = 0; f < 6; f++) {
            pose.pushPose();
            if (f < 4) pose.mulPose(Axis.YP.rotationDegrees(90 * f)); else pose.mulPose(Axis.XP.rotationDegrees(f == 4 ? 90 : -90));
            PoseStack.Pose q = pose.last();
            float r = 0.502F;
            float[][] c = {{-r, -r, 0, 1}, {r, -r, 1, 1}, {r, r, 1, 0}, {-r, r, 0, 0}};
            for (float[] k : c) b.addVertex(q, k[0], k[1], r).setColor(-1).setUv(k[2], k[3]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(q, 0, 0, 1);
            pose.popPose();
        }
    }
}
