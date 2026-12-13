package com.nodeframe.mobile;

/** Transport-driven signals. Seeking never requires replaying earlier beats. */
final class Rhythm {
    static final int FIRST_STEP = 8;
    static final int STEPS = 16;
    private static final float[] ACCENTS = {1, 0, .35f, 0, .75f, 0, .25f, .5f,
            1, 0, .4f, 0, .7f, .25f, 0, .6f};

    private Rhythm() { }

    static float preset(int which, int step) {
        return switch (which) {
            case 1 -> step % 4 == 0 ? 1f : 0f;
            case 2 -> step / 15f;
            case 3 -> 0f;
            default -> ACCENTS[step];
        };
    }

    private static double bound(double x, double lo, double hi) {
        return Double.isFinite(x) ? Math.min(hi, Math.max(lo, x)) : lo;
    }

    private static double fraction(double x) { return x - Math.floor(x); }

    private static double snap(double x) {
        double nearest = Math.rint(x);
        return Math.abs(x - nearest) <= 1e-8 ? nearest : x;
    }

    static float[] beat(GraphDocument.Step step, double seconds) {
        double bpm = bound(step.value(0), 0, 10000);
        double beats = snap(seconds * bpm / 60d + bound(step.value(2), -1e8, 1e8));
        double periods = snap(beats / bound(step.value(1), .001, 1e6));
        double phase = fraction(periods);
        double bar = fraction(snap(beats / bound(Math.round(step.value(5)), 1, 1024)));
        return new float[]{(float) beats, (float) phase, phase < bound(step.value(3), 0, 1) ? 1f : 0f,
                (float) Math.floor(periods), (float) bar,
                (float) Math.pow(1 - phase, bound(step.value(4), .01, 100))};
    }

    private static int index(int i, int length, int direction) {
        if (direction == 1) return length - 1 - i;
        if (i < length) return i;
        return 2 * length - 2 - i;
    }

    static float[] sequencer(GraphDocument.Step step, float[] input, double seconds) {
        int length = (int) bound(Math.round(step.value(0)), 1, STEPS);
        int direction = Math.round(step.value(3));
        int period = direction == 2 && length > 1 ? 2 * length - 2 : length;
        double beats = input == null || input.length == 0 ? seconds * bound(step.value(2), 0, 10000) / 60d
                : bound(input[0], -1e9, 1e9);
        double position = snap(beats * bound(step.value(1), .001, 1024) + bound(step.value(6), -1e8, 1e8));
        // Swing delays every other start while keeping the duration of a pair unchanged.
        double pair = 2 * Math.floor(position * .5);
        double part = position - pair;
        double split = 1 + bound(step.value(7), -.95, .95);
        position = snap(pair + (part < split ? part / split : 1 + (part - split) / (2 - split)));
        double phase = fraction(position);
        int tick = (int) Math.floorMod((long) Math.floor(position), (long) period);
        int current = index(tick, length, direction);
        int next = index((tick + 1) % period, length, direction);
        float raw = step.value(FIRST_STEP + current);
        double end = step.value(FIRST_STEP + next);
        double value = switch (Math.round(step.value(4))) {
            case 1 -> raw + (end - raw) * phase;
            case 2 -> raw + (end - raw) * phase * phase * (3 - 2 * phase);
            case 3 -> raw * (1 - phase) * (1 - phase);
            default -> raw;
        };
        boolean gate = raw != 0 && phase < bound(step.value(5), 0, 1);
        return new float[]{(float) value, current, (float) phase, gate ? 1f : 0f, raw,
                (float) ((tick + phase) / period)};
    }

    /** A local tap series, independent of transport play/pause and project history. */
    static final class Taps {
        private final long[] times = new long[8];
        private int size;

        float tap(long atMs) {
            if (size > 0) {
                long delta = atMs - times[size - 1];
                if (delta > 3000 || delta < 0) size = 0;
                else if (delta < 100) return 0;
            }
            if (size == times.length) {
                System.arraycopy(times, 1, times, 0, --size);
            }
            times[size++] = atMs;
            if (size < 2) return 0;
            return Math.round(600000d * (size - 1) / (atMs - times[0])) / 10f;
        }
    }
}
