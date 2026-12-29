package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.eval.FrameEffects.*;
import com.echovoid.cinematic.core.math.*;
import com.echovoid.cinematic.core.model.*;
import java.util.*;

/** Собирает {@link FrameEffects} для момента времени. Чистая функция: перемотка и запись дают тот же кадр. */
public final class EffectSampler {
    private final Scene scene;
    private final List<Clip> clips;
    private final Map<Clip, Keys> keys = new IdentityHashMap<>();

    public EffectSampler(Scene scene) {
        this.scene = scene;
        this.clips = new ArrayList<>(scene.clips);
        this.clips.sort(Comparator.comparingInt(c -> c.start));
    }

    public FrameEffects sample(double t) {
        FrameEffects f = new FrameEffects();
        for (Clip c : clips) {
            if (c.start > t) break;
            if (c.type == ClipType.FADE) { fade(f, c, t); continue; }
            if (c.type == ClipType.TIME) {
                if (c.activeAt(t) || c.bool("hold")) f.dayTime = Math.round(c.num("from") + (c.num("to") - c.num("from")) * c.progress(t));
                continue;
            }
            if (!c.activeAt(t)) continue;
            double age = t - c.start;
            switch (c.type) {
                case FLASH -> {
                    double a = c.num("intensity") * Math.pow(1 - c.progress(t), 2);
                    if (a > f.flash) { f.flash = Easing.clamp01(a); f.flashColor = c.color("color"); }
                }
                case LETTERBOX -> f.letterbox = Math.max(f.letterbox, c.num("size") * c.envelope(t));
                case BLUR -> f.blur = Math.max(f.blur, c.num("intensity") * c.envelope(t));
                case VIGNETTE -> f.vignette = Math.max(f.vignette, c.num("intensity") * c.envelope(t));
                case COLOR_GRADE -> {
                    double e = c.envelope(t);
                    f.saturation *= mix(1, c.num("saturation"), e);
                    f.contrast *= mix(1, c.num("contrast"), e);
                    tint(f, c.color("tint"), e);
                }
                case EXPOSURE -> {
                    double e = c.envelope(t);
                    f.brightness *= mix(1, c.num("brightness"), e);
                    tint(f, c.color("tint"), e);
                }
                case DISTORT -> {
                    double e = c.envelope(t);
                    if (c.num("intensity") * e >= f.distort) f.distortSkyOnly = c.bool("skyOnly");
                    f.distort = Math.max(f.distort, c.num("intensity") * e);
                    f.chromatic = Math.max(f.chromatic, c.num("chromatic") * e);
                }
                case FOG -> { f.fog = c.envelope(t); f.fogColor = c.color("color"); f.fogNear = c.num("near"); f.fogFar = Math.max(c.num("near") + 0.5, c.num("far")); }
                case WEATHER -> { f.rain = c.num("rain") * c.envelope(t); f.thunder = c.num("thunder") * c.envelope(t); }
                case RIFT -> f.shapes.add(new Shape(ShapeKind.RIFT, c.vec("at", Vec3d.ZERO), c.num("height"), c.num("width"), c.has("yaw") ? (float) c.num("yaw") : Float.NaN,
                    c.color("color"), c.color("core"), c.envelope(t), age, c.id.hashCode()));
                case WAVE -> {
                    double p = Easing.EASE_OUT.apply(c.progress(t));
                    f.shapes.add(new Shape(ShapeKind.WAVE, c.vec("at", Vec3d.ZERO), c.num("radius") * p, c.num("height"), 0, c.color("color"), 0xFFFFFF, 1 - c.progress(t), age, 0));
                }
                case GLOW -> f.shapes.add(new Shape(ShapeKind.GLOW, c.vec("at", Vec3d.ZERO), c.num("size"), 0, 0, c.color("color"), 0xFFFFFF,
                    c.num("intensity") * Math.sin(Math.PI * c.progress(t)), age, 0));
                case BEAM -> {
                    Vec3d from = c.vec("at", Vec3d.ZERO), to = c.vec("to", from);
                    double grow = c.num("grow") <= 0 ? 1 : Easing.clamp01(age / c.num("grow"));
                    f.shapes.add(new Shape(ShapeKind.BEAM, from, c.num("width"), 0, 0, c.color("color"), c.color("core"), c.envelope(t), age, c.id.hashCode(), from.lerp(to, grow), 0, 0));
                }
                case BOLT -> f.shapes.add(new Shape(ShapeKind.BOLT, c.vec("at", Vec3d.ZERO), c.num("width"), c.num("spread"), 0, c.color("color"), c.color("core"),
                    c.envelope(t), age, c.id.hashCode(), c.vec("to", Vec3d.ZERO), 0, 0));
                case SLASH -> {
                    Vec3d from = c.vec("at", Vec3d.ZERO);
                    double p = c.progress(t);
                    f.shapes.add(new Shape(ShapeKind.SLASH, from.lerp(c.vec("to", from), p), c.num("size"), c.num("width"), (float) c.num("yaw"), c.color("color"), c.color("core"),
                        c.envelope(t), p, c.id.hashCode(), from, c.num("sweep"), c.num("roll")));
                }
                case SPHERE -> {
                    double p = Easing.byName(c.str("easing")).apply(c.progress(t));
                    f.shapes.add(new Shape(ShapeKind.SPHERE, c.vec("at", Vec3d.ZERO), c.num("size") + (c.num("sizeTo") - c.num("size")) * p, c.num("fill"), 0,
                        c.color("color"), c.color("core"), c.envelope(t), age, c.id.hashCode()));
                }
                case HAND, ITEM -> {
                    boolean hand = c.type == ClipType.HAND;
                    Keys k = keys.computeIfAbsent(c, x -> new Keys(x.params.get("keys"), hand ? 6 : 7));
                    if (k.isEmpty()) continue;
                    double[] v = k.at(age, c.bool("linear"));
                    double p = c.progress(t);
                    f.props.add(hand ? new Prop(true, c.str("side").equals("left"), true, c.str("item"), c.str("skin"), v, 0, false,
                            mix(c.num("glow"), c.num("glowTo") < 0 ? c.num("glow") : c.num("glowTo"), p))
                        : new Prop(false, false, c.bool("camera"), c.str("item"), "", v, (int) Math.round(mix(c.num("crack"), c.num("crackTo"), p)), c.bool("bright"), 0));
                }
                case DIALOGUE, SUBTITLE, TITLE, IMAGE -> text(f, c, t);
                default -> { }
            }
        }
        return f;
    }

    /** Затемнение «out» держится до следующего перехода: экран не мигнёт игровым кадром между клипами. */
    private static void fade(FrameEffects f, Clip c, double t) {
        double p = Easing.byName(c.str("easing")).apply(c.progress(t));
        f.fadeColor = c.color("color");
        f.fade = switch (c.str("mode")) {
            case "in" -> 1 - p;
            case "hold" -> c.activeAt(t) ? 1 : 0;
            default -> p;
        };
    }

    private void text(FrameEffects f, Clip c, double t) {
        double age = t - c.start;
        switch (c.type) {
            case DIALOGUE -> {
                age -= c.num("delay");
                if (age < 0) return;
                Actor a = scene.actor(c.str("actor"));
                String name = !c.str("name").isEmpty() ? c.str("name") : a != null ? a.displayName() : "";
                int color = !c.has("nameColor") && a != null ? Json.color(a.nameColor, 0x22D3EE) : c.color("nameColor");
                double alpha = Math.min(Easing.clamp01(age / 5), Easing.clamp01((c.end() - t) / 5));
                if (c.str("style").equals("fade")) alpha = Math.min(alpha, Easing.clamp01(age / 15));
                f.texts.add(new Text(TextKind.DIALOGUE, c.str("actor"), name, color, reveal(c.str("text"), c.str("style"), age, c.num("cps")),
                    c.str("text"), "", 0xFFFFFF, alpha, 1, 0, 0, false));
            }
            case SUBTITLE -> f.texts.add(new Text(TextKind.SUBTITLE, "", "", 0, c.str("text"), c.str("text"), "", c.color("color"), c.envelope(t), 1, 0, 0, false));
            case TITLE -> f.texts.add(new Text(TextKind.TITLE, "", "", 0, reveal(c.str("text"), c.str("style"), age, c.num("cps")), c.str("text"),
                c.str("subtitle"), c.color("color"), c.envelope(t), c.num("scale"), c.num("y"), 0, c.str("style").equals("glitch")));
            default -> f.texts.add(new Text(TextKind.IMAGE, "", "", 0, c.str("texture"), c.str("texture"), "", 0xFFFFFF, c.envelope(t),
                c.num("width") * (1 + c.num("zoom") * c.progress(t)), c.num("y"), Math.max(0.05, c.num("aspect")), false));
        }
    }

    /** Часть текста, видимая через age тиков после начала реплики. */
    public static String reveal(String text, String style, double age, double cps) {
        if (!style.equals("typewriter") && !style.equals("words")) return text;
        int n = (int) Math.floor(age / 20.0 * Math.max(1, cps));
        if (n >= text.length()) return text;
        if (style.equals("words")) {
            int space = text.lastIndexOf(' ', n);
            return space < 0 ? "" : text.substring(0, space);
        }
        if (n > 0 && Character.isHighSurrogate(text.charAt(n - 1))) n--; // не режем эмодзи пополам
        return text.substring(0, Math.max(0, n));
    }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }

    private static void tint(FrameEffects f, int rgb, double e) {
        f.tintR *= mix(1, (rgb >> 16 & 255) / 255.0, e);
        f.tintG *= mix(1, (rgb >> 8 & 255) / 255.0, e);
        f.tintB *= mix(1, (rgb & 255) / 255.0, e);
    }
}
