package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

/** Cubemap atlas construction and two-dimensional angular projections. */
final class TopProjectionOperators {
    private static final int MAX_EDGE = 4_096;
    private static final int MAX_PIXELS = 8_388_608;
    private static final double FULL_TURN = 2 * Math.PI;

    private TopProjectionOperators() { }

    static Bitmap apply(GraphDocument.Step step, Bitmap[] inputs, int width, int height) {
        return switch (step.type) {
            case TOP_CUBE_MAP -> cubeAtlas(step, inputs, width, height);
            case TOP_PROJECTION -> project(step, inputs[0], width, height, null);
            default -> throw new IllegalArgumentException(step.type.name());
        };
    }

    private static Bitmap cubeAtlas(GraphDocument.Step step, Bitmap[] inputs, int width, int height) {
        int pixels = pixelBudget();
        int maximumFace = Math.min(MAX_EDGE / 3, (int) Math.sqrt(pixels / 6d));
        int requested = Math.round(step.safeValue(0));
        int automatic = Math.min(width / 3, height / 2);
        int size = Math.max(1, Math.min(maximumFace, requested > 0 ? requested : automatic));
        Bitmap atlas = TopProgram.blank(size * 3, size * 2);
        Canvas canvas = new Canvas(atlas);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        Rect crop = new Rect();
        RectF destination = new RectF();
        for (int face = 0; face < inputs.length; face++) {
            Bitmap image = inputs[face];
            if (image == null) continue;
            int edge = Math.min(image.getWidth(), image.getHeight());
            int left = (image.getWidth() - edge) / 2;
            int top = (image.getHeight() - edge) / 2;
            crop.set(left, top, left + edge, top + edge);
            int x = face % 3 * size;
            int y = face / 3 * size;
            destination.set(x, y, x + size, y + size);
            canvas.drawBitmap(image, crop, destination, paint);
        }
        return atlas;
    }

    static Bitmap project(GraphDocument.Step step, Bitmap source, int width, int height, FisheyeMap map) {
        if (source == null) return null;
        double scale = Math.min(1d, Math.min(MAX_EDGE / (double) Math.max(width, height),
                Math.sqrt(pixelBudget() / ((double) width * height))));
        int outputWidth = Math.max(1, (int) Math.floor(width * scale));
        int outputHeight = Math.max(1, (int) Math.floor(height * scale));
        int[] pixels = new int[outputWidth * outputHeight];
        Texture input = new Texture(source);
        double yaw = Math.toRadians(step.safeValue(1) % 360f);
        if (step.safeValue(0) >= .5f) {
            equirectangular(input, pixels, outputWidth, outputHeight, yaw);
        } else {
            double halfFov = Math.toRadians(Math.max(1f, Math.min(360f, step.safeValue(2)))) * .5;
            if (map != null && map.prepare(outputWidth, outputHeight, halfFov)) {
                map.draw(input, pixels, yaw);
            } else {
                fisheye(input, pixels, outputWidth, outputHeight, yaw, halfFov);
            }
        }
        return TopRaster.bitmap(pixels, outputWidth, outputHeight);
    }

    /** A single session-local coordinate map. Symmetry gives four samples per angle pair.
     * Cache angles in double precision so animated yaw still uses the original sampling math. */
    static final class FisheyeMap {
        private int width, height;
        private double halfFov;
        private double[] angles;

        private boolean prepare(int w, int h, double fov) {
            if (angles != null && w == width && h == height && fov == halfFov) return true;
            int columns = (w + 1) / 2, rows = (h + 1) / 2;
            int count = 2 * columns * rows;
            angles = null;
            if (count * 8L > Math.min(10L << 20, Runtime.getRuntime().maxMemory() / 32)) return false;
            double[] table = new double[count];
            double radius = Math.min(w, h) * .5;
            for (int y = 0; y < rows; y++) {
                double py = (h * .5 - y - .5) / radius;
                for (int x = 0; x < columns; x++) {
                    int i = 2 * (y * columns + x);
                    double px = (x + .5 - w * .5) / radius;
                    double distance = Math.sqrt(px * px + py * py);
                    if (distance > 1) {
                        table[i] = Double.NaN;
                        continue;
                    }
                    double angle = distance * fov;
                    double factor = distance == 0 ? fov : Math.sin(angle) / distance;
                    table[i] = Math.atan2(px * factor, Math.cos(angle));
                    table[i + 1] = Math.asin(Math.max(-1, Math.min(1, py * factor)));
                }
            }
            width = w;
            height = h;
            halfFov = fov;
            angles = table;
            return true;
        }

        private void draw(Texture input, int[] pixels, double yaw) {
            int i = 0;
            for (int y = 0; y < (height + 1) / 2; y++) {
                int top = y * width;
                int bottom = (height - 1 - y) * width;
                for (int x = 0; x < (width + 1) / 2; x++, i += 2) {
                    double offset = angles[i];
                    if (Double.isNaN(offset)) continue;
                    double lat = angles[i + 1] / Math.PI;
                    int right = width - 1 - x;
                    double u = .5 + (yaw + offset) / FULL_TURN;
                    double v = .5 + (yaw - offset) / FULL_TURN;
                    pixels[top + x] = input.sphere(u, .5 - lat);
                    if (right != x) pixels[top + right] = input.sphere(v, .5 - lat);
                    if (bottom != top) {
                        pixels[bottom + x] = input.sphere(u, .5 + lat);
                        if (right != x) pixels[bottom + right] = input.sphere(v, .5 + lat);
                    }
                }
            }
        }
    }

    private static void fisheye(Texture input, int[] output, int width, int height, double yaw, double halfFov) {
        double radius = Math.min(width, height) * .5;
        for (int y = 0; y < height; y++) {
            double py = (height * .5 - y - .5) / radius;
            int row = y * width;
            for (int x = 0; x < width; x++) {
                double px = (x + .5 - width * .5) / radius;
                double distance = Math.sqrt(px * px + py * py);
                if (distance > 1) continue;
                double angle = distance * halfFov;
                double factor = distance == 0 ? halfFov : Math.sin(angle) / distance;
                double longitude = yaw + Math.atan2(px * factor, Math.cos(angle));
                double latitude = Math.asin(Math.max(-1, Math.min(1, py * factor)));
                output[row + x] = input.sphere(.5 + longitude / FULL_TURN, .5 - latitude / Math.PI);
            }
        }
    }

    private static void equirectangular(Texture input, int[] output, int width, int height, double yaw) {
        double[] alongX = new double[width];
        double[] alongZ = new double[width];
        for (int x = 0; x < width; x++) {
            double longitude = ((x + .5) / width - .5) * FULL_TURN + yaw;
            alongX[x] = Math.sin(longitude);
            alongZ[x] = Math.cos(longitude);
        }
        for (int y = 0; y < height; y++) {
            double latitude = (.5 - (y + .5) / height) * Math.PI;
            double horizontal = Math.cos(latitude);
            double vertical = Math.sin(latitude);
            int row = y * width;
            for (int x = 0; x < width; x++) {
                output[row + x] = input.cube(horizontal * alongX[x], vertical, horizontal * alongZ[x]);
            }
        }
    }

    private static int pixelBudget() {
        return (int) Math.min(MAX_PIXELS, Math.max(1_048_576, Runtime.getRuntime().maxMemory() / 24));
    }

    private static final class Texture {
        final int[] pixels;
        final int width;
        final int height;
        final int[] faceLeft = new int[3];
        final int[] faceWidth = new int[3];
        final int[] faceTop = new int[2];
        final int[] faceHeight = new int[2];

        Texture(Bitmap bitmap) {
            pixels = TopRaster.pixels(bitmap);
            width = bitmap.getWidth();
            height = bitmap.getHeight();
            split(width, faceLeft, faceWidth);
            split(height, faceTop, faceHeight);
        }

        private static void split(int size, int[] offsets, int[] spans) {
            for (int i = 0; i < offsets.length; i++) {
                offsets[i] = size * i / offsets.length;
                spans[i] = Math.max(1, size * (i + 1) / offsets.length - offsets[i]);
            }
        }

        int sphere(double u, double v) {
            return sample(0, 0, width, height, u - Math.floor(u), v, true);
        }

        int cube(double x, double y, double z) {
            double absX = Math.abs(x);
            double absY = Math.abs(y);
            double absZ = Math.abs(z);
            double u, v;
            int face;
            if (absX >= absY && absX >= absZ) {
                face = x >= 0 ? 0 : 1;
                u = (x >= 0 ? -z : z) / absX;
                v = -y / absX;
            } else if (absY >= absZ) {
                face = y >= 0 ? 2 : 3;
                u = x / absY;
                v = (y >= 0 ? z : -z) / absY;
            } else {
                face = z >= 0 ? 4 : 5;
                u = (z >= 0 ? x : -x) / absZ;
                v = -y / absZ;
            }
            int col = face % 3;
            int row = face / 3;
            return sample(faceLeft[col], faceTop[row], faceWidth[col], faceHeight[row],
                    (u + 1) * .5, (v + 1) * .5, false);
        }

        private int sample(int left, int top, int w, int h, double u, double v, boolean wrapX) {
            double px = u * w - .5;
            double py = v * h - .5;
            int lowX = (int) Math.floor(px);
            int lowY = (int) Math.floor(py);
            float fx = (float) (px - lowX);
            float fy = (float) (py - lowY);
            int x0 = left + xIndex(lowX, w, wrapX);
            int x1 = left + xIndex(lowX + 1, w, wrapX);
            int y0 = (top + Math.max(0, Math.min(h - 1, lowY))) * width;
            int y1 = (top + Math.max(0, Math.min(h - 1, lowY + 1))) * width;
            return TopRaster.mix(TopRaster.mix(pixels[y0 + x0], pixels[y0 + x1], fx),
                    TopRaster.mix(pixels[y1 + x0], pixels[y1 + x1], fx), fy);
        }

        private static int xIndex(int index, int size, boolean wrap) {
            if (wrap && index < 0) return size - 1;
            if (wrap && index >= size) return 0;
            return Math.max(0, Math.min(size - 1, index));
        }
    }
}
