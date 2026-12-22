package com.echovoid.cinematic.core;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import com.echovoid.cinematic.core.record.Ffmpeg;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;

/** Прогоняет настоящий FFmpeg; без него тест пропускается. */
public class FfmpegTest {
    private static String run(List<String> cmd, byte[] frame, int frames) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        try (OutputStream o = p.getOutputStream()) { for (int i = 0; i < frames; i++) o.write(frame); }
        String out = new String(p.getInputStream().readAllBytes());
        assertEquals(cmd + "\n" + out, 0, p.waitFor());
        return out;
    }

    private static boolean installed() {
        try { return new ProcessBuilder("ffprobe", "-version").redirectErrorStream(true).start().waitFor() == 0; } catch (Exception e) { return false; }
    }

    @Test public void recordsMp4WithSynchronisedSound() throws Exception {
        assumeTrue(installed());
        Path dir = Files.createTempDirectory("ece");
        int w = 321, h = 180, fps = 30; // нечётная ширина: libx264 требует чётную
        Path silent = dir.resolve("v.mp4"), out = dir.resolve("out.mp4");
        run(Ffmpeg.video("ffmpeg", w, h, fps, Ffmpeg.Quality.DRAFT, silent), new byte[w * h * 4], fps * 3);
        Path sounds = Paths.get("src/main/resources/assets/echocinematic/sounds");
        run(Ffmpeg.mux("ffmpeg", silent, List.of(
            new Ffmpeg.AudioTrack(sounds.resolve("rift_open.ogg"), 1.5, 1, 1, 1.2, 0, 0.2, false),
            new Ffmpeg.AudioTrack(sounds.resolve("theme.ogg"), 2, 1, 0.5, 1, 0.2, 0.2, true)), 3, out), new byte[0], 0);
        String probe = run(List.of("ffprobe", "-v", "error", "-show_entries", "stream=codec_name,width,height,nb_frames:format=duration", "-of", "default=nw=1", out.toString()), new byte[0], 0);
        assertTrue(probe, probe.contains("codec_name=h264") && probe.contains("codec_name=aac") && probe.contains("width=320") && probe.contains("nb_frames=90"));
        // До 1.5 с должна быть тишина, после — звук.
        String quiet = run(List.of("ffmpeg", "-hide_banner", "-i", out.toString(), "-af", "silencedetect=n=-50dB:d=0.5", "-f", "null", "-"), new byte[0], 0);
        String end = quiet.replaceAll("(?s).*?silence_end: ([0-9.]+).*", "$1");
        assertEquals("начало звука", 1.5, Double.parseDouble(end), 0.08);
    }

    @Test public void pacerKeepsVideoLengthEqualToSceneTime() {
        Ffmpeg.FramePacer p = new Ffmpeg.FramePacer(60);
        for (double t = 0; t < 10; t += 0.037) p.wrote(p.framesDue(t)); // игра идёт на 27 FPS
        p.wrote(p.framesDue(10 - 1e-3));
        assertEquals(600, p.written());
        assertEquals(0, p.framesDue(5)); // перемотка назад не добавляет кадров
    }
}
