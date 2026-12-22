package com.echovoid.cinematic.server;

import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.core.model.SceneParser.SceneException;
import com.echovoid.cinematic.entity.*;
import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.net.Network;
import com.google.gson.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;

/** Серверная сторона редактора: каждое действие проверяет права, клиенту на слово не верим. */
public final class EditorService {
    private EditorService() {}

    public static boolean mayUpload(ServerPlayer p, String kind) {
        return switch (kind) {
            case "save_scene", "preview", "save_project" -> Permissions.has(p, Permissions.EDIT);
            case "save_npc" -> Permissions.has(p, Permissions.NPC);
            default -> false;
        };
    }

    public static void document(ServerPlayer p, String kind, String text) {
        run(p, () -> {
            switch (kind) {
                case "save_scene" -> {
                    Scene s = SceneStore.INSTANCE.parse(text);
                    SceneStore.INSTANCE.save(s);
                    List<SceneValidator.Issue> issues = SceneValidator.validate(s);
                    notice(p, issues.isEmpty() ? "Сцена «" + s.id + "» сохранена" : "Сохранено. " + issues.get(0) + (issues.size() > 1 ? " и ещё " + (issues.size() - 1) : ""));
                    sendBrowser(p, false);
                }
                case "save_project" -> {
                    Project x = Project.parse(text);
                    SceneStore.INSTANCE.save(x);
                    notice(p, "Проект «" + x.id + "» сохранён");
                    sendBrowser(p, false);
                }
                case "save_npc" -> {
                    NpcProfile n = NpcProfile.parse(text);
                    SceneStore.INSTANCE.save(n);
                    notice(p, "NPC «" + n.look.id + "» сохранён");
                    sendBrowser(p, false);
                }
                case "preview" -> preview(p, SceneStore.INSTANCE.parse(text));
                default -> { }
            }
        });
    }

    private static void preview(ServerPlayer p, Scene s) {
        List<SceneValidator.Issue> issues = SceneValidator.validate(s);
        if (SceneValidator.hasErrors(issues)) throw new SceneException(issues.stream().filter(SceneValidator.Issue::error).findFirst().orElseThrow().toString());
        Playback cur = Director.of(p);
        if (cur != null && cur.preview && cur.scene().id.equals(s.id) && cur.scene().absolute == s.absolute && cur.scene().originOffset.equals(s.originOffset)) {
            cur.replace(s);
            return;
        }
        Vec3 home = ViewerGuard.homeOf(p);
        Director.start(s, p.serverLevel(), home, List.of(p), true, "").setPaused(true);
    }

    public static void control(ServerPlayer p, String action, String arg, int value) {
        run(p, () -> {
            Playback cur = Director.of(p);
            if (action.equals("skip")) { // единственное действие, доступное любому зрителю
                if (cur != null && cur.scene().skippable) Director.leave(cur, p);
                return;
            }
            boolean npc = action.startsWith("npc_");
            boolean record = action.equals("record");
            if (!Permissions.has(p, npc ? Permissions.NPC : record ? Permissions.RECORD : Permissions.EDIT)) { notice(p, "Недостаточно прав"); return; }
            switch (action) {
                case "browser" -> sendBrowser(p, false);
                case "open_scene" -> sendScene(p, arg);
                case "open_project" -> {
                    Project x = SceneStore.INSTANCE.project(arg);
                    if (x != null) Network.sendDoc(p, "project", x.toJsonString());
                }
                case "npc_open" -> {
                    NpcProfile n = SceneStore.INSTANCE.npc(arg);
                    if (n != null) Network.sendDoc(p, "npc", n.toJsonString());
                }
                case "delete_scene" -> delete(p, "scenes", arg);
                case "delete_project" -> delete(p, "projects", arg);
                case "npc_delete" -> delete(p, "npcs", arg);
                case "npc_spawn" -> spawnNpc(p.serverLevel(), arg, p.position(), p.getYRot());
                case "play" -> Director.start(scene(arg), p.serverLevel(), ViewerGuard.homeOf(p), List.of(p), false, "");
                case "play_project" -> Director.startProject(project(arg), p.serverLevel(), ViewerGuard.homeOf(p), List.of(p), "");
                case "record" -> {
                    String[] a = arg.split("\\|", 2); // "id|параметры"
                    Director.start(scene(a[0]), p.serverLevel(), ViewerGuard.homeOf(p), List.of(p), false, a.length > 1 ? a[1] : "60x1920x1080xhigh");
                }
                case "resume" -> { if (cur != null) { if (cur.time() >= cur.scene().duration) cur.seek(0); cur.setPaused(false); } }
                case "pause" -> { if (cur != null) cur.setPaused(true); }
                case "seek" -> { if (cur != null) cur.seek(value); }
                case "stop" -> { if (cur != null) Director.leave(cur, p); }
                default -> { }
            }
        });
    }

    public static Scene scene(String id) {
        Scene s = SceneStore.INSTANCE.scene(id);
        if (s == null) throw new SceneException("Нет сцены «" + id + "»");
        return s;
    }

    public static Project project(String id) {
        Project x = SceneStore.INSTANCE.project(id);
        if (x == null) throw new SceneException("Нет проекта «" + id + "»");
        return x;
    }

    public static CinematicNpc spawnNpc(ServerLevel level, String id, Vec3 at, float yaw) {
        NpcProfile n = SceneStore.INSTANCE.npc(id);
        if (n == null) throw new SceneException("В библиотеке нет NPC «" + id + "»");
        CinematicNpc e = new CinematicNpc(EchoCinematic.NPC.get(), level);
        e.moveTo(at.x, at.y, at.z, yaw, 0);
        e.applyProfile(n);
        level.addFreshEntity(e);
        return e;
    }

    private static void delete(ServerPlayer p, String dir, String id) {
        if (SceneStore.INSTANCE.delete(dir, id)) notice(p, "«" + id + "» удалено. Копия осталась в файле " + id + ".bak");
        sendBrowser(p, false);
    }

    public static void sendScene(ServerPlayer p, String id) {
        sendBrowser(p, false);
        Network.sendDoc(p, "scene", scene(id).toJsonString());
    }

    /** open — открыть окно режиссёра, иначе только обновить данные. */
    public static void sendBrowser(ServerPlayer p, boolean open) {
        SceneStore st = SceneStore.INSTANCE;
        JsonObject o = new JsonObject();
        o.addProperty("open", open);
        JsonArray scenes = new JsonArray();
        for (String id : st.sceneIds()) {
            Scene s = st.scene(id);
            JsonObject x = new JsonObject();
            x.addProperty("id", id);
            x.addProperty("title", s.title);
            x.addProperty("info", String.format(Locale.ROOT, "%.1f с · NPC: %d · клипов: %d", s.duration / 20.0, s.actors.size(), s.clips.size()));
            scenes.add(x);
        }
        JsonArray projects = new JsonArray();
        for (String id : st.projectIds()) {
            JsonObject x = new JsonObject();
            x.addProperty("id", id);
            x.addProperty("title", st.project(id).title);
            x.addProperty("info", "сцен: " + st.project(id).scenes.size());
            projects.add(x);
        }
        JsonArray npcs = new JsonArray();
        for (String id : st.npcIds()) {
            NpcProfile n = st.npc(id);
            JsonObject x = new JsonObject();
            x.addProperty("id", id);
            x.addProperty("title", n.look.displayName());
            x.addProperty("info", n.look.personality.temperament + " · " + n.behavior);
            x.add("look", n.look.toJson());
            npcs.add(x);
        }
        o.add("scenes", scenes);
        o.add("projects", projects);
        o.add("npcs", npcs);
        JsonArray errors = new JsonArray();
        st.errors().forEach(errors::add);
        o.add("errors", errors);
        Network.sendDoc(p, "browser", o.toString());
    }

    public static void notice(ServerPlayer p, String text) { Network.sendDoc(p, "notice", text); }

    private static void run(ServerPlayer p, Runnable r) {
        try {
            r.run();
        } catch (SceneException e) {
            notice(p, e.getMessage());
            p.displayClientMessage(Component.literal(e.getMessage()).withColor(0xF87171), true);
        }
    }
}
