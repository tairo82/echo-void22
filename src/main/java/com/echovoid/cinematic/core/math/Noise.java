package com.echovoid.cinematic.core.math;

/** Гладкий детерминированный 1D-шум: одинаковая дрожь камеры в предпросмотре, у всех зрителей и на записи. */
public final class Noise {
    private Noise() {}

    public static double at(double x, int seed) {
        long i = (long) Math.floor(x);
        double f = x - i, s = f * f * (3 - 2 * f);
        return hash(i, seed) * (1 - s) + hash(i + 1, seed) * s;
    }

    /** Псевдослучайное число в диапазоне [-1; 1]. */
    public static double hash(long i, int seed) {
        long h = i * 0x9E3779B97F4A7C15L + seed * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 32;
        h *= 0xD6E8FEB86659FD93L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0xFFFFFF * 2 - 1;
    }
}
