package com.nodeframe.mobile;

import android.graphics.Bitmap;
import java.util.Arrays;

/** Rhythm cards are rasterized from the same resolved channels used by bindings. */
final class RhythmDisplay {
    private static final int PAPER = 0xff111722, MUTED = 0xff222f40;
    private static final int AQUA = 0xff76e2c6, GOLD = 0xffffce80, BLUE = 0xff9cb7ff;
    private final int width, height;
    private final int[] pixels;

    private RhythmDisplay(int width, int height) {
        this.width = width;
        this.height = height;
        pixels = new int[width * height];
        Arrays.fill(pixels, PAPER);
    }

    private void rect(float l, float t, float r, float b, int color) {
        int x0 = Math.max(0, Math.min(width - 1, Math.round(width * l)));
        int y0 = Math.max(0, Math.min(height - 1, Math.round(height * t)));
        int x1 = Math.min(width, Math.max(x0 + 1, Math.round(width * r)));
        int y1 = Math.min(height, Math.max(y0 + 1, Math.round(height * b)));
        for (int y = y0; y < y1; y++) Arrays.fill(pixels, width * y + x0, width * y + x1, color);
    }

    static Bitmap render(GraphDocument.Step step, float[] channels, int w, int h) {
        RhythmDisplay chart = new RhythmDisplay(w, h);
        if (step.type == GraphDocument.Type.MATH_BEAT) {
            int dots = Math.min(32, Math.max(1, Math.round(step.value(5))));
            float portion = .86f / dots;
            int active = Math.min(dots - 1, (int) (channels[4] * dots));
            for (int i = 0; i < dots; i++) {
                chart.rect(.07f + i * portion, .14f, .07f + (i + .91f) * portion, .29f,
                        i == active ? GOLD : i < active ? AQUA : MUTED);
            }
            chart.meter(.425f, channels[1], AQUA);
            chart.meter(.69f, channels[5], channels[2] == 1 ? GOLD : BLUE);
        } else {
            int steps = Math.min(Rhythm.STEPS, Math.max(1, Math.round(step.value(0))));
            float scale = 1f;
            for (int i = 0; i < steps; i++) scale = Math.max(scale, Math.abs(step.value(Rhythm.FIRST_STEP + i)));
            float width = .91f / steps;
            for (int i = 0; i < steps; i++) {
                float start = .045f + i * width;
                float end = start + width * .82f;
                boolean active = i == (int) channels[1];
                float amount = step.value(Rhythm.FIRST_STEP + i) / scale;
                chart.rect(start, .11f, end, .78f, active ? 0xff6d5238 : MUTED);
                if (amount != 0) chart.rect(start, .78f - .67f * Math.abs(amount), end, .78f,
                        active ? GOLD : amount < 0 ? BLUE : AQUA);
                if (active) chart.rect(start, .84f, end, .91f, GOLD);
            }
        }
        return Bitmap.createBitmap(chart.pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    private void meter(float top, float amount, int color) {
        rect(.07f, top, .93f, top + .17f, MUTED);
        if (amount > 0) rect(.07f, top, .07f + amount * .86f, top + .17f, color);
    }
}
