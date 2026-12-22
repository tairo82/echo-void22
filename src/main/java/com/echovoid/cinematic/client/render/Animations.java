package com.echovoid.cinematic.client.render;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.core.anim.Animation;
import com.google.gson.*;
import java.io.Reader;
import java.util.*;
import net.minecraft.server.packs.resources.ResourceManager;

/** Анимации из assets/&lt;любой мод или ресурс-пак&gt;/cinematic_animations плюс встроенные в сцену. */
public final class Animations {
    private static final String DIR = "cinematic_animations";
    private static final Map<String, Animation> PACK = new TreeMap<>();
    private static final Map<String, Animation> SCENE = new HashMap<>();

    private Animations() {}

    public static void reload(ResourceManager rm) {
        PACK.clear();
        rm.listResources(DIR, p -> p.getPath().endsWith(".json")).forEach((id, res) -> {
            try (Reader r = res.openAsReader()) {
                String name = id.getPath().substring(DIR.length() + 1, id.getPath().length() - 5);
                PACK.put(id.getNamespace().equals(EchoCinematic.ID) ? name : id.getNamespace() + ":" + name, Animation.parse(JsonParser.parseReader(r).getAsJsonObject()));
            } catch (Exception e) {
                EchoCinematic.LOG.error("Анимация {}: {}", id, e.getMessage());
            }
        });
    }

    public static void setSceneAnimations(JsonObject o) {
        SCENE.clear();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            try {
                SCENE.put(e.getKey(), Animation.parse(e.getValue().getAsJsonObject()));
            } catch (RuntimeException x) {
                EchoCinematic.LOG.error("Анимация сцены {}: {}", e.getKey(), x.getMessage());
            }
        }
    }

    public static Animation get(String name) {
        if (name.isEmpty()) return null;
        Animation a = SCENE.get(name);
        return a != null ? a : PACK.get(name);
    }

    public static Set<String> names() {
        Set<String> s = new TreeSet<>(PACK.keySet());
        s.addAll(SCENE.keySet());
        s.removeIf(n -> n.startsWith("emotion_"));
        return s;
    }

}
