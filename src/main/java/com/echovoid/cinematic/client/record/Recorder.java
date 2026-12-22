package com.echovoid.cinematic.client.record;

import com.echovoid.cinematic.*;
import com.echovoid.cinematic.client.*;
import com.echovoid.cinematic.client.sound.SceneAudio;
import com.echovoid.cinematic.core.record.Ffmpeg;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;

/**
 * Запись сцены в MP4. Видеокарта отдаёт кадры асинхронно (PBO), кодирование идёт в отдельном потоке и процессе FFmpeg.
 * Если кодировщик не успевает, кадр повторяется: игра не ждёт, а длина видео остаётся точной.
 */
public final class Recorder {
    private static final int RING = 3;

    private record Frame(ByteBuffer data, int repeat) {}
    private static final Frame END = new Frame(null, 0);

    private final int width, height, fps;
    private final Path temp, video, out;
    private final List<Ffmpeg.AudioTrack> tracks;
    private final Process process;
    private final Ffmpeg.FramePacer pacer;
    private final BlockingQueue<Frame> queue;
    private final BlockingQueue<ByteBuffer> free = new LinkedBlockingQueue<>();
    private final int[] pbo = new int[RING];
    private final int[] pending = new int[RING];
    private int slot;
    private int carry;
    private int merged;
    private final int windowWidth, windowHeight;
    private volatile IOException failure;

    /** settings: "fps x ширина x высота x качество", например 60x1920x1080xhigh. */
    public static Recorder start(ClientSession s, String settings) {
        try {
            String[] p = settings.split("x");
            return new Recorder(s, clamp(p[0], 10, 120), clamp(p[1], 320, 7680) & ~1, clamp(p[2], 180, 4320) & ~1, Ffmpeg.Quality.byName(p.length > 3 ? p[3] : "high"));
        } catch (IOException e) {
            EchoCinematic.LOG.error("Запись не началась", e);
            ClientData.notice("Запись не началась: не удалось запустить FFmpeg. Установите его или укажите путь в config/echocinematic-client.toml");
        } catch (RuntimeException e) {
            EchoCinematic.LOG.error("Запись не началась", e);
            ClientData.notice("Запись не началась: " + e.getMessage());
        }
        return null;
    }

    private static int clamp(String v, int min, int max) { return Math.max(min, Math.min(max, Integer.parseInt(v.trim()))); }

    private Recorder(ClientSession s, int fps, int width, int height, Ffmpeg.Quality quality) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        int max = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        if (width > max || height > max) throw new IllegalStateException("видеокарта не поддерживает " + width + "×" + height);
        this.fps = fps;
        this.width = width;
        this.height = height;
        this.pacer = new Ffmpeg.FramePacer(fps);
        this.queue = new LinkedBlockingQueue<>();
        Path dir = mc.gameDirectory.toPath().resolve("cinematics");
        Files.createDirectories(dir);
        temp = Files.createTempDirectory("echocinematic");
        video = temp.resolve("video.mp4");
        out = dir.resolve(s.scene.id + "_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".mp4");
        tracks = SceneAudio.export(s, temp);
        process = new ProcessBuilder(Ffmpeg.video(Config.FFMPEG.get(), width, height, fps, quality, video))
            .redirectErrorStream(true).redirectOutput(temp.resolve("video.log").toFile()).start();

        for (int i = 0; i < Config.RECORD_QUEUE.get(); i++) free.add(MemoryUtil.memAlloc(width * height * 4));
        for (int i = 0; i < RING; i++) {
            pbo[i] = GL15.glGenBuffers();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) width * height * 4, GL15.GL_STREAM_READ);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);

        windowWidth = mc.getWindow().getWidth();
        windowHeight = mc.getWindow().getHeight();
        resize(width, height);
        Thread t = new Thread(this::write, "Echo Cinematic Recorder");
        t.setDaemon(true);
        t.start();
        ClientData.notice("Идёт запись " + width + "×" + height + ", " + fps + " FPS");
    }

    /** Меняет размер кадра игры, не трогая окно: так 4K пишется честно даже на экране 1080p. */
    private static void resize(int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        Window win = mc.getWindow();
        win.setWidth(w);
        win.setHeight(h);
        mc.resizeDisplay();
    }

    /** Вызывается после отрисовки каждого кадра. */
    public void capture(double seconds) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (main.width != width || main.height != height) { resize(width, height); return; } // пользователь растянул окно
        int due = pacer.framesDue(seconds);
        if (due == 0 || failure != null) return;
        pacer.wrote(due);
        collect(slot, false); // в этом буфере кадр трёхкадровой давности: GPU его уже отдал, ожидания нет
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[slot]);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        main.bindWrite(true);
        pending[slot] = due;
        slot = (slot + 1) % RING;
    }

    private void collect(int i, boolean last) {
        int n = pending[i];
        if (n == 0) return;
        pending[i] = 0;
        ByteBuffer buf = null;
        try {
            buf = last ? free.poll(5, TimeUnit.SECONDS) : free.poll(); // ждём только в самом конце, чтобы не потерять последние кадры
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (buf == null) { // кодировщик не успевает: повторим следующий кадр лишний раз
            carry += n;
            merged += n;
            return;
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
        ByteBuffer map = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY);
        if (map == null) {
            free.add(buf);
            carry += n;
        } else {
            buf.clear();
            MemoryUtil.memCopy(map, buf);
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
            queue.add(new Frame(buf, n + carry));
            carry = 0;
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
    }

    private void write() {
        try (WritableByteChannel ch = Channels.newChannel(process.getOutputStream())) {
            for (Frame f = queue.take(); f != END; f = queue.take()) {
                for (int i = 0; i < f.repeat && failure == null; i++) {
                    f.data.rewind();
                    try {
                        while (f.data.hasRemaining()) ch.write(f.data);
                    } catch (IOException e) {
                        failure = e; // FFmpeg завершился раньше времени; причина — в его журнале
                    }
                }
                free.add(f.data);
            }
        } catch (IOException e) {
            if (failure == null) failure = e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Завершает запись; сведение звука идёт в фоне. Вызывать в потоке рендера. */
    public void finish(double sceneSeconds) {
        double seconds = Math.min(sceneSeconds, pacer.written() / (double) fps);
        for (int i = 0; i < RING; i++) collect((slot + i) % RING, true);
        queue.add(END);
        for (int id : pbo) GL15.glDeleteBuffers(id);
        resize(windowWidth, windowHeight);
        ClientData.notice("Обрабатываю видео…");
        Thread t = new Thread(() -> finalizeVideo(seconds), "Echo Cinematic Mux");
        t.setDaemon(false); // выход из игры не должен оборвать готовое видео
        t.start();
    }

    private void finalizeVideo(double seconds) {
        String result;
        try {
            if (process.waitFor() != 0 || failure != null) throw new IOException("FFmpeg: " + log("video.log"));
            Process mux = new ProcessBuilder(Ffmpeg.mux(Config.FFMPEG.get(), video, tracks, seconds, out))
                .redirectErrorStream(true).redirectOutput(temp.resolve("mux.log").toFile()).start();
            mux.getOutputStream().close();
            if (mux.waitFor() != 0) throw new IOException("FFmpeg: " + log("mux.log"));
            result = "Видео готово: cinematics/" + out.getFileName() + (merged > 0 ? " (повторено кадров: " + merged + ", попробуйте качество draft)" : "");
        } catch (IOException e) {
            EchoCinematic.LOG.error("Запись не удалась", e);
            result = "Запись не удалась. " + e.getMessage();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } finally {
            for (ByteBuffer b = free.poll(); b != null; b = free.poll()) MemoryUtil.memFree(b);
            cleanup();
        }
        String text = result;
        Minecraft.getInstance().execute(() -> ClientData.notice(text));
    }

    private String log(String name) {
        try {
            String s = Files.readString(temp.resolve(name)).strip();
            return s.isEmpty() ? "неизвестная ошибка" : s.substring(Math.max(0, s.length() - 300));
        } catch (IOException e) {
            return "журнал недоступен";
        }
    }

    private void cleanup() {
        try (Stream<Path> files = Files.walk(temp)) {
            for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        } catch (IOException e) {
            EchoCinematic.LOG.warn("Не удалось удалить временные файлы {}", temp);
        }
    }
}
