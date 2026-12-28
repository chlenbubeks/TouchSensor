package com.nodeframe.mobile;

import android.graphics.Bitmap;

/** Transition compositor. Inputs have already been fitted to the project canvas. */
final class MontagePixels {
    private MontagePixels() {}

    static Bitmap blend(
            Bitmap a, Bitmap b, Montage.Transition effect, float progress, float softness) {
        if (progress <= 0 || effect == Montage.Transition.CUT) return a;
        if (progress >= 1) return b;
        int w = a.getWidth(), h = a.getHeight();
        int block = Math.min(h, 32);
        int[] left = new int[w * block], right = new int[w * block];
        Bitmap image = TopProgram.blank(w, h);
        int fade = Math.round(progress * 256);
        int push = Math.round(progress * w);
        float feather = Math.min(1, Math.max(0, softness));
        float edge = progress * (1 + feather) - feather * .5f;
        float radius = (float) Math.hypot(w, h) * .5f;
        float invW = 1f / w, invH = 1f / h;
        for (int y0 = 0; y0 < h; y0 += block) {
            int rows = Math.min(block, h - y0);
            a.getPixels(left, 0, w, 0, y0, w, rows);
            b.getPixels(right, 0, w, 0, y0, w, rows);
            for (int j = 0; j < rows; j++) {
                int start = j * w;
                if (effect == Montage.Transition.PUSH) {
                    System.arraycopy(left, start + push, left, start, w - push);
                    System.arraycopy(right, start, left, start + w - push, push);
                    continue;
                }
                float y = y0 + j + .5f;
                float dy = y - h * .5f;
                int up = effect == Montage.Transition.UP ? weight(1 - y * invH, edge, feather) : 0;
                for (int x = 0; x < w; x++) {
                    int i = start + x;
                    int first = left[i], second = right[i];
                    switch (effect) {
                        case BLACK:
                        case WHITE:
                            int solid =
                                    effect == Montage.Transition.BLACK ? 0xff000000 : 0xffffffff;
                            left[i] =
                                    fade < 128
                                            ? mix(first, solid, fade * 2)
                                            : mix(solid, second, fade * 2 - 256);
                            break;
                        case WIPE:
                            left[i] = mix(first, second, weight((x + .5f) * invW, edge, feather));
                            break;
                        case UP:
                            left[i] = mix(first, second, up);
                            break;
                        case IRIS:
                            float dx = x + .5f - w * .5f;
                            float distance = (float) Math.sqrt(dx * dx + dy * dy) / radius;
                            left[i] = mix(first, second, weight(distance, edge, feather));
                            break;
                        default:
                            left[i] = mix(first, second, fade);
                    }
                }
            }
            image.setPixels(left, 0, w, 0, y0, w, rows);
        }
        return image;
    }

    private static int weight(float position, float edge, float feather) {
        if (feather == 0) return position <= edge ? 256 : 0;
        return Math.max(0, Math.min(256, Math.round(256 * (.5f + (edge - position) / feather))));
    }

    // Bitmap.getPixels gives straight ARGB. Interpolate premultiplied channels to avoid dark
    // fringes.
    private static int mix(int a, int b, int t) {
        if (t <= 0 || a == b) return a;
        if (t >= 256) return b;
        if (((a & b) >>> 24) == 255) {
            int rb = (a & 0xff00ff) * (256 - t) + (b & 0xff00ff) * t + 0x800080;
            int g = (a & 0xff00) * (256 - t) + (b & 0xff00) * t + 0x8000;
            return 0xff000000 | ((rb >>> 8) & 0xff00ff) | ((g >>> 8) & 0xff00);
        }
        int wa = (a >>> 24) * (256 - t), wb = (b >>> 24) * t;
        int total = wa + wb;
        int alpha = (total + 128) >>> 8;
        if (alpha == 0) return 0;
        int half = total >>> 1;
        int r = (((a >>> 16) & 255) * wa + ((b >>> 16) & 255) * wb + half) / total;
        int g = (((a >>> 8) & 255) * wa + ((b >>> 8) & 255) * wb + half) / total;
        int blue = ((a & 255) * wa + (b & 255) * wb + half) / total;
        return (alpha << 24) | (r << 16) | (g << 8) | blue;
    }
}
