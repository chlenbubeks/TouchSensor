package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/** Pixel encodings for numeric channels and spatial frequencies. */
final class TopSignalTexture {
    private TopSignalTexture() { }

    static Bitmap channels(float[] values, GraphDocument.Step step, int width, int height) {
        if (values == null || values.length == 0) return null;
        float low = step.safeValue(1);
        double range = (double) step.safeValue(2) - low;
        int format = Math.round(step.safeValue(0));
        if (format == 0) {
            int[] colors = new int[values.length];
            for (int index = 0; index < colors.length; index++) {
                colors[index] = gray(level(values[index], low, range));
            }
            return Bitmap.createBitmap(colors, values.length, 1, Bitmap.Config.ARGB_8888);
        }
        if (format >= 2) {
            int components = format == 2 ? 3 : 4;
            int[] colors = new int[(values.length + components - 1) / components];
            for (int index = 0; index < colors.length; index++) {
                int start = index * components;
                int red = byteValue(values, start, low, range, 0);
                int green = byteValue(values, start + 1, low, range, 0);
                int blue = byteValue(values, start + 2, low, range, 0);
                int alpha = components == 4 ? byteValue(values, start + 3, low, range, 255) : 255;
                colors[index] = alpha << 24 | red << 16 | green << 8 | blue;
            }
            return Bitmap.createBitmap(colors, colors.length, 1, Bitmap.Config.ARGB_8888);
        }
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        result.eraseColor(0xff000000);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint();
        paint.setColor(0xffffffff);
        for (int index = 0; index < values.length; index++) {
            float left = index * (float) width / values.length;
            float right = (index + 1) * (float) width / values.length;
            float gap = Math.min(2, (right - left) * .1f);
            float top = (float) (height * (1 - level(values[index], low, range)));
            canvas.drawRect(left + gap, top, right - gap, height, paint);
        }
        return result;
    }

    static Bitmap spectrum(Bitmap source, GraphDocument.Step step) {
        if (source == null) return null;
        int requested = Math.round(step.safeValue(0));
        int size = requested < 48 ? 32 : requested < 96 ? 64 : requested < 192 ? 128 : 256;
        Bitmap scaled = Bitmap.createScaledBitmap(source, size, size, true);
        int[] pixels = new int[size * size];
        scaled.getPixels(pixels, 0, size, 0, 0, size, size);
        if (scaled != source) scaled.recycle();
        double[] real = new double[pixels.length];
        double[] imaginary = new double[pixels.length];
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            double luma = .2126 * (pixel >> 16 & 255) + .7152 * (pixel >> 8 & 255) + .0722 * (pixel & 255);
            real[index] = luma * (pixel >>> 24) / (255.0 * 255.0);
        }
        for (int index = 0; index < size; index++) {
            fft(real, imaginary, index * size, 1, size);
        }
        for (int index = 0; index < size; index++) {
            fft(real, imaginary, index, size, size);
        }
        double gain = Math.max(0, Math.min(1024, step.safeValue(1)));
        double scale = 32 * gain / pixels.length;
        for (int y = 0; y < size; y++) {
            int row = (y ^ (size >> 1)) * size;
            for (int x = 0; x < size; x++) {
                int index = row + (x ^ (size >> 1));
                double magnitude = Math.hypot(real[index], imaginary[index]) * scale;
                pixels[y * size + x] = gray(Math.log1p(magnitude) / Math.log(33));
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }

    private static void fft(double[] real, double[] imaginary, int start, int stride, int size) {
        int bits = Integer.numberOfTrailingZeros(size);
        for (int index = 0; index < size; index++) {
            int reversed = Integer.reverse(index) >>> (32 - bits);
            if (index >= reversed) continue;
            int first = start + index * stride;
            int second = start + reversed * stride;
            double x = real[first];
            double y = imaginary[first];
            real[first] = real[second];
            imaginary[first] = imaginary[second];
            real[second] = x;
            imaginary[second] = y;
        }
        for (int length = 2; length <= size; length *= 2) {
            int half = length / 2;
            for (int offset = 0; offset < half; offset++) {
                double angle = -2 * Math.PI * offset / length;
                double cos = Math.cos(angle);
                double sin = Math.sin(angle);
                for (int index = offset; index < size; index += length) {
                    int first = start + index * stride;
                    int second = first + half * stride;
                    double x = real[second] * cos - imaginary[second] * sin;
                    double y = real[second] * sin + imaginary[second] * cos;
                    real[second] = real[first] - x;
                    imaginary[second] = imaginary[first] - y;
                    real[first] += x;
                    imaginary[first] += y;
                }
            }
        }
    }

    private static int byteValue(float[] values, int index, float low, double range, int fallback) {
        return index < values.length ? (int) Math.round(level(values[index], low, range) * 255) : fallback;
    }

    private static double level(float value, float low, double range) {
        return range == 0 || !Float.isFinite(value) ? 0 : Math.max(0, Math.min(1, (value - low) / range));
    }

    private static int gray(double value) {
        return 0xff000000 | (int) Math.round(Math.max(0, Math.min(1, value)) * 255) * 0x010101;
    }
}
