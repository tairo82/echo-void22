package com.echovoid.cinematic.client.fx;

import com.echovoid.cinematic.*;
import com.echovoid.cinematic.client.ClientSession;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;

/** Один полноэкранный проход для размытия, глубины резкости, виньетки, цвета и искажений. */
public final class PostFx {
    private static PostChain chain;
    private static int width, height;
    private static boolean broken;

    private PostFx() {}

    public static void invalidate() {
        broken = false;
        if (chain != null) chain.close();
        chain = null;
    }

    public static void render(ClientSession s) {
        boolean dof = s.pose != null && s.pose.dof() > 0.001;
        if (broken || !Config.POST_SHADERS.get() || !dof && !s.fx.needsShader()) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        try {
            if (chain == null) {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), main, EchoCinematic.id("shaders/post/cinematic.json"));
                width = 0;
            }
        } catch (Exception e) { // сцена важнее эффектов: продолжаем без них
            broken = true;
            EchoCinematic.LOG.error("Шейдер сцен недоступен, эффекты кадра отключены", e);
            return;
        }
        if (main.width != width || main.height != height) {
            width = main.width;
            height = main.height;
            chain.resize(width, height);
        }
        chain.setUniform("Clock", (float) (s.time / 20));
        chain.setUniform("Blur", (float) s.fx.blur);
        chain.setUniform("Dof", dof ? s.pose.dof() : 0);
        chain.setUniform("Focus", dof ? s.pose.focus() : 8);
        chain.setUniform("Far", mc.gameRenderer.getDepthFar());
        chain.setUniform("Vignette", (float) s.fx.vignette);
        chain.setUniform("Saturation", (float) s.fx.saturation);
        chain.setUniform("Contrast", (float) s.fx.contrast);
        chain.setUniform("Brightness", (float) s.fx.brightness);
        chain.setUniform("TintR", (float) s.fx.tintR);
        chain.setUniform("TintG", (float) s.fx.tintG);
        chain.setUniform("TintB", (float) s.fx.tintB);
        chain.setUniform("Distort", (float) s.fx.distort);
        chain.setUniform("Chromatic", (float) s.fx.chromatic);
        chain.setUniform("SkyOnly", s.fx.distortSkyOnly ? 1 : 0);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.resetTextureMatrix();
        chain.process(0);
        main.bindWrite(true);
        RenderSystem.enableDepthTest();
    }
}
