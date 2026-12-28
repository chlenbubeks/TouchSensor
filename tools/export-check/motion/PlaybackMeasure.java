package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;

import org.json.JSONObject;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

/** Host only. A synthetic A–B replay followed by a resampling workload. */
public final class PlaybackMeasure {
    static int hash = 1;

    static void loop() throws Exception {
        int w = 360, h = 640, n = 40;
        Timeline t = new Timeline("Test", w, h, 30);
        JSONObject c = t.add("video", "source", "content://probe", 0, 0, n);
        MediaMetadataRetriever.w = w;
        MediaMetadataRetriever.h = h;
        MediaMetadataRetriever.fps = 30;
        MediaMetadataRetriever.frames = n;
        put(c, "sourceFrames", n);
        for (CutStyle s : new CutStyle[] {CutStyle.JOLT, CutStyle.LIGHT, CutStyle.INK}) {
            int start = s == CutStyle.JOLT ? 0 : s == CutStyle.INK ? 4 : 6;
            c.optJSONArray("fx")
                    .put(
                            CutCue.make(
                                    s,
                                    c,
                                    new int[] {start, 10 + start, 20 + start, 30 + start},
                                    8,
                                    CutCue.Shape.HIT));
        }
        Context ctx = new Context();
        EngineOptions.Frames.setCapacity(64L << 20);
        CutLoop range = new CutLoop(0, n);
        int[] pixels = new int[w * h];
        try (var r = new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            for (int k = 0; k < 4; k++) {
                Bitmap.reset();
                long before = System.nanoTime();
                int value = 1;
                for (int i = 0; i < n; i++) {
                    Bitmap b = r.preview(t, i, w, h, range);
                    b.getPixels(pixels, 0, w, 0, 0, w, h);
                    value = value * 31 + Arrays.hashCode(pixels);
                }
                System.out.printf(
                        Locale.US,
                        "loop %d %.2f ms %08x %d allocations%n",
                        k,
                        (System.nanoTime() - before) / 1e6,
                        value,
                        Bitmap.allocCount);
                if (k != 0 && hash != value) throw new AssertionError("replay");
                hash = value;
            }
        }
    }

    static void audio() throws Exception {
        Context ctx = new Context();
        var a = new TimelineAudio(ctx);
        Timeline t = new Timeline("test", 360, 640, 30);
        JSONObject c = t.add("audio", "source", "content://audio", -1, 0, 30 * 16);
        File pcm = a.cacheFile("content://audio");
        if (!pcm.createNewFile()) throw new IOException("Use an empty Java temporary directory");
        byte[] data = new byte[16 * 44100 * 4];
        new Random(42).nextBytes(data);
        try {
            try (var out = new FileOutputStream(pcm)) {
                out.write(data);
            }
            a.load(c, () -> false);
            byte[] block = new byte[4096];
            for (double v : new double[] {.5, 1.25, 2, 3, 4}) {
                ClipSpeed.apply(t, c, v, 0, false);
                long before = System.nanoTime();
                int hh = 1;
                try (var mix = a.new Mixer(t)) {
                    for (long p = 0; p < mix.samples; ) {
                        int size = mix.mix(p, block);
                        for (int j = 0; j < size * 4; j++) hh = hh * 31 + block[j];
                        p += size;
                    }
                }
                System.out.printf(
                        Locale.US,
                        "audio %.2f %.2f ms %08x%n",
                        v,
                        (System.nanoTime() - before) / 1e6,
                        hh);
            }
        } finally {
            Files.deleteIfExists(pcm.toPath());
        }
    }

    public static void main(String[] args) throws Exception {
        loop();
        audio();
    }
}
