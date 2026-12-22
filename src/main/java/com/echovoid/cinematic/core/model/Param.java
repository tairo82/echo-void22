package com.echovoid.cinematic.core.model;

import com.google.gson.*;
import java.util.List;

/** Описание параметра клипа. Из него строятся инспектор редактора, валидация и справочник. */
public record Param(String key, Kind kind, String def, List<String> options, String help) {
    public enum Kind { NUMBER, TEXT, BOOL, ENUM, COLOR, VEC3, POINTS, ACTOR, JSON }

    static Param num(String k, double d, String h) { return new Param(k, Kind.NUMBER, d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d), List.of(), h); }
    static Param text(String k, String d, String h) { return new Param(k, Kind.TEXT, d, List.of(), h); }
    static Param bool(String k, boolean d, String h) { return new Param(k, Kind.BOOL, String.valueOf(d), List.of(), h); }
    static Param of(String k, String d, String h, String... o) { return new Param(k, Kind.ENUM, d, List.of(o), h); }
    static Param color(String k, String d, String h) { return new Param(k, Kind.COLOR, d, List.of(), h); }
    static Param vec(String k, String h) { return new Param(k, Kind.VEC3, "", List.of(), h); }
    static Param points(String h) { return new Param("points", Kind.POINTS, "", List.of(), h); }
    static Param actor(String k, String h) { return new Param(k, Kind.ACTOR, "", List.of(), h); }
    static Param json(String k, String h) { return new Param(k, Kind.JSON, "", List.of(), h); }

    /** Проверяет значение; возвращает текст ошибки или null. */
    public String check(JsonElement v) {
        boolean prim = v.isJsonPrimitive();
        return switch (kind) {
            case NUMBER -> prim && v.getAsJsonPrimitive().isNumber() ? null : "ожидается число";
            case BOOL -> prim && v.getAsJsonPrimitive().isBoolean() ? null : "ожидается true или false";
            case ENUM -> prim && options.contains(v.getAsString()) ? null : "допустимо: " + String.join(", ", options);
            case COLOR -> prim && v.getAsString().matches("#[0-9a-fA-F]{6}") ? null : "ожидается цвет #RRGGBB";
            case VEC3 -> Json.vec(v, null) != null ? null : "ожидается [x, y, z]";
            case POINTS -> v instanceof JsonArray a && Json.points(a).size() == a.size() ? null : "ожидается массив точек [x, y, z]";
            case TEXT, ACTOR -> prim ? null : "ожидается строка";
            case JSON -> null;
        };
    }

    /** Превращает введённый в редакторе текст в JSON; null — удалить параметр (будет значение по умолчанию). */
    public JsonElement parse(String text) {
        String s = text.trim();
        if (s.isEmpty()) return null;
        try {
            return switch (kind) {
                case NUMBER -> new JsonPrimitive(Double.valueOf(s.replace(',', '.')));
                case BOOL -> new JsonPrimitive(Boolean.parseBoolean(s));
                case VEC3 -> {
                    JsonArray a = new JsonArray();
                    for (String p : s.replaceAll("[\\[\\]]", "").trim().split("[\\s,;]+")) a.add(Double.valueOf(p));
                    if (a.size() != 3) throw new IllegalArgumentException("Нужны три числа: x y z");
                    yield a;
                }
                case POINTS, JSON -> JsonParser.parseString(s);
                default -> new JsonPrimitive(text);
            };
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Нужно число");
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("Неверный JSON");
        }
    }
}
