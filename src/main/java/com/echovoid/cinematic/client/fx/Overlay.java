package com.echovoid.cinematic.client.fx;

import com.echovoid.cinematic.client.*;
import com.echovoid.cinematic.core.eval.FrameEffects;
import com.echovoid.cinematic.core.eval.FrameEffects.Text;
import com.echovoid.cinematic.core.math.Noise;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/** Плоские слои кадра: затемнения, вспышки, полосы, реплики, надписи и картинки. */
public final class Overlay {
    private Overlay() {}

    private static int argb(int rgb, double a) { return (int) (Math.max(0, Math.min(1, a)) * 255) << 24 | rgb & 0xFFFFFF; }

    public static void render(ClientSession s, GuiGraphics g) {
        FrameEffects f = s.fx;
        int w = g.guiWidth(), h = g.guiHeight();
        if (f.fade > 0) g.fill(0, 0, w, h, argb(f.fadeColor, f.fade));
        if (f.flash > 0) g.fill(0, 0, w, h, argb(f.flashColor, f.flash));
        int bar = (int) Math.round(h * f.letterbox);
        if (bar > 0) {
            g.fill(0, 0, w, bar, 0xFF000000);
            g.fill(0, h - bar, w, h, 0xFF000000);
        }
        int bottom = h - Math.max(bar, 14) - 8;
        for (Text t : f.texts) {
            if (t.alpha() < 0.03) continue; // при почти нулевой прозрачности шрифт рисуется непрозрачным
            switch (t.kind()) {
                case DIALOGUE -> bottom = dialogue(g, t, w, bottom);
                case SUBTITLE -> bottom = subtitle(g, t, w, bottom);
                case TITLE -> title(g, t, w, h, s.time);
                case IMAGE -> image(g, t, w, h);
            }
        }
        if (!s.preview && !s.recording() && s.scene.skippable && s.time < 80) {
            Component hint = Component.translatable("echocinematic.skip", ClientEntry.SKIP.getTranslatedKeyMessage());
            Font font = Minecraft.getInstance().font;
            g.drawString(font, hint, w - font.width(hint) - 8, 8, argb(0xFFFFFF, 0.6 * Math.min(1, (80 - s.time) / 20)));
        }
    }

    /** Возвращает нижнюю границу для следующей реплики: одновременные реплики встают друг над другом. */
    private static int dialogue(GuiGraphics g, Text t, int w, int bottom) {
        Font font = Minecraft.getInstance().font;
        int width = Math.min(360, w - 40);
        // Перенос считается по полному тексту, чтобы строки не прыгали во время печати.
        List<FormattedCharSequence> full = font.split(Component.literal(t.full()), width - 20);
        int height = full.size() * 11 + 24, x = (w - width) / 2, y = bottom - height;
        g.fill(x, y, x + width, bottom, argb(0x0B0714, 0.78 * t.alpha()));
        g.fill(x, y, x + 2, bottom, argb(t.nameColor(), t.alpha()));
        g.drawString(font, t.name(), x + 10, y + 6, argb(t.nameColor(), t.alpha()));
        int left = t.visible().length(), line = y + 18;
        for (String row : wrap(font, t.full(), width - 20)) {
            if (left <= 0) break;
            g.drawString(font, row.substring(0, Math.min(left, row.length())), x + 10, line, argb(t.color(), t.alpha()));
            left -= row.length();
            line += 11;
        }
        return y - 4;
    }

    private static List<String> wrap(Font font, String text, int width) {
        List<String> out = new java.util.ArrayList<>();
        String rest = text;
        while (!rest.isEmpty()) {
            String part = font.plainSubstrByWidth(rest, width);
            if (part.isEmpty()) part = rest.substring(0, 1);
            if (part.length() < rest.length()) {
                int sp = part.lastIndexOf(' ');
                if (sp > 0) part = part.substring(0, sp + 1);
            }
            out.add(part);
            rest = rest.substring(part.length());
        }
        return out;
    }

    private static int subtitle(GuiGraphics g, Text t, int w, int bottom) {
        Font font = Minecraft.getInstance().font;
        List<String> rows = wrap(font, t.full(), Math.min(400, w - 40));
        int y = bottom - rows.size() * 11;
        for (int i = 0; i < rows.size(); i++) {
            int tw = font.width(rows.get(i)), x = (w - tw) / 2;
            g.fill(x - 4, y + i * 11 - 2, x + tw + 4, y + i * 11 + 9, argb(0, 0.55 * t.alpha()));
            g.drawString(font, rows.get(i), x, y + i * 11, argb(t.color(), t.alpha()));
        }
        return y - 6;
    }

    private static void title(GuiGraphics g, Text t, int w, int h, double time) {
        Font font = Minecraft.getInstance().font;
        float scale = (float) Math.min(t.scale(), (w - 24.0) / Math.max(1, font.width(t.full()))); // длинная надпись сжимается, а не вылезает
        int tw = font.width(t.full());
        g.pose().pushPose();
        g.pose().translate(w / 2.0, h * t.y(), 0);
        g.pose().scale(scale, scale, 1);
        if (t.glitch() && t.visible().length() > 0) {
            long k = (long) (time / 2);
            float jolt = Noise.hash(k, 3) > 0.55 ? (float) Noise.hash(k, 4) * 2.2F : 0.5F;
            ghost(g, font, t.visible(), -tw / 2F - jolt, 0x22D3EE, t.alpha() * 0.6);
            ghost(g, font, t.visible(), -tw / 2F + jolt, 0xD946EF, t.alpha() * 0.6);
        }
        g.drawString(font, t.visible(), -tw / 2, -4, argb(t.color(), t.alpha()));
        g.pose().popPose();
        if (!t.second().isEmpty()) g.drawCenteredString(font, t.second(), w / 2, (int) (h * t.y() + 6 * scale + 6), argb(t.color(), t.alpha() * 0.8));
    }

    private static void ghost(GuiGraphics g, Font font, String s, float x, int color, double alpha) {
        if (alpha < 0.03) return;
        g.pose().pushPose();
        g.pose().translate(x, 0, 0);
        g.drawString(font, s, 0, -4, argb(color, alpha), false);
        g.pose().popPose();
    }

    private static void image(GuiGraphics g, Text t, int w, int h) {
        ResourceLocation id = ResourceLocation.tryParse(t.full());
        if (id == null) return;
        int iw = (int) (w * t.scale()), ih = (int) (iw / t.aspect());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1, 1, 1, (float) t.alpha());
        g.blit(id, (w - iw) / 2, (int) (h * t.y()) - ih / 2, 0, 0, iw, ih, iw, ih);
        g.setColor(1, 1, 1, 1);
    }

    public static void freeCam(GuiGraphics g) {
        Font font = Minecraft.getInstance().font;
        int w = g.guiWidth(), h = g.guiHeight();
        for (int i = 1; i < 3; i++) { // сетка третей помогает строить композицию
            g.fill(w * i / 3, 0, w * i / 3 + 1, h, 0x30FFFFFF);
            g.fill(0, h * i / 3, w, h * i / 3 + 1, 0x30FFFFFF);
        }
        g.drawCenteredString(font, Component.translatable("echocinematic.freecam", ClientEntry.POINT.getTranslatedKeyMessage(), FreeCam.points), w / 2, h - 20, 0xFFFFFFFF);
    }
}
