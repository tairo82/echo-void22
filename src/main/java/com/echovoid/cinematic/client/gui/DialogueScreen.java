package com.echovoid.cinematic.client.gui;

import com.echovoid.cinematic.client.gui.Theme.EchoButton;
import com.echovoid.cinematic.core.model.*;
import com.google.gson.JsonObject;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Редактор диалога: все реплики сцены подряд, как в сценарии. Длительность подбирается под длину текста. */
public final class DialogueScreen extends Screen {
    private static final int ROW = 20;
    private final Scene scene;
    private final Runnable done;
    private int first;

    DialogueScreen(Scene scene, Runnable done) {
        super(Component.literal("Диалоги"));
        this.scene = scene;
        this.done = done;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { done.run(); }

    private List<Clip> lines() { return scene.clips.stream().filter(c -> c.type == ClipType.DIALOGUE).sorted(Comparator.comparingInt(c -> c.start)).toList(); }
    private int visible() { return Math.max(1, (height - 80) / ROW); }

    /** Печать текста плюс полторы секунды на чтение. */
    static int fit(Clip c) { return (int) Math.ceil(c.num("delay") + c.str("text").length() / Math.max(1, c.num("cps")) * 20 + 30); }

    @Override protected void init() {
        List<Clip> lines = lines();
        first = Math.max(0, Math.min(first, Math.max(0, lines.size() - visible())));
        List<String> ids = new ArrayList<>(scene.actors.stream().map(a -> a.id).toList());
        ids.add("");
        for (int i = first; i < Math.min(lines.size(), first + visible()); i++) {
            Clip c = lines.get(i);
            int y = 46 + (i - first) * ROW;
            EditBox start = addRenderableWidget(new EditBox(font, 8, y, 44, 16, Component.literal("Начало")));
            start.setValue(String.valueOf(c.start));
            start.setFilter(s -> s.matches("\\d{0,6}"));
            start.setResponder(s -> { if (!s.isEmpty()) c.start = Integer.parseInt(s); });
            addRenderableWidget(new EchoButton(56, y, 84, 16, c.str("actor").isEmpty() ? "— за кадром" : c.str("actor"), Theme.TEAL, () -> {
                c.params.addProperty("actor", ids.get((ids.indexOf(c.str("actor")) + 1) % ids.size()));
                rebuildWidgets();
            }));
            EditBox text = addRenderableWidget(new EditBox(font, 144, y, width - 144 - 76, 16, Component.literal("Текст")));
            text.setMaxLength(1024);
            text.setValue(c.str("text"));
            text.setResponder(s -> { c.params.addProperty("text", s); c.duration = fit(c); });
            addRenderableWidget(new EchoButton(width - 26, y, 18, 16, "×", Theme.RED, () -> { scene.clips.remove(c); rebuildWidgets(); }));
        }
        addRenderableWidget(new EchoButton(8, height - 24, 110, 16, "+ реплика", Theme.TEAL, () -> {
            Clip last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            JsonObject o = new JsonObject();
            if (!scene.actors.isEmpty()) { // собеседники по очереди
                int prev = last == null ? -1 : ids.indexOf(last.str("actor"));
                o.addProperty("actor", scene.actors.get((prev + 1) % scene.actors.size()).id);
                if (last != null && !last.str("actor").isEmpty() && scene.actors.size() > 1) o.addProperty("lookAt", last.str("actor"));
            }
            scene.clips.add(new Clip(scene.freeClipId(ClipType.DIALOGUE), ClipType.DIALOGUE, last == null ? 0 : last.end() + 5, 40, o));
            first = Integer.MAX_VALUE;
            rebuildWidgets();
        }));
        addRenderableWidget(new EchoButton(122, height - 24, 130, 16, "Расставить встык", Theme.VIOLET, () -> {
            int t = lines.isEmpty() ? 0 : lines.get(0).start;
            for (Clip c : lines) {
                c.start = t;
                t = c.end() + 5;
            }
            scene.duration = Math.max(scene.duration, t);
            rebuildWidgets();
        }));
        addRenderableWidget(new EchoButton(width - 88, height - 24, 80, 16, "Готово", Theme.VIOLET, this::onClose));
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        first = Math.max(0, first - (int) Math.signum(dy));
        rebuildWidgets();
        return true;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, Theme.BG);
        Theme.header(g, "ДИАЛОГИ · " + scene.title, width);
        g.drawString(font, "Тик", 10, 32, Theme.MUTED);
        g.drawString(font, "Кто говорит", 58, 32, Theme.MUTED);
        g.drawString(font, "Реплика", 146, 32, Theme.MUTED);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        List<Clip> lines = lines();
        for (int i = first; i < Math.min(lines.size(), first + visible()); i++)
            g.drawString(font, String.format(Locale.ROOT, "%.1f с", lines.get(i).duration / 20.0), width - 70, 50 + (i - first) * ROW, Theme.MUTED);
        if (lines.isEmpty()) g.drawCenteredString(font, "Реплик пока нет", width / 2, height / 2, Theme.MUTED);
    }
}
