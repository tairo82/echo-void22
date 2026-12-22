package com.echovoid.cinematic.core.model;

import com.echovoid.cinematic.core.story.Conditions;
import com.google.gson.JsonElement;
import java.util.*;

/** Проверяет сцену и объясняет проблемы человеческим языком. */
public final class SceneValidator {
    public record Issue(boolean error, String clip, String message) {
        @Override public String toString() { return (error ? "Ошибка" : "Внимание") + (clip.isEmpty() ? "" : " [" + clip + "]") + ": " + message; }
    }

    private SceneValidator() {}

    public static List<Issue> validate(Scene s) {
        List<Issue> out = new ArrayList<>();
        for (Actor a : s.actors) if (!SceneParser.validId(a.id)) out.add(new Issue(true, "", "Недопустимый id NPC «" + a.id + "»"));
        checkConditions(s.conditions, "", out);
        for (JsonElement e : s.next) {
            if (!e.isJsonObject() || !SceneParser.validId(Json.str(e.getAsJsonObject(), "scene", ""))) out.add(new Issue(true, "", "В next нужен id сцены"));
            else checkConditions(Json.arr(e.getAsJsonObject(), "conditions"), "", out);
        }
        boolean camera = false;
        for (Clip c : s.clips) {
            camera |= c.type == ClipType.CAMERA;
            if (c.start >= s.duration) out.add(new Issue(false, c.id, "начинается после конца сцены и не будет показан"));
            for (Map.Entry<String, JsonElement> e : c.params.entrySet()) {
                Param p = c.type.param(e.getKey());
                if (p == null) { out.add(new Issue(false, c.id, "неизвестный параметр «" + e.getKey() + "»")); continue; }
                if (e.getValue().isJsonNull()) continue;
                String err = p.check(e.getValue());
                if (err != null) { out.add(new Issue(true, c.id, e.getKey() + ": " + err)); continue; }
                if (p.kind() == Param.Kind.ACTOR && !known(s, e.getValue().getAsString()))
                    out.add(new Issue(true, c.id, e.getKey() + ": в сцене нет NPC «" + e.getValue().getAsString() + "»"));
            }
            required(c, out);
        }
        if (!camera) out.add(new Issue(false, "", "нет ни одной камеры: будет использован общий план"));
        return out;
    }

    public static boolean hasErrors(List<Issue> issues) { return issues.stream().anyMatch(Issue::error); }

    private static void required(Clip c, List<Issue> out) {
        switch (c.type) {
            case ACTION, ANIMATION, EMOTION -> { if (c.str("actor").isEmpty()) out.add(new Issue(true, c.id, "не выбран NPC")); }
            case DIALOGUE, SUBTITLE -> { if (c.str("text").isEmpty()) out.add(new Issue(false, c.id, "пустой текст")); }
            case BRANCH -> {
                checkConditions(c.params.get("conditions"), c.id, out);
                if (c.str("scene").isEmpty() && c.num("jumpTo") < 0) out.add(new Issue(true, c.id, "не указано, куда перейти"));
                if (!c.str("scene").isEmpty() && !SceneParser.validId(c.str("scene"))) out.add(new Issue(true, c.id, "недопустимый id сцены"));
            }
            case FLAG -> { if (c.str("key").isEmpty()) out.add(new Issue(true, c.id, "не указано имя флага")); }
            case CAMERA -> {
                String m = c.str("mode");
                if ((m.equals("follow") || m.equals("first_person")) && c.str("target").isEmpty()) out.add(new Issue(true, c.id, "камере " + m + " нужен target"));
                if ((m.equals("static") || m.equals("cinematic") || m.equals("drone") || m.equals("tracking")) && c.points().isEmpty())
                    out.add(new Issue(false, c.id, "нет точек: камера встанет в общий план"));
            }
            default -> { }
        }
        if (c.type == ClipType.ACTION && (c.str("action").equals("walk") || c.str("action").equals("run")) && c.points().isEmpty())
            out.add(new Issue(true, c.id, "для ходьбы нужен маршрут points"));
    }

    private static boolean known(Scene s, String id) {
        if (id.endsWith("*")) return s.actors.stream().anyMatch(a -> a.id.startsWith(id.substring(0, id.length() - 1)));
        return id.isEmpty() || s.actor(id) != null;
    }

    private static void checkConditions(JsonElement e, String clip, List<Issue> out) {
        String err = Conditions.check(e);
        if (err != null) out.add(new Issue(true, clip, "условие: " + err));
    }
}
