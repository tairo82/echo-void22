package com.echovoid.cinematic.core.record;

import com.echovoid.cinematic.core.model.*;
import java.nio.file.Path;
import java.util.*;

/** Строит командные строки FFmpeg. Аргументы передаются списком, без оболочки, поэтому имена файлов безопасны. */
public final class Ffmpeg {
    /** Звук сцены, уже распакованный во временный файл. */
    public record AudioTrack(Path file, double startSec, double durationSec, double volume, double pitch, double fadeInSec, double fadeOutSec, boolean loop) {}

    public enum Quality {
        DRAFT("ultrafast", 26), HIGH("veryfast", 18), MASTER("medium", 12);
        final String preset;
        final int crf;
        Quality(String preset, int crf) { this.preset = preset; this.crf = crf; }
        public static Quality byName(String s) {
            try { return valueOf(s.toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return HIGH; }
        }
    }

    private Ffmpeg() {}

    /** Кодирование сырых RGBA-кадров из stdin. OpenGL отдаёт строки снизу вверх, поэтому нужен vflip. */
    public static List<String> video(String exe, int w, int h, int fps, Quality q, Path out) {
        return List.of(exe, "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", w + "x" + h, "-r", String.valueOf(fps),
            "-i", "-", "-vf", "vflip,crop=trunc(iw/2)*2:trunc(ih/2)*2", "-c:v", "libx264", "-preset", q.preset, "-crf", String.valueOf(q.crf),
            "-pix_fmt", "yuv420p", "-movflags", "+faststart", out.toString());
    }

    /** Сведение звука сцены с готовым видео. Звук берётся из таймлайна, поэтому синхронен с кадром. */
    public static List<String> mux(String exe, Path video, List<AudioTrack> tracks, double durationSec, Path out) {
        List<String> a = new ArrayList<>(List.of(exe, "-hide_banner", "-loglevel", "error", "-y", "-i", video.toString()));
        StringBuilder f = new StringBuilder();
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < tracks.size(); i++) {
            AudioTrack t = tracks.get(i);
            if (t.loop) a.addAll(List.of("-stream_loop", "-1"));
            a.addAll(List.of("-i", t.file.toString()));
            f.append('[').append(i + 1).append(":a]aresample=48000,aformat=channel_layouts=stereo");
            if (Math.abs(t.pitch - 1) > 1e-3) f.append(",asetrate=").append(Math.round(48000 * t.pitch)).append(",aresample=48000");
            f.append(",atrim=0:").append(n(t.durationSec)).append(",asetpts=PTS-STARTPTS,volume=").append(n(t.volume));
            if (t.fadeInSec > 0) f.append(",afade=t=in:st=0:d=").append(n(t.fadeInSec));
            if (t.fadeOutSec > 0) f.append(",afade=t=out:st=").append(n(Math.max(0, t.durationSec - t.fadeOutSec))).append(":d=").append(n(t.fadeOutSec));
            f.append(",adelay=").append(Math.round(t.startSec * 1000)).append(":all=1[a").append(i).append("];");
            names.append("[a").append(i).append(']');
        }
        if (!tracks.isEmpty()) {
            f.append(names).append("amix=inputs=").append(tracks.size()).append(":normalize=0:dropout_transition=0,alimiter=limit=0.95,apad[mix]");
            a.addAll(List.of("-filter_complex", f.toString(), "-map", "0:v", "-map", "[mix]", "-c:a", "aac", "-b:a", "192k"));
        }
        a.addAll(List.of("-c:v", "copy", "-t", n(durationSec), "-movflags", "+faststart", out.toString()));
        return a;
    }

    private static String n(double v) { return String.format(Locale.ROOT, "%.3f", v); }

    /** Сколько раз записать текущий кадр, чтобы длина видео точно совпала со временем сцены даже при просадках FPS. */
    public static final class FramePacer {
        private final int fps;
        private long written;
        public FramePacer(int fps) { this.fps = fps; }
        public int framesDue(double seconds) { return (int) Math.max(0, (long) Math.floor(seconds * fps + 1e-6) + 1 - written); }
        public void wrote(int n) { written += n; }
        public long written() { return written; }
    }
}
