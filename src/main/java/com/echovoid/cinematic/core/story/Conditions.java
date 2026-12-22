package com.echovoid.cinematic.core.story;

import com.echovoid.cinematic.core.model.Json;
import com.google.gson.*;

/** Условия: flag, viewers, time, random, а также all / any / not. Список условий = «все сразу». */
public final class Conditions {
    private Conditions() {}

    public static boolean test(JsonElement e, StoryContext ctx) {
        if (e == null || e.isJsonNull()) return true;
        if (e instanceof JsonArray a) {
            for (JsonElement x : a) if (!test(x, ctx)) return false;
            return true;
        }
        if (!(e instanceof JsonObject o)) return false;
        return switch (Json.str(o, "type", "")) {
            case "flag" -> {
                String v = ctx.flag(Json.str(o, "key", ""));
                yield o.has("equals") ? Json.str(o, "equals", "").equals(v) : v != null;
            }
            case "viewers" -> ctx.viewerCount() >= Json.num(o, "min", 0) && ctx.viewerCount() <= Json.num(o, "max", Integer.MAX_VALUE);
            case "time" -> {
                double t = Math.floorMod(ctx.dayTime(), 24000L), from = Json.num(o, "from", 0), to = Json.num(o, "to", 24000);
                yield from <= to ? t >= from && t <= to : t >= from || t <= to; // интервал через полночь
            }
            case "random" -> ctx.random() < Json.num(o, "chance", 0.5);
            case "all" -> test(Json.arr(o, "of"), ctx);
            case "any" -> {
                for (JsonElement x : Json.arr(o, "of")) if (test(x, ctx)) yield true;
                yield false;
            }
            case "not" -> !test(o.get("of"), ctx);
            default -> false;
        };
    }

    /** Возвращает описание ошибки или null. */
    public static String check(JsonElement e) {
        if (e == null || e.isJsonNull()) return null;
        if (e instanceof JsonArray a) {
            for (JsonElement x : a) {
                String err = check(x);
                if (err != null) return err;
            }
            return null;
        }
        if (!(e instanceof JsonObject o)) return "ожидается объект или массив";
        String type = Json.str(o, "type", "");
        return switch (type) {
            case "flag" -> Json.str(o, "key", "").isEmpty() ? "у flag не указан key" : null;
            case "viewers", "time", "random" -> null;
            case "all", "any", "not" -> o.has("of") ? check(o.get("of")) : "у " + type + " нет of";
            default -> "неизвестный тип «" + type + "»";
        };
    }
}
