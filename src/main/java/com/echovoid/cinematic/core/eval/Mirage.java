package com.echovoid.cinematic.core.eval;

import com.echovoid.cinematic.core.math.Noise;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.google.gson.*;
import java.util.*;

/**
 * Декорации-миражи: блоки, которые клиент зрителя видит только во время сцены.
 * На сервере они не существуют, поэтому мир физически не может измениться.
 */
public final class Mirage {
    public record Block(int x, int y, int z, String id) {}

    private Mirage() {}

    /**
     * Декорация из файла: {"palette":["minecraft:stone", ...], "runs":[[x0, y, z, x1, номер], ...]}.
     * Каждый отрезок — ряд одинаковых блоков вдоль оси X.
     */
    public static List<Block> model(JsonObject file, Vec3d at) {
        JsonArray palette = Json.arr(file, "palette");
        int ox = (int) Math.floor(at.x()), oy = (int) Math.floor(at.y()), oz = (int) Math.floor(at.z());
        List<Block> out = new ArrayList<>();
        for (JsonElement e : Json.arr(file, "runs")) {
            JsonArray r = e.getAsJsonArray();
            String id = palette.get(r.get(4).getAsInt()).getAsString();
            for (int x = r.get(0).getAsInt(); x <= r.get(3).getAsInt(); x++) out.add(new Block(ox + x, oy + r.get(1).getAsInt(), oz + r.get(2).getAsInt(), id));
        }
        return out;
    }

    public static List<Block> build(Clip c) {
        Vec3d at = c.vec("at", Vec3d.ZERO);
        int ox = (int) Math.floor(at.x()), oy = (int) Math.floor(at.y()), oz = (int) Math.floor(at.z());
        int size = (int) Math.max(1, Math.min(64, c.num("size")));
        String main = c.str("block"), accent = c.str("accent");
        List<Block> out = new ArrayList<>();
        switch (c.str("shape")) {
            case "model" -> { } // файл декорации читает клиент
            case "island" -> {
                for (int x = -size; x <= size; x++) for (int z = -size; z <= size; z++) {
                    double edge = Math.sqrt(x * x + z * z) + Noise.hash(x * 31L + z, 7) * 0.9;
                    if (edge > size) continue;
                    int depth = 1 + (int) ((size - edge) * 0.9 + (Noise.hash(x * 17L + z * 5L, 3) + 1));
                    // Верхний слой лежит под ногами: y = -1.
                    for (int y = 0; y < depth; y++) out.add(new Block(ox + x, oy - 1 - y, oz + z, y == 0 ? main : accent));
                }
            }
            case "arch" -> {
                int h = size, w = Math.max(3, size / 2);
                for (int y = 0; y < h; y++) for (int s : new int[] {-w, w})
                    for (int d = 0; d < 2; d++) out.add(new Block(ox + s, oy + y, oz + d, y % 4 == 3 ? accent : main));
                for (int x = -w; x <= w; x++) for (int d = 0; d < 2; d++) if (Math.abs(x) > 1 || d == 0) out.add(new Block(ox + x, oy + h, oz + d, x == 0 ? accent : main));
            }
            case "blocks" -> {
                if (c.params.get("blocks") instanceof JsonArray a) for (JsonElement e : a)
                    if (e instanceof JsonArray b && b.size() == 4)
                        out.add(new Block(ox + b.get(0).getAsInt(), oy + b.get(1).getAsInt(), oz + b.get(2).getAsInt(), b.get(3).getAsString()));
            }
            default -> { // monolith: сужающийся обелиск с прожилками
                int h = size * 3;
                for (int y = 0; y < h; y++) {
                    int r = (int) Math.round(size / 4.0 * (1 - y / (double) h));
                    for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) < r) continue; // полый внутри
                        out.add(new Block(ox + x, oy + y, oz + z, Noise.hash(x * 131L + y * 17L + z, 9) > 0.7 ? accent : main));
                    }
                }
            }
        }
        return out;
    }
}
