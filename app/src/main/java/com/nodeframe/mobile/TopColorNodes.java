package com.nodeframe.mobile;

import android.graphics.Bitmap;

import java.util.function.IntBinaryOperator;

/** Straight-alpha channel math on the bitmap graph's premultiplied texture storage. */
final class TopColorNodes {
    private static final int[] CHANNEL_SHIFT = {16, 8, 0, 24};
    private static final int MAX_CHANNEL = 255;
    private static final int BLOCK_ROWS = 16;

    private TopColorNodes() { }

    static boolean usesSecondInput(GraphDocument.Step step) {
        for (int channel = 0; channel < CHANNEL_SHIFT.length; channel++) {
            int source = sourceIndex(step, channel);
            if (source >= 4 && source < 8) return true;
        }
        return false;
    }

    static Bitmap shuffle(Bitmap first, Bitmap second, GraphDocument.Step step, int width, int height) {
        int red = sourceIndex(step, 0);
        int green = sourceIndex(step, 1);
        int blue = sourceIndex(step, 2);
        int alpha = sourceIndex(step, 3);
        if (first != null && red == 0 && green == 1 && blue == 2 && alpha == 3) return first;
        Bitmap secondary = second;
        if (secondary != null) {
            if (first == null) {
                width = secondary.getWidth();
                height = secondary.getHeight();
            } else if (secondary.getWidth() != width || secondary.getHeight() != height) {
                secondary = TopProgram.canvasFit(secondary, width, height, 2, 1f, 0f, 0f,
                        step.safeValue(4) >= .5f);
            }
            if (red == 4 && green == 5 && blue == 6 && alpha == 7) return secondary;
        }
        // Split-color looks only switch inputs, retaining each channel's bit position.
        if ((red == 0 || red == 4) && (green == 1 || green == 5)
                && (blue == 2 || blue == 6) && (alpha == 3 || alpha == 7)) {
            int mask = (red == 4 ? 0xff0000 : 0) | (green == 5 ? 0xff00 : 0)
                    | (blue == 6 ? 0xff : 0) | (alpha == 7 ? 0xff000000 : 0);
            return transform(first, secondary, width, height,
                    (left, right) -> (left & ~mask) | (right & mask));
        }
        return transform(first, secondary, width, height, (left, right) ->
                argb(channel(alpha, left, right), channel(red, left, right),
                        channel(green, left, right), channel(blue, left, right)));
    }

    static Bitmap posterize(Bitmap source, GraphDocument.Step step) {
        if (source == null) return null;
        int intervals = Math.max(2, Math.min(256, Math.round(step.safeValue(0)))) - 1;
        boolean luma = step.safeValue(1) >= .5f;
        float blend = Math.max(0f, Math.min(1f, step.safeValue(2)));
        if (blend == 0f || (!luma && intervals == MAX_CHANNEL)) return source;
        int[] levels = new int[MAX_CHANNEL + 1];
        for (int value = 0; value < levels.length; value++) {
            int level = Math.round(value * intervals / (float) MAX_CHANNEL);
            levels[value] = Math.round(level * MAX_CHANNEL / (float) intervals);
        }
        return transform(source, null, source.getWidth(), source.getHeight(), (color, ignored) -> {
            int red = color >>> 16 & MAX_CHANNEL;
            int green = color >>> 8 & MAX_CHANNEL;
            int blue = color & MAX_CHANNEL;
            int tone = luma ? levels[Math.round(.2126f * red + .7152f * green + .0722f * blue)] : 0;
            return argb(color >>> 24, mix(red, luma ? tone : levels[red], blend),
                    mix(green, luma ? tone : levels[green], blend), mix(blue, luma ? tone : levels[blue], blend));
        });
    }

    static Bitmap alphaLevels(Bitmap source, GraphDocument.Step step) {
        if (source == null) return null;
        double gain = step.safeValue(0);
        double bias = step.safeValue(1);
        boolean invert = step.safeValue(2) >= .5f;
        boolean matte = step.safeValue(3) >= .5f;
        if (!matte && !invert && gain == 1.0 && bias == 0.0) return source;
        int[] alpha = new int[MAX_CHANNEL + 1];
        for (int value = 0; value < alpha.length; value++) {
            double adjusted = Math.max(0.0, Math.min(MAX_CHANNEL, value * gain + bias * MAX_CHANNEL));
            alpha[value] = (int) Math.round(invert ? MAX_CHANNEL - adjusted : adjusted);
        }
        return transform(source, null, source.getWidth(), source.getHeight(), (color, ignored) -> {
            int value = alpha[color >>> 24];
            return matte ? argb(MAX_CHANNEL, value, value, value) : (value << 24) | (color & 0x00FFFFFF);
        });
    }

    private static int sourceIndex(GraphDocument.Step step, int channel) {
        return Math.max(0, Math.min(9, Math.round(step.safeValue(channel))));
    }

    private static int channel(int source, int first, int second) {
        if (source >= 8) return source == 9 ? MAX_CHANNEL : 0;
        return (source < 4 ? first : second) >>> CHANNEL_SHIFT[source % 4] & MAX_CHANNEL;
    }

    private static int mix(int first, int second, float blend) {
        return first + Math.round((second - first) * blend);
    }

    private static int argb(int alpha, int red, int green, int blue) {
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private static Bitmap transform(Bitmap first, Bitmap second, int width, int height,
                                    IntBinaryOperator kernel) {
        Bitmap output = TopProgram.blank(width, height);
        int[] result = new int[width * Math.min(height, BLOCK_ROWS)];
        int[] left = first == null ? null : result;
        int[] right = second == first ? left : second == null ? null : new int[result.length];
        for (int y = 0; y < height; y += BLOCK_ROWS) {
            int rows = Math.min(BLOCK_ROWS, height - y);
            if (first != null) first.getPixels(left, 0, width, 0, y, width, rows);
            if (second != null && second != first) second.getPixels(right, 0, width, 0, y, width, rows);
            int count = width * rows;
            for (int index = 0; index < count; index++) {
                result[index] = kernel.applyAsInt(left == null ? 0 : left[index], right == null ? 0 : right[index]);
            }
            output.setPixels(result, 0, width, 0, y, width, rows);
        }
        return output;
    }
}
