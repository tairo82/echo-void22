package com.echovoid.smoke;

import com.echovoid.cinematic.client.ClientSession;
import com.echovoid.cinematic.client.gui.*;
import com.echovoid.cinematic.entity.CinematicNpc;
import com.echovoid.cinematic.net.Network;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/** Проходит основные сценарии в настоящем клиенте и снимает кадры. Только для CI. */
@Mod(value = "echosmoke", dist = Dist.CLIENT)
public class ClientSmoke {
    private static final Logger LOG = LogUtils.getLogger();
    private record Step(String name, int maxTicks, BooleanSupplier done, Runnable after) {}
    private final Deque<Step> steps = new ArrayDeque<>();
    private final Minecraft mc = Minecraft.getInstance();
    private int ticks, frames;
    private long t0;
    private String shot;
    private Vec3 home;
    private boolean failed;

    public ClientSmoke() {
        if (!Boolean.getBoolean("echosmoke.run")) return;
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> tick());
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, e -> {
            frames++;
            if (shot == null) return;
            File dir = new File(mc.gameDirectory, "smoke");
            dir.mkdirs();
            try (var img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { img.writeToFile(new File(dir, shot + ".png")); }
            catch (Exception x) { fail("screenshot " + x); }
            LOG.info("SMOKE shot {}", shot);
            shot = null;
        });
        wait("title", 6000, () -> mc.screen instanceof TitleScreen && mc.getOverlay() == null, () -> mc.createWorldOpenFlows().createFreshLevel("smoke",
            new LevelSettings("smoke", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
            new WorldOptions(42L, false, false), WorldPresets::createNormalWorldDimensions, mc.screen));
        wait("world", 6000, () -> mc.player != null && mc.screen == null, () -> { });
        pause(100);
        run(() -> { home = mc.player.position(); LOG.info("SMOKE home {}", home); });
        String movie = System.getProperty("echosmoke.movie", "");
        if (!movie.isEmpty()) {
            cmd("cinematic record " + movie);
            wait("record starts", 400, () -> ClientSession.current != null && ClientSession.current.recording(), () -> { });
            wait("record ends", 20000, () -> ClientSession.current == null, () -> { });
            pause(20);
            wait("mp4", 6000, () -> com.echovoid.cinematic.client.ClientData.notice.startsWith("Видео готово"), () -> { });
            run(() -> { LOG.info("SMOKE notice {}", com.echovoid.cinematic.client.ClientData.notice); LOG.info(failed ? "SMOKE FAILED" : "SMOKE OK"); mc.stop(); });
            return;
        }
        scene("rift_awakening", 20, 150, 270, 370, 455, 560, 640, 780);
        restored("rift_awakening");
        scene("two_voices", 60, 150, 250, 340);
        at("echo_intro", 100);
        wait("echo_intro end", 1500, () -> ClientSession.current == null, () -> { });
        scene("battle", 30, 90, 160, 250);
        restored("battle");
        cmd("cinematic editor two_voices");
        wait("editor", 400, () -> mc.screen instanceof TimelineScreen && ClientSession.current != null, () -> { });
        pause(40);
        run(() -> mc.screen.keyPressed(32, 0, 0));
        wait("editor plays", 400, () -> ClientSession.current != null && ClientSession.current.time > 120, () -> { });
        shot("editor");
        run(() -> mc.screen.keyPressed(32, 0, 0));
        pause(10);
        run(() -> { // щелчок по первому клипу камеры: открывается инспектор
            int y = mc.screen.height - Math.max(96, Math.min(190, mc.screen.height * 2 / 5)) + 12 + 6;
            mc.screen.mouseClicked(90, y, 0);
            mc.screen.mouseReleased(90, y, 0);
        });
        shot("editor_clip");
        run(() -> mc.screen.onClose());
        wait("director", 100, () -> mc.screen instanceof DirectorScreen && ClientSession.current == null, () -> { });
        pause(10);
        shot("director");
        run(() -> Network.controlServer("npc_open", "wanderer", 0));
        wait("npc", 100, () -> mc.screen instanceof NpcScreen, () -> { });
        shot("npc");
        run(() -> mc.setScreen(null));
        restored("editor");
        cmd("cinematic npc spawn echo");
        pause(60);
        run(() -> { if (npcs() != 1) fail("ambient npc: " + npcs()); });
        cmd("cinematic record echo_intro 15 640 360 draft");
        wait("record starts", 200, () -> ClientSession.current != null && ClientSession.current.recording(), () -> { });
        wait("record ends", 2000, () -> ClientSession.current == null, () -> { });
        wait("mp4", 1200, () -> { String[] f = new File(mc.gameDirectory, "cinematics").list((d, n) -> n.endsWith(".mp4")); return f != null && f.length > 0; }, () -> { });
        pause(60);
        shot("after_record");
        run(() -> { LOG.info(failed ? "SMOKE FAILED" : "SMOKE OK"); mc.stop(); });
    }

    private int npcs() { int n = 0; for (var e : mc.level.entitiesForRendering()) if (e instanceof CinematicNpc) n++; return n; }
    private void fail(String s) { failed = true; LOG.error("SMOKE FAIL {}", s); }
    private void wait(String n, int max, BooleanSupplier d, Runnable a) { steps.add(new Step(n, max, d, a)); }
    private void run(Runnable r) { wait("run", 5, () -> true, r); }
    private void pause(int n) { wait("pause", n + 5, () -> ticks >= n, () -> { }); }
    private void shot(String n) { run(() -> shot = n); wait("shot " + n, 400, () -> shot == null, () -> { }); }
    private void cmd(String c) { run(() -> mc.player.connection.sendCommand(c)); }

    private void at(String id, int t) {
        wait(id + "@" + t, 2400, () -> ClientSession.current != null && ClientSession.current.scene.id.equals(id) && ClientSession.current.time >= t, () -> {
            for (var a : ClientSession.current.scene.actors) if (ClientSession.current.entity(a.id) == null) fail(id + ": actor not on client " + a.id);
        });
        shot(id + "_" + t);
    }

    private void scene(String id, int... marks) {
        cmd("cinematic play " + id);
        for (int m : marks) at(id, m);
    }

    private void restored(String what) {
        wait(what + " end", 1500, () -> ClientSession.current == null, () -> { });
        pause(30);
        run(() -> {
            if (mc.getCameraEntity() != mc.player) fail(what + ": camera not returned");
            if (mc.player.position().distanceTo(home) > 2) fail(what + ": player not returned " + mc.player.position());
            if (mc.player.isNoGravity() || mc.player.getAbilities().flying) fail(what + ": player state not restored");
            if (npcs() != 0) fail(what + ": actors left " + npcs());
        });
        shot("after_" + what);
    }

    private void tick() {
        Step s = steps.peek();
        if (s == null) return;
        if (ticks == 0) t0 = System.nanoTime();
        ticks++;
        boolean ok = s.done.getAsBoolean();
        if (!ok && ticks <= s.maxTicks) return;
        if (!ok) { fail("timeout: " + s.name + " screen=" + mc.screen); shot = "timeout_" + s.name.replaceAll("\\W+", "_"); }
        steps.poll();
        if (!s.name.equals("run") && !s.name.equals("pause")) LOG.info("SMOKE step {} ticks={} frames={} fps={}", s.name, ticks, frames, mc.getFps());
        ticks = 0;
        try { s.after.run(); } catch (RuntimeException e) { LOG.error("SMOKE FAIL step {}", s.name, e); failed = true; }
    }
}
