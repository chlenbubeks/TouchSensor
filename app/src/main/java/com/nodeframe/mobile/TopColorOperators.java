package com.nodeframe.mobile;

import android.graphics.Bitmap;

import java.util.function.DoubleUnaryOperator;
import java.util.function.IntBinaryOperator;

/** Pixel operators in normalized, straight-alpha RGB. */
final class TopColorOperators {
    private static final int MAX_CHANNEL = 255;
    private static final int BLOCK_ROWS = 16;
    private static final double TO_UNIT = 1d / MAX_CHANNEL;

    private TopColorOperators() { }

    static Bitmap apply(GraphDocument.Step step, Bitmap[] sources, int width, int height) {
        Bitmap first = sources.length > 0 ? sources[0] : null;
        Bitmap second = sources.length > 1 ? sources[1] : null;
        if (step.type == GraphDocument.Type.TOP_REORDER) {
            return TopColorNodes.shuffle(first, second, step, first == null ? width : first.getWidth(),
                    first == null ? height : first.getHeight());
        }
        if (first == null) return null;
        return switch (step.type) {
            case TOP_CHANNEL_MIX -> channelMix(first, step);
            case TOP_FUNCTION -> function(first, step);
            case TOP_HSV_TO_RGB -> transform(first, null, (color, unused) -> hsvToRgb(color));
            case TOP_RGB_TO_HSV -> transform(first, null, (color, unused) -> rgbToHsv(color));
            case TOP_LIMIT -> limit(first, step);
            case TOP_LUMA_LEVEL -> lumaLevel(first, step);
            case TOP_MATH -> math(first, second, step);
            case TOP_TONE_MAP -> toneMap(first, step);
            default -> throw new IllegalArgumentException("Unsupported color operator: " + step.type);
        };
    }

    private static Bitmap channelMix(Bitmap source, GraphDocument.Step step) {
        double[] coefficients = new double[20];
        boolean identity = true;
        for (int i = 0; i < coefficients.length; i++) {
            double initial = i < 16 && i % 5 == 0 ? 1d : 0d;
            coefficients[i] = value(step, i, initial);
            identity &= coefficients[i] == initial;
        }
        if (identity) return source;
        return transform(source, null, (color, unused) -> {
            double r = unit(color, 16), g = unit(color, 8), b = unit(color, 0), a = unit(color, 24);
            return rgba(mixComponent(coefficients, 0, r, g, b, a), mixComponent(coefficients, 1, r, g, b, a),
                    mixComponent(coefficients, 2, r, g, b, a), mixComponent(coefficients, 3, r, g, b, a));
        });
    }

    private static double mixComponent(double[] c, int row, double r, double g, double b, double a) {
        int i = row * 4;
        return c[i] * r + c[i + 1] * g + c[i + 2] * b + c[i + 3] * a + c[16 + row];
    }

    private static Bitmap function(Bitmap source, GraphDocument.Step step) {
        int mode = choice(step, 0, 7);
        double amount = clamp(value(step, 1, 1), 0, 1);
        double argument = value(step, 2, 2);
        if (amount == 0 || mode == 3 || (mode == 4 && argument == 1)) return source;
        DoubleUnaryOperator kernel = switch (mode) {
            case 0 -> x -> Math.sin(x * argument);
            case 1 -> x -> Math.cos(x * argument);
            case 2 -> Math::sqrt;
            case 4 -> x -> Math.pow(x, argument);
            case 5 -> normalizedExponent(argument);
            case 6 -> normalizedLog(argument);
            default -> x -> 1 - x;
        };
        return mapRgb(source, x -> amount * kernel.applyAsDouble(x) + (1 - amount) * x);
    }

    private static DoubleUnaryOperator normalizedExponent(double argument) {
        double scale = clamp(argument, -32, 32);
        if (Math.abs(scale) < 1e-8) return x -> x;
        double denominator = Math.expm1(scale);
        return x -> Math.expm1(x * scale) / denominator;
    }

    private static DoubleUnaryOperator normalizedLog(double argument) {
        double scale = Math.max(-.999999, argument);
        if (Math.abs(scale) < 1e-8) return x -> x;
        double denominator = Math.log1p(scale);
        return x -> Math.log1p(x * scale) / denominator;
    }

    private static int hsvToRgb(int color) {
        double hue = unit(color, 16) * 6;
        double saturation = unit(color, 8);
        double brightness = unit(color, 0);
        int sector = (int) hue;
        double fraction = hue - sector;
        double low = brightness * (1 - saturation);
        double falling = brightness * (1 - saturation * fraction);
        double rising = brightness * (1 - saturation * (1 - fraction));
        return switch (sector % 6) {
            case 0 -> rgbWithAlpha(color, brightness, rising, low);
            case 1 -> rgbWithAlpha(color, falling, brightness, low);
            case 2 -> rgbWithAlpha(color, low, brightness, rising);
            case 3 -> rgbWithAlpha(color, low, falling, brightness);
            case 4 -> rgbWithAlpha(color, rising, low, brightness);
            default -> rgbWithAlpha(color, brightness, low, falling);
        };
    }

    private static int rgbToHsv(int color) {
        double r = unit(color, 16), g = unit(color, 8), b = unit(color, 0);
        double max = Math.max(r, Math.max(g, b));
        double chroma = max - Math.min(r, Math.min(g, b));
        if (chroma == 0) return rgbWithAlpha(color, 0, 0, max);
        double hue;
        if (max == r) hue = (g - b) / chroma;
        else if (max == g) hue = 2 + (b - r) / chroma;
        else hue = 4 + (r - g) / chroma;
        return rgbWithAlpha(color, (hue < 0 ? hue + 6 : hue) / 6, chroma / max, max);
    }

    private static Bitmap limit(Bitmap source, GraphDocument.Step step) {
        double minimum = value(step, 0, 0), maximum = value(step, 1, 1);
        double low = Math.min(minimum, maximum), high = Math.max(minimum, maximum);
        double gain = value(step, 2, 1);
        int mode = choice(step, 3, 2);
        if (gain == 1 && low <= 0 && high >= 1) return source;
        return mapRgb(source, x -> limitComponent(x * gain, low, high, mode));
    }

    private static double limitComponent(double x, double low, double high, int mode) {
        if (mode == 0 || low == high) return clamp(x, low, high);
        if (x >= low && x <= high) return x;
        double range = high - low;
        double period = mode == 2 ? range * 2 : range;
        double position = (x - low) % period;
        if (position < 0) position += period;
        return low + (position > range ? period - position : position);
    }

    private static Bitmap lumaLevel(Bitmap source, GraphDocument.Step step) {
        double brightness = value(step, 0, 0);
        double contrast = value(step, 1, 1);
        double gamma = Math.max(.001, value(step, 2, 1));
        if (brightness == 0 && contrast == 1 && gamma == 1) return source;
        return transform(source, null, (color, unused) -> {
            double r = unit(color, 16), g = unit(color, 8), b = unit(color, 0);
            double y = .2126 * r + .7152 * g + .0722 * b;
            double adjusted = clamp((y - .5) * contrast + .5 + brightness, 0, 1);
            if (gamma != 1) adjusted = Math.pow(adjusted, 1 / gamma);
            if (y == 0) return rgbWithAlpha(color, adjusted, adjusted, adjusted);
            double scale = Math.min(adjusted / y, 1 / Math.max(r, Math.max(g, b)));
            return rgbWithAlpha(color, r * scale, g * scale, b * scale);
        });
    }

    private static Bitmap math(Bitmap source, Bitmap operand, GraphDocument.Step step) {
        int mode = choice(step, 0, 5);
        double fallback = value(step, 1, 1);
        double gain = value(step, 2, 1), bias = value(step, 3, 0);
        if (operand == null) return mapRgb(source, x -> operation(x, fallback, mode) * gain + bias);
        if (operand.getWidth() != source.getWidth() || operand.getHeight() != source.getHeight()) {
            operand = TopProgram.canvasFit(operand, source.getWidth(), source.getHeight(), 2, 1, 0, 0, true);
        }
        return transform(source, operand, (a, b) -> rgbWithAlpha(a,
                operation(unit(a, 16), unit(b, 16), mode) * gain + bias,
                operation(unit(a, 8), unit(b, 8), mode) * gain + bias,
                operation(unit(a, 0), unit(b, 0), mode) * gain + bias));
    }

    private static double operation(double a, double b, int mode) {
        return switch (mode) {
            case 1 -> a - b;
            case 2 -> a * b;
            case 3 -> b == 0 ? 0 : a / b;
            case 4 -> Math.min(a, b);
            case 5 -> Math.max(a, b);
            default -> a + b;
        };
    }

    private static Bitmap toneMap(Bitmap source, GraphDocument.Step step) {
        int method = choice(step, 0, 2);
        double exposure = Math.pow(2, clamp(value(step, 1, 0), -32, 32));
        double white = Math.max(.001, value(step, 2, 4));
        DoubleUnaryOperator kernel = switch (method) {
            case 1 -> TopColorOperators::aces;
            case 2 -> TopColorOperators::hable;
            default -> null;
        };
        if (kernel == null) {
            double inverseWhiteSquared = 1 / (white * white);
            return mapRgb(source, x -> {
                double exposed = x * exposure;
                return exposed * (1 + exposed * inverseWhiteSquared) / (1 + exposed);
            });
        }
        double whiteMapped = kernel.applyAsDouble(white);
        return mapRgb(source, x -> kernel.applyAsDouble(x * exposure) / whiteMapped);
    }

    private static double aces(double x) {
        return x * (2.51 * x + .03) / (x * (2.43 * x + .59) + .14);
    }

    private static double hable(double x) {
        return (x * (.15 * x + .05) + .004) / (x * (.15 * x + .5) + .06) - .02 / .30;
    }

    private static Bitmap mapRgb(Bitmap source, DoubleUnaryOperator kernel) {
        int[] lookup = new int[MAX_CHANNEL + 1];
        boolean identity = true;
        for (int i = 0; i < lookup.length; i++) {
            lookup[i] = channel(kernel.applyAsDouble(i * TO_UNIT));
            identity &= lookup[i] == i;
        }
        if (identity) return source;
        return transform(source, null, (color, unused) -> (color & 0xFF000000)
                | (lookup[color >>> 16 & MAX_CHANNEL] << 16) | (lookup[color >>> 8 & MAX_CHANNEL] << 8)
                | lookup[color & MAX_CHANNEL]);
    }

    private static Bitmap transform(Bitmap first, Bitmap second, IntBinaryOperator kernel) {
        int width = first.getWidth(), height = first.getHeight();
        Bitmap output = TopProgram.blank(width, height);
        int[] pixels = new int[width * Math.min(height, BLOCK_ROWS)];
        int[] right = second == first ? pixels : second != null ? new int[pixels.length] : null;
        for (int y = 0; y < height; y += BLOCK_ROWS) {
            int rows = Math.min(BLOCK_ROWS, height - y);
            first.getPixels(pixels, 0, width, 0, y, width, rows);
            if (second != null && second != first) second.getPixels(right, 0, width, 0, y, width, rows);
            int count = width * rows;
            for (int i = 0; i < count; i++) {
                pixels[i] = kernel.applyAsInt(pixels[i], right == null ? 0 : right[i]);
            }
            output.setPixels(pixels, 0, width, 0, y, width, rows);
        }
        return output;
    }

    private static int choice(GraphDocument.Step step, int slot, int max) {
        return (int) clamp(Math.round(step.safeValue(slot)), 0, max);
    }

    private static double value(GraphDocument.Step step, int slot, double fallback) {
        float value = step.safeValue(slot);
        return Float.isFinite(value) ? value : fallback;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double unit(int pixel, int shift) {
        return (pixel >>> shift & MAX_CHANNEL) * TO_UNIT;
    }

    private static int channel(double value) {
        return (int) Math.round(clamp(value, 0, 1) * MAX_CHANNEL);
    }

    private static int rgba(double r, double g, double b, double a) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int rgbWithAlpha(int color, double r, double g, double b) {
        return (color & 0xFF000000) | channel(r) << 16 | channel(g) << 8 | channel(b);
    }
}
