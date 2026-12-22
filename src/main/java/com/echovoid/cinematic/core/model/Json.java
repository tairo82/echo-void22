package com.echovoid.cinematic.core.model;

import com.echovoid.cinematic.core.math.Vec3d;
import com.google.gson.*;
import java.util.ArrayList;
import java.util.List;

/** Терпимое чтение JSON: сцены пишут люди, поэтому неверный тип даёт значение по умолчанию, а валидатор сообщает о проблеме. */
public final class Json {
    public static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private Json() {}

    private static JsonPrimitive prim(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsJsonPrimitive() : null;
    }

    public static double num(JsonObject o, String key, double def) {
        JsonPrimitive p = prim(o, key);
        if (p == null || p.isBoolean()) return def;
        try {
            double d = p.getAsDouble();
            return Double.isFinite(d) ? d : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static String str(JsonObject o, String key, String def) {
        JsonPrimitive p = prim(o, key);
        return p == null ? def : p.getAsString();
    }

    public static boolean bool(JsonObject o, String key, boolean def) {
        JsonPrimitive p = prim(o, key);
        return p == null ? def : p.getAsBoolean();
    }

    public static JsonObject obj(JsonObject o, String key) {
        return o.get(key) instanceof JsonObject x ? x : new JsonObject();
    }

    public static JsonArray arr(JsonObject o, String key) {
        return o.get(key) instanceof JsonArray x ? x : new JsonArray();
    }

    /** Вектор как [x,y,z] или {"x":..,"y":..,"z":..}. */
    public static Vec3d vec(JsonElement e, Vec3d def) {
        try {
            if (e instanceof JsonArray a && a.size() >= 3)
                return new Vec3d(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
            if (e instanceof JsonObject o && o.has("x") && o.has("z"))
                return new Vec3d(num(o, "x", 0), num(o, "y", 0), num(o, "z", 0));
        } catch (RuntimeException ignored) {
            return def;
        }
        return def;
    }

    public static JsonArray vec(Vec3d v) {
        JsonArray a = new JsonArray();
        a.add(round(v.x()));
        a.add(round(v.y()));
        a.add(round(v.z()));
        return a;
    }

    public static double round(double v) { return Math.round(v * 1000) / 1000.0; }

    /** Элемент пути. NaN означает «не задано». */
    public record PathPoint(Vec3d pos, float yaw, float pitch, float roll, float fov) {}

    public static List<PathPoint> points(JsonArray a) {
        List<PathPoint> out = new ArrayList<>();
        for (JsonElement e : a) {
            Vec3d v = vec(e, null);
            if (v == null) continue;
            if (e instanceof JsonObject o) out.add(new PathPoint(v, opt(o, "yaw"), opt(o, "pitch"), opt(o, "roll"), opt(o, "fov")));
            else out.add(new PathPoint(v, Float.NaN, Float.NaN, Float.NaN, Float.NaN));
        }
        return out;
    }

    private static float opt(JsonObject o, String key) { return o.has(key) ? (float) num(o, key, Double.NaN) : Float.NaN; }

    /** Цвет "#RRGGBB" → 0xRRGGBB. */
    public static int color(String s, int def) {
        if (s == null) return def;
        String h = s.startsWith("#") ? s.substring(1) : s;
        if (h.length() != 6) return def;
        try {
            return Integer.parseInt(h, 16);
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
