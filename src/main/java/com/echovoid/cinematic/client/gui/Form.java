package com.echovoid.cinematic.client.gui;

import com.echovoid.cinematic.client.gui.Theme.EchoButton;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;

/** Прокручиваемая форма «подпись — поле». Используется инспектором клипа, сценой и редактором NPC. */
public final class Form {
    private static final int ROW = 18;
    private final int x, y, w, h;
    private final Consumer<AbstractWidget> add;
    private final Consumer<GuiEventListener> remove;
    private final List<Row> rows = new ArrayList<>();
    private int scroll;

    private static final class Row {
        String label, help, error;
        AbstractWidget widget;
        boolean wide;
    }

    public Form(int x, int y, int w, int h, Consumer<AbstractWidget> add, Consumer<GuiEventListener> remove) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.add = add;
        this.remove = remove;
    }

    public void clear() {
        rows.forEach(r -> { if (r.widget != null) remove.accept(r.widget); });
        rows.clear();
        scroll = 0;
    }

    public int scroll() { return scroll; }

    public void section(String title) {
        Row r = new Row();
        r.label = title;
        rows.add(r);
        layout();
    }

    private Row row(String label, String help, AbstractWidget widget, boolean wide) {
        Row r = new Row();
        r.label = label;
        r.help = help;
        r.widget = widget;
        r.wide = wide;
        rows.add(r);
        add.accept(widget);
        layout();
        return r;
    }

    private int fieldX() { return x + w * 2 / 5; }
    private int fieldW() { return w - w * 2 / 5 - 6; }

    /** set бросает IllegalArgumentException, если текст не подходит: поле подсветится, старое значение сохранится. */
    public void text(String label, String help, String value, Consumer<String> set) {
        EditBox b = new EditBox(Theme.font(), fieldX(), 0, fieldW(), ROW - 4, Component.literal(label));
        b.setMaxLength(32000);
        b.setValue(value);
        b.moveCursorToStart(false);
        Row r = row(label, help, b, false);
        b.setResponder(s -> {
            try {
                set.accept(s);
                r.error = null;
                b.setTextColor(0xE9E3FF);
            } catch (IllegalArgumentException e) {
                r.error = e.getMessage();
                b.setTextColor(0xF87171);
            }
        });
    }

    public void number(String label, String help, double value, DoubleConsumer set) {
        text(label, help, value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value), s -> {
            try {
                set.accept(Double.parseDouble(s.trim().replace(',', '.')));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Нужно число");
            }
        });
    }

    public void toggle(String label, String help, boolean value, Consumer<Boolean> set) {
        choice(label, help, value ? "да" : "нет", List.of("да", "нет"), s -> set.accept(s.equals("да")));
    }

    /** Переключатель вариантов: щелчок — следующий, с Shift — предыдущий. */
    public void choice(String label, String help, String value, List<String> options, Consumer<String> set) {
        String[] cur = {value};
        EchoButton[] ref = new EchoButton[1];
        ref[0] = new EchoButton(fieldX(), 0, fieldW(), ROW - 4, value.isEmpty() ? "—" : value, Theme.VIOLET, () -> {
            int step = net.minecraft.client.gui.screens.Screen.hasShiftDown() ? options.size() - 1 : 1;
            cur[0] = options.get(Math.floorMod(options.indexOf(cur[0]) + step, options.size()));
            ref[0].setMessage(Component.literal(cur[0].isEmpty() ? "—" : cur[0]));
            set.accept(cur[0]);
        });
        row(label, help, ref[0], false);
    }

    public void button(String text, int accent, Runnable action) { row("", "", new EchoButton(x + 4, 0, w - 10, ROW - 4, text, accent, action), true); }

    private void layout() {
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.widget == null) continue;
            int ry = y + 3 + i * ROW - scroll;
            r.widget.setY(ry);
            r.widget.visible = ry >= y && ry + ROW - 4 <= y + h;
        }
    }

    public boolean scrolled(double mx, double my, double dy) {
        if (mx < x || mx > x + w || my < y || my > y + h) return false;
        setScroll(scroll - (int) (dy * ROW));
        return true;
    }

    public void setScroll(int v) {
        scroll = Math.max(0, Math.min(Math.max(0, rows.size() * ROW + 6 - h), v));
        scroll -= scroll % ROW;
        layout();
    }

    /** Рисует подписи; возвращает подсказку для строки под курсором или null. */
    public String render(GuiGraphics g, int mx, int my) {
        Theme.panel(g, x, y, w, h);
        String tip = null;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int ry = y + 3 + i * ROW - scroll;
            if (ry < y || ry + ROW - 4 > y + h) continue;
            if (r.widget == null) {
                g.drawString(Theme.font(), r.label, x + 5, ry + 4, Theme.TEAL);
                continue;
            }
            if (!r.wide) g.drawString(Theme.font(), Theme.font().plainSubstrByWidth(r.label, w * 2 / 5 - 8), x + 5, ry + 3, r.error == null ? Theme.MUTED : Theme.RED);
            if (mx >= x && mx < fieldX() && my >= ry && my < ry + ROW && !r.wide) tip = r.error != null ? r.error : r.label + ": " + r.help;
        }
        int total = rows.size() * ROW + 6;
        if (total > h) g.fill(x + w - 3, y + h * scroll / total, x + w - 1, y + h * (scroll + h) / total, Theme.VIOLET);
        return tip;
    }
}
