package com.echovoid.cinematic.client.gui;

import com.echovoid.cinematic.client.ClientData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Стиль Echo Void: почти чёрный фон, фиолетовый и бирюзовый. */
public final class Theme {
    public static final int BG = 0xF00B0714, PANEL = 0xE6140D24, LINE = 0xFF2E2147, VIOLET = 0xFF8B5CF6, TEAL = 0xFF22D3EE,
        TEXT = 0xFFE9E3FF, MUTED = 0xFF8F84AD, RED = 0xFFF87171;

    private Theme() {}

    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, PANEL);
        g.renderOutline(x, y, w, h, LINE);
    }

    /** Заголовок с градиентной чертой. */
    public static void header(GuiGraphics g, String title, int w) {
        g.fill(0, 0, w, 20, BG);
        g.drawString(font(), title, 8, 6, TEXT);
        for (int i = 0; i < 32; i++) { // GuiGraphics умеет только вертикальный градиент, горизонтальный собираем из отрезков
            int x0 = w * i / 32, x1 = w * (i + 1) / 32;
            g.fill(x0, 19, x1, 20, mix(VIOLET, TEAL, i / 31F));
        }
    }

    public static void notice(GuiGraphics g, int x, int y, int w) {
        if (System.currentTimeMillis() - ClientData.noticeAt > 6000 || ClientData.notice.isEmpty()) return;
        g.drawString(font(), font().plainSubstrByWidth(ClientData.notice, w), x, y, ClientData.notice.startsWith("Ошибка") ? RED : TEAL);
    }

    public static Font font() { return Minecraft.getInstance().font; }

    public static int mix(int a, int b, float t) {
        int r = 0;
        for (int s = 0; s < 32; s += 8) r |= (int) ((a >>> s & 255) + ((b >>> s & 255) - (a >>> s & 255)) * t) << s;
        return r;
    }

    /** Кнопка в стиле мода. */
    public static final class EchoButton extends Button {
        private final int accent;

        public EchoButton(int x, int y, int w, int h, String text, int accent, Runnable action) {
            super(x, y, w, h, Component.literal(text), b -> action.run(), DEFAULT_NARRATION);
            this.accent = accent;
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean hot = active && isHoveredOrFocused();
            g.fill(x, y, x + w, y + h, hot ? mix(0xFF1B1230, accent, 0.35F) : 0xFF1B1230);
            g.renderOutline(x, y, w, h, active ? hot ? accent : mix(LINE, accent, 0.45F) : LINE);
            String s = font().plainSubstrByWidth(getMessage().getString(), w - 4);
            g.drawString(font(), s, x + (w - font().width(s)) / 2, y + (h - 8) / 2, active ? TEXT : MUTED);
        }
    }
}
