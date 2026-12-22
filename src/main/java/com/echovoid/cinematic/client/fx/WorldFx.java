package com.echovoid.cinematic.client.fx;

import com.echovoid.cinematic.client.ClientSession;
import com.echovoid.cinematic.core.eval.FrameEffects.Shape;
import com.echovoid.cinematic.core.math.Noise;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/** Объёмные эффекты: Разлом, энергетические волны, вспышки. Геометрия строится на лету, без текстур. */
public final class WorldFx {
    private WorldFx() {}

    public static void render(ClientSession s, Matrix4f view, Camera camera) {
        if (s.fx.shapes.isEmpty()) return;
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        mv.set(view);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Vec3 cam = camera.getPosition();
        for (Shape f : s.fx.shapes) {
            double x = s.origin.x + f.at().x() - cam.x, y = s.origin.y + f.at().y() - cam.y, z = s.origin.z + f.at().z() - cam.z;
            switch (f.kind()) {
                case RIFT -> rift(f, x, y, z, s.time);
                case WAVE -> wave(f, x, y, z);
                case GLOW -> glow(x, y, z, f.size(), f.color(), f.alpha());
            }
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        mv.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void additive() { RenderSystem.blendFunc(770, 1); }
    private static void normal() { RenderSystem.blendFunc(770, 771); }

    private static BufferBuilder begin() { return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR); }

    private static void end(BufferBuilder b) {
        MeshData m = b.build();
        if (m != null) BufferUploader.drawWithShader(m);
    }

    private static void v(BufferBuilder b, double x, double y, double z, int rgb, double a) {
        b.addVertex((float) x, (float) y, (float) z).setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, (int) (Math.max(0, Math.min(1, a)) * 255));
    }

    private static final int SEG = 28;

    private static void rift(Shape f, double x, double y, double z, double time) {
        double open = f.alpha();
        if (open <= 0) return;
        // Вектор «вправо» в плоскости разлома: по углу или лицом к камере.
        double rx, rz;
        if (Float.isNaN(f.yaw())) {
            double d = Math.max(1e-4, Math.hypot(x, z));
            rx = -z / d;
            rz = x / d;
        } else {
            rx = Math.cos(Math.toRadians(f.yaw()));
            rz = Math.sin(Math.toRadians(f.yaw()));
        }
        double height = f.size() * Math.min(1, open * 1.6); // сначала трещина растёт вверх, затем раскрывается
        double[] c = new double[SEG + 1], w = new double[SEG + 1], h = new double[SEG + 1];
        for (int i = 0; i <= SEG; i++) {
            double p = i / (double) SEG, body = Math.pow(Math.sin(Math.PI * p), 0.75);
            h[i] = p * height;
            c[i] = (Noise.at(p * 5, f.seed()) * 0.45 + Noise.at(p * 9 + time * 0.05, f.seed() + 1) * 0.12) * body * f.width() * 0.6;
            w[i] = body * f.width() * 0.5 * open * open * (0.72 + 0.28 * Noise.at(p * 12 + time * 0.08, f.seed() + 2));
        }
        double pulse = 0.85 + 0.15 * Math.sin(time * 0.22);

        additive();
        BufferBuilder b = begin();
        for (int i = 0; i < SEG; i++) for (int side = -1; side <= 1; side += 2) for (int layer = 0; layer < 2; layer++) {
            double spread = (layer == 0 ? 1.1 : 0.32) * f.width() * 0.6, a = (layer == 0 ? 0.35 : 0.9) * open * pulse;
            int col = layer == 0 ? f.color() : f.core();
            double e0 = c[i] + side * w[i], e1 = c[i + 1] + side * w[i + 1];
            v(b, x + rx * e0, y + h[i], z + rz * e0, col, a);
            v(b, x + rx * e1, y + h[i + 1], z + rz * e1, col, a);
            v(b, x + rx * (e1 + side * spread), y + h[i + 1], z + rz * (e1 + side * spread), f.color(), 0);
            v(b, x + rx * (e0 + side * spread), y + h[i], z + rz * (e0 + side * spread), f.color(), 0);
        }
        end(b);

        double near = 1 - Math.min(0.3, 2 / Math.max(1, Math.sqrt(x * x + z * z))); // ореол чуть ближе к камере, чтобы земля не срезала его линией
        glow(x * near, y + height / 2, z * near, f.size() * 0.75, f.color(), 0.4 * open * pulse);

        normal(); // чернота Пустоты внутри, светится только кромка
        RenderSystem.depthMask(true); // с записью глубины искажение неба не разрывает разлом, а фокус камеры ложится на него
        b = begin();
        for (int i = 0; i < SEG; i++) for (int side = -1; side <= 1; side += 2) for (int band = 0; band < 2; band++) {
            double in = band == 0 ? 0 : 0.74, to = band == 0 ? 0.74 : 1;
            int ci = band == 0 ? 0x030108 : 0x140A2E, co = band == 0 ? 0x140A2E : f.core();
            v(b, x + rx * (c[i] + side * w[i] * in), y + h[i], z + rz * (c[i] + side * w[i] * in), ci, 0.98);
            v(b, x + rx * (c[i + 1] + side * w[i + 1] * in), y + h[i + 1], z + rz * (c[i + 1] + side * w[i + 1] * in), ci, 0.98);
            v(b, x + rx * (c[i + 1] + side * w[i + 1] * to), y + h[i + 1], z + rz * (c[i + 1] + side * w[i + 1] * to), co, 0.95 * pulse);
            v(b, x + rx * (c[i] + side * w[i] * to), y + h[i], z + rz * (c[i] + side * w[i] * to), co, 0.95 * pulse);
        }
        end(b);
        RenderSystem.depthMask(false);

        additive(); // разряды, меняющие форму каждые три тика
        b = begin();
        long frame = (long) (time / 3);
        for (int k = 0; k < 6; k++) {
            if (Noise.hash(frame + k * 77L, f.seed()) < -0.2) continue;
            int i = (int) ((Noise.hash(frame * 3 + k, f.seed() + 5) * 0.5 + 0.5) * (SEG - 1));
            double side = k % 2 == 0 ? 1 : -1, px = c[i] + side * w[i], py = h[i];
            for (int step = 0; step < 5; step++) {
                double nx = px + side * (0.18 + 0.12 * Noise.hash(frame + step, k)) * f.width(), ny = py + Noise.hash(frame * 5 + step, k + 9) * 0.35;
                double a = (1 - step / 5.0) * open, t = 0.025;
                v(b, x + rx * px, y + py - t, z + rz * px, f.core(), a);
                v(b, x + rx * px, y + py + t, z + rz * px, 0xFFFFFF, a);
                v(b, x + rx * nx, y + ny + t, z + rz * nx, 0xFFFFFF, a * 0.7);
                v(b, x + rx * nx, y + ny - t, z + rz * nx, f.core(), a * 0.7);
                px = nx;
                py = ny;
            }
        }
        end(b);
    }

    private static void wave(Shape f, double x, double y, double z) {
        double r = f.size(), in = Math.max(0, r - 1.6), a = f.alpha();
        if (r < 0.05) return;
        additive();
        BufferBuilder b = begin();
        int n = 72;
        for (int i = 0; i < n; i++) {
            double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            v(b, x + c0 * in, y, z + s0 * in, f.color(), 0);
            v(b, x + c1 * in, y, z + s1 * in, f.color(), 0);
            v(b, x + c1 * r, y, z + s1 * r, f.color(), a * 0.8);
            v(b, x + c0 * r, y, z + s0 * r, f.color(), a * 0.8);
            v(b, x + c0 * r, y, z + s0 * r, f.color(), a);
            v(b, x + c1 * r, y, z + s1 * r, f.color(), a);
            v(b, x + c1 * r, y + f.width(), z + s1 * r, f.color(), 0);
            v(b, x + c0 * r, y + f.width(), z + s0 * r, f.color(), 0);
        }
        end(b);
    }

    /** Мягкое свечение, всегда обращённое к камере. */
    private static void glow(double x, double y, double z, double size, int color, double alpha) {
        double d = Math.sqrt(x * x + y * y + z * z);
        if (d < 0.1 || alpha <= 0) return;
        double h = Math.max(1e-4, Math.hypot(x, z)), rx = -z / h, rz = x / h; // вправо
        double ux = -x * y / (d * h), uy = h / d, uz = -z * y / (d * h); // вверх
        additive();
        BufferBuilder b = begin();
        int n = 24;
        for (int i = 0; i < n; i += 2) { // четырёхугольник = два соседних сектора
            v(b, x, y, z, color, alpha * 0.7);
            for (int k = 0; k <= 2; k++) {
                double a = (i + k) * 2 * Math.PI / n, c = Math.cos(a) * size, s = Math.sin(a) * size;
                v(b, x + rx * c + ux * s, y + uy * s, z + rz * c + uz * s, color, 0);
            }
        }
        end(b);
    }
}
