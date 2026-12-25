package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;

import android.media.AudioFormat;

import java.nio.*;
import java.util.Arrays;

public final class BandCheck {
    static final short amplitude = 26000;

    static short sample(int i, int rate) {
        return i >= rate
                ? 0
                : (short) Math.round(Math.sin(2 * Math.PI * 62 * i / rate) * amplitude);
    }

    static void blocks(int rate) {
        var node = new GraphDocument().add(GraphDocument.Type.AUDIO_BAND, 0, 0);
        node.setValue(2, 30);
        node.setValue(3, 5000);
        var slow = new GraphDocument.Step(node);
        node.setValue(3, 30);
        var fast = new GraphDocument.Step(node);
        BandWindow.Microphone mic = new BandWindow.Microphone(rate);
        BandWindow last = null;
        float start = 0;
        short[] work = new short[1024];
        AudioBand d = new AudioBand(slow);
        var continuous = d.new Detector(rate, false);
        for (int chunk = 0; chunk < 13; chunk++) {
            int base = chunk * rate / 2;
            BandWindow w = new BandWindow(rate, chunk * 500000L, rate / 2);
            w.continueFrom(last);
            mic.level(slow);
            mic.level(fast);
            for (int i = 0; i < w.frames; i += work.length) {
                int n = Math.min(work.length, w.frames - i);
                for (int j = 0; j < n; j++) {
                    short raw = sample(base + i + j, rate);
                    work[j] = raw;
                    float a = raw / 32768f;
                    w.stereo[(i + j) * 2] = a;
                    w.stereo[(i + j) * 2 + 1] = -a;
                    continuous.feed(a, -a);
                }
                mic.accept(work, n);
            }
            float tail = w.value(slow, (chunk + 1) * 500000L);
            float quick = w.value(fast, (chunk + 1) * 500000L);
            ok(
                    Math.abs(tail - continuous.level) < 1.e-6
                            && Math.abs(tail - mic.level(slow)) < 1.e-6,
                    "continuous audio " + rate + " " + chunk);
            ok(Math.abs(quick - mic.level(fast)) < 1.e-6, "independent envelopes");
            if (chunk == 1) start = tail;
            if (chunk > 2) ok(quick < .001 && tail > .15, "separate release " + chunk);
            if (chunk == 11) ok(Math.abs(tail / start - Math.exp(-1)) < .015, "5 s amplitude");
            last = w;
        }
        var seek = new BandWindow(rate, 0, rate / 2);
        seek.continueFrom(last);
        ok(seek.value(slow, 100000) == 0, "rewind resets state");
    }

    static void stereo() {
        for (int channels : new int[] {1, 2})
            for (int enc : new int[] {2, 3, 4, 21, 22}) {
                ByteBuffer input =
                        ByteBuffer.allocate(4096 * channels * 4).order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0; i < 4096; i++) {
                    for (int ch = 0; ch < channels; ch++) {
                        int x = (ch == 0 ? 1 : -1) * sample(i, 44100);
                        switch (enc) {
                            case AudioFormat.ENCODING_PCM_8BIT ->
                                    input.put((byte) ((x >> 8) + 128));
                            case AudioFormat.ENCODING_PCM_FLOAT -> input.putFloat(x / 32768f);
                            case AudioFormat.ENCODING_PCM_24BIT_PACKED ->
                                    input.put((byte) 0).putShort((short) x);
                            case AudioFormat.ENCODING_PCM_32BIT -> input.putInt(x << 16);
                            default -> input.putShort((short) x);
                        }
                    }
                }
                input.flip();
                float[] levels = BandWindow.meter(input, channels, enc, 44100, 4096);
                ok(
                        !input.hasRemaining()
                                && levels[0] > .54
                                && levels[2] > .77
                                && levels[3] > .5
                                && levels[5] < .02,
                        "stereo energy " + enc + Arrays.toString(levels));
            }
    }

    public static void main(String[] args) {
        for (int rate : new int[] {16000, 22050, 44100, 48000, 96000}) blocks(rate);
        stereo();
        System.out.println(
                "PASS bands · 5 sample rates, 5 PCM layouts, 1024-sample vs 500 ms chunks, 30 ms"
                    + " and 5 s release, inverted stereo, seek");
    }
}
