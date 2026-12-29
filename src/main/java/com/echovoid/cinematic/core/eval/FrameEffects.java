package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.math.Vec3d;
import java.util.ArrayList;
import java.util.List;

/** Все визуальные эффекты, действующие в данный момент. */
public final class FrameEffects {
    public int fadeColor;
    public double fade;
    public int flashColor;
    public double flash;
    public double letterbox;

    public double blur, vignette, distort, chromatic, saturation = 1, contrast = 1, brightness = 1;
    public double tintR = 1, tintG = 1, tintB = 1;
    public boolean distortSkyOnly;

    public double fog;
    public int fogColor;
    public double fogNear, fogFar;
    /** -1 — эффект не активен. */
    public double rain = -1, thunder = -1;
    public long dayTime = -1;

    public final List<Shape> shapes = new ArrayList<>();
    public final List<Prop> props = new ArrayList<>();

    /** Рука от первого лица или предмет: v = положение, углы и размер. */
    public record Prop(boolean hand, boolean left, boolean camera, String item, String skin, double[] v, int crack, boolean bright, double glow) {}

    public final List<Text> texts = new ArrayList<>();

    public enum ShapeKind { RIFT, WAVE, GLOW, BEAM, BOLT, SLASH, SPHERE }

    /** Объёмный эффект в мире: size — высота разлома / радиус волны / размер вспышки. */
    public record Shape(ShapeKind kind, Vec3d at, double size, double width, float yaw, int color, int core, double alpha, double age, int seed,
                        Vec3d to, double extra, double turn) {
        public Shape(ShapeKind kind, Vec3d at, double size, double width, float yaw, int color, int core, double alpha, double age, int seed) {
            this(kind, at, size, width, yaw, color, core, alpha, age, seed, at, 0, 0);
        }
    }

    public enum TextKind { DIALOGUE, SUBTITLE, TITLE, IMAGE }

    /** visible — часть текста, уже появившаяся на экране. */
    public record Text(TextKind kind, String actor, String name, int nameColor, String visible, String full, String second,
                       int color, double alpha, double scale, double y, double aspect, boolean glitch) {}

    /** Нужен ли проход постобработки: на слабых ПК он выключен, пока эффектов нет. */
    public boolean needsShader() {
        return blur > 0.001 || vignette > 0.001 || distort > 0.001 || chromatic > 0.001 || Math.abs(saturation - 1) > 0.001 || Math.abs(contrast - 1) > 0.001
            || Math.abs(brightness - 1) > 0.001 || tintR < 0.999 || tintG < 0.999 || tintB < 0.999;
    }
}
