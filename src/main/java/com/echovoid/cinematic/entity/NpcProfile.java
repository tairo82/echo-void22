package com.echovoid.cinematic.entity;

import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.google.gson.*;
import java.util.*;

/** Запись библиотеки NPC: внешность и характер ({@link Actor}) плюс самостоятельная жизнь вне сцен. */
public final class NpcProfile {
    public static final List<String> BEHAVIORS = List.of("idle", "wander", "patrol");
    public Actor look = new Actor();
    public String behavior = "idle";
    /** Маршрут патруля в мировых координатах. */
    public final List<Vec3d> route = new ArrayList<>();
    /** Реплики при обращении игрока. */
    public final List<String> lines = new ArrayList<>();

    public static NpcProfile parse(String json) {
        JsonObject o;
        try {
            o = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new SceneParser.SceneException("Файл NPC повреждён");
        }
        NpcProfile p = new NpcProfile();
        p.look = Actor.read(o);
        if (!SceneParser.validId(p.look.id)) throw new SceneParser.SceneException("Недопустимый id NPC «" + p.look.id + "»");
        String b = Json.str(o, "behavior", "idle");
        p.behavior = BEHAVIORS.contains(b) ? b : "idle";
        for (Json.PathPoint q : Json.points(Json.arr(o, "route"))) p.route.add(q.pos());
        for (JsonElement e : Json.arr(o, "lines")) if (e.isJsonPrimitive()) p.lines.add(e.getAsString());
        return p;
    }

    public JsonObject toJson() {
        JsonObject o = look.toJson();
        o.addProperty("behavior", behavior);
        JsonArray r = new JsonArray();
        route.forEach(v -> r.add(Json.vec(v)));
        o.add("route", r);
        JsonArray l = new JsonArray();
        lines.forEach(l::add);
        o.add("lines", l);
        return o;
    }

    public String toJsonString() { return Json.PRETTY.toJson(toJson()); }
}
