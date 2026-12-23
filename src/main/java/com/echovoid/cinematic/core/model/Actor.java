package com.echovoid.cinematic.core.model;

import com.echovoid.cinematic.core.math.Vec3d;
import com.google.gson.JsonObject;

/**
 * Роль в сцене. Исполнитель — всегда искусственный NPC: в модели намеренно нет ссылки на реального игрока.
 * Скин вида "player:Ник" заимствует только внешность.
 */
public final class Actor {
    public String id = "npc";
    public String name = "";
    public String nameColor = "#22D3EE";
    /** Пусто — стандартный скин; "namespace:textures/..png" — из ресурс-пака; "player:Ник" — внешность по нику. */
    public String skin = "";
    public boolean slim;
    public boolean showName;
    /** Рост: 1 — взрослый, около 0.7 — ребёнок. */
    public double scale = 1;
    public Vec3d pos = Vec3d.ZERO;
    public float yaw;
    public boolean hidden;
    public String emotion = "neutral";
    public String mainHand = "";
    public String offHand = "";
    public Personality personality = new Personality();

    /** Характер NPC: влияет на самостоятельное поведение вне сцены и на живость поз в сцене. */
    public static final class Personality {
        public String temperament = "calm";
        public String description = "";
        /** 0..1: темп движений и частота жестов. */
        public double energy = 0.5;
        /** 0..1: как охотно смотрит на окружающих и здоровается. */
        public double sociability = 0.5;
        /** 0..1: ниже 0.35 — отходит от враждебных мобов. */
        public double courage = 0.5;

        static Personality read(JsonObject o) {
            Personality p = new Personality();
            p.temperament = Json.str(o, "temperament", p.temperament);
            p.description = Json.str(o, "description", p.description);
            p.energy = clamp(Json.num(o, "energy", p.energy));
            p.sociability = clamp(Json.num(o, "sociability", p.sociability));
            p.courage = clamp(Json.num(o, "courage", p.courage));
            return p;
        }

        JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("temperament", temperament);
            o.addProperty("description", description);
            o.addProperty("energy", energy);
            o.addProperty("sociability", sociability);
            o.addProperty("courage", courage);
            return o;
        }

        private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    }

    public String displayName() { return name.isBlank() ? id : name; }

    public static Actor read(JsonObject o) {
        Actor a = new Actor();
        a.id = Json.str(o, "id", a.id);
        a.name = Json.str(o, "name", a.name);
        a.nameColor = Json.str(o, "nameColor", a.nameColor);
        a.skin = Json.str(o, "skin", a.skin);
        a.slim = Json.bool(o, "slim", false);
        a.showName = Json.bool(o, "showName", false);
        a.scale = Math.max(0.1, Math.min(16, Json.num(o, "scale", 1)));
        a.pos = Json.vec(o.get("pos"), Vec3d.ZERO);
        a.yaw = (float) Json.num(o, "yaw", 0);
        a.hidden = Json.bool(o, "hidden", false);
        a.emotion = Json.str(o, "emotion", a.emotion);
        a.mainHand = Json.str(o, "mainHand", "");
        a.offHand = Json.str(o, "offHand", "");
        a.personality = Personality.read(Json.obj(o, "personality"));
        return a;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("name", name);
        o.addProperty("nameColor", nameColor);
        o.addProperty("skin", skin);
        o.addProperty("slim", slim);
        o.addProperty("showName", showName);
        o.addProperty("scale", scale);
        o.add("pos", Json.vec(pos));
        o.addProperty("yaw", yaw);
        o.addProperty("hidden", hidden);
        o.addProperty("emotion", emotion);
        o.addProperty("mainHand", mainHand);
        o.addProperty("offHand", offHand);
        o.add("personality", personality.toJson());
        return o;
    }
}
