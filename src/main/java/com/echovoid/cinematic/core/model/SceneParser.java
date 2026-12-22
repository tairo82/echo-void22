package com.echovoid.cinematic.core.model;

import com.google.gson.*;
import java.util.*;

/**
 * Читает сцену. Поддерживает канонический раздел "timeline" и удобные для ручного письма разделы
 * camera / cameras / dialogues / sounds / effects / events (events — вложенные sequence, parallel и delay).
 */
public final class SceneParser {
    public static final class SceneException extends RuntimeException {
        public SceneException(String m) { super(m); }
    }

    private static final Set<String> RESERVED = Set.of("id", "type", "start", "end", "duration", "params", "after", "delay", "wait");
    /** Защита сервера от файла-бомбы; не ограничение числа NPC. */
    private static final int MAX_DEPTH = 32;

    private final Scene scene = new Scene();
    private final Map<Clip, String> after = new LinkedHashMap<>();
    private final Map<Clip, Integer> afterDelay = new HashMap<>();
    private final Set<String> ids = new HashSet<>();

    private SceneParser() {}

    public static Scene parse(String json) {
        JsonElement e;
        try {
            e = JsonParser.parseString(json);
        } catch (JsonParseException | IllegalStateException x) {
            throw new SceneException("Файл не является корректным JSON: " + x.getMessage());
        }
        if (!(e instanceof JsonObject o)) throw new SceneException("Сцена должна быть JSON-объектом");
        return parse(o);
    }

    public static Scene parse(JsonObject o) { return new SceneParser().read(o); }

    public static boolean validId(String id) { return id != null && id.matches("[a-z0-9_\\-]{1,64}"); }

    private Scene read(JsonObject o) {
        scene.id = Json.str(o, "scene", Json.str(o, "id", ""));
        if (!validId(scene.id)) throw new SceneException("Недопустимый id сцены «" + scene.id + "»: только a-z, 0-9, _ и -");
        scene.title = Json.str(o, "title", scene.id);
        scene.duration = Math.max(1, (int) Json.num(o, "duration", 200));
        scene.absolute = Json.bool(o, "absolute", false);
        scene.originOffset = Json.vec(o.get("originOffset"), scene.originOffset);
        scene.anchor = Json.vec(o.get("anchor"), null);
        scene.lockPlayers = Json.bool(o, "lockPlayers", true);
        scene.hideHud = Json.bool(o, "hideHud", true);
        scene.skippable = Json.bool(o, "skippable", true);
        scene.conditions = Json.arr(o, "conditions").deepCopy();
        scene.next = Json.arr(o, "next").deepCopy();
        scene.animations = Json.obj(o, "animations").deepCopy();

        Set<String> actorIds = new HashSet<>();
        for (JsonElement e : Json.arr(o, "actors")) {
            JsonObject a = object(e, "actors");
            rejectRealPlayer(a);
            Actor actor = Actor.read(a);
            if (!actorIds.add(actor.id)) throw new SceneException("Два NPC с одинаковым id «" + actor.id + "»");
            scene.actors.add(actor);
        }

        for (JsonElement e : Json.arr(o, "timeline")) clip(object(e, "timeline"), null, 0);
        if (o.get("camera") instanceof JsonObject c) camera(c);
        for (JsonElement e : Json.arr(o, "cameras")) camera(object(e, "cameras"));
        for (JsonElement e : Json.arr(o, "dialogues")) clip(object(e, "dialogues"), ClipType.DIALOGUE, 0);
        for (JsonElement e : Json.arr(o, "sounds")) clip(object(e, "sounds"), ClipType.SOUND, 0);
        for (JsonElement e : Json.arr(o, "effects")) clip(object(e, "effects"), null, 0);
        if (o.get("events") instanceof JsonArray ev) sequence(ev, 0, 0);

        resolveAfter();
        scene.sortClips();
        return scene;
    }

    /** Обязательное условие проекта: реальные игроки не могут быть актёрами. */
    private static void rejectRealPlayer(JsonObject a) {
        String kind = Json.str(a, "kind", Json.str(a, "type", "npc"));
        if (!kind.equalsIgnoreCase("npc") || a.has("player") || a.has("uuid"))
            throw new SceneException("Роль «" + Json.str(a, "id", "?") + "» указывает на реального игрока. Все роли исполняют только NPC; "
                + "внешность можно задать через \"skin\": \"player:Ник\"");
    }

    /** Короткая запись камеры: "type" здесь — режим камеры, а не тип клипа. */
    private void camera(JsonObject src) {
        JsonObject c = src.deepCopy();
        if (c.has("type")) c.add("mode", c.remove("type"));
        if (!c.has("duration") && !c.has("end")) c.addProperty("duration", scene.duration - (int) Json.num(c, "start", 0));
        clip(c, ClipType.CAMERA, 0);
    }

    private Clip clip(JsonObject o, ClipType forced, int base) {
        ClipType type = forced != null ? forced : ClipType.byId(Json.str(o, "type", ""));
        if (type == null) throw new SceneException("Неизвестный тип клипа «" + Json.str(o, "type", "") + "»");
        int delay = (int) Json.num(o, "delay", 0);
        // У реплики delay — собственный параметр «задержка перед репликой», а не сдвиг клипа.
        boolean ownDelay = type.param("delay") != null;
        int start = base + (int) Json.num(o, "start", 0) + (ownDelay || o.has("after") ? 0 : delay);
        int dur = o.has("end") && !o.has("duration") ? (int) Json.num(o, "end", 0) - (int) Json.num(o, "start", 0)
            : (int) Json.num(o, "duration", type.defaultDuration);
        if (start < 0 || dur <= 0) throw new SceneException("Клип «" + Json.str(o, "id", type.id()) + "»: неверное время");

        JsonObject params = Json.obj(o, "params").deepCopy();
        for (Map.Entry<String, JsonElement> e : o.entrySet())
            if (!RESERVED.contains(e.getKey()) || ownDelay && e.getKey().equals("delay")) params.add(e.getKey(), e.getValue().deepCopy());

        String id = Json.str(o, "id", "");
        if (id.isEmpty()) {
            int i = 1;
            while (ids.contains(type.id() + "_" + i)) i++;
            id = type.id() + "_" + i;
        }
        if (!ids.add(id)) throw new SceneException("Два клипа с одинаковым id «" + id + "»");
        Clip c = new Clip(id, type, start, dur, params);
        scene.clips.add(c);
        if (o.has("after")) {
            after.put(c, Json.str(o, "after", ""));
            afterDelay.put(c, ownDelay ? 0 : delay);
        }
        return c;
    }

    private int sequence(JsonArray nodes, int t, int depth) {
        for (JsonElement e : nodes) t = node(object(e, "events"), t, depth);
        return t;
    }

    /** Разворачивает узел сценария; возвращает момент, с которого продолжается последовательность. */
    private int node(JsonObject n, int t, int depth) {
        if (depth > MAX_DEPTH) throw new SceneException("Слишком глубокая вложенность events");
        if (n.get("sequence") instanceof JsonArray s) return sequence(s, t + (int) Json.num(n, "delay", 0), depth + 1);
        if (n.get("parallel") instanceof JsonArray p) {
            int base = t + (int) Json.num(n, "delay", 0), end = base;
            for (JsonElement e : p) end = Math.max(end, node(object(e, "parallel"), base, depth + 1));
            return end;
        }
        if (!n.has("type") && n.has("delay")) return t + (int) Json.num(n, "delay", 0);
        Clip c = clip(n, null, t);
        return Json.bool(n, "wait", true) ? c.end() : t;
    }

    private void resolveAfter() {
        Set<Clip> pending = new LinkedHashSet<>(after.keySet());
        while (!pending.isEmpty()) {
            boolean moved = false;
            for (Iterator<Clip> it = pending.iterator(); it.hasNext(); ) {
                Clip c = it.next();
                Clip prev = scene.clip(after.get(c));
                if (prev == null) throw new SceneException("Клип «" + c.id + "» ждёт несуществующий «" + after.get(c) + "»");
                if (pending.contains(prev)) continue;
                c.start = Math.max(0, prev.end() + afterDelay.get(c) + c.start);
                it.remove();
                moved = true;
            }
            if (!moved) throw new SceneException("Клипы ждут друг друга по кругу: " + pending.iterator().next().id);
        }
    }

    private static JsonObject object(JsonElement e, String where) {
        if (e instanceof JsonObject o) return o;
        throw new SceneException("В разделе «" + where + "» ожидается объект");
    }
}
