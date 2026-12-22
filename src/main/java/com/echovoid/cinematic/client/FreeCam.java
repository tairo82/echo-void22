package com.echovoid.cinematic.client;

import com.echovoid.cinematic.core.eval.CameraPose;
import com.echovoid.cinematic.core.math.Vec3d;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.lwjgl.glfw.GLFW;

/** Свободная камера режиссёра: WASD, пробел и Shift, Ctrl — быстрее, Q/E — наклон, Z/X — FOV. */
public final class FreeCam {
    private static boolean on;
    private static Vec3d pos = Vec3d.ZERO;
    private static float roll, fov = 70;
    private static long last;
    private static Consumer<CameraPose> onPoint;
    private static Runnable onExit;
    public static int points;

    private FreeCam() {}

    public static boolean active() { return on; }

    public static void start(CameraPose from, Consumer<CameraPose> point, Runnable exit) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        on = true;
        pos = from.pos();
        roll = from.roll();
        fov = from.fov();
        onPoint = point;
        onExit = exit;
        points = 0;
        last = System.nanoTime();
        mc.player.setYRot(from.yaw()); // мышь по-прежнему вращает игрока — читаем углы у него
        mc.player.setXRot(from.pitch());
        mc.setScreen(null);
    }

    public static void toggle() {
        Minecraft mc = Minecraft.getInstance();
        if (on) { exit(); return; }
        if (mc.player == null) return;
        var e = mc.player.getEyePosition();
        start(new CameraPose(new Vec3d(e.x, e.y, e.z), mc.player.getYRot(), mc.player.getXRot(), 0, 70, 0, 8), null, null);
    }

    static void frame() {
        if (!on) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) { stop(); return; }
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - last) / 1e9);
        last = now;
        if (mc.screen == null) {
            long w = mc.getWindow().getWindow();
            Options o = mc.options;
            double f = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0), s = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
            double u = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
            double v = (o.keySprint.isDown() ? 24 : 7) * dt, a = Math.toRadians(mc.player.getYRot()), b = Math.toRadians(mc.player.getXRot());
            pos = pos.add((-Math.sin(a) * Math.cos(b) * f + Math.cos(a) * s) * v, (-Math.sin(b) * f + u) * v, (Math.cos(a) * Math.cos(b) * f + Math.sin(a) * s) * v);
            if (InputConstants.isKeyDown(w, GLFW.GLFW_KEY_Q)) roll -= (float) (45 * dt);
            if (InputConstants.isKeyDown(w, GLFW.GLFW_KEY_E)) roll += (float) (45 * dt);
            if (InputConstants.isKeyDown(w, GLFW.GLFW_KEY_Z)) fov = Math.max(10, fov - (float) (40 * dt));
            if (InputConstants.isKeyDown(w, GLFW.GLFW_KEY_X)) fov = Math.min(120, fov + (float) (40 * dt));
        }
        CameraRig.apply(pose());
    }

    private static CameraPose pose() {
        var p = Minecraft.getInstance().player;
        return new CameraPose(pos, Vec3d.wrap(p.getYRot()), p.getXRot(), roll, fov, 0, 8);
    }

    static void capture() {
        if (!on || onPoint == null) return;
        points++;
        onPoint.accept(pose());
    }

    public static void exit() {
        Runnable r = onExit;
        stop();
        if (r != null) r.run();
    }

    static void stop() {
        if (!on) return;
        on = false;
        onExit = null;
        onPoint = null;
        if (ClientSession.current == null) CameraRig.release();
    }
}
