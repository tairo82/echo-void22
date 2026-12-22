package com.echovoid.cinematic.core.model;

import com.echovoid.cinematic.core.math.Vec3d;
import com.google.gson.*;
import java.util.*;

/** Сцена: роли, клипы, условия запуска и переходы к следующим сценам. */
public final class Scene {
    public String id = "scene";
    public String title = "";
    public int duration = 200;
    /** true — координаты мировые; false — относительно точки запуска. */
    public boolean absolute;
    /** Смещение начала координат от точки запуска. */
    public Vec3d originOffset = Vec3d.ZERO;
    /** Где физически стоят зрители (в координатах сцены). null — первый NPC или начало сцены. */
    public Vec3d anchor;
    public boolean lockPlayers = true;
    public boolean hideHud = true;
    public boolean skippable = true;
    public JsonArray conditions = new JsonArray();
    /** Концовки: [{ "scene": "...", "conditions": [...] }] — выбирается первая подходящая. */
    public JsonArray next = new JsonArray();
    /** Собственные анимации сцены: имя → описание. */
    public JsonObject animations = new JsonObject();
    public final List<Actor> actors = new ArrayList<>();
    public final List<Clip> clips = new ArrayList<>();

    public Actor actor(String actorId) {
        for (Actor a : actors) if (a.id.equals(actorId)) return a;
        return null;
    }

    public Clip clip(String clipId) {
        for (Clip c : clips) if (c.id.equals(clipId)) return c;
        return null;
    }

    public String freeClipId(ClipType type) {
        for (int i = 1; ; i++) if (clip(type.id() + "_" + i) == null) return type.id() + "_" + i;
    }

    public void sortClips() { clips.sort(Comparator.comparingInt((Clip c) -> c.start).thenComparing(c -> c.id)); }

    public JsonObject toJson() {
        sortClips();
        JsonObject o = new JsonObject();
        o.addProperty("scene", id);
        o.addProperty("title", title);
        o.addProperty("duration", duration);
        o.addProperty("absolute", absolute);
        o.add("originOffset", Json.vec(originOffset));
        if (anchor != null) o.add("anchor", Json.vec(anchor));
        o.addProperty("lockPlayers", lockPlayers);
        o.addProperty("hideHud", hideHud);
        o.addProperty("skippable", skippable);
        o.add("conditions", conditions.deepCopy());
        o.add("next", next.deepCopy());
        o.add("animations", animations.deepCopy());
        JsonArray as = new JsonArray();
        actors.forEach(a -> as.add(a.toJson()));
        o.add("actors", as);
        JsonArray cs = new JsonArray();
        clips.forEach(c -> cs.add(c.toJson()));
        o.add("timeline", cs);
        return o;
    }

    public String toJsonString() { return Json.PRETTY.toJson(toJson()); }
    public Scene copy() { return SceneParser.parse(toJson()); }
}
