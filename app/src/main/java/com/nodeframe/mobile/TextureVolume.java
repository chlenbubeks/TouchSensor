package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.os.Build;

import java.util.List;

/** Bounded bitmap volume whose Z axis contains the input frames in capture order. */
final class TextureVolume {
    private static final long BYTE_BUDGET = 12L * 1024 * 1024;
    private static final int MAX_SAMPLE_EDGE = 512;

    private TextureVolume() {}

    static int[] sampleSize(int width, int height, int depth) {
        double sizeRatio = Math.min(1d, MAX_SAMPLE_EDGE / (double) Math.max(width, height));
        double byteRatio = Math.sqrt(BYTE_BUDGET / (4d * width * height * depth));
        double ratio = Math.min(sizeRatio, byteRatio);
        return new int[]{Math.max(1, (int) (width * ratio)), Math.max(1, (int) (height * ratio))};
    }

    static Bitmap capture(Bitmap source, int width, int height) {
        Bitmap drawable = source;
        if (Build.VERSION.SDK_INT >= 26 && source.getConfig() == Bitmap.Config.HARDWARE) {
            drawable = source.copy(Bitmap.Config.ARGB_8888, false);
            if (drawable == null) throw new IllegalArgumentException(tr("Could not copy the Texture 3D frame", "Не удалось скопировать кадр Texture 3D"));
        }
        try {
            return TopProgram.canvasFit(drawable, width, height, 0, 1f, 0f, 0f, true);
        } finally {
            if (drawable != null && drawable != source) drawable.recycle();
        }
    }

    static Bitmap project(List<Bitmap> frames, float position, boolean blend, int plane,
                          int width, int height) {
        if (frames.isEmpty()) return TopProgram.blank(width, height);
        Bitmap slice = plane == 0
                ? planarSlice(frames, position, blend)
                : orthogonalSlice(frames, position, blend, plane == 1);
        Bitmap output = Bitmap.createScaledBitmap(slice, width, height, blend);
        if (slice != output && (plane != 0 || !frames.contains(slice))) slice.recycle();
        return output;
    }

    /** Samples the captured volume at the time offset encoded by each pixel's red channel. */
    static Bitmap warpTime(List<Bitmap> frames, Bitmap timeMap, float blackOffset, float whiteOffset,
                           boolean interpolateSlices, int width, int height) {
        if (frames.isEmpty()) return TopProgram.blank(width, height);
        int newest = frames.size() - 1;
        float blackSlice = clampSlice(newest, blackOffset);
        float whiteSlice = clampSlice(newest, whiteOffset);
        if (newest == 0 || timeMap == null || blackSlice == whiteSlice) {
            float position = newest == 0 ? 0f : whiteSlice / newest;
            return project(frames, position, interpolateSlices, 0, width, height);
        }
        int sampleWidth = frames.get(0).getWidth();
        int sampleHeight = frames.get(0).getHeight();
        Bitmap readable = timeMap;
        if (Build.VERSION.SDK_INT >= 26 && timeMap.getConfig() == Bitmap.Config.HARDWARE) {
            readable = timeMap.copy(Bitmap.Config.ARGB_8888, false);
            if (readable == null) throw new IllegalArgumentException(tr("Could not read the time map", "Не удалось прочитать карту времени"));
        }
        Bitmap map = Bitmap.createScaledBitmap(readable, sampleWidth, sampleHeight, true);
        int[] offsets = new int[sampleWidth * sampleHeight];
        try {
            map.getPixels(offsets, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight);
        } finally {
            if (map != readable) map.recycle();
            if (readable != timeMap) readable.recycle();
        }
        int[][] rows = new int[frames.size()][];
        int[] loadedRow = new int[frames.size()];
        java.util.Arrays.fill(loadedRow, -1);
        for (int y = 0; y < sampleHeight; y++) {
            for (int x = 0; x < sampleWidth; x++) {
                int pixel = y * sampleWidth + x;
                float red = ((offsets[pixel] >>> 16) & 255) / 255f;
                float slice = blackSlice + (whiteSlice - blackSlice) * red;
                int lower = interpolateSlices ? (int) slice : Math.round(slice);
                int first = sampleAt(frames, rows, loadedRow, lower, x, y, sampleWidth);
                float fraction = interpolateSlices ? slice - lower : 0f;
                offsets[pixel] = fraction == 0f ? first : interpolate(first,
                        sampleAt(frames, rows, loadedRow, lower + 1, x, y, sampleWidth), fraction);
            }
        }
        Bitmap sampled = Bitmap.createBitmap(offsets, sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888);
        Bitmap output = Bitmap.createScaledBitmap(sampled, width, height, true);
        if (sampled != output) sampled.recycle();
        return output;
    }

    private static float clampSlice(int newest, float offset) {
        return Math.max(0f, Math.min(newest, newest + offset));
    }

    private static int sampleAt(List<Bitmap> frames, int[][] rows, int[] loadedRow, int slice,
                                int x, int y, int width) {
        if (loadedRow[slice] != y) {
            if (rows[slice] == null) rows[slice] = new int[width];
            frames.get(slice).getPixels(rows[slice], 0, width, 0, y, width, 1);
            loadedRow[slice] = y;
        }
        return rows[slice][x];
    }

    private static Bitmap planarSlice(List<Bitmap> frames, float position, boolean blend) {
        float z = position * (frames.size() - 1);
        if (!blend) return frames.get(Math.round(z));
        int lower = (int) z;
        float weight = z - lower;
        Bitmap first = frames.get(lower);
        if (weight == 0f) return first;
        Bitmap second = frames.get(lower + 1);
        Bitmap mixed = TopProgram.blank(first.getWidth(), first.getHeight());
        Canvas canvas = new Canvas(mixed);
        Paint paint = new Paint();
        int foreground = Math.round(weight * 255f);
        paint.setAlpha(255 - foreground);
        canvas.drawBitmap(first, 0, 0, paint);
        paint.setAlpha(foreground);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        canvas.drawBitmap(second, 0, 0, paint);
        return mixed;
    }

    private static Bitmap orthogonalSlice(List<Bitmap> frames, float position, boolean blend,
                                          boolean horizontal) {
        Bitmap shape = frames.get(0);
        int edge = horizontal ? shape.getWidth() : shape.getHeight();
        int fixedSize = horizontal ? shape.getHeight() : shape.getWidth();
        float coordinate = position * (fixedSize - 1);
        int fixed = blend ? (int) coordinate : Math.round(coordinate);
        float weight = blend ? coordinate - fixed : 0;
        int[] pixels = new int[edge * frames.size()];
        int[] second = weight > 0f ? new int[edge] : null;
        for (int row = 0; row < frames.size(); row++) {
            Bitmap frame = frames.get(row);
            int offset = row * edge;
            copyLine(frame, horizontal, fixed, pixels, offset, edge);
            if (second != null) {
                copyLine(frame, horizontal, fixed + 1, second, 0, edge);
                for (int i = 0; i < edge; i++) {
                    pixels[offset + i] = interpolate(pixels[offset + i], second[i], weight);
                }
            }
        }
        return Bitmap.createBitmap(pixels, edge, frames.size(), Bitmap.Config.ARGB_8888);
    }

    private static void copyLine(Bitmap frame, boolean horizontal, int fixed, int[] dest, int offset,
                                 int edge) {
        if (horizontal) frame.getPixels(dest, offset, edge, 0, fixed, edge, 1);
        else frame.getPixels(dest, offset, 1, fixed, 0, 1, edge);
    }

    private static int interpolate(int first, int second, float fraction) {
        float a = (first >>> 24) * (1f - fraction);
        float b = (second >>> 24) * fraction;
        float alpha = a + b;
        int packed = Math.round(alpha) << 24;
        for (int shift = 0; shift < 24; shift += 8) {
            float channel = ((first >>> shift) & 255) * a + ((second >>> shift) & 255) * b;
            packed |= (alpha == 0f ? 0 : Math.round(channel / alpha)) << shift;
        }
        return packed;
    }
}
