package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/** Source-timing and image operations for Movie File In. */
final class MediaTop {
    private MediaTop() {}

    static final class MovieState {
        private long previousProjectMs = Long.MIN_VALUE;
        private boolean running;
        private boolean sequential;
        private double position;
        private long firstMediaMs;
        private long lastMediaMs;

        double position(GraphDocument.Step step, long projectMs, int durationMs, float sourceFps) {
            double start = step.safeValue(7) >= .5f ? step.safeValue(8) * 1_000d : 0;
            double end = durationMs;
            if (durationMs > 0) {
                start = Math.min(start, durationMs - 1);
                if (step.safeValue(7) >= .5f && step.safeValue(9) > 0) {
                    end = Math.max(start + 1, Math.min(durationMs, step.safeValue(9) * 1_000d));
                }
            }
            double length = end - start;
            firstMediaMs = Math.round(start);
            lastMediaMs = durationMs > 0 ? Math.max(firstMediaMs, (long) Math.ceil(end) - 1) : Long.MAX_VALUE;
            int mode = Math.round(step.safeValue(0));
            double time;
            if (mode == 1) {
                time = sequentialTime(step, projectMs);
            } else if (mode == 2) {
                int unit = Math.round(step.safeValue(4));
                double index = step.safeValue(3);
                time = unit == 0 ? index * 1_000 / sourceFps
                        : unit == 1 ? index * 1_000 : index * Math.max(0, length);
            } else {
                time = projectMs;
            }

            sequential = mode == 1;
            previousProjectMs = projectMs;
            if (durationMs <= 0) {
                return Math.max(0, start + time);
            }
            if (time >= 0 && time < length) {
                return start + time;
            }
            switch (Math.round(step.safeValue(time < 0 ? 10 : 11))) {
                case 0:
                    return time < 0 ? start : Math.max(start, end - 1);
                case 2:
                    double reflected = positiveModulo(time, length * 2);
                    double folded = reflected < length ? reflected : length * 2 - reflected;
                    return start + Math.min(length - 1, folded);
                case 3:
                    return -1;
                default:
                    return start + positiveModulo(time, length);
            }
        }

        long clampToTrim(long milliseconds) {
            return Math.max(firstMediaMs, Math.min(lastMediaMs, milliseconds));
        }

        private double sequentialTime(GraphDocument.Step step, long projectMs) {
            boolean play = step.safeValue(1) >= .5f;
            boolean cue = step.safeValue(5) >= .5f;
            double cuePoint = step.safeValue(6) * 1_000d;
            double speed = step.safeValue(2);
            if (cue) {
                position = cuePoint;
            } else if (!sequential || projectMs < previousProjectMs) {
                position = play ? projectMs * speed : cuePoint;
            } else if (play && running) {
                position += (projectMs - previousProjectMs) * speed;
            }
            running = play && !cue;
            return position;
        }
    }

    private static double positiveModulo(double value, double divisor) {
        double remainder = value % divisor;
        return remainder < 0 ? remainder + divisor : remainder;
    }

    static Bitmap blend(Bitmap first, Bitmap second, double weight) {
        if (first == second || second == null || weight <= 0) {
            return first;
        }
        if (first == null || weight >= 1) {
            return second;
        }
        int width = first.getWidth();
        int height = first.getHeight();
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        RectF bounds = new RectF(0, 0, width, height);
        canvas.drawBitmap(first, null, bounds, paint);
        paint.setAlpha((int) Math.round(weight * 255));
        canvas.drawBitmap(second, null, bounds, paint);
        return output;
    }

    static Bitmap bottomHalfAlpha(Bitmap source) {
        int width = source.getWidth();
        int height = source.getHeight() / 2;
        if (height == 0) {
            return source;
        }
        int[] rgba = new int[width * height];
        int[] alpha = new int[width];
        source.getPixels(rgba, 0, width, 0, 0, width, height);
        for (int y = 0; y < height; y++) {
            source.getPixels(alpha, 0, width, 0, source.getHeight() - height + y, width, 1);
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                int opacity = (alpha[x] >>> 16) & 255;
                rgba[index] = rgba[index] & 0x00ff_ffff | opacity << 24;
            }
        }
        return Bitmap.createBitmap(rgba, width, height, Bitmap.Config.ARGB_8888);
    }
}
