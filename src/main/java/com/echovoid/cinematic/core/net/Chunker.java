package com.echovoid.cinematic.core.net;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Сжимает документы и режет на пакеты: ванильный предел клиент → сервер — 32 КиБ. */
public final class Chunker {
    public static final int CHUNK = 24 * 1024;
    /** Предел распакованного документа: защита сервера от gzip-бомбы. */
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_CHUNKS = 1024;

    private Chunker() {}

    public static List<byte[]> split(String text) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(bos)) { gz.write(text.getBytes(StandardCharsets.UTF_8)); }
            byte[] all = bos.toByteArray();
            List<byte[]> out = new ArrayList<>();
            for (int i = 0; i < all.length; i += CHUNK) out.add(Arrays.copyOfRange(all, i, Math.min(all.length, i + CHUNK)));
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Собирает документ из частей, приходящих по порядку (TCP это гарантирует). */
    public static final class Assembler {
        private final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        private int next;

        /** Возвращает текст, когда пришла последняя часть, иначе null. */
        public String accept(int index, int total, byte[] data) throws IOException {
            if (index == 0) { buf.reset(); next = 0; }
            if (index != next || total < 1 || total > MAX_CHUNKS || index >= total || data.length > CHUNK) {
                next = 0;
                buf.reset();
                throw new IOException("Нарушен порядок частей");
            }
            next++;
            buf.write(data);
            if (next < total) return null;
            next = 0;
            try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(buf.toByteArray()))) {
                byte[] raw = in.readNBytes(MAX_BYTES + 1);
                if (raw.length > MAX_BYTES) throw new IOException("Документ слишком большой");
                return new String(raw, StandardCharsets.UTF_8);
            } finally {
                buf.reset();
            }
        }
    }
}
