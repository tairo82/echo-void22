package com.echovoid.cinematic.core.math;

import com.google.gson.*;

/** Ключевые кадры [[тик, значение, ...], ...]. Плавная кривая без перелётов: в крайних точках скорость равна нулю. */
public final class Keys {
    private final double[][] k;

    public Keys(JsonElement json, int values) {
        JsonArray a = json instanceof JsonArray j ? j : new JsonArray();
        k = new double[a.size()][values + 1];
        for (int i = 0; i < a.size(); i++) {
            JsonArray r = a.get(i).getAsJsonArray();
            for (int c = 0; c <= values; c++) k[i][c] = c < r.size() ? r.get(c).getAsDouble() : i > 0 ? k[i - 1][c] : 0;
        }
    }

    public boolean isEmpty() { return k.length == 0; }

    public double[] at(double t, boolean linear) {
        int n = k.length, m = k[0].length - 1;
        double[] o = new double[m];
        int i = 0;
        while (i < n - 1 && k[i + 1][0] <= t) i++;
        if (t <= k[0][0] || i == n - 1) {
            System.arraycopy(k[t <= k[0][0] ? 0 : n - 1], 1, o, 0, m);
            return o;
        }
        double h = Math.max(1e-6, k[i + 1][0] - k[i][0]), u = (t - k[i][0]) / h, u2 = u * u, u3 = u2 * u;
        for (int c = 1; c <= m; c++) {
            double a = k[i][c], b = k[i + 1][c];
            o[c - 1] = linear ? a + (b - a) * u
                : (2 * u3 - 3 * u2 + 1) * a + (u3 - 2 * u2 + u) * h * slope(i, c) + (3 * u2 - 2 * u3) * b + (u3 - u2) * h * slope(i + 1, c);
        }
        return o;
    }

    private double slope(int i, int c) {
        if (i == 0 || i == k.length - 1) return 0;
        double l = (k[i][c] - k[i - 1][c]) / Math.max(1e-6, k[i][0] - k[i - 1][0]), r = (k[i + 1][c] - k[i][c]) / Math.max(1e-6, k[i + 1][0] - k[i][0]);
        return l * r <= 0 ? 0 : 2 * l * r / (l + r);
    }
}
