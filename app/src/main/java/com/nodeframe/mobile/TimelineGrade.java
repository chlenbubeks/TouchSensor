package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.graphics.Bitmap;
import android.graphics.Color;

import org.json.JSONObject;

import java.io.*;
import java.util.*;

/** Four primaries, a master curve plus independent RGB curves, hue isolation and a 3D LUT. */
final class TimelineGrade {
    static final String[] WHEELS = {"Lift", "Gamma", "Gain", "Offset"};
    static final String[] RGB = {"RGB", "Red", "Green", "Blue"};
    final int[][] table = new int[3][256];
    final float pick, width, shift, sat, mix;
    final Cube cube;
    private final int[] curves = new int[3 * 256];
    private final float[] domain;
    // Cached grades can be shared by several clips, never by two render threads.
    private static final int PIXELS_PER_BLOCK = 256 * 1024;

    TimelineGrade(JSONObject g, Cube lut) {
        cube = lut;
        domain = lut == null ? null : new float[3 * 256];
        pick = f(g, "hue", 0);
        width = f(g, "width", 35);
        shift = f(g, "shift", 0);
        sat = f(g, "sat", 1);
        mix = clamp(f(g, "lutMix", 1));
        for (int c = 0; c < 3; c++) {
            double[] values = new double[4];
            for (int i = 0; i < 4; i++) {
                String k = WHEELS[i];
                double theta = c * Math.PI * 2 / 3;
                values[i] =
                        f(g, k, 0)
                                + .45
                                        * (f(g, k + "X", 0) * Math.cos(theta)
                                                + f(g, k + "Y", 0) * Math.sin(theta));
            }
            for (int i = 0; i < 256; i++) {
                double v = i / 255d;
                v = v * (1 + values[2]) + (1 - v) * values[0];
                v = Math.pow(Math.max(0, v), 1 / Math.max(.12, 1 + values[1])) + values[3];
                v = point(g, RGB[c + 1], point(g, RGB[0], clamp((float) v)));
                table[c][i] = Math.round(255 * clamp((float) v));
                curves[c * 256 + i] = table[c][i];
                if (cube != null) domain[c * 256 + i] = cube.axis(i, c);
            }
        }
    }

    static float point(JSONObject g, String k, float t) {
        t = 4 * clamp(t);
        int i = Math.min(3, (int) t);
        float a = f(g, k + i, i * .25f), b = f(g, k + (i + 1), (i + 1) * .25f);
        return a + (b - a) * (t - i);
    }

    Bitmap apply(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float[] hsv = new float[3];
        boolean accelerated = EngineOptions.effective().mode != EngineOptions.COMPATIBLE
                && shift == 0 && sat == 1 && (long) w * h >= 65536;
        int rows = Math.max(1, Math.min(h, (accelerated ? PIXELS_PER_BLOCK : 16384) / w));
        int[] row = new int[rows * w];
        for (int y = 0; y < h; y += rows) {
            int count = Math.min(rows, h - y);
            src.getPixels(row, 0, w, 0, y, w, count);
            if (accelerated && NativeRaster.grade(row, count * w, curves, domain, cube, mix)) {
                out.setPixels(row, 0, w, 0, y, w, count);
                continue;
            }
            accelerated = false;
            for (int i = 0; i < count * w; i++) {
                int p = row[i],
                        r = table[0][p >> 16 & 255],
                        g = table[1][p >> 8 & 255],
                        b = table[2][p & 255];
                if (shift != 0 || sat != 1) {
                    Color.RGBToHSV(r, g, b, hsv);
                    float d = Math.abs(hsv[0] - pick);
                    float a = clamp(2 - 2 * Math.min(d, 360 - d) / Math.max(width, 1));
                    if (a > 0) {
                        hsv[0] = (hsv[0] + shift * a + 360) % 360;
                        hsv[1] = clamp(hsv[1] * (1 + (sat - 1) * a));
                        int rgb = Color.HSVToColor(hsv);
                        r = rgb >> 16 & 255;
                        g = rgb >> 8 & 255;
                        b = rgb & 255;
                    }
                }
                int rgb = cube != null ? cube.sample(r, g, b, mix) : (r << 16) | (g << 8) | b;
                row[i] = (p & 0xff000000) | rgb;
            }
            out.setPixels(row, 0, w, 0, y, w, count);
        }
        if (accelerated) EngineOptions.gradeFrames.incrementAndGet();
        if (!src.hasAlpha()) out.setHasAlpha(false);
        return out;
    }

    static final class Cube {
        int size;
        float[] data;
        final float[] low = {0, 0, 0}, high = {1, 1, 1};

        Cube(Reader source) throws IOException {
            BufferedReader input = new BufferedReader(source);
            int at = 0;
            for (String line; (line = input.readLine()) != null; ) {
                line = line.replace("\ufeff", "").split("#", 2)[0].trim();
                if (line.isEmpty() || line.startsWith("TITLE")) continue;
                String[] v = line.split("\\s+");
                switch (v[0]) {
                    case "LUT_3D_SIZE":
                        if (data != null || v.length != 2) throw invalid();
                        size = Integer.parseInt(v[1]);
                        if (size < 2 || size > 65) throw invalid();
                        data = new float[3 * size * size * size];
                        break;
                    case "DOMAIN_MIN":
                    case "DOMAIN_MAX":
                        if (v.length != 4) throw invalid();
                        for (int c = 0; c < 3; c++)
                            (v[0].endsWith("MIN") ? low : high)[c] = finite(v[c + 1]);
                        break;
                    default:
                        if (v.length != 3 || data == null || at + 3 > data.length) throw invalid();
                        for (String x : v) data[at++] = finite(x);
                }
            }
            if (data == null || data.length != at) throw invalid();
            for (int j = 0; j < 3; j++) if (high[j] <= low[j]) throw invalid();
        }

        static float finite(String s) {
            float x = Float.parseFloat(s);
            if (!Float.isFinite(x)) throw invalid();
            return x;
        }

        float axis(int x, int c) {
            return clamp((x / 255f - low[c]) / (high[c] - low[c])) * (size - 1);
        }

        int sample(int r, int g, int b, float a) {
            float x = axis(r, 0), y = axis(g, 1), z = axis(b, 2);
            int ix = Math.min(size - 2, (int) x),
                    iy = Math.min(size - 2, (int) y),
                    iz = Math.min(size - 2, (int) z);
            x -= ix;
            y -= iy;
            z -= iz;
            int p = (ix + size * (iy + size * iz)) * 3, dy = size * 3, dz = size * dy, rgb = 0;
            for (int c = 0; c < 3; c++, p++) {
                float v =
                        lerp(
                                lerp(data[p], data[p + 3], x),
                                lerp(data[p + dy], data[p + dy + 3], x),
                                y);
                int q = p + dz;
                float w =
                        lerp(
                                lerp(data[q], data[q + 3], x),
                                lerp(data[q + dy], data[q + dy + 3], x),
                                y);
                int raw = c == 0 ? r : c == 1 ? g : b;
                rgb = rgb * 256 + Math.round(255 * clamp(lerp(raw / 255f, lerp(v, w, z), a)));
            }
            return rgb;
        }

        static float lerp(float a, float b, float x) {
            return a + (b - a) * x;
        }
    }
}
