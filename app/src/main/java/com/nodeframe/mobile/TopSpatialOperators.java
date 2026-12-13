package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/** Pixel and layout operations for multi-input TOPs. */
final class TopSpatialOperators {
    private static final float BYTE = 1f / 255f;

    private TopSpatialOperators() { }

    static Bitmap apply(GraphDocument.Step step, Bitmap[] sources, int width, int height) {
        return switch (step.type) {
            case TOP_OVER -> composite(step, sources, 0);
            case TOP_ADD -> composite(step, sources, 1);
            case TOP_MULTIPLY -> composite(step, sources, 2);
            case TOP_SCREEN -> composite(step, sources, 3);
            case TOP_DIFFERENCE -> composite(step, sources, 4);
            case TOP_SUBTRACT -> composite(step, sources, 5);
            case TOP_LAYER_MIX -> layerMix(step, sources);
            case TOP_LAYOUT -> layout(step, sources, width, height);
            case TOP_REMAP -> remap(step, sources);
            default -> throw new IllegalArgumentException(step.type.name());
        };
    }

    private static Bitmap composite(GraphDocument.Step step, Bitmap[] sources, int operation) {
        Bitmap foreground = sources[0];
        Bitmap background = sources[1];
        if (foreground == null) return background;
        if (background == null) return foreground;
        int width = foreground.getWidth();
        int height = foreground.getHeight();
        float amount = unit(step.safeValue(0));
        if (operation == 0 && amount == 1f && !foreground.hasAlpha()) return foreground;
        Bitmap backdrop = backdrop(step, background, width, height);
        if (amount == 0f) return backdrop;
        int[] colors = TopRaster.pixels(foreground);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            backdrop.getPixels(row, 0, width, 0, y, width, 1);
            int offset = y * width;
            for (int x = 0; x < width; x++) {
                colors[offset + x] = CompositePixels.apply(colors[offset + x], row[x], amount, operation, true);
            }
        }
        return TopRaster.bitmap(colors, width, height);
    }

    static Bitmap backdrop(GraphDocument.Step step, Bitmap background, int width, int height) {
        int mode = step.valueCount() > 1 ? integer(step, 1, 0, 2) : 0;
        boolean filter = step.valueCount() < 3 || step.safeValue(2) >= .5f;
        return fit(background, width, height, mode, filter);
    }

    private static Bitmap layerMix(GraphDocument.Step step, Bitmap[] sources) {
        Bitmap fixed = first(sources);
        if (fixed == null) return null;
        int width = fixed.getWidth();
        int height = fixed.getHeight();
        Bitmap result = TopProgram.blank(width, height);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int port = sources.length - 1; port >= 0; port--) {
            if (sources[port] == null) continue;
            int alpha = Math.round(unit(step.safeValue(port)) * 255f);
            if (alpha == 0) continue;
            paint.setAlpha(alpha);
            drawCell(canvas, sources[port], 0, 0, width, height, 0, paint);
        }
        return result;
    }

    private static Bitmap layout(GraphDocument.Step step, Bitmap[] sources, int width, int height) {
        int columns = Math.min(width, integer(step, 0, 1, sources.length));
        int rows = (sources.length + columns - 1) / columns;
        int maxHorizontalGap = columns == 1 ? Integer.MAX_VALUE : (width - columns) / (columns - 1);
        int maxVerticalGap = rows == 1 ? Integer.MAX_VALUE : Math.max(0, (height - rows) / (rows - 1));
        int gap = integer(step, 1, 0, Math.min(maxHorizontalGap, maxVerticalGap));
        int mode = integer(step, 2, 0, 2);
        int usableWidth = width - (columns - 1) * gap;
        int usableHeight = height - (rows - 1) * gap;
        Bitmap result = TopProgram.blank(width, height);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int port = 0; port < sources.length; port++) {
            Bitmap image = sources[port];
            if (image == null) continue;
            int c = port % columns;
            int r = port / columns;
            int left = c * usableWidth / columns + c * gap;
            int right = (c + 1) * usableWidth / columns + c * gap;
            int top = r * usableHeight / rows + r * gap;
            int bottom = (r + 1) * usableHeight / rows + r * gap;
            if (left < right && top < bottom) drawCell(canvas, image, left, top, right, bottom, mode, paint);
        }
        return result;
    }

    private static Bitmap remap(GraphDocument.Step step, Bitmap[] sources) {
        Bitmap texture = sources[0];
        Bitmap map = sources[1];
        float strength = Math.max(-16f, Math.min(16f, step.safeValue(0)));
        if (texture == null || map == null || strength == 0f) return texture;
        int mode = switch (integer(step, 1, 0, 3)) {
            case 1 -> 1; // Repeat
            case 2 -> 3; // Mirror
            case 3 -> 2; // Transparent
            default -> 0; // Hold
        };
        boolean filter = step.valueCount() < 3 || step.safeValue(2) >= .5f;
        int width = texture.getWidth();
        int height = texture.getHeight();
        int mapWidth = map.getWidth();
        int mapHeight = map.getHeight();
        int[] texels = TopRaster.pixels(texture);
        int[] mapping = map == texture ? texels : TopRaster.pixels(map);
        int[] colors = new int[texels.length];
        for (int y = 0; y < height; y++) {
            float v = (y + .5f) / height;
            for (int x = 0; x < width; x++) {
                float u = (x + .5f) / width;
                int i = y * width + x;
                int sample = mapWidth == width && mapHeight == height ? mapping[i]
                        : TopRaster.sample(mapping, mapWidth, mapHeight, u, v, 0, true);
                float amount = (sample >>> 24) * BYTE * strength;
                if (amount == 0f) {
                    colors[i] = texels[i];
                    continue;
                }
                float targetU = ((sample >>> 16) & 255) * BYTE;
                float targetV = ((sample >>> 8) & 255) * BYTE;
                colors[i] = TopRaster.sample(texels, width, height,
                        u + (targetU - u) * amount, v + (targetV - v) * amount, mode, filter);
            }
        }
        return TopRaster.bitmap(colors, width, height);
    }

    private static Bitmap fit(Bitmap bitmap, int width, int height, int mode, boolean filter) {
        if (bitmap.getWidth() == width && bitmap.getHeight() == height) return bitmap;
        return TopProgram.canvasFit(bitmap, width, height, mode, 1f, 0f, 0f, filter);
    }

    private static void drawCell(Canvas canvas, Bitmap image, int left, int top, int right, int bottom,
                                 int mode, Paint paint) {
        float width = right - left;
        float height = bottom - top;
        RectF destination = new RectF(left, top, right, bottom);
        if (mode < 2) {
            float sx = width / image.getWidth();
            float sy = height / image.getHeight();
            float scale = mode == 0 ? Math.min(sx, sy) : Math.max(sx, sy);
            float dx = (width - image.getWidth() * scale) * .5f;
            float dy = (height - image.getHeight() * scale) * .5f;
            destination.inset(dx, dy);
        }
        int save = canvas.save();
        canvas.clipRect(left, top, right, bottom);
        canvas.drawBitmap(image, null, destination, paint);
        canvas.restoreToCount(save);
    }

    private static Bitmap first(Bitmap[] sources) {
        for (Bitmap image : sources) {
            if (image != null) return image;
        }
        return null;
    }

    private static int integer(GraphDocument.Step step, int slot, int min, int max) {
        return Math.max(min, Math.min(max, Math.round(step.safeValue(slot))));
    }

    private static float unit(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
