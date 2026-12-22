package com.echovoid.cinematic.core.model;

import com.google.gson.*;
import java.util.ArrayList;
import java.util.List;

/** Проект трейлера или эпизода: упорядоченный список сцен. */
public final class Project {
    public String id = "project";
    public String title = "";
    public final List<String> scenes = new ArrayList<>();

    public static Project parse(String json) {
        JsonObject o;
        try {
            o = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new SceneParser.SceneException("Файл проекта повреждён");
        }
        Project p = new Project();
        p.id = Json.str(o, "project", "");
        if (!SceneParser.validId(p.id)) throw new SceneParser.SceneException("Недопустимый id проекта «" + p.id + "»");
        p.title = Json.str(o, "title", p.id);
        for (JsonElement e : Json.arr(o, "scenes")) {
            if (!e.isJsonPrimitive() || !SceneParser.validId(e.getAsString())) throw new SceneParser.SceneException("Недопустимый id сцены в проекте");
            p.scenes.add(e.getAsString());
        }
        return p;
    }

    public String toJsonString() {
        JsonObject o = new JsonObject();
        o.addProperty("project", id);
        o.addProperty("title", title);
        JsonArray a = new JsonArray();
        scenes.forEach(a::add);
        o.add("scenes", a);
        return Json.PRETTY.toJson(o);
    }
}
