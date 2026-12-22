package com.echovoid.cinematic.client.gui;

import com.echovoid.cinematic.client.gui.Theme.EchoButton;
import com.echovoid.cinematic.client.render.Skins;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.entity.NpcProfile;
import com.echovoid.cinematic.net.Network;
import com.google.gson.*;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Редактор NPC: внешность, характер, предметы, а для библиотеки — ещё поведение, маршрут и реплики. */
public final class NpcScreen extends Screen {
    private static final List<String> EMOTIONS = ClipType.EMOTION.param("emotion").options();
    private static final List<String> TEMPERAMENTS = List.of("calm", "cheerful", "grim", "aggressive", "mysterious");
    private final Actor a;
    private final NpcProfile profile;
    private final Runnable done;
    private Form form;

    private NpcScreen(Actor a, NpcProfile profile, Runnable done) {
        super(Component.literal(a.displayName()));
        this.a = a;
        this.profile = profile;
        this.done = done;
    }

    public static NpcScreen library(NpcProfile p) {
        return new NpcScreen(p.look, p, () -> net.minecraft.client.Minecraft.getInstance().setScreen(new DirectorScreen()));
    }

    static NpcScreen role(Actor a, Runnable done) { return new NpcScreen(a, null, done); }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { done.run(); }

    @Override protected void init() {
        int keep = form == null ? 0 : form.scroll();
        form = new Form(8, 26, Math.min(340, width - 130), height - 56, this::addRenderableWidget, this::removeWidget);
        form.section("Внешность");
        form.text("Имя", "Показывается в репликах и над головой", a.name, s -> a.name = s);
        form.text("Цвет имени", "#RRGGBB", a.nameColor, s -> { color(s); a.nameColor = s; });
        form.text("Скин", "Текстура 64×64 из ресурс-пака (мод:textures/npc/имя.png) или player:Ник — только внешность", a.skin, s -> a.skin = s);
        form.toggle("Тонкие руки", "Модель Alex", a.slim, v -> a.slim = v);
        form.number("Рост", "1 — взрослый, 0.7 — ребёнок", a.scale, v -> { if (v < 0.1 || v > 8) throw new IllegalArgumentException("От 0.1 до 8"); a.scale = v; });
        form.toggle("Имя над головой", "Видно зрителям", a.showName, v -> a.showName = v);
        form.text("Правая рука", "ID предмета, например minecraft:torch", a.mainHand, s -> a.mainHand = s);
        form.text("Левая рука", "ID предмета", a.offHand, s -> a.offHand = s);
        form.section("Характер");
        form.choice("Темперамент", "Определяет набор жестов вне сцены", a.personality.temperament, TEMPERAMENTS, s -> a.personality.temperament = s);
        form.choice("Эмоция", "Исходная эмоция", a.emotion, EMOTIONS, s -> a.emotion = s);
        form.number("Энергия", "0..1: темп движений и частота жестов", a.personality.energy, v -> a.personality.energy = unit(v));
        form.number("Общительность", "0..1: как охотно смотрит на окружающих", a.personality.sociability, v -> a.personality.sociability = unit(v));
        form.number("Смелость", "0..1: ниже 0.35 убегает от монстров", a.personality.courage, v -> a.personality.courage = unit(v));
        form.text("Описание", "Заметка для сценариста", a.personality.description, s -> a.personality.description = s);
        if (profile == null) {
            form.section("Место в сцене");
            vec("Позиция", a.pos, v -> a.pos = v);
            form.number("Поворот", "0 = +Z, 90 = -X", a.yaw, v -> a.yaw = (float) v);
            form.toggle("Скрыт в начале", "Появится действием appear", a.hidden, v -> a.hidden = v);
        } else {
            form.section("Жизнь вне сцен");
            form.choice("Поведение", "idle — стоит, wander — гуляет, patrol — ходит по маршруту", profile.behavior, NpcProfile.BEHAVIORS, s -> profile.behavior = s);
            JsonArray r = new JsonArray();
            profile.route.forEach(v -> r.add(Json.vec(v)));
            form.text("Маршрут", "Мировые координаты: [[x,y,z],...]", r.toString(), s -> {
                JsonElement e = parse(s);
                profile.route.clear();
                if (e instanceof JsonArray arr) for (Json.PathPoint p : Json.points(arr)) profile.route.add(p.pos());
            });
            for (int i = 0; i < profile.lines.size(); i++) {
                int n = i;
                form.text("Реплика " + (i + 1), "Говорит, когда игрок обращается к нему; пустые удаляются при сохранении", profile.lines.get(i), s -> profile.lines.set(n, s));
            }
            form.button("+ реплика", Theme.VIOLET, () -> { profile.lines.add(""); rebuildWidgets(); });
        }
        form.setScroll(keep);
        if (profile != null) addRenderableWidget(new EchoButton(8, height - 24, 100, 16, "Сохранить", Theme.TEAL, () -> {
            profile.lines.removeIf(String::isBlank);
            Network.sendDocToServer("save_npc", profile.toJsonString());
        }));
        addRenderableWidget(new EchoButton(profile != null ? 112 : 8, height - 24, 100, 16, "Готово", Theme.VIOLET, this::onClose));
    }

    static JsonElement parse(String s) {
        try {
            return JsonParser.parseString(s.isBlank() ? "[]" : s);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("Неверный JSON");
        }
    }

    private void vec(String label, Vec3d v, Consumer<Vec3d> set) {
        form.text(label, "x y z относительно начала сцены", Json.round(v.x()) + " " + Json.round(v.y()) + " " + Json.round(v.z()), s -> {
            JsonElement e = ClipType.LIGHT.param("at").parse(s);
            if (e == null) throw new IllegalArgumentException("Нужны три числа: x y z");
            set.accept(Json.vec(e, Vec3d.ZERO));
        });
    }

    private static void color(String s) { if (!s.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Нужен цвет #RRGGBB"); }

    private static double unit(double v) {
        if (v < 0 || v > 1) throw new IllegalArgumentException("Нужно число от 0 до 1");
        return v;
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) { return form.scrolled(mx, my, dy) || super.mouseScrolled(mx, my, dx, dy); }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, Theme.BG);
        Theme.header(g, "NPC · " + a.id, width);
        String tip = form.render(g, mx, my);
        if (tip != null) g.drawString(font, font.plainSubstrByWidth(tip, width - 230), 220, height - 20, Theme.MUTED);
        portrait(g, Math.min(360, width - 112), 40);
    }

    /** Портрет спереди собирается из участков скина 64×64. */
    private void portrait(GuiGraphics g, int x, int y) {
        ResourceLocation t = Skins.resolve(a.skin);
        int k = 5, arm = a.slim ? 3 : 4;
        Theme.panel(g, x, y, 16 * k + 12, 32 * k + 12);
        int ox = x + 6, oy = y + 6;
        part(g, t, ox + 4 * k, oy, 8, 8, 8, 8, k);
        part(g, t, ox + 4 * k, oy + 8 * k, 20, 20, 8, 12, k);
        part(g, t, ox + (4 - arm) * k, oy + 8 * k, 44, 20, arm, 12, k);
        part(g, t, ox + 12 * k, oy + 8 * k, 36, 52, arm, 12, k);
        part(g, t, ox + 4 * k, oy + 20 * k, 4, 20, 4, 12, k);
        part(g, t, ox + 8 * k, oy + 20 * k, 20, 52, 4, 12, k);
        part(g, t, ox + 4 * k, oy, 40, 8, 8, 8, k); // капюшон или шляпа
        g.drawCenteredString(font, a.displayName(), x + 8 * k + 6, y + 32 * k + 18, 0xFF000000 | Json.color(a.nameColor, 0x22D3EE));
    }

    private static void part(GuiGraphics g, ResourceLocation t, int x, int y, int u, int v, int w, int h, int k) {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(t, x, y, w * k, h * k, u, v, w, h, 64, 64);
    }
}
