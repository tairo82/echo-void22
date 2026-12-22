package com.echovoid.cinematic.client.sound;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.client.ClientSession;
import com.echovoid.cinematic.core.eval.TargetResolver;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.core.model.*;
import com.echovoid.cinematic.core.record.Ffmpeg.AudioTrack;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

/** Запускает и останавливает звуки сцены, а для записи собирает те же звуки в список дорожек. */
public final class SceneAudio {
    /** Звук нельзя начать с середины файла, поэтому после перемотки опоздавшие больше чем на 4 тика не играют. */
    private static final int LATE = 4;
    private final ClientSession session;
    private final Map<String, SceneSound> playing = new HashMap<>();

    public SceneAudio(ClientSession session) { this.session = session; }

    static String soundId(Clip c) { return c.type == ClipType.DIALOGUE ? c.str("voice") : c.str("sound"); }
    private static double startOf(Clip c) { return c.start + (c.type == ClipType.DIALOGUE ? c.num("delay") : 0); }
    private static boolean audible(Clip c) { return (c.type == ClipType.SOUND || c.type == ClipType.MUSIC || c.type == ClipType.DIALOGUE) && !soundId(c).isEmpty(); }

    static SoundSource source(Clip c) {
        return switch (c.type) { case MUSIC -> SoundSource.MUSIC; case DIALOGUE -> SoundSource.VOICE; default -> SoundSource.AMBIENT; };
    }

    static Vec3d position(ClientSession s, Clip c) {
        Entity e = c.str("actor").isEmpty() ? null : s.entity(c.str("actor"));
        if (e != null) return new Vec3d(e.getX(), e.getY() + 1.5, e.getZ());
        Vec3d at = c.type == ClipType.SOUND ? c.vec("at", Vec3d.ZERO) : Vec3d.ZERO;
        return at.add(s.origin.x, s.origin.y, s.origin.z);
    }

    static double falloff(Clip c, double distance) {
        double range = c.type == ClipType.SOUND ? Math.max(1, c.num("range")) : 48;
        double k = Math.max(0, 1 - distance / range);
        return k * k * (3 - 2 * k);
    }

    public void tick(double t) {
        if (session.paused) { stopAll(); return; }
        for (Clip c : session.scene.clips) {
            if (!audible(c)) continue;
            SceneSound s = playing.get(c.id);
            if (s != null) {
                s.time(t);
                if (!c.activeAt(t)) { s.halt(); playing.remove(c.id); }
            } else if (c.activeAt(t) && t >= startOf(c) && (t < startOf(c) + LATE || c.type != ClipType.DIALOGUE && c.bool("loop"))) {
                ResourceLocation id = ResourceLocation.tryParse(soundId(c));
                if (id == null) continue;
                SceneSound n = new SceneSound(session, c, id, source(c), t);
                playing.put(c.id, n);
                Minecraft.getInstance().getSoundManager().play(n);
            }
        }
    }

    public void stopAll() {
        playing.values().forEach(s -> { s.halt(); Minecraft.getInstance().getSoundManager().stop(s); });
        playing.clear();
    }

    /** Распаковывает файлы звуков сцены во временную папку для FFmpeg. Вызывать в главном потоке. */
    public static List<AudioTrack> export(ClientSession s, Path dir) {
        List<AudioTrack> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        TargetResolver scripted = TargetResolver.of(s.sampler());
        for (Clip c : s.scene.clips) {
            if (!audible(c)) continue;
            ResourceLocation id = ResourceLocation.tryParse(soundId(c));
            WeighedSoundEvents ev = id == null ? null : mc.getSoundManager().getSoundEvent(id);
            if (ev == null) { EchoCinematic.LOG.warn("Запись: нет звука {}", soundId(c)); continue; }
            Sound sound = ev.getSound(SoundInstance.createUnseededRandom());
            double start = startOf(c), end = Math.min(c.end(), s.scene.duration);
            if (end <= start) continue;
            double volume = c.type == ClipType.DIALOGUE ? c.num("voiceVolume") : c.num("volume");
            if (c.type == ClipType.SOUND && (c.has("at") || !c.str("actor").isEmpty())) {
                Vec3d at = c.str("actor").isEmpty() ? c.vec("at", Vec3d.ZERO) : scripted.feet(c.str("actor"), start);
                if (at != null) volume *= falloff(c, s.camera().sample(start, scripted).pos().distance(at));
            }
            volume *= mc.options.getSoundSourceVolume(source(c)) * sound.getVolume().sample(SoundInstance.createUnseededRandom());
            Path file = dir.resolve(out.size() + ".ogg");
            try (InputStream in = mc.getResourceManager().open(sound.getPath())) {
                Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                EchoCinematic.LOG.warn("Запись: не удалось прочитать {}", sound.getPath());
                continue;
            }
            boolean d = c.type == ClipType.DIALOGUE;
            out.add(new AudioTrack(file, start / 20, (end - start) / 20, Math.max(0, volume), d ? 1 : Math.max(0.5, Math.min(2, c.num("pitch"))),
                d ? 0 : c.num("fadeIn") / 20, d ? 0 : c.num("fadeOut") / 20, !d && c.bool("loop")));
        }
        return out;
    }
}
