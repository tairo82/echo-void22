package com.echovoid.cinematic.client.gui;

import com.echovoid.cinematic.client.ClientData;
import com.echovoid.cinematic.client.gui.Theme.EchoButton;
import com.echovoid.cinematic.core.model.Project;
import com.echovoid.cinematic.net.Network;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Проект трейлера: порядок сцен. */
public final class ProjectScreen extends Screen {
    private final Project project;

    public ProjectScreen(Project p) {
        super(Component.literal(p.title));
        project = p;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(new DirectorScreen()); }

    @Override protected void init() {
        EditBox title = addRenderableWidget(new EditBox(font, 8, 26, 200, 16, Component.literal("Название")));
        title.setMaxLength(128);
        title.setValue(project.title);
        title.setResponder(s -> project.title = s);
        addRenderableWidget(new EchoButton(214, 26, 80, 16, "Сохранить", Theme.TEAL, () -> Network.sendDocToServer("save_project", project.toJsonString())));
        int half = width / 2;
        for (int i = 0; i < project.scenes.size() && 64 + i * 18 < height - 30; i++) {
            int n = i, y = 62 + i * 18;
            addRenderableWidget(new EchoButton(half - 66, y, 16, 14, "▲", Theme.VIOLET, () -> move(n, -1)));
            addRenderableWidget(new EchoButton(half - 48, y, 16, 14, "▼", Theme.VIOLET, () -> move(n, 1)));
            addRenderableWidget(new EchoButton(half - 30, y, 16, 14, "×", Theme.RED, () -> { project.scenes.remove(n); rebuildWidgets(); }));
        }
        for (int i = 0; i < ClientData.scenes.size() && 64 + i * 18 < height - 30; i++) {
            String id = ClientData.scenes.get(i).id();
            addRenderableWidget(new EchoButton(half + 8, 62 + i * 18, width - half - 16, 14, "+ " + id, Theme.TEAL, () -> { project.scenes.add(id); rebuildWidgets(); }));
        }
    }

    private void move(int i, int d) {
        if (i + d < 0 || i + d >= project.scenes.size()) return;
        Collections.swap(project.scenes, i, i + d);
        rebuildWidgets();
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, Theme.BG);
        Theme.header(g, "ПРОЕКТ · " + project.id, width);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.drawString(font, "Порядок показа", 8, 49, Theme.TEAL);
        g.drawString(font, "Добавить сцену", width / 2 + 8, 49, Theme.TEAL);
        for (int i = 0; i < project.scenes.size() && 64 + i * 18 < height - 30; i++) {
            String id = project.scenes.get(i);
            boolean ok = ClientData.scenes.stream().anyMatch(e -> e.id().equals(id));
            g.drawString(font, i + 1 + ". " + id + (ok ? "" : " (нет файла)"), 10, 65 + i * 18, ok ? Theme.TEXT : Theme.RED);
        }
        Theme.notice(g, 10, height - 16, width - 20);
    }
}
