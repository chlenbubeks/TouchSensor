package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.*;

import org.json.JSONObject;

import java.io.*;

/** Stereo fourth-order Butterworth band isolation with an independent attack/release envelope. */
final class AudioBand {
    final float low, high, attack, release;
    final String key;

    AudioBand(JSONObject settings) {
        this(
                f(settings, "low", 45),
                f(settings, "high", 85),
                f(settings, "attack", 15),
                f(settings, "release", 140));
    }

    AudioBand(GraphDocument.Step step) {
        this(step.value(0), step.value(1), step.value(2), step.value(3));
    }

    AudioBand(float lo, float hi, float rise, float fall) {
        low = Math.max(10, Math.min(19990, lo));
        high = Math.max(low + 1, Math.min(20000, hi));
        attack = Math.max(0, Math.min(3000, rise));
        release = Math.max(0, Math.min(5000, fall));
        key = low + "-" + high + "-" + attack + "-" + release;
    }

    static final class Biquad {
        double a1, a2, b0, b1, b2, v1, v2;

        Biquad(double hz, double rate, double q, boolean hp) {
            double w = Math.PI * 2 * Math.min(hz, .48 * rate) / rate;
            double c = Math.cos(w), a = Math.sin(w) / (2 * q), k = 1 / (1 + a);
            b0 = (hp ? 1 + c : 1 - c) * .5 * k;
            b1 = hp ? -2 * b0 : 2 * b0;
            b2 = b0;
            a1 = -2 * c * k;
            a2 = (1 - a) * k;
        }

        double sample(double v) {
            double out = v * b0 + v1;
            v1 = b1 * v - a1 * out + v2;
            v2 = b2 * v - a2 * out;
            return out;
        }
    }

    Biquad[] filters(int rate) {
        return new Biquad[] {
            new Biquad(low, rate, .5411961, true),
            new Biquad(low, rate, 1.30656296, true),
            new Biquad(high, rate, .5411961, false),
            new Biquad(high, rate, 1.30656296, false)
        };
    }

    static float coefficient(double ms, double duration) {
        return ms <= 0 ? 1 : (float) -Math.expm1(-duration / ms);
    }

    /** The 100 Hz envelope clock is independent of MediaCodec and microphone buffer sizes. */
    final class Detector {
        final Biquad[] left, right;
        final int rate;
        private int phase, samples;
        private double power;
        float level;

        Detector(int rate, boolean mono) {
            this.rate = rate;
            left = filters(rate);
            right = mono ? null : filters(rate);
        }

        boolean feed(double a, double b) {
            for (Biquad f : left) a = f.sample(a);
            if (right == null) power += a * a;
            else {
                for (Biquad f : right) b = f.sample(b);
                power += (a * a + b * b) * .5;
            }
            samples++;
            phase += 100;
            if (phase < rate) return false;
            phase -= rate;
            flush();
            return true;
        }

        void flush() {
            if (samples == 0) return;
            float amplitude = (float) Math.sqrt(power / samples);
            level +=
                    (amplitude - level)
                            * coefficient(
                                    amplitude > level ? attack : release, samples * 1000. / rate);
            samples = 0;
            power = 0;
        }
    }

    float[] analyze(File file, int count) throws IOException {
        float[] out = new float[(count - 1) / STEP + 1];
        Detector detector = new Detector(RATE, false);
        byte[] buf = new byte[STEP * STRIDE];
        try (DataInputStream in =
                new DataInputStream(new BufferedInputStream(new FileInputStream(file), 65536))) {
            for (int i = 0; i < out.length; i++) {
                if ((i & 127) == 0 && Thread.currentThread().isInterrupted())
                    throw new InterruptedIOException();
                int n = Math.min(count - STEP * i, STEP);
                in.readFully(buf, 0, STRIDE * n);
                for (int k = 0; k < n * STRIDE; k += STRIDE) {
                    double a = ((buf[k] & 255) | (buf[k + 1] << 8)) / 32768.;
                    double b = ((buf[k + 2] & 255) | (buf[k + 3] << 8)) / 32768.;
                    detector.feed(a, b);
                }
                detector.flush();
                out[i] = detector.level;
            }
        }
        return out;
    }
}
