package com.echovoid.cinematic.server;

import com.echovoid.cinematic.EchoCinematic;
import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Сюжетные флаги мира: выбор концовок сохраняется между перезапусками. */
public final class StoryFlags {
    private static final Map<String, String> FLAGS = new TreeMap<>();
    private static Path file;

    private StoryFlags() {}

    public static void load(MinecraftServer server) {
        FLAGS.clear();
        file = server.getWorldPath(LevelResource.ROOT).resolve("echocinematic_flags.json");
        if (!Files.exists(file)) return;
        try {
            JsonParser.parseString(Files.readString(file)).getAsJsonObject().entrySet().forEach(e -> FLAGS.put(e.getKey(), e.getValue().getAsString()));
        } catch (IOException | RuntimeException e) {
            EchoCinematic.LOG.error("Не удалось прочитать {}: {}", file, e.getMessage());
        }
    }

    public static String get(String key) { return FLAGS.get(key); }
    public static Map<String, String> all() { return Collections.unmodifiableMap(FLAGS); }

    public static void set(String key, String value) {
        if (key.isBlank()) return;
        if (value.isEmpty()) FLAGS.remove(key); else FLAGS.put(key, value);
        JsonObject o = new JsonObject();
        FLAGS.forEach(o::addProperty);
        try {
            Files.writeString(file, o.toString());
        } catch (IOException e) {
            EchoCinematic.LOG.error("Не удалось сохранить флаги: {}", e.getMessage());
        }
    }
}
