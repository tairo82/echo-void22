package com.echovoid.cinematic.client.gui;

import com.echovoid.cinematic.client.*;
import com.echovoid.cinematic.client.ClientData.Entry;
import com.echovoid.cinematic.client.gui.Theme.EchoButton;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.entity.NpcProfile;
import com.echovoid.cinematic.net.Network;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Cinematic Director: списки сцен, проектов и NPC. */
public final class DirectorScreen extends Screen {
    private static final String[] TABS = {"Сцены", "Проекты", "NPC"};
    private static final int ROW = 26;
    private static int tab;
    private String selected = "";
    private int scroll;
    private EditBox newId;
    private String confirmDelete = "";

    public DirectorScreen() { super(Component.literal("Cinematic Director")); }

    @Override public boolean isPauseScreen() { return false; }

    public void refresh() { rebuildWidgets(); }

    private List<Entry> list() { return tab == 0 ? ClientData.scenes : tab == 1 ? ClientData.projects : ClientData.npcs; }

    @Override protected void init() {
        for (int i = 0; i < TABS.length; i++) {
            int t = i;
            addRenderableWidget(new EchoButton(8 + i * 78, 26, 74, 16, TABS[i], i == tab ? Theme.TEAL : Theme.VIOLET, () -> { tab = t; selected = ""; scroll = 0; rebuildWidgets(); }));
        }
        int x = width - 148, y = 50;
        String keep = newId == null ? "" : newId.getValue();
        newId = addRenderableWidget(new EditBox(font, x, y, 140, 16, Component.literal("id")));
        newId.setMaxLength(64);
        newId.setHint(Component.literal("id: латиница, 0-9, _"));
        newId.setValue(keep);
        button(x, y += 20, "Создать", Theme.TEAL, true, this::create);
        y += 10;
        boolean has = !selected.isEmpty();
        button(x, y += 20, "Открыть редактор", Theme.VIOLET, has, () -> Network.controlServer(tab == 0 ? "open_scene" : tab == 1 ? "open_project" : "npc_open", selected, 0));
        if (tab < 2) button(x, y += 20, "Запустить", Theme.VIOLET, has, () -> { onClose(); Network.controlServer(tab == 0 ? "play" : "play_project", selected, 0); });
        else button(x, y += 20, "Поставить здесь", Theme.VIOLET, has, () -> { onClose(); Network.controlServer("npc_spawn", selected, 0); });
        if (tab == 0) {
            button(x, y += 20, "Записать 1080p60", Theme.VIOLET, has, () -> record("60x1920x1080xmasterx4"));
            button(x, y += 20, "Записать 4K30", Theme.VIOLET, has, () -> record("30x3840x2160xmasterx8"));
        }
        button(x, y + 30, confirmDelete.equals(selected) && has ? "Точно удалить?" : "Удалить", Theme.RED, has, () -> {
            if (!confirmDelete.equals(selected)) { confirmDelete = selected; rebuildWidgets(); return; }
            Network.controlServer(tab == 0 ? "delete_scene" : tab == 1 ? "delete_project" : "npc_delete", selected, 0);
            selected = confirmDelete = "";
        });
    }

    private void record(String settings) { onClose(); Network.controlServer("record", selected + "|" + settings, 0); }

    private void button(int x, int y, String text, int color, boolean on, Runnable r) {
        EchoButton b = addRenderableWidget(new EchoButton(x, y, 140, 16, text, color, r));
        b.active = on;
    }

    private void create() {
        String id = newId.getValue().trim().toLowerCase(Locale.ROOT);
        if (!SceneParser.validId(id)) { ClientData.notice("Ошибка: в id допустимы только a-z, 0-9, _ и -"); return; }
        if (list().stream().anyMatch(e -> e.id().equals(id))) { ClientData.notice("Ошибка: «" + id + "» уже есть"); return; }
        switch (tab) {
            case 0 -> {
                Scene s = new Scene();
                s.id = id;
                s.title = id;
                minecraft.setScreen(new TimelineScreen(s));
            }
            case 1 -> {
                Project p = new Project();
                p.id = id;
                p.title = id;
                minecraft.setScreen(new ProjectScreen(p));
            }
            default -> {
                NpcProfile n = new NpcProfile();
                n.look.id = id;
                n.look.name = id;
                n.look.showName = true;
                minecraft.setScreen(NpcScreen.library(n));
            }
        }
    }

    private int listHeight() { return height - 50 - 24; }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (mx < 8 || mx > width - 160 || my < 50 || my > 50 + listHeight()) return false;
        int i = (int) (my - 50 + scroll) / ROW;
        if (i < 0 || i >= list().size()) return false;
        String id = list().get(i).id();
        boolean twice = id.equals(selected);
        selected = id;
        confirmDelete = "";
        rebuildWidgets();
        if (twice) Network.controlServer(tab == 0 ? "open_scene" : tab == 1 ? "open_project" : "npc_open", id, 0);
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(Math.max(0, list().size() * ROW - listHeight()), scroll - (int) (dy * ROW)));
        return true;
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, Theme.BG);
        Theme.header(g, "CINEMATIC DIRECTOR", width);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        int w = width - 168, h = listHeight();
        Theme.panel(g, 8, 50, w, h);
        g.enableScissor(9, 51, 7 + w, 49 + h);
        for (int i = 0; i < list().size(); i++) {
            Entry e = list().get(i);
            int y = 50 + i * ROW - scroll;
            if (y < 50 - ROW || y > 50 + h) continue;
            boolean sel = e.id().equals(selected), hot = mx > 8 && mx < 8 + w && my >= y && my < y + ROW;
            if (sel || hot) g.fill(9, y + 1, 7 + w, y + ROW, sel ? 0x558B5CF6 : 0x222E9FBF);
            if (sel) g.fill(9, y + 1, 11, y + ROW, Theme.TEAL);
            g.drawString(font, font.plainSubstrByWidth(e.title(), w - 90), 16, y + 5, Theme.TEXT);
            g.drawString(font, e.info(), 16, y + 15, Theme.MUTED);
            g.drawString(font, e.id(), w - font.width(e.id()), y + 5, Theme.MUTED);
        }
        g.disableScissor();
        if (list().isEmpty()) g.drawCenteredString(font, "Пока пусто: введите id справа и нажмите «Создать»", 8 + w / 2, 50 + h / 2, Theme.MUTED);
        if (!ClientData.errors.isEmpty()) g.drawString(font, font.plainSubstrByWidth(ClientData.errors.get(0), width - 260), 250, 30, Theme.RED);
        Theme.notice(g, 10, height - 16, width - 20);
    }
}
