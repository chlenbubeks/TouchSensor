package com.nodeframe.mobile;

import android.media.AudioFormat;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Android PCM fallback. Keep phase across arbitrary MediaCodec output blocks.
 * Timeline positions count sample frames, each holding two little-endian shorts. */
final class StereoPcm {
    private static final int RATE = TimelineAudio.RATE;
    private final OutputStream output;
    private long next, frames;
    private float previousLeft, previousRight;
    private int sampleRate;

    StereoPcm(OutputStream output) { this.output = output; }

    void accept(ByteBuffer source, int rate, int channels, int encoding) throws IOException {
        if (channels <= 0 || channels > 32 || rate < 1000 || rate > 768000)
            throw new IOException("Invalid PCM layout");
        if (rate != sampleRate && sampleRate != 0) finish();
        sampleRate = rate;
        int size = byteWidth(encoding);
        if (size == 0) throw new IOException("Unsupported PCM encoding");
        float[] pair = new float[2];
        source.order(ByteOrder.LITTLE_ENDIAN);
        while (source.remaining() >= channels * size) {
            readPair(source, encoding, channels, pair);
            float left = pair[0], right = pair[1];
            long now = frames++ * RATE;
            if (rate == RATE) {
                write(left, right);
                next += rate;
            } else while (next <= now) {
                float t = 1f - (now - next) / (float) RATE;
                write(previousLeft + (left - previousLeft) * t, previousRight + (right - previousRight) * t);
                next += rate;
            }
            previousLeft = left;
            previousRight = right;
        }
        if (source.hasRemaining()) throw new IOException("Incomplete PCM frame");
    }

    static int byteWidth(int encoding) {
        return switch (encoding) {
            case AudioFormat.ENCODING_PCM_8BIT -> 1;
            case AudioFormat.ENCODING_DEFAULT, AudioFormat.ENCODING_PCM_16BIT -> 2;
            case AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3;
            case AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4;
            default -> 0;
        };
    }

    /** Use the same stereo downmix for both file metering and audio playback. */
    static void readPair(ByteBuffer source, int encoding, int channels, float[] out) {
        float left = read(source, encoding);
        float right = channels > 1 ? read(source, encoding) : left;
        if (channels > 2) {
            float center = read(source, encoding) * .70710678f;
            left += center;
            right += center;
            // Preserve the front pair. For Android 5.1 and 7.1 the next
            // channel is LFE, then surround pairs in ascending mask order.
            for (int i = 3; i < channels; i++) {
                float surround = read(source, encoding);
                if (i == 3) {
                    left += surround * .5f;
                    right += surround * .5f;
                } else if ((i & 1) == 0) left += surround * .70710678f;
                else right += surround * .70710678f;
            }
            float divisor = 1.70710678f + (channels >= 4 ? .5f : 0) +
                    Math.max(0, (channels - 3) / 2) * .70710678f;
            left /= divisor;
            right /= divisor;
        }
        out[0] = left;
        out[1] = right;
    }

    private static float read(ByteBuffer data, int encoding) {
        return switch (encoding) {
            case AudioFormat.ENCODING_PCM_8BIT -> ((data.get() & 255) - 128) * 256f;
            case AudioFormat.ENCODING_PCM_FLOAT -> {
                float f = data.getFloat();
                yield Float.isFinite(f) ? f * 32768f : 0;
            }
            case AudioFormat.ENCODING_PCM_24BIT_PACKED ->
                    ((data.get() & 255) | (data.get() & 255) << 8 | data.get() << 16) / 256f;
            case AudioFormat.ENCODING_PCM_32BIT -> data.getInt() / 65536f;
            default -> data.getShort();
        };
    }

    private void write(float l, float r) throws IOException {
        int left = Math.round(Math.max(-32768, Math.min(32767, l)));
        int right = Math.round(Math.max(-32768, Math.min(32767, r)));
        output.write(left);
        output.write(left >>> 8);
        output.write(right);
        output.write(right >>> 8);
    }

    void finish() throws IOException {
        while (sampleRate > 0 && next < frames * RATE - sampleRate / 2L) {
            write(previousLeft, previousRight);
            next += sampleRate;
        }
        frames = next = 0;
        previousLeft = previousRight = 0;
        sampleRate = 0;
    }
}
