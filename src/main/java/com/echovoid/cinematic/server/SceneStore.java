package com.echovoid.cinematic.server;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.core.model.SceneParser.SceneException;
import com.echovoid.cinematic.entity.NpcProfile;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import net.neoforged.fml.loading.FMLPaths;

/** Файлы сцен, проектов и NPC в config/echocinematic. Битый файл не мешает загрузке остальных. */
public final class SceneStore {
    public static final SceneStore INSTANCE = new SceneStore();
    private static final String[] DEFAULTS = {"scenes/rift_awakening", "scenes/echo_intro", "scenes/two_voices", "scenes/battle", "scenes/season1_trailer", "scenes/mona_liza", "scenes/op_01", "scenes/op_02", "scenes/op_03", "scenes/op_04", "scenes/op_05", "scenes/fr_01", "scenes/fr_02", "scenes/fr_03", "scenes/fr_04", "scenes/fr_05", "scenes/fr_06", "scenes/fr_07", "scenes/fr_08", "scenes/fr_09", "scenes/fr_10", "scenes/fr_11", "scenes/fr_12", "scenes/fr_13", "scenes/fr_14", "scenes/fr_15", "scenes/fr_16", "scenes/fr_17", "scenes/fr_18", "scenes/fr_19", "scenes/fr_20", "scenes/fr_21", "scenes/fr_22", "scenes/fr_23", "scenes/tz_01", "scenes/tz_02", "scenes/tz_03", "scenes/tz_04", "scenes/tz_05", "scenes/tz_06", "scenes/tz_07", "scenes/tz_08", "scenes/tz_09", "scenes/tz_10", "scenes/tz_11", "scenes/tz_12", "scenes/tz_13", "scenes/ep_01", "scenes/ep_02", "scenes/ep_03", "scenes/ep_04", "scenes/ep_05", "scenes/ep_06", "scenes/ep_07", "scenes/ep_08", "scenes/ep_09", "scenes/ov_01", "scenes/ov_02", "scenes/ov_03", "scenes/ov_04", "scenes/ov_05", "scenes/ov_06", "scenes/ov_07", "scenes/ov_08", "scenes/ov_09", "scenes/ov_10", "scenes/ov_11", "scenes/ov_12", "scenes/ov_13", "scenes/ov_14", "scenes/ov_15", "scenes/ov_16", "scenes/ov_17", "scenes/ov_18", "scenes/ov_19", "scenes/ov_20", "projects/echo_void_trailer",
        "npcs/wanderer", "npcs/echo", "npcs/guardian"};

    private final Map<String, Scene> scenes = new TreeMap<>();
    private final Map<String, Project> projects = new TreeMap<>();
    private final Map<String, NpcProfile> npcs = new TreeMap<>();
    private final List<String> errors = new ArrayList<>();

    private static Path root() { return FMLPaths.CONFIGDIR.get().resolve(EchoCinematic.ID); }

    public synchronized void reload() {
        scenes.clear();
        projects.clear();
        npcs.clear();
        errors.clear();
        try {
            installDefaults();
            for (String d : List.of("npcs", "scenes", "projects")) Files.createDirectories(root().resolve(d));
        } catch (IOException e) {
            errors.add("Не удалось создать папку: " + e.getMessage());
        }
        load("npcs", text -> { NpcProfile n = NpcProfile.parse(text); npcs.put(n.look.id, n); });
        load("scenes", text -> { Scene s = parse(text); scenes.put(s.id, s); });
        load("projects", text -> { Project p = Project.parse(text); projects.put(p.id, p); });
        errors.forEach(e -> EchoCinematic.LOG.warn("{}", e));
        EchoCinematic.LOG.info("Echo Cinematic: сцен {}, проектов {}, NPC {}", scenes.size(), projects.size(), npcs.size());
    }

    /** Роль с полем "npc": "id" наследует внешность и характер из библиотеки; поля роли имеют приоритет. */
    public Scene parse(String text) {
        JsonElement e;
        try {
            e = JsonParser.parseString(text);
        } catch (JsonParseException | IllegalStateException x) {
            throw new SceneException("Файл не является корректным JSON");
        }
        if (!(e instanceof JsonObject o)) throw new SceneException("Сцена должна быть JSON-объектом");
        JsonArray actors = new JsonArray();
        for (JsonElement a : Json.arr(o, "actors")) {
            if (!(a instanceof JsonObject role) || !role.has("npc")) { actors.add(a); continue; }
            String ref = Json.str(role, "npc", "");
            NpcProfile base = npcs.get(ref);
            if (base == null) throw new SceneException("В библиотеке нет NPC «" + ref + "»");
            JsonObject merged = base.look.toJson();
            role.entrySet().forEach(x -> merged.add(x.getKey(), x.getValue()));
            merged.remove("npc");
            if (!role.has("id")) merged.addProperty("id", ref);
            actors.add(merged);
        }
        o.add("actors", actors);
        return SceneParser.parse(o);
    }

    private interface Reader { void read(String text); }

    private void load(String dir, Reader reader) {
        Path folder = root().resolve(dir);
        if (!Files.isDirectory(folder)) return;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                try {
                    reader.read(Files.readString(f));
                } catch (IOException | RuntimeException e) {
                    errors.add(dir + "/" + f.getFileName() + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            errors.add(dir + ": " + e.getMessage());
        }
    }

    private static void installDefaults() throws IOException {
        // Каждый пример ставится один раз: удалённые и изменённые вами файлы обновление мода не вернёт и не перезапишет.
        Path marker = root().resolve("installed_examples.txt");
        boolean old = Files.isDirectory(root()) && !Files.exists(marker);
        Set<String> done = Files.exists(marker) ? new TreeSet<>(Files.readAllLines(marker)) : new TreeSet<>();
        if (old) for (String name : DEFAULTS) if (!name.equals("scenes/season1_trailer")) done.add(name);
        for (String name : DEFAULTS) {
            Path to = root().resolve(name + ".json");
            if (!done.add(name) || Files.exists(to)) continue;
            Files.createDirectories(to.getParent());
            try (InputStream in = SceneStore.class.getResourceAsStream("/echocinematic_defaults/" + name + ".json")) {
                if (in == null) throw new IOException("В моде нет файла " + name);
                Files.copy(in, to, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.createDirectories(root());
        Files.write(marker, done);
    }

    private static void write(String dir, String id, String text) {
        if (!SceneParser.validId(id)) throw new SceneException("Недопустимый id «" + id + "»");
        try {
            Path to = root().resolve(dir).resolve(id + ".json");
            Files.createDirectories(to.getParent());
            Path tmp = to.resolveSibling(id + ".tmp");
            Files.write(tmp, text.getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING); // сбой при записи не испортит старую версию
        } catch (IOException e) {
            throw new SceneException("Не удалось сохранить файл: " + e.getMessage());
        }
    }

    public synchronized void save(Scene s) { write("scenes", s.id, s.toJsonString()); scenes.put(s.id, s); }
    public synchronized void save(Project p) { write("projects", p.id, p.toJsonString()); projects.put(p.id, p); }
    public synchronized void save(NpcProfile n) { write("npcs", n.look.id, n.toJsonString()); npcs.put(n.look.id, n); }

    /** Удалённый файл переименовывается в .bak, чтобы сцену можно было вернуть. */
    public synchronized boolean delete(String dir, String id) {
        Map<String, ?> map = switch (dir) { case "scenes" -> scenes; case "projects" -> projects; case "npcs" -> npcs; default -> Map.of(); };
        if (!map.containsKey(id)) return false;
        try {
            Path f = root().resolve(dir).resolve(id + ".json");
            if (Files.exists(f)) Files.move(f, f.resolveSibling(id + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new SceneException("Не удалось удалить файл: " + e.getMessage());
        }
        map.remove(id);
        return true;
    }

    public synchronized Scene scene(String id) { Scene s = scenes.get(id); return s == null ? null : s.copy(); }
    public synchronized Project project(String id) { return projects.get(id); }
    public synchronized NpcProfile npc(String id) { NpcProfile n = npcs.get(id); return n == null ? null : NpcProfile.parse(n.toJsonString()); }
    public synchronized Set<String> sceneIds() { return new TreeSet<>(scenes.keySet()); }
    public synchronized Set<String> projectIds() { return new TreeSet<>(projects.keySet()); }
    public synchronized Set<String> npcIds() { return new TreeSet<>(npcs.keySet()); }
    public synchronized List<String> errors() { return List.copyOf(errors); }
}
