package com.nodeframe.mobile;

import static com.nodeframe.mobile.TopRaster.bitmap;
import static com.nodeframe.mobile.TopRaster.mix;
import static com.nodeframe.mobile.TopRaster.parameterColor;
import static com.nodeframe.mobile.TopRaster.pixels;
import static com.nodeframe.mobile.TopRaster.sample;

import android.graphics.Bitmap;

/** Coverage-based texture generators and alpha-aware image effects. */
final class TopPatternNodes {
    private TopPatternNodes() { }

    static Bitmap checkerboard(GraphDocument.Step step, int width, int height) {
        int columns = count(step, 0, 1, 200);
        int rows = count(step, 1, 1, 200);
        float[] horizontal = coverage(width, columns * .5, -.5 - (step.value(2) % 2f) * .5, .5);
        float[] vertical = coverage(height, rows * .5, -.5 - (step.value(3) % 2f) * .5, .5);
        int light = parameterColor(step, 4), dark = parameterColor(step, 8);
        int[] output = new int[Math.multiplyExact(width, height)];
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                float odd = horizontal[x] + vertical[y] - 2f * horizontal[x] * vertical[y];
                output[row + x] = mix(light, dark, odd);
            }
        }
        return bitmap(output, width, height);
    }

    static Bitmap grid(GraphDocument.Step step, int width, int height) {
        int columns = count(step, 0, 1, 200);
        int rows = count(step, 1, 1, 200);
        float stroke = limit(step.value(4), 0f, 1f);
        float[] horizontal = coverage(width, columns, stroke * .5 - step.value(2) % 1f, stroke);
        float[] vertical = coverage(height, rows, stroke * .5 - step.value(3) % 1f, stroke);
        int line = parameterColor(step, 5), background = parameterColor(step, 9);
        int[] output = new int[Math.multiplyExact(width, height)];
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                float union = horizontal[x] + vertical[y] - horizontal[x] * vertical[y];
                output[row + x] = mix(background, line, union);
            }
        }
        return bitmap(output, width, height);
    }

    /** Integrates a periodic band over each pixel, preserving thin strokes at small preview sizes. */
    private static float[] coverage(int size, double cycles, double phase, double duty) {
        float[] result = new float[size];
        double step = cycles / size;
        double start = periodicArea(phase, duty);
        for (int i = 0; i < size; i++) {
            double end = periodicArea(phase + (i + 1) * step, duty);
            result[i] = limit((float) ((end - start) / step), 0f, 1f);
            start = end;
        }
        return result;
    }

    private static double periodicArea(double position, double duty) {
        double period = Math.floor(position);
        return period * duty + Math.min(position - period, duty);
    }

    static Bitmap kaleidoscope(Bitmap source, GraphDocument.Step step) {
        if (source == null) return null;
        int width = source.getWidth(), height = source.getHeight();
        int sectors = count(step, 0, 1, 64);
        double rotation = Math.toRadians(step.value(1) % 360f);
        double sectorSize = 2d * Math.PI / sectors;
        double halfSector = sectorSize * .5d;
        float zoom = limit(step.value(2), .01f, 64f);
        float centerX = limit(step.value(3), 0f, 1f) * width;
        float centerY = limit(step.value(4), 0f, 1f) * height;
        int extend = count(step, 5, 0, 3);
        boolean linear = step.value(6) >= .5f;
        float[] cosine = new float[sectors * 2];
        float[] sine = new float[sectors * 2];
        for (int sector = 0; sector < sectors; sector++) {
            double direct = -sector * sectorSize;
            double reflected = 2d * rotation + (sector + 1) * sectorSize;
            cosine[sector * 2] = (float) Math.cos(direct) / zoom;
            sine[sector * 2] = (float) Math.sin(direct) / zoom;
            cosine[sector * 2 + 1] = (float) Math.cos(reflected) / zoom;
            sine[sector * 2 + 1] = (float) Math.sin(reflected) / zoom;
        }
        int[] input = pixels(source), output = new int[input.length];
        for (int y = 0; y < height; y++) {
            float dy = y + .5f - centerY;
            int row = y * width;
            for (int x = 0; x < width; x++) {
                float dx = x + .5f - centerX;
                double angle = Math.atan2(dy, dx) - rotation;
                int wedge = Math.floorMod((int) Math.floor(angle / halfSector), cosine.length);
                float c = cosine[wedge], s = sine[wedge];
                float signedY = (wedge & 1) == 0 ? dy : -dy;
                float u = (centerX + c * dx - s * signedY) / width;
                float v = (centerY + s * dx + c * signedY) / height;
                output[row + x] = sample(input, width, height, u, v, extend, linear);
            }
        }
        return bitmap(output, width, height);
    }

    static Bitmap sharpen(Bitmap source, GraphDocument.Step step) {
        if (source == null) return null;
        float amount = limit(step.value(0), 0f, 8f);
        float threshold = limit(step.value(2), 0f, 1f) * 255f;
        if (amount == 0f || threshold == 255f) return source;
        int width = source.getWidth(), height = source.getHeight();
        int radius = count(step, 1, 1, Math.max(width, height));
        int[] input = pixels(source), output = new int[input.length];
        if (NativeRaster.filter(NativeRaster.SHARPEN, input, output, width, height, null,
                amount, radius, threshold)) return bitmap(output, width, height);
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int above = Math.max(0, y - radius) * width;
            int below = Math.min(height - 1, y + radius) * width;
            for (int x = 0; x < width; x++) {
                int center = input[row + x], alpha = center >>> 24;
                if (alpha == 0) continue;
                int left = input[row + Math.max(0, x - radius)];
                int right = input[row + Math.min(width - 1, x + radius)];
                int top = input[above + x], bottom = input[below + x];
                int weight = 4 * alpha + (left >>> 24) + (right >>> 24) + (top >>> 24) + (bottom >>> 24);
                float red = detail(center, left, right, top, bottom, 16, weight);
                float green = detail(center, left, right, top, bottom, 8, weight);
                float blue = detail(center, left, right, top, bottom, 0, weight);
                if (Math.max(Math.abs(red), Math.max(Math.abs(green), Math.abs(blue))) <= threshold) {
                    output[row + x] = center;
                } else {
                    output[row + x] = (center & 0xFF000000)
                            | (sharpened(center, 16, red, amount) << 16)
                            | (sharpened(center, 8, green, amount) << 8)
                            | sharpened(center, 0, blue, amount);
                }
            }
        }
        return bitmap(output, width, height);
    }

    // The alpha-weighted difference excludes colors from fully transparent neighboring pixels.
    private static float detail(int center, int left, int right, int top, int bottom, int shift, int weight) {
        int value = (center >>> shift) & 255;
        return ((value - ((left >>> shift) & 255)) * (left >>> 24)
                + (value - ((right >>> shift) & 255)) * (right >>> 24)
                + (value - ((top >>> shift) & 255)) * (top >>> 24)
                + (value - ((bottom >>> shift) & 255)) * (bottom >>> 24)) / (float) weight;
    }

    private static int sharpened(int color, int shift, float detail, float amount) {
        int value = (color >>> shift) & 255;
        return Math.round(limit(value + detail * amount, 0f, 255f));
    }

    private static int count(GraphDocument.Step step, int index, int min, int max) {
        return Math.round(limit(step.value(index), min, max));
    }

    private static float limit(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
