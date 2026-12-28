package com.nodeframe.mobile;

/** The Composite TOP's two-input calculation, with ARGB pixels at the Android boundary. */
final class CompositePixels {
    private static final float BYTE = 1f / 255f;

    private CompositePixels() {}

    /**
     * For opaque input the channels are independent. Derive each byte from the same reference
     * formula (including half ties and output alpha) once per large composition.
     */
    static final class Table {
        private final byte[] channel = new byte[65536];
        private final int alpha;

        Table(float amount, int operation) {
            alpha = apply(0xff000000, 0xff000000, amount, operation) & 0xff000000;
            for (int i = 0; i < channel.length; i++)
                channel[i] =
                        (byte)
                                apply(
                                        0xff000000 | (i >>> 8),
                                        0xff000000 | (i & 255),
                                        amount,
                                        operation);
        }

        int opaque(int a, int b) {
            return alpha
                    | ((channel[((a >>> 8) & 0xff00) | ((b >>> 16) & 255)] & 255) << 16)
                    | ((channel[(a & 0xff00) | ((b >>> 8) & 255)] & 255) << 8)
                    | (channel[((a & 255) << 8) | (b & 255)] & 255);
        }
    }

    static int apply(int first, int second, float amount, int operation) {
        return apply(first, second, amount, operation, false);
    }

    static int apply(
            int first, int second, float amount, int operation, boolean preserveImageAlpha) {
        if (amount <= 0f) return second;
        if (operation == 0 && first >>> 24 == 255 && amount == 1f) return first;
        if (operation == 14 && second >>> 24 == 255) return second;
        float a = (first >>> 24) * BYTE;
        float b = (second >>> 24) * BYTE;
        float combined =
                switch (operation) {
                    case 0 -> a + b * (1 - a); // Over
                    case 1 -> a + b; // Add
                    case 2 -> a * b; // Multiply
                    case 3 -> a + b - a * b; // Screen
                    case 4 -> preserveImageAlpha ? a + b * (1 - a) : 1f; // Difference
                    case 5 -> preserveImageAlpha ? a : a - b; // Subtract
                    case 6 -> Math.min(a, b);
                    case 7 -> Math.max(a, b);
                    case 14 -> b + a * (1 - b); // Under
                    case 15 -> b; // Atop
                    case 16 -> a * b; // Inside
                    case 17 -> a * (1 - b); // Outside
                    case 18 -> a * (1 - b) + b * (1 - a); // Xor
                    case 19 -> (a + b) * .5f;
                    case 20 -> divide(a, b);
                    default -> a + b - a * b;
                };
        float alpha = interpolate(b, clamp(combined), amount);
        int quantizedAlpha = quantize(alpha);
        if (quantizedAlpha == 0) return 0;
        return quantizedAlpha << 24
                | channel(first, second, 16, a, b, alpha, amount, operation) << 16
                | channel(first, second, 8, a, b, alpha, amount, operation) << 8
                | channel(first, second, 0, a, b, alpha, amount, operation);
    }

    private static int channel(
            int first,
            int second,
            int shift,
            float a,
            float b,
            float alpha,
            float amount,
            int operation) {
        float source = (first >>> shift & 255) * BYTE;
        float background = (second >>> shift & 255) * BYTE;
        float x = source * a;
        float y = background * b;
        float combined =
                switch (operation) {
                    case 0 -> x + y * (1 - a);
                    case 1 -> x + y;
                    case 2 -> x * y;
                    case 3 -> x + y - x * y;
                    case 4 -> Math.abs(x - y);
                    case 5 -> x - y;
                    case 6 -> Math.min(x, y);
                    case 7 -> Math.max(x, y);
                    case 14 -> y + x * (1 - b);
                    case 15 -> x * b + y * (1 - a);
                    case 16 -> x * b;
                    case 17 -> x * (1 - b);
                    case 18 -> x * (1 - b) + y * (1 - a);
                    case 19 -> (x + y) * .5f;
                    case 20 -> divide(x, y);
                    default ->
                            x * (1 - b)
                                    + y * (1 - a)
                                    + a * b * artistic(source, background, operation);
                };
        return quantize(interpolate(y, clamp(combined), amount) / alpha);
    }

    private static float artistic(float source, float base, int operation) {
        return switch (operation) {
            case 8 -> overlay(base, source);
            case 9 -> overlay(source, base);
            case 10 -> {
                float curve =
                        base <= .25f
                                ? ((16f * base - 12f) * base + 4f) * base
                                : (float) Math.sqrt(base);
                yield source <= .5f
                        ? base - (1f - 2f * source) * base * (1f - base)
                        : base + (2f * source - 1f) * (curve - base);
            }
            case 11 -> base == 0f ? 0f : divide(base, 1f - source);
            case 12 -> base == 1f ? 1f : 1f - divide(1f - base, source);
            case 13 -> base + source - 2f * base * source;
            default -> source;
        };
    }

    private static float overlay(float base, float source) {
        return base < .5f ? 2f * base * source : 1f - 2f * (1f - base) * (1f - source);
    }

    private static float divide(float x, float y) {
        return y > 0f ? clamp(x / y) : x == 0f ? 0f : 1f;
    }

    private static float clamp(float value) {
        return Math.min(1f, Math.max(0f, value));
    }

    private static float interpolate(float first, float second, float amount) {
        return first + (second - first) * amount;
    }

    private static int quantize(float value) {
        return Math.round(clamp(value) * 255f);
    }
}
