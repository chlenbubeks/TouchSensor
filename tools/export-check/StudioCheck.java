package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.*;

import android.content.Context;

import org.json.*;

import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.*;

public final class StudioCheck {
    static void ok(boolean test, String msg) {
        if (!test) throw new AssertionError(msg);
    }

    static void close(double a, double b, double error) {
        ok(Math.abs(a - b) <= error, a + " vs " + b);
    }

    static void time() {
        for (int fps : new int[] {24, 30, 60, 120})
            for (boolean reversed : new boolean[] {true, false}) {
                Timeline t = new Timeline("Studio", 640, 480, fps);
                JSONObject c = t.add("video", "src", "content://v", 0, 5, 120);
                put(c, "reverse", reversed);
                Retime.create(c);
                for (int j = 0; j < 120; j++)
                    ok(source(c, j + 5) == (reversed ? 119 - j : j), "unity " + j);
                EditLab.setPreset(c, new float[] {.5f, .5f});
                ok(Retime.of(c).duration(c) == 240, "half length");
                t.resizeRight(c, 240);
                for (int j = 0; j < 240; j++)
                    ok(source(c, j + 5) == (reversed ? 119 - j / 2 : j / 2), "half " + j);
                Retime.reverse(c);
                ok(source(c, 5) == (reversed ? 0 : 119), "direction");
                EditLab.setPreset(c, new float[] {.3f, .9f, .1f, .65f});
                int[] frames = new int[240];
                for (int i = 0; i < 240; i++) {
                    frames[i] = source(c, i + 5);
                    close(Retime.of(c).offset(c, Retime.of(c).boundary(c, i)), i, 1e-6);
                }
                JSONObject r = t.split(c, 66), s = t.split(r, 150);
                for (int i = 0; i < 240; i++)
                    ok(
                            frames[i] == source(i + 5 < 66 ? c : i + 5 < 150 ? r : s, i + 5),
                            "split " + i);
                trim(s, 155, 203);
                for (int i = 155; i < 203; i++) ok(frames[i - 5] == source(s, i), "trim");
                new Timeline(t.data.toString());
            }
        Timeline grid = new Timeline("Grid", 640, 360, 30);
        BeatGrid.Tap tap = new BeatGrid.Tap();
        tap.pulse(140);
        tap.pulse(640);
        close(tap.pulse(1140), 120, .001);
        BeatGrid.set(grid, 5, 120);
        BeatGrid.set(grid, 49, 60);
        BeatGrid g = new BeatGrid(grid);
        ok(g.nearest(13) == 20 && g.nearest(46) == 49 && g.nearest(65) == 79, "tempo boundary");
        put(child(grid.data, "beatGrid"), "sub", 2);
        List<Integer> ticks = new ArrayList<>();
        new BeatGrid(grid).visit(0, 82, 1, (k, n) -> ticks.add(k));
        ok(ticks.toString().equals("[5, 13, 20, 28, 35, 43, 49, 64, 79]"), ticks.toString());
        JSONObject c = grid.add("solid", "A", "", 0, 8, 200),
                d = grid.add("solid", "B", "", 1, 0, 100);
        put(c, "timeOffset", 4);
        ok(BeatGrid.snapKey(grid, c, 16) == 16, "trimmed key");
        JSONObject fx = TimelineGraph.make(GraphDocument.Type.BLUR, false);
        list(c, "fx").put(fx);
        JSONObject copy = LinkedEffects.attach(c, fx, d);
        put(copy, "mix", .23);
        put(fx, "mix", .9);
        put(fx, "abc.2", 7);
        LinkedEffects.sync(grid, c, fx);
        close(copy.optDouble("mix"), .23, .001);
        ok(copy.optInt("abc.2") == 7 && LinkedEffects.count(grid, copy) == 2, "linked");
        LinkedEffects.unlink(copy);
        put(fx, "abc.2", 8);
        LinkedEffects.sync(grid, c, fx);
        ok(copy.optInt("abc.2") == 7, "independent");
        new Timeline(grid.data.toString());
        System.out.println(
                "PASS Speed integration · 4 frame rates, both directions, split and trim, tempo"
                    + " sections, tap, linked mix and detach");
    }

    static byte[] sine(double hz, int volume) {
        ByteBuffer bytes = ByteBuffer.allocate(44100 * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 44100; i++) {
            short v = (short) Math.round(Math.sin(i * hz * Math.PI * 2 / 44100) * volume);
            bytes.putShort(v);
            bytes.putShort((short) -v);
        }
        return bytes.array();
    }

    static void audio() throws Exception {
        TimelineAudio a = new TimelineAudio(new Context());
        Timeline t = new Timeline("Mix", 1080, 1080, 30);
        JSONObject c = t.add("audio", "music", "content://local/" + UUID.randomUUID(), -1, 0, 30);
        File file = a.cacheFile(c.optString("uri"));
        File talk = null;
        try {
            byte[] low = sine(62, 12000);
            Files.write(file.toPath(), low);
            a.load(c, () -> false);
            put(
                    child(t.data, "frequencyBands"),
                    "3",
                    obj("low", 45, "high", 85, "attack", 10, "release", 75));
            put(child(t.data, "frequencyBands"), "4", obj("low", 6000, "high", 10000));
            float[] level = a.bands(t, 14);
            ok(level[3] > .53 && level[4] < .015, Arrays.toString(level));
            Retime.create(c);
            for (boolean reverse : new boolean[] {false, true}) {
                if (reverse) Retime.reverse(c);
                try (TimelineAudio.Mixer mix = a.new Mixer(t)) {
                    byte[] output = new byte[4000 * 4];
                    mix.mix(9321, output);
                    for (int i = 0; i < 4000; i++)
                        for (int j = 0; j < 4; j++)
                            ok(
                                    output[i * 4 + j]
                                            == low[4 * (reverse ? 44100 - 9322 - i : 9321 + i) + j],
                                    "retimed unity");
                }
            }
            Retime.reverse(c);
            EditLab.setPreset(c, new float[] {.5f, .5f});
            t.resizeRight(c, 60);
            byte[] buf = new byte[1000 * 4];
            try (TimelineAudio.Mixer mix = a.new Mixer(t)) {
                mix.mix(43250, buf);
                for (int i = 0; i < 1000; i += 2)
                    for (int j = 0; j < 4; j++)
                        ok(buf[4 * i + j] == low[4 * ((43250 + i) / 2) + j], "half rate");
            }
            t.split(c, 30);
            try (TimelineAudio.Mixer mix = a.new Mixer(t)) {
                byte[] out = new byte[buf.length];
                mix.mix(43250, out);
                ok(Arrays.equals(out, buf), "split PCM");
            }
            put(t.data, "audioTracks", 2);
            JSONObject v =
                    t.add("audio", "voice", "content://local/" + UUID.randomUUID(), -2, 4, 13);
            talk = a.cacheFile(v.optString("uri"));
            Files.write(talk.toPath(), sine(8000, 10000));
            a.load(v, () -> false);
            ok(a.bands(t, 11)[4] > .45, "high band");
            JSONObject root =
                    obj(
                            "tracks",
                            obj("-1", 2, "-2", 1),
                            "duck",
                            .85,
                            "threshold",
                            .05,
                            "1",
                            obj("pan", 1),
                            "2",
                            obj("pan", -1),
                            "attack",
                            20,
                            "release",
                            150);
            put(t.data, "mixer", root);
            try (TimelineAudio.Mixer mix = a.new Mixer(t)) {
                double[] peaks = new double[3];
                int k = 0;
                for (int pos : new int[] {0, 9600, 36200}) {
                    mix.mix(pos, buf);
                    ByteBuffer data = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN);
                    for (int j = 0; j < 1000; j++)
                        peaks[k] = Math.max(peaks[k], Math.abs(data.getShort(4 * j)));
                    k++;
                }
                ok(peaks[0] > 11000 && peaks[1] < 2200 && peaks[2] > 11000, Arrays.toString(peaks));
                byte[] x = new byte[4000];
                mix.mix(9600, buf);
                mix.mix(0, x);
                mix.mix(9600, x);
                ok(Arrays.equals(x, buf), "seek repeat");
            }
            put(root, "solo", 2);
            ok(a.bands(t, 10)[4] < .02, "solo");
            System.out.println(
                    "PASS Stereo resampling and seek, off-phase 62 Hz + 8 kHz, bus pan, ducking,"
                        + " recovery, solo");
        } finally {
            file.delete();
            if (talk != null) talk.delete();
        }
    }

    public static void main(String[] argv) throws Exception {
        time();
        audio();
    }
}
