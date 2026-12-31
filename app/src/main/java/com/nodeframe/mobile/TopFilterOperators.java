package com.nodeframe.mobile;

import static com.nodeframe.mobile.TopRaster.bitmap;
import static com.nodeframe.mobile.TopRaster.mix;
import static com.nodeframe.mobile.TopRaster.pixels;
import static com.nodeframe.mobile.TopRaster.sample;

import android.graphics.Bitmap;

import java.util.Arrays;

/** Image analysis and spatial filters shared by TOP previews and exports. */
final class TopFilterOperators {
    private static final double INV_BYTE = 1 / 255d;
    private static final int[] CHANNEL_SHIFTS = {16, 8, 0, 24};
    private static final int[] DIRECTIONS_X = {1, 1, 0, -1, -1, -1, 0, 1};
    private static final int[] DIRECTIONS_Y = {0, 1, 1, 1, 0, -1, -1, -1};

    private TopFilterOperators() { }

    static Bitmap apply(GraphDocument.Step step, Bitmap[] sources, int width, int height) {
        Bitmap source = sources == null || sources.length == 0 ? null : sources[0];
        if (source == null) return null;
        return switch (step.type) {
            case TOP_ANALYZE -> analyze(source, step);
            case TOP_ANTI_ALIAS -> antiAlias(source, step);
            case TOP_CONVOLVE -> convolve(source, step);
            case TOP_EMBOSS -> emboss(source, step);
            case TOP_NORMAL_MAP -> normalMap(source, step);
            case TOP_SSAO -> ssao(source, step);
            default -> throw new IllegalArgumentException(step.type.name());
        };
    }

    private static Bitmap analyze(Bitmap source, GraphDocument.Step step) {
        int mode = integer(step, 0, 0, 3);
        int channel = integer(step, 1, 0, 5);
        int channels = channel == 0 ? 4 : 1;
        double[] reduced = new double[channels];
        if (mode == 1) Arrays.fill(reduced, 255d);
        int width = source.getWidth(), height = source.getHeight();
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            source.getPixels(row, 0, width, 0, y, width, 1);
            for (int pixel : row) {
                for (int index = 0; index < channels; index++) {
                    double value = channel == 1 ? luma(pixel)
                            : component(pixel, CHANNEL_SHIFTS[channel == 0 ? index : channel - 2]);
                    reduced[index] = switch (mode) {
                        case 1 -> Math.min(reduced[index], value);
                        case 2 -> Math.max(reduced[index], value);
                        default -> reduced[index] + value;
                    };
                }
            }
        }
        double divisor = mode == 0 ? (double) width * height : 1;
        int color;
        if (channel == 0) {
            color = argb(byteValue(reduced[3] / divisor), byteValue(reduced[0] / divisor),
                    byteValue(reduced[1] / divisor), byteValue(reduced[2] / divisor));
        } else {
            color = gray(255, reduced[0] / divisor);
        }
        return bitmap(new int[]{color}, 1, 1);
    }

    private static Bitmap antiAlias(Bitmap source, GraphDocument.Step step) {
        float strength = (float) limit(step.safeValue(1), 0, 1);
        double threshold = limit(step.safeValue(0), 0, 1) * 255;
        int width = source.getWidth(), height = source.getHeight();
        if (strength == 0 || (width == 1 && height == 1)) return source;
        int[] input = pixels(source), output = new int[input.length];
        // Scale2x-style diagonal detection leaves straight, axis-aligned edges intact.
        for (int y = 0; y < height; y++) {
            int north = Math.max(0, y - 1) * width, south = Math.min(height - 1, y + 1) * width;
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int center = input[row + x];
                int n = input[north + x], s = input[south + x];
                int w = input[row + Math.max(0, x - 1)], e = input[row + Math.min(width - 1, x + 1)];
                if (visibleDifference(n, s) <= threshold || visibleDifference(w, e) <= threshold) {
                    output[row + x] = center;
                    continue;
                }
                int topLeft = diagonalSample(center, n, w, threshold);
                int topRight = diagonalSample(center, n, e, threshold);
                int bottomLeft = diagonalSample(center, s, w, threshold);
                int bottomRight = diagonalSample(center, s, e, threshold);
                int area = mix(mix(topLeft, topRight, .5f), mix(bottomLeft, bottomRight, .5f), .5f);
                output[row + x] = mix(center, area, strength);
            }
        }
        return bitmap(output, width, height);
    }

    private static int diagonalSample(int center, int first, int second, double threshold) {
        return visibleDifference(first, second) <= threshold && visibleDifference(center, first) > threshold
                ? mix(first, second, .5f) : center;
    }

    private static double visibleDifference(int first, int second) {
        int firstAlpha = first >>> 24, secondAlpha = second >>> 24;
        if (firstAlpha == secondAlpha && first == second) return 0;
        double delta = Math.abs(firstAlpha - secondAlpha);
        for (int shift = 0; shift <= 16; shift += 8) {
            int difference = component(first, shift) * firstAlpha - component(second, shift) * secondAlpha;
            delta = Math.max(delta, Math.abs(difference) * INV_BYTE);
        }
        return delta;
    }

    private static Bitmap convolve(Bitmap source, GraphDocument.Step step) {
        double divisor = step.safeValue(9);
        if (Math.abs(divisor) < 1e-6) divisor = 1;
        double bias = limit(step.safeValue(10), -1, 1) * 255;
        int extend = integer(step, 11, 0, 3);
        double[] kernel = new double[9];
        boolean identity = bias == 0;
        boolean signed = false;
        double gain = 0;
        for (int i = 0; i < kernel.length; i++) {
            kernel[i] = limit(step.safeValue(i), -65536, 65536) / divisor;
            identity &= kernel[i] == (i == 4 ? 1 : 0);
            signed |= kernel[i] < 0;
            gain += kernel[i];
        }
        if (identity) return source;

        int width = source.getWidth(), height = source.getHeight();
        int[] input = pixels(source), output = new int[input.length];
        int[] columns = borderCoordinates(width, extend), rows = borderCoordinates(height, extend);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int target = y * width + x, center = input[target];
                int centerAlpha = center >>> 24;
                if (signed && centerAlpha == 0) continue;
                double alpha = 0, red = 0, green = 0, blue = 0;
                for (int ky = 0; ky < 3; ky++) {
                    int row = rows[y + ky] * width;
                    for (int kx = 0; kx < 3; kx++) {
                        int column = columns[x + kx];
                        double weight = kernel[ky * 3 + kx];
                        if (weight == 0 || row < 0 || column < 0) continue;
                        int pixel = input[row + column];
                        if (signed) {
                            double sampleAlpha = (pixel >>> 24) * INV_BYTE;
                            red += coveredChannel(pixel, center, 16, sampleAlpha) * weight;
                            green += coveredChannel(pixel, center, 8, sampleAlpha) * weight;
                            blue += coveredChannel(pixel, center, 0, sampleAlpha) * weight;
                        } else {
                            double coverage = (pixel >>> 24) * weight;
                            alpha += coverage;
                            red += component(pixel, 16) * coverage;
                            green += component(pixel, 8) * coverage;
                            blue += component(pixel, 0) * coverage;
                        }
                    }
                }
                // Signed kernels can have zero DC gain even on an opaque surface. In that case
                // keep the center coverage so high-pass filters can still show an RGB result.
                int coverage = signed || gain == 0 ? centerAlpha : byteValue(alpha / gain);
                if (coverage == 0) continue;
                double colorScale = signed || gain == 0 ? 1 : gain / alpha;
                output[target] = argb(coverage, byteValue(red * colorScale + bias),
                        byteValue(green * colorScale + bias), byteValue(blue * colorScale + bias));
            }
        }
        return bitmap(output, width, height);
    }

    private static int[] borderCoordinates(int size, int extend) {
        int[] result = new int[size + 2];
        for (int i = 0; i < size; i++) result[i + 1] = i;
        result[0] = switch (extend) {
            case 1 -> size - 1;
            case 2 -> Math.min(1, size - 1);
            case 3 -> -1;
            default -> 0;
        };
        result[size + 1] = switch (extend) {
            case 1 -> 0;
            case 2 -> Math.max(0, size - 2);
            case 3 -> -1;
            default -> size - 1;
        };
        return result;
    }

    private static Bitmap emboss(Bitmap source, GraphDocument.Step step) {
        int width = source.getWidth(), height = source.getHeight();
        double radians = Math.toRadians(step.safeValue(0) % 360);
        double strength = limit(step.safeValue(1), 0, 32);
        double radius = limit(step.safeValue(2), 0, 128);
        float dx = (float) (Math.cos(radians) * radius / width);
        float dy = (float) (Math.sin(radians) * radius / height);
        int[] input = pixels(source), output = new int[input.length];
        if (NativeRaster.filter(NativeRaster.EMBOSS, input, output, width, height, null,
                dx, dy, (float) strength)) return bitmap(output, width, height);
        for (int y = 0; y < height; y++) {
            float v = (y + .5f) / height;
            for (int x = 0; x < width; x++) {
                int index = y * width + x, center = input[index], alpha = center >>> 24;
                if (alpha == 0) continue;
                float u = (x + .5f) / width;
                int before = sample(input, width, height, u - dx, v - dy, 0, true);
                int after = sample(input, width, height, u + dx, v + dy, 0, true);
                double centerLuma = luma(center);
                double difference = coveredLuma(after, centerLuma) - coveredLuma(before, centerLuma);
                output[index] = gray(alpha, 127.5 + difference * strength * .5);
            }
        }
        return bitmap(output, width, height);
    }

    private static Bitmap normalMap(Bitmap source, GraphDocument.Step step) {
        int width = source.getWidth(), height = source.getHeight();
        double strength = limit(step.safeValue(0), 0, 128) * INV_BYTE;
        int radius = integer(step, 1, 1, 128);
        boolean invertY = step.safeValue(2) >= .5f;
        int[] input = pixels(source), output = new int[input.length];
        for (int y = 0; y < height; y++) {
            int north = Math.max(0, y - radius) * width, south = Math.min(height - 1, y + radius) * width;
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int index = row + x, center = input[index], alpha = center >>> 24;
                if (alpha == 0) continue;
                double base = luma(center);
                double west = coveredLuma(input[row + Math.max(0, x - radius)], base);
                double east = coveredLuma(input[row + Math.min(width - 1, x + radius)], base);
                double up = coveredLuma(input[north + x], base), down = coveredLuma(input[south + x], base);
                double nx = (west - east) * strength;
                double ny = (down - up) * strength * (invertY ? -1 : 1);
                double inverseLength = 1 / Math.sqrt(1 + nx * nx + ny * ny);
                output[index] = argb(alpha, encodeNormal(nx * inverseLength), encodeNormal(ny * inverseLength),
                        encodeNormal(inverseLength));
            }
        }
        return bitmap(output, width, height);
    }

    private static Bitmap ssao(Bitmap source, GraphDocument.Step step) {
        int width = source.getWidth(), height = source.getHeight();
        int radius = integer(step, 0, 1, 128), inner = Math.max(1, radius / 2);
        double strength = limit(step.safeValue(1), 0, 8);
        double bias = limit(step.safeValue(2), 0, 1) * 255;
        int tapCount = radius == inner ? 8 : 16;
        int[] offsetsX = new int[tapCount], offsetsY = new int[tapCount];
        for (int i = 0; i < tapCount; i++) {
            int direction = i & 7;
            int distance = i < 8 ? inner : radius;
            int stepSize = (direction & 1) == 0 ? distance : Math.max(1, (int) Math.round(distance / Math.sqrt(2)));
            offsetsX[i] = DIRECTIONS_X[direction] * stepSize;
            offsetsY[i] = DIRECTIONS_Y[direction] * stepSize;
        }
        int[] input = pixels(source), output = new int[input.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x, center = input[index], alpha = center >>> 24;
                if (alpha == 0) continue;
                double base = luma(center);
                double occlusion = 0;
                int sampleCount = 0;
                for (int i = 0; i < tapCount; i++) {
                    int sampleX = x + offsetsX[i], sampleY = y + offsetsY[i];
                    if (sampleX < 0 || sampleX >= width || sampleY < 0 || sampleY >= height) continue;
                    int neighbor = input[sampleY * width + sampleX];
                    double difference = base - luma(neighbor) - bias;
                    occlusion += limit(difference / 64, 0, 1) * (neighbor >>> 24) * INV_BYTE;
                    sampleCount++;
                }
                double ambient = sampleCount == 0 ? 1 : 1 - strength * occlusion / sampleCount;
                output[index] = gray(alpha, ambient * 255);
            }
        }
        return bitmap(output, width, height);
    }

    private static double coveredLuma(int color, double base) {
        return base + ((color >>> 24) * INV_BYTE) * (luma(color) - base);
    }

    private static double coveredChannel(int color, int center, int shift, double alpha) {
        int base = component(center, shift);
        return base + alpha * (component(color, shift) - base);
    }

    private static double luma(int pixel) {
        return .2126 * component(pixel, 16) + .7152 * component(pixel, 8) + .0722 * component(pixel, 0);
    }

    private static int component(int color, int shift) { return (color >>> shift) & 255; }

    private static int gray(int alpha, double value) {
        int channel = byteValue(value);
        return argb(alpha, channel, channel, channel);
    }

    private static int argb(int alpha, int red, int green, int blue) {
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private static int encodeNormal(double value) { return byteValue((value * .5 + .5) * 255); }

    private static int byteValue(double value) { return (int) Math.round(limit(value, 0, 255)); }

    private static int integer(GraphDocument.Step step, int slot, int min, int max) {
        return (int) Math.round(limit(step.safeValue(slot), min, max));
    }

    private static double limit(double value, double min, double max) {
        return Math.max(min, Math.min(max, Double.isNaN(value) ? min : value));
    }
}
