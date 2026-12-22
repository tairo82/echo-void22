package com.echovoid.cinematic.core.model;

import com.echovoid.cinematic.core.math.Easing;
import com.echovoid.cinematic.core.math.Vec3d;
import com.google.gson.*;
import java.util.List;

/** Элемент таймлайна. Время — в тиках (20 тиков = 1 секунда). Значения по умолчанию берутся из схемы {@link ClipType}. */
public final class Clip {
    public String id;
    public final ClipType type;
    public int start;
    public int duration;
    public JsonObject params;

    public Clip(String id, ClipType type, int start, int duration, JsonObject params) {
        this.id = id;
        this.type = type;
        this.start = Math.max(0, start);
        this.duration = Math.max(1, duration);
        this.params = params;
    }

    public int end() { return start + duration; }
    public boolean activeAt(double t) { return t >= start && t < end(); }
    public double progress(double t) { return Easing.clamp01((t - start) / duration); }
    public Clip copy(String newId) { return new Clip(newId, type, start, duration, params.deepCopy()); }
    public boolean has(String key) { return params.has(key) && !params.get(key).isJsonNull(); }

    private String def(String key) {
        Param p = type.param(key);
        if (p == null) throw new IllegalStateException("Параметр " + key + " не описан в схеме " + type.id());
        return p.def();
    }

    public double num(String key) {
        String d = def(key);
        return Json.num(params, key, d.isEmpty() ? 0 : Double.parseDouble(d));
    }

    public String str(String key) { return Json.str(params, key, def(key)); }
    public boolean bool(String key) { return Json.bool(params, key, Boolean.parseBoolean(def(key))); }
    /** Как {@link #bool}, но для типов, где параметра может не быть. */
    public boolean bool0(String key) { return type.param(key) != null && bool(key); }
    public int color(String key) { return Json.color(str(key), Json.color(def(key), 0xFFFFFF)); }
    public Vec3d vec(String key, Vec3d fallback) { def(key); return Json.vec(params.get(key), fallback); }
    public List<Json.PathPoint> points() { def("points"); return Json.points(Json.arr(params, "points")); }

    /** Огибающая 0..1 по параметрам fadeIn/fadeOut. */
    public double envelope(double t) {
        if (!activeAt(t)) return 0;
        double in = num("fadeIn"), out = num("fadeOut");
        double a = in <= 0 ? 1 : Easing.clamp01((t - start) / in);
        double b = out <= 0 ? 1 : Easing.clamp01((end() - t) / out);
        return Easing.EASE_IN_OUT.apply(Math.min(a, b));
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("type", type.id());
        o.addProperty("start", start);
        o.addProperty("duration", duration);
        o.add("params", params.deepCopy());
        return o;
    }
}
