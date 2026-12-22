package com.echovoid.cinematic.client.gui;

import com.echovoid.cinematic.client.*;
import com.echovoid.cinematic.client.gui.Theme.EchoButton;
import com.echovoid.cinematic.client.render.Animations;
import com.echovoid.cinematic.core.eval.CameraPose;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.net.Network;
import com.google.gson.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Монтажная шкала. Сверху — живой предпросмотр с настоящими NPC, справа — инспектор, снизу — дорожки.
 * Щелчок по линейке — перемотка, перетаскивание клипа — перенос, края — длительность, правая кнопка по дорожке — новый клип.
 */
public final class TimelineScreen extends Screen {
    private static final int LABEL = 76, ROW = 13, RULER = 12;
    private static JsonObject clipboard;

    private Scene scene;
    private Clip selected;
    private Form form;
    private int panelW, timelineY;
    private double zoom = 0;      // пикселей на тик; 0 — подобрать под длину сцены
    private double left;          // первый видимый тик
    private int rowScroll;
    private final List<Row> rows = new ArrayList<>();
    private List<ClipType> menu = List.of();
    private int menuX, menuY, menuTick;

    private enum Drag { NONE, SEEK, MOVE, START, END }
    private Drag drag = Drag.NONE;
    private double dragOffset;

    private final Deque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String snapshot;
    private String saved;
    private int sendIn = 1;
    private int seekTo = -1;
    private boolean confirmExit;

    /** Строка шкалы: пересекающиеся клипы одной дорожки раскладываются по нескольким строкам. */
    private record Row(Track track, List<Clip> clips, boolean head) {}

    public TimelineScreen(Scene scene) {
        super(Component.literal(scene.title));
        this.scene = scene;
        this.snapshot = this.saved = scene.toJsonString();
    }

    @Override public boolean isPauseScreen() { return false; }

    // ---- Построение ----

    @Override protected void init() {
        panelW = Math.max(170, Math.min(230, width * 2 / 5));
        timelineY = height - Math.max(96, Math.min(190, height * 2 / 5));
        int x = 4;
        x = bar(x, 60, "Сохранить", Theme.TEAL, this::save);
        x = bar(x, 22, playing() ? "❚❚" : "▶", Theme.VIOLET, this::togglePlay);
        x = bar(x, 18, "■", Theme.VIOLET, () -> { Network.controlServer("pause", "", 0); seek(0); });
        x = bar(x, 18, "↶", Theme.VIOLET, () -> history(undo, redo));
        x = bar(x, 18, "↷", Theme.VIOLET, () -> history(redo, undo));
        x = bar(x, 52, "Диалоги", Theme.VIOLET, () -> minecraft.setScreen(new DialogueScreen(scene, this::back)));
        bar(x, 52, "+ NPC", Theme.VIOLET, this::addActor);
        form = new Form(width - panelW, 40, panelW, timelineY - 42, this::addRenderableWidget, this::removeWidget);
        if (selected != null) clipForm(); else sceneForm();
        layoutRows();
        if (zoom == 0) fit();
    }

    private int bar(int x, int w, String text, int color, Runnable r) {
        addRenderableWidget(new EchoButton(x, 22, w, 15, text, color, r));
        return x + w + 3;
    }

    /** Возврат из дочернего окна: изменения попадают в историю и предпросмотр. */
    private void back() {
        minecraft.setScreen(this);
        changed();
    }

    private void fit() { zoom = Math.max(0.05, (width - LABEL - 12.0) / Math.max(20, scene.duration)); }

    private void sceneForm() {
        form.section("Сцена «" + scene.id + "»");
        form.text("Название", "Для списка и титров", scene.title, s -> { scene.title = s; changed(); });
        form.number("Длина, тиков", "20 тиков = 1 секунда", scene.duration, v -> { if (v < 1) throw new IllegalArgumentException("Не меньше 1"); scene.duration = (int) v; changed(); });
        form.toggle("Мировые коорд.", "Да — координаты мира; нет — относительно точки запуска", scene.absolute, v -> { scene.absolute = v; changed(); });
        form.text("Сдвиг начала", "x y z от точки запуска", vec(scene.originOffset), s -> { scene.originOffset = parseVec(s); changed(); });
        form.toggle("Блокир. игрока", "Зритель не управляет персонажем во время сцены", scene.lockPlayers, v -> { scene.lockPlayers = v; changed(); });
        form.toggle("Скрыть HUD", "Убрать интерфейс игры", scene.hideHud, v -> { scene.hideHud = v; changed(); });
        form.toggle("Можно пропустить", "Зритель может выйти клавишей пропуска", scene.skippable, v -> { scene.skippable = v; changed(); });
        form.text("Условия запуска", "JSON-массив условий", scene.conditions.toString(), s -> { scene.conditions = array(s); changed(); });
        form.text("Концовки", "[{\"scene\":\"id\",\"conditions\":[...]}]", scene.next.toString(), s -> { scene.next = array(s); changed(); });
        form.section("NPC в сцене: " + scene.actors.size());
        for (Actor a : scene.actors) form.button(a.displayName() + "  (" + a.id + ")", Theme.TEAL, () -> minecraft.setScreen(NpcScreen.role(a, this::back)));
        if (!scene.actors.isEmpty()) form.button("Убрать последнего NPC", Theme.RED, () -> {
            Actor a = scene.actors.remove(scene.actors.size() - 1);
            scene.clips.removeIf(c -> c.type.param("actor") != null && c.str("actor").equals(a.id));
            for (Clip c : scene.clips) for (Param p : c.type.params) if (p.kind() == Param.Kind.ACTOR && c.str(p.key()).equals(a.id)) c.params.remove(p.key());
            changed();
            rebuildWidgets();
        });
        form.section("Подсказка");
        form.button("Правая кнопка по дорожке — добавить клип", Theme.LINE, () -> ClientData.notice("Щёлкните правой кнопкой по нужной дорожке внизу"));
    }

    private void clipForm() {
        Clip c = selected;
        form.section(c.type.title + " · " + c.id);
        form.number("Начало", "Тик начала", c.start, v -> { if (v < 0) throw new IllegalArgumentException("Не меньше 0"); c.start = (int) v; changed(); });
        form.number("Длительность", "В тиках", c.duration, v -> { if (v < 1) throw new IllegalArgumentException("Не меньше 1"); c.duration = (int) v; changed(); });
        for (Param p : c.type.params) {
            String value = c.has(p.key()) ? show(p, c.params.get(p.key())) : p.def();
            switch (p.kind()) {
                case BOOL -> form.toggle(p.key(), p.help(), c.bool(p.key()), v -> { c.params.addProperty(p.key(), v); changed(); });
                case ENUM -> form.choice(p.key(), p.help(), c.str(p.key()), p.options(), s -> { c.params.addProperty(p.key(), s); changed(); });
                case ACTOR -> {
                    List<String> ids = new ArrayList<>(List.of(""));
                    scene.actors.forEach(a -> ids.add(a.id));
                    form.choice(p.key(), p.help(), c.str(p.key()), ids, s -> { if (s.isEmpty()) c.params.remove(p.key()); else c.params.addProperty(p.key(), s); changed(); });
                }
                default -> {
                    if (p.key().equals("animation") || p.key().equals("gesture")) {
                        List<String> names = new ArrayList<>(Animations.names());
                        if (!names.contains(c.str(p.key()))) names.add(0, c.str(p.key()));
                        if (!names.contains("")) names.add("");
                        form.choice(p.key(), p.help(), c.str(p.key()), names, s -> { c.params.addProperty(p.key(), s); changed(); });
                    } else {
                        form.text(p.key(), p.help(), value, s -> {
                            JsonElement e = p.parse(s);
                            String err = e == null ? null : p.check(e);
                            if (err != null) throw new IllegalArgumentException(err);
                            if (e == null) c.params.remove(p.key()); else c.params.add(p.key(), e);
                            changed();
                        });
                    }
                }
            }
        }
        if (c.type == ClipType.CAMERA) {
            form.button("Облететь и поставить точки", Theme.TEAL, () -> fly(c, true));
            form.button("Очистить точки", Theme.RED, () -> { c.params.remove("points"); changed(); rebuildWidgets(); });
        } else if (c.type.param("points") != null || c.type.param("at") != null) {
            form.button(c.type.param("points") != null ? "Указать точки на месте" : "Указать место", Theme.TEAL, () -> fly(c, false));
        }
        form.button("Дублировать", Theme.VIOLET, () -> paste(c.toJson(), c.end()));
        form.button("Удалить клип", Theme.RED, this::deleteSelected);
    }

    private static String show(Param p, JsonElement e) {
        if (p.kind() == Param.Kind.VEC3) return vec(Json.vec(e, Vec3d.ZERO));
        return e.isJsonPrimitive() ? e.getAsString() : e.toString();
    }

    private static String vec(Vec3d v) { return Json.round(v.x()) + " " + Json.round(v.y()) + " " + Json.round(v.z()); }

    private static Vec3d parseVec(String s) {
        JsonElement e = ClipType.LIGHT.param("at").parse(s);
        if (e == null) throw new IllegalArgumentException("Нужны три числа: x y z");
        return Json.vec(e, Vec3d.ZERO);
    }

    private static JsonArray array(String s) {
        if (NpcScreen.parse(s) instanceof JsonArray a) return a;
        throw new IllegalArgumentException("Нужен массив [...]");
    }

    /**
     * Уводит режиссёра в свободную камеру; каждое нажатие клавиши точки добавляет точку в клип.
     * Для камеры сохраняется ракурс, для маршрутов и эффектов — место на уровне ног.
     */
    private void fly(Clip c, boolean camera) {
        ClientSession s = ClientSession.current;
        if (s == null || s.pose == null) { ClientData.notice("Ошибка: предпросмотр ещё не готов"); return; }
        Network.controlServer("pause", "", 0);
        boolean single = !camera && c.type.param("points") == null;
        FreeCam.start(s.pose, p -> {
            Vec3d v = p.pos().add(-s.origin.x, -s.origin.y - (camera ? 0 : 1.62), -s.origin.z);
            JsonElement pt = Json.vec(v);
            if (camera) {
                JsonObject o = new JsonObject();
                o.addProperty("x", Json.round(v.x()));
                o.addProperty("y", Json.round(v.y()));
                o.addProperty("z", Json.round(v.z()));
                o.addProperty("yaw", Json.round(p.yaw()));
                o.addProperty("pitch", Json.round(p.pitch()));
                o.addProperty("roll", Json.round(p.roll()));
                o.addProperty("fov", Json.round(p.fov()));
                pt = o;
            }
            if (single) { c.params.add("at", pt); FreeCam.exit(); return; }
            JsonArray a = Json.arr(c.params, "points");
            a.add(pt);
            c.params.add("points", a);
        }, this::back);
    }

    private void layoutRows() {
        rows.clear();
        for (Track t : Track.values()) {
            List<List<Clip>> lanes = new ArrayList<>();
            List<Clip> clips = scene.clips.stream().filter(c -> c.type.track == t).sorted(Comparator.comparingInt((Clip c) -> c.start).thenComparing(c -> c.id)).toList();
            for (Clip c : clips) {
                List<Clip> lane = lanes.stream().filter(l -> l.get(l.size() - 1).end() <= c.start).findFirst().orElse(null);
                if (lane == null) lanes.add(lane = new ArrayList<>());
                lane.add(c);
            }
            if (lanes.isEmpty()) lanes.add(new ArrayList<>());
            for (int i = 0; i < lanes.size(); i++) rows.add(new Row(t, lanes.get(i), i == 0));
        }
        rowScroll = Math.max(0, Math.min(rowScroll, Math.max(0, rows.size() - visibleRows())));
    }

    // ---- Изменения ----

    private void changed() {
        String now = scene.toJsonString();
        if (now.equals(snapshot)) return;
        undo.push(snapshot);
        if (undo.size() > 100) undo.removeLast();
        redo.clear();
        snapshot = now;
        confirmExit = false;
        layoutRows();
        sendIn = 8; // не отправляем каждую букву: ждём короткой паузы в правках
        ClientSession s = ClientSession.current;
        if (s != null && s.preview) s.setScene(scene.copy());
    }

    private void history(Deque<String> from, Deque<String> to) {
        if (from.isEmpty()) return;
        to.push(snapshot);
        snapshot = from.pop();
        scene = SceneParser.parse(snapshot);
        selected = selected == null ? null : scene.clip(selected.id);
        sendIn = 1;
        rebuildWidgets();
    }

    private void save() {
        saved = scene.toJsonString();
        Network.sendDocToServer("save_scene", saved);
    }

    private void addActor() {
        Set<String> used = new HashSet<>();
        scene.actors.forEach(a -> used.add(a.id));
        // Сначала предлагаем ещё не занятых NPC библиотеки, затем — новых.
        Actor a = ClientData.npcs.stream().filter(e -> !used.contains(e.id())).findFirst().map(e -> Actor.read(e.look())).orElseGet(Actor::new);
        String base = a.id;
        for (int i = 2; used.contains(a.id); i++) a.id = base + "_" + i;
        a.pos = new Vec3d(scene.actors.size() * 1.5, 0, 0);
        scene.actors.add(a);
        changed();
        minecraft.setScreen(NpcScreen.role(a, this::back));
    }

    private void addClip(ClipType type, int at) {
        JsonObject p = new JsonObject();
        if (type.param("actor") != null && type.track != Track.SOUND && type.track != Track.PARTICLE && !scene.actors.isEmpty()) p.addProperty("actor", scene.actors.get(0).id);
        Clip c = new Clip(scene.freeClipId(type), type, at, type.defaultDuration, p);
        scene.clips.add(c);
        scene.duration = Math.max(scene.duration, c.end());
        selected = c;
        changed();
        rebuildWidgets();
    }

    private void paste(JsonObject src, int at) {
        ClipType type = ClipType.byId(Json.str(src, "type", ""));
        if (type == null) return;
        Clip c = new Clip(scene.freeClipId(type), type, at, (int) Json.num(src, "duration", 20), Json.obj(src, "params").deepCopy());
        scene.clips.add(c);
        selected = c;
        changed();
        rebuildWidgets();
    }

    private void deleteSelected() {
        if (selected == null) return;
        scene.clips.remove(selected);
        selected = null;
        changed();
        rebuildWidgets();
    }

    // ---- Показ ----

    private static boolean playing() { return ClientSession.current != null && ClientSession.current.preview && !ClientSession.current.paused; }
    private double now() { return ClientSession.current != null ? ClientSession.current.time : 0; }
    private void togglePlay() { Network.controlServer(playing() ? "pause" : "resume", "", 0); }

    private void seek(double t) {
        int v = (int) Math.max(0, Math.min(scene.duration, Math.round(t)));
        if (ClientSession.current != null) ClientSession.current.seekLocal(v);
        seekTo = v;
    }

    private boolean wasPlaying;

    @Override public void tick() {
        if (sendIn > 0 && --sendIn == 0) Network.sendDocToServer("preview", scene.toJsonString());
        if (seekTo >= 0) { Network.controlServer("seek", "", seekTo); seekTo = -1; } // не чаще раза в тик
        if (wasPlaying != playing()) { // значок на кнопке
            wasPlaying = playing();
            rebuildWidgets();
        }
    }

    // ---- Ввод ----

    private int visibleRows() { return Math.max(1, (height - timelineY - RULER - 14) / ROW); }
    private double tickAt(double mx) { return left + (mx - LABEL) / zoom; }
    private int xAt(double tick) { return LABEL + (int) Math.round((tick - left) * zoom); }
    private int rowAt(double my) { return my < timelineY + RULER ? -1 : (int) ((my - timelineY - RULER) / ROW) + rowScroll; }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (!menu.isEmpty()) {
            int i = (int) (my - menuY) / 12;
            List<ClipType> m = menu;
            menu = List.of();
            if (mx >= menuX && mx < menuX + 120 && my >= menuY && i < m.size()) addClip(m.get(i), menuTick);
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        setFocused(null);
        if (my < timelineY) return false;
        int r = rowAt(my);
        if (r < 0) {
            if (mx >= LABEL) { drag = Drag.SEEK; seek(tickAt(mx)); }
            return true;
        }
        if (r >= rows.size() || r >= rowScroll + visibleRows()) return false;
        Row row = rows.get(r);
        if (button == 1 || mx < LABEL) {
            menu = Arrays.stream(ClipType.values()).filter(t -> t.track == row.track).toList();
            menuTick = mx < LABEL ? (int) now() : (int) Math.max(0, tickAt(mx));
            menuX = (int) Math.min(mx, width - 124);
            menuY = (int) Math.min(my, height - menu.size() * 12 - 4);
            return true;
        }
        Clip hit = null;
        for (Clip c : row.clips) if (mx >= xAt(c.start) - 2 && mx <= xAt(c.end()) + 2) hit = c;
        boolean other = hit != selected;
        selected = hit;
        if (hit != null) {
            int x0 = xAt(hit.start), x1 = xAt(hit.end());
            boolean wide = x1 - x0 > 14;
            drag = wide && mx < x0 + 4 ? Drag.START : mx > x1 - 4 ? Drag.END : Drag.MOVE;
            dragOffset = tickAt(mx) - hit.start;
        }
        if (other) rebuildWidgets();
        return true;
    }

    /** Прилипание к краям соседних клипов и к курсору времени; Alt отключает. */
    private int snap(double t, Clip self) {
        int best = (int) Math.round(t);
        if (hasAltDown()) return Math.max(0, best);
        double limit = 5 / zoom;
        List<Integer> marks = new ArrayList<>(List.of(0, scene.duration, (int) now()));
        for (Clip c : scene.clips) if (c != self) { marks.add(c.start); marks.add(c.end()); }
        for (int m : marks) if (Math.abs(m - t) < limit) { limit = Math.abs(m - t); best = m; }
        return Math.max(0, best);
    }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (drag == Drag.NONE) return super.mouseDragged(mx, my, button, dx, dy);
        double t = tickAt(mx);
        if (drag == Drag.SEEK) { seek(t); return true; }
        if (selected == null) return true;
        Clip c = selected;
        switch (drag) {
            case MOVE -> {
                int start = snap(t - dragOffset, c), end = snap(t - dragOffset + c.duration, c);
                boolean byEnd = Math.abs(end - c.duration - (t - dragOffset)) < Math.abs(start - (t - dragOffset)) - 1e-6 && end >= c.duration;
                c.start = byEnd ? end - c.duration : start;
            }
            case START -> {
                int end = c.end(), s = Math.min(end - 1, snap(t, c));
                c.start = s;
                c.duration = end - s;
            }
            case END -> c.duration = Math.max(1, snap(t, c) - c.start);
            default -> { }
        }
        return true;
    }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (drag != Drag.NONE) {
            boolean edit = drag != Drag.SEEK;
            drag = Drag.NONE;
            if (edit) {
                String before = snapshot;
                changed();
                if (!before.equals(snapshot)) rebuildWidgets();
            }
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (form.scrolled(mx, my, dy)) return true;
        if (my < timelineY) return false;
        if (hasControlDown()) {
            double at = tickAt(mx);
            zoom = Math.max(0.02, Math.min(12, zoom * Math.pow(1.2, dy)));
            left = Math.max(0, at - (mx - LABEL) / zoom);
        } else if (hasShiftDown()) {
            left = Math.max(0, left - dy * 40 / zoom);
        } else {
            rowScroll = Math.max(0, Math.min(Math.max(0, rows.size() - visibleRows()), rowScroll - (int) Math.signum(dy)));
        }
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && !menu.isEmpty()) { menu = List.of(); return true; }
        if (hasControlDown() && key == GLFW.GLFW_KEY_S) { save(); return true; }
        boolean typing = getFocused() instanceof net.minecraft.client.gui.components.EditBox;
        if (!typing) {
            switch (key) {
                case GLFW.GLFW_KEY_SPACE -> { togglePlay(); return true; }
                case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> { deleteSelected(); return true; }
                case GLFW.GLFW_KEY_LEFT -> { seek(now() - (hasShiftDown() ? 20 : 1)); return true; }
                case GLFW.GLFW_KEY_RIGHT -> { seek(now() + (hasShiftDown() ? 20 : 1)); return true; }
                case GLFW.GLFW_KEY_HOME -> { seek(0); return true; }
                case GLFW.GLFW_KEY_F -> { left = 0; fit(); return true; }
                default -> { }
            }
            if (hasControlDown()) switch (key) {
                case GLFW.GLFW_KEY_C -> { if (selected != null) clipboard = selected.toJson(); return true; }
                case GLFW.GLFW_KEY_V -> { if (clipboard != null) paste(clipboard, (int) now()); return true; }
                case GLFW.GLFW_KEY_D -> { if (selected != null) paste(selected.toJson(), selected.end()); return true; }
                case GLFW.GLFW_KEY_Z -> { if (hasShiftDown()) history(redo, undo); else history(undo, redo); return true; }
                case GLFW.GLFW_KEY_Y -> { history(redo, undo); return true; }
                default -> { }
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void onClose() {
        if (!saved.equals(scene.toJsonString()) && !confirmExit) {
            confirmExit = true;
            ClientData.notice("Есть несохранённые правки. Ctrl+S — сохранить, Esc ещё раз — выйти без сохранения");
            return;
        }
        Network.controlServer("stop", "", 0);
        minecraft.setScreen(new DirectorScreen());
    }

    // ---- Отрисовка ----

    /** Фон прозрачный: за окном виден настоящий кадр сцены. */
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        Theme.header(g, "TIMELINE · " + scene.title + (saved.equals(snapshot) ? "" : " *"), width);
        g.fill(0, 20, width, 39, Theme.BG);
        String clock = String.format(Locale.ROOT, "%05.2f / %05.2f с  ·  тик %d", now() / 20, scene.duration / 20.0, (int) now());
        g.drawString(font, clock, width - font.width(clock) - 6, 6, Theme.TEAL);
        String tip = form.render(g, mx, my);
        timeline(g, mx, my);
        if (tip != null) g.drawString(font, font.plainSubstrByWidth(tip, width - 12), 6, height - 11, Theme.TEXT);
        else Theme.notice(g, 6, height - 11, width - 12);
    }

    private void timeline(GuiGraphics g, int mx, int my) {
        g.fill(0, timelineY, width, height, Theme.BG);
        g.fill(0, timelineY, width, timelineY + 1, Theme.LINE);
        int bottom = timelineY + RULER + visibleRows() * ROW;
        double step = 1;
        for (double s : new double[] {1, 5, 10, 20, 40, 100, 200, 400, 1200, 2400, 6000}) { step = s; if (s * zoom >= 34) break; }
        g.enableScissor(LABEL, timelineY, width, bottom);
        for (double t = Math.floor(left / step) * step; xAt(t) < width; t += step) {
            int x = xAt(t);
            g.fill(x, timelineY + RULER, x + 1, bottom, 0x30FFFFFF);
            g.drawString(font, String.format(Locale.ROOT, step < 20 ? "%.2f" : "%.0f", t / 20), x + 2, timelineY + 3, Theme.MUTED);
        }
        int endX = xAt(scene.duration);
        if (endX < width) g.fill(endX, timelineY, width, bottom, 0x60000000);
        for (int i = rowScroll; i < Math.min(rows.size(), rowScroll + visibleRows()); i++) {
            int y = timelineY + RULER + (i - rowScroll) * ROW;
            for (Clip c : rows.get(i).clips) {
                int x0 = xAt(c.start), x1 = Math.max(x0 + 3, xAt(c.end()));
                if (x1 < LABEL || x0 > width) continue;
                boolean sel = c == selected;
                g.fill(x0, y + 1, x1, y + ROW - 1, Theme.mix(0xFF150E26, c.type.track.color, sel ? 0.75F : 0.42F));
                g.renderOutline(x0, y + 1, x1 - x0, ROW - 2, sel ? 0xFFFFFFFF : c.type.track.color);
                String label = font.plainSubstrByWidth(label(c), x1 - x0 - 6);
                g.drawString(font, label, Math.max(x0, LABEL) + 3, y + 3, Theme.TEXT);
            }
        }
        int head = xAt(now());
        g.fill(head, timelineY, head + 1, bottom, Theme.TEAL);
        g.fill(head - 2, timelineY, head + 3, timelineY + 4, Theme.TEAL);
        g.disableScissor();
        for (int i = rowScroll; i < Math.min(rows.size(), rowScroll + visibleRows()); i++) {
            Row r = rows.get(i);
            int y = timelineY + RULER + (i - rowScroll) * ROW;
            g.fill(0, y + ROW - 1, width, y + ROW, 0x20FFFFFF);
            if (r.head) {
                g.fill(0, y + 1, 2, y + ROW - 1, r.track.color);
                g.drawString(font, r.track.title, 6, y + 3, Theme.TEXT);
                g.drawString(font, "+", LABEL - 9, y + 3, r.track.color);
            }
        }
    }

    private static String label(Clip c) {
        return switch (c.type) {
            case ACTION -> c.str("actor") + ": " + c.str("action");
            case ANIMATION -> c.str("actor") + ": " + c.str("animation");
            case EMOTION -> c.str("actor") + ": " + c.str("emotion");
            case DIALOGUE, SUBTITLE, TITLE -> c.str("text");
            case CAMERA -> c.str("mode");
            case SOUND, MUSIC -> c.str("sound");
            case FLAG -> c.str("key") + " = " + c.str("value");
            default -> c.type.title;
        };
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        if (menu.isEmpty()) return;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        Theme.panel(g, menuX, menuY, 120, menu.size() * 12 + 2);
        g.fill(menuX + 1, menuY + 1, menuX + 119, menuY + menu.size() * 12 + 1, 0xFF140D24);
        for (int i = 0; i < menu.size(); i++) {
            boolean hot = mx >= menuX && mx < menuX + 120 && my >= menuY + i * 12 && my < menuY + (i + 1) * 12;
            if (hot) g.fill(menuX + 1, menuY + 1 + i * 12, menuX + 119, menuY + 13 + i * 12, 0x668B5CF6);
            g.drawString(font, menu.get(i).title, menuX + 5, menuY + 3 + i * 12, Theme.TEXT);
        }
        g.pose().popPose();
    }
}
