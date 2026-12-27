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
                case BEAM -> beam(f, x, y, z, s.time);
                case BOLT -> bolt(f, x, y, z);
                case SLASH -> slash(f, x, y, z);
                case SPHERE -> sphere(f, x, y, z, s.time);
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

    /** Лента от точки к точке, развёрнутая к камере: ядро плотное, края прозрачные. */
    private static void ribbon(BufferBuilder b, double[] p, double[] q, double w0, double w1, int edge, int mid, double a0, double a1) {
        double dx = q[0] - p[0], dy = q[1] - p[1], dz = q[2] - p[2];
        double mx = (p[0] + q[0]) / 2, my = (p[1] + q[1]) / 2, mz = (p[2] + q[2]) / 2;
        double nx = dy * mz - dz * my, ny = dz * mx - dx * mz, nz = dx * my - dy * mx, n = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (n < 1e-6) return;
        nx /= n; ny /= n; nz /= n;
        for (int side = -1; side <= 1; side += 2) {
            v(b, p[0], p[1], p[2], mid, a0);
            v(b, q[0], q[1], q[2], mid, a1);
            v(b, q[0] + nx * w1 * side, q[1] + ny * w1 * side, q[2] + nz * w1 * side, edge, 0);
            v(b, p[0] + nx * w0 * side, p[1] + ny * w0 * side, p[2] + nz * w0 * side, edge, 0);
        }
    }

    private static void beam(Shape f, double x, double y, double z, double time) {
        double dx = f.to().x() - f.at().x(), dy = f.to().y() - f.at().y(), dz = f.to().z() - f.at().z();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz), a = f.alpha();
        if (len < 0.05 || a <= 0) return;
        additive();
        BufferBuilder b = begin();
        int n = Math.max(4, (int) Math.min(64, len * 1.5));
        for (int layer = 0; layer < 3; layer++) {
            double w = f.size() * (layer == 0 ? 2.2 : layer == 1 ? 1 : 0.42), al = (layer == 0 ? 0.35 : layer == 1 ? 0.8 : 1) * a;
            int mid = layer == 2 ? f.core() : f.color();
            for (int i = 0; i < n; i++) {
                double u = i / (double) n, k = (i + 1) / (double) n;
                double wu = w * (0.85 + 0.25 * Noise.at(u * len * 0.6 - time * 0.55, f.seed() + layer)), wk = w * (0.85 + 0.25 * Noise.at(k * len * 0.6 - time * 0.55, f.seed() + layer));
                ribbon(b, new double[] {x + dx * u, y + dy * u, z + dz * u}, new double[] {x + dx * k, y + dy * k, z + dz * k}, wu, wk, f.color(), mid, al, al);
            }
        }
        // Спирали энергии вокруг луча
        double h = Math.max(1e-4, Math.hypot(dx, dz)), ax = -dz / h, az = dx / h;
        double bx = -dy * dx / (len * h), by = h / len, bz = -dy * dz / (len * h);
        for (int s = 0; s < 3; s++) {
            double[] prev = null;
            for (int i = 0; i <= n; i++) {
                double u = i / (double) n, ang = u * len * 0.9 - time * 0.7 + s * 2.094, r = f.size() * (1.05 + 0.25 * Math.sin(u * 9 + s));
                double c = Math.cos(ang) * r, d = Math.sin(ang) * r;
                double[] q = {x + dx * u + ax * c + bx * d, y + dy * u + by * d, z + dz * u + az * c + bz * d};
                if (prev != null) ribbon(b, prev, q, f.size() * 0.13, f.size() * 0.13, f.color(), f.core(), a * 0.75, a * 0.75);
                prev = q;
            }
        }
        end(b);
        glow(x, y, z, f.size() * 3.2, f.color(), a * 0.9);
        glow(x + dx, y + dy, z + dz, f.size() * 3.2, f.color(), a * 0.9);
    }

    private static void bolt(Shape f, double x, double y, double z) {
        double dx = f.to().x() - f.at().x(), dy = f.to().y() - f.at().y(), dz = f.to().z() - f.at().z();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz), a = f.alpha();
        if (len < 0.05 || a <= 0) return;
        long frame = (long) (f.age() / 2);
        int n = (int) Math.max(5, Math.min(26, len * 0.9));
        additive();
        BufferBuilder b = begin();
        for (int branch = 0; branch < 4; branch++) {
            int seed = f.seed() + branch * 131, from = branch == 0 ? 0 : (int) ((Noise.hash(frame + branch * 7L, seed) * 0.5 + 0.5) * n * 0.7), count = branch == 0 ? n : n / 3;
            double k = branch == 0 ? 1 : 0.45, ox = 0, oy = 0, oz = 0;
            double[] prev = null;
            for (int i = 0; i <= count; i++) {
                double u = Math.min(1, (from + i) / (double) n), env = branch == 0 ? Math.sin(Math.PI * u) : 1, amp = len * f.width();
                double jx, jy, jz;
                if (branch == 0) {
                    jx = Noise.hash(frame * 31 + i, seed) * amp * env; jy = Noise.hash(frame * 31 + i, seed + 1) * amp * env * 0.5; jz = Noise.hash(frame * 31 + i, seed + 2) * amp * env;
                } else {
                    int m = f.seed();
                    if (i == 0) { double e = Math.sin(Math.PI * u); ox = Noise.hash(frame * 31 + from, m) * amp * e; oy = Noise.hash(frame * 31 + from, m + 1) * amp * e * 0.5; oz = Noise.hash(frame * 31 + from, m + 2) * amp * e; }
                    else { ox += Noise.hash(frame * 17 + i, seed) * amp * 0.5; oy += Noise.hash(frame * 17 + i, seed + 1) * amp * 0.3; oz += Noise.hash(frame * 17 + i, seed + 2) * amp * 0.5; }
                    jx = ox; jy = oy; jz = oz;
                }
                double[] q = {x + dx * u + jx, y + dy * u + jy, z + dz * u + jz};
                if (prev != null) {
                    ribbon(b, prev, q, f.size() * 4 * k, f.size() * 4 * k, f.color(), f.color(), a * 0.55 * k, a * 0.55 * k);
                    ribbon(b, prev, q, f.size() * k, f.size() * k, f.color(), f.core(), a, a);
                }
                prev = q;
            }
        }
        end(b);
    }

    /** Серп за клинком: голова дуги яркая, хвост гаснет. */
    private static void slash(Shape f, double x, double y, double z) {
        double p = f.age(), a = f.alpha(), sweep = f.extra(), yaw = Math.toRadians(f.yaw()), roll = Math.toRadians(f.turn());
        if (a <= 0) return;
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), sx = Math.cos(yaw) * Math.cos(roll), sy = Math.sin(roll), sz = Math.sin(yaw) * Math.cos(roll);
        boolean flying = !f.to().equals(f.at());
        double head = flying ? 1 : Math.min(1, p * 1.7), tail = flying ? 0 : Math.max(0, p * 1.7 - 0.75);
        int n = 26;
        additive();
        BufferBuilder b = begin();
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < n; i++) {
            double[][] o = new double[2][], e = new double[2][];
            double[] al = new double[2];
            for (int k = 0; k < 2; k++) {
                double u = (i + k) / (double) n, w = tail + (head - tail) * u, ang = Math.toRadians((w - 0.5) * sweep);
                double body = flying ? Math.sin(Math.PI * u) : Math.pow(u, 1.4) * Math.min(1, (1 - u) * 9 + 0.35), c = Math.cos(ang), s = Math.sin(ang);
                double outer = f.size(), in = f.size() - f.width() * body * (pass == 0 ? 1 : 0.3);
                e[k] = new double[] {x + (fx * c + sx * s) * outer, y + sy * s * outer, z + (fz * c + sz * s) * outer};
                o[k] = new double[] {x + (fx * c + sx * s) * in, y + sy * s * in, z + (fz * c + sz * s) * in};
                al[k] = a * body * (pass == 0 ? 0.8 : 1);
            }
            int col = pass == 0 ? f.color() : f.core();
            v(b, e[0][0], e[0][1], e[0][2], col, al[0]);
            v(b, e[1][0], e[1][1], e[1][2], col, al[1]);
            v(b, o[1][0], o[1][1], o[1][2], f.color(), 0);
            v(b, o[0][0], o[0][1], o[0][2], f.color(), 0);
        }
        end(b);
    }

    /** Оболочка с ярким краем: видна и снаружи, и изнутри. */
    private static void sphere(Shape f, double x, double y, double z, double time) {
        double r = f.size(), a = f.alpha(), dist = Math.sqrt(x * x + y * y + z * z);
        if (r < 0.02 || a <= 0) return;
        boolean inside = dist < r;
        int rows = 18, cols = 36;
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 0) { if (f.width() <= 0) continue; normal(); } else additive();
            BufferBuilder b = begin();
            for (int i = 0; i < rows; i++) for (int j = 0; j < cols; j++) for (int k = 0; k < 4; k++) {
                int ii = i + (k == 1 || k == 2 ? 1 : 0), jj = j + (k >= 2 ? 1 : 0);
                double th = Math.PI * ii / rows - Math.PI / 2, ph = 2 * Math.PI * (jj % cols) / cols, nx = Math.cos(th) * Math.cos(ph), ny = Math.sin(th), nz = Math.cos(th) * Math.sin(ph);
                double px = x + nx * r, py = y + ny * r, pz = z + nz * r;
                if (pass == 0) { v(b, px, py, pz, f.core(), a * f.width()); continue; }
                double l = Math.max(1e-4, Math.sqrt(px * px + py * py + pz * pz)), facing = Math.abs((px * nx + py * ny + pz * nz) / l);
                double grain = 0.75 + 0.5 * Noise.at(jj % cols * 0.9 + time * 0.07, f.seed() + ii);
                v(b, px, py, pz, f.color(), a * (inside ? 0.16 * grain : (0.12 + 0.88 * Math.pow(1 - facing, 2.2)) * grain));
            }
            end(b);
        }
        if (!inside) glow(x, y, z, r * 1.9, f.color(), a * 0.55);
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
