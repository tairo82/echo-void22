package com.echovoid.cinematic.client;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.client.gui.*;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.entity.NpcProfile;
import com.echovoid.cinematic.net.Payloads.ControlToClient;
import com.google.gson.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Принимает документы сервера и хранит списки для окон редактора. */
public final class ClientData {
    public record Entry(String id, String title, String info, JsonObject look) {}

    public static List<Entry> scenes = List.of(), projects = List.of(), npcs = List.of();
    public static List<String> errors = List.of();
    public static String notice = "";
    public static long noticeAt;
    public static boolean openOnUpdate;

    private ClientData() {}

    static void document(String kind, String text) {
        Minecraft mc = Minecraft.getInstance();
        try {
            switch (kind) {
                case "play" -> ClientSession.play(JsonParser.parseString(text).getAsJsonObject());
                case "browser" -> {
                    JsonObject o = JsonParser.parseString(text).getAsJsonObject();
                    scenes = entries(Json.arr(o, "scenes"));
                    projects = entries(Json.arr(o, "projects"));
                    npcs = entries(Json.arr(o, "npcs"));
                    List<String> err = new ArrayList<>();
                    Json.arr(o, "errors").forEach(e -> err.add(e.getAsString()));
                    errors = err;
                    if (mc.screen instanceof DirectorScreen d) d.refresh();
                    else if (Json.bool(o, "open", false) || openOnUpdate) mc.setScreen(new DirectorScreen());
                    openOnUpdate = false;
                }
                case "scene" -> mc.setScreen(new TimelineScreen(SceneParser.parse(text)));
                case "project" -> mc.setScreen(new ProjectScreen(Project.parse(text)));
                case "npc" -> mc.setScreen(NpcScreen.library(NpcProfile.parse(text)));
                case "notice" -> notice(text);
                default -> { }
            }
        } catch (RuntimeException e) {
            EchoCinematic.LOG.error("Не удалось обработать документ {}", kind, e);
            notice("Ошибка: " + e.getMessage());
        }
    }

    public static void notice(String text) {
        notice = text;
        noticeAt = System.currentTimeMillis();
        var p = Minecraft.getInstance().player;
        if (p != null && Minecraft.getInstance().screen == null) p.displayClientMessage(Component.literal(text), false);
    }

    private static List<Entry> entries(JsonArray a) {
        List<Entry> out = new ArrayList<>();
        for (JsonElement e : a) {
            JsonObject o = e.getAsJsonObject();
            out.add(new Entry(Json.str(o, "id", ""), Json.str(o, "title", ""), Json.str(o, "info", ""), Json.obj(o, "look")));
        }
        return out;
    }

    static void control(ControlToClient p) {
        ClientSession s = ClientSession.current;
        switch (p.action()) {
            case "sync" -> { if (s != null && s.id == p.session()) s.sync(p.tick(), p.paused()); }
            case "stop" -> { if (s != null && s.id == p.session()) ClientSession.stop(false); }
            case "freecam" -> FreeCam.toggle();
            default -> { }
        }
    }
}
