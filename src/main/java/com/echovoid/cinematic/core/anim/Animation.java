package com.echovoid.cinematic.core.anim;

import com.echovoid.cinematic.core.math.Easing;
import com.echovoid.cinematic.core.model.Json;
import com.google.gson.*;
import java.util.*;

/**
 * Скелетная анимация с ключевыми кадрами. Углы — в градусах, смещения — в пикселях модели (16 = 1 блок).
 * Углы совпадают с моделью Minecraft: X = -90 у руки или ноги — «вперёд», Z > 0 у правой руки — «в сторону».
 * ROOT вращает и сдвигает всё тело: Y > 0 — вверх, Z > 0 — назад, X = 90 — на спину.
 */
public final class Animation {
    public enum Bone {
        ROOT, HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG;
        static Bone byName(String s) {
            try { return valueOf(s.toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
        }
    }

    /** Значения кости: rx, ry, rz, px, py, pz. */
    public record Key(double t, double[] v, Easing ease) {}

    public final double length;
    public final boolean loop;
    /** true — добавляется к текущей позе (эмоции), false — заменяет её. */
    public final boolean additive;
    private final Map<Bone, List<Key>> bones = new EnumMap<>(Bone.class);

    private Animation(double length, boolean loop, boolean additive) {
        this.length = length;
        this.loop = loop;
        this.additive = additive;
    }

    public static Animation parse(JsonObject o) {
        Animation a = new Animation(Math.max(1, Json.num(o, "length", 20)), Json.bool(o, "loop", false), Json.bool(o, "additive", false));
        for (Map.Entry<String, JsonElement> e : Json.obj(o, "bones").entrySet()) {
            Bone bone = Bone.byName(e.getKey());
            if (bone == null || !(e.getValue() instanceof JsonArray frames)) throw new IllegalArgumentException("Неизвестная кость «" + e.getKey() + "»");
            List<Key> keys = new ArrayList<>();
            for (JsonElement f : frames) {
                JsonObject k = f.getAsJsonObject();
                double[] v = new double[6];
                read(k, "rot", v, 0);
                read(k, "pos", v, 3);
                keys.add(new Key(Json.num(k, "t", 0), v, Easing.byName(Json.str(k, "ease", "ease_in_out"))));
            }
            if (keys.isEmpty()) continue;
            keys.sort(Comparator.comparingDouble(Key::t));
            a.bones.put(bone, keys);
        }
        return a;
    }

    private static void read(JsonObject k, String name, double[] out, int at) {
        JsonArray a = Json.arr(k, name);
        for (int i = 0; i < Math.min(3, a.size()); i++) out[at + i] = a.get(i).getAsDouble();
    }

    public Set<Bone> bones() { return bones.keySet(); }

    /** Значения кости в момент time (тиков от начала анимации). */
    public double[] sample(Bone bone, double time) {
        List<Key> keys = bones.get(bone);
        if (keys == null) return null;
        double t = Math.max(0, time);
        t = loop ? t % length : Math.min(t, length);
        Key prev = keys.get(0);
        if (t <= prev.t) return prev.v;
        for (Key k : keys) {
            if (k.t > t) {
                double p = k.ease.apply((t - prev.t) / (k.t - prev.t));
                double[] v = new double[6];
                for (int i = 0; i < 6; i++) v[i] = prev.v[i] + (k.v[i] - prev.v[i]) * p;
                return v;
            }
            prev = k;
        }
        return prev.v;
    }
}
