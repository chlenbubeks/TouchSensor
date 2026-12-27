package com.nodeframe.mobile;

import static com.nodeframe.mobile.StudioCheck.close;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.media.MediaMetadataRetriever;

import org.json.JSONObject;

import java.nio.file.Files;
import java.util.UUID;

public final class ClipSpeedCheck {
    static void reject(Runnable op) {
        try {
            op.run();
            throw new AssertionError("invalid input accepted");
        } catch (IllegalArgumentException expected) {
        }
    }

    static void input() {
        for (String s : new String[] {"1,25", "1.25", "×1.25", "1,25x", " 1.25×", "х1,25 "})
            close(ClipSpeed.parseRate(s), 1.25, 0);
        for (String s :
                new String[] {
                    "",
                    "0",
                    "-1",
                    "NaN",
                    "Infinity",
                    "16.01",
                    "0,049",
                    "1,2.3",
                    "1..5",
                    "..",
                    "123x3",
                    "x",
                    "×2×",
                    "1e2"
                }) reject(() -> ClipSpeed.parseRate(s));
        close(ClipSpeed.parseRate(".05"), .05, 0);
        close(ClipSpeed.parseRate("16×"), 16, 0);
        System.out.println(
                "PASS numeric rate input · decimal comma and point, ×, bounds and invalid text");
    }

    static void rate() {
        int runs = 0;
        for (int fps : new int[] {24, 30, 60, 120})
            for (boolean reverse : new boolean[] {false, true})
                for (int n : new int[] {1, 3, 17, 100, 121, 300, 1429}) {
                    Timeline t = new Timeline("Rates", 960, 540, fps);
                    JSONObject c = CutEditCheck.video(t, 4, n);
                    put(c, "reverse", reverse);
                    var next = t.add("image", "later", "content://photo", 0, end(c) + 3, 10);
                    var music = t.add("audio", "track", "content://other", -1, 0, 120);
                    var overlay = t.add("image", "still", "content://still", 1, 7, 10);
                    for (double speed :
                            new double[] {2, 3, 4, .5, .25, 1.25, 1.1, 1.333, 16, .05, 1}) {
                        int cursor = ClipSpeed.apply(t, c, speed, start(c), true);
                        int count = (int) Math.ceil(n / speed - 1e-7);
                        ok(
                                cursor == 4
                                        && len(c) == count
                                        && start(c) == 4
                                        && start(next) == 7 + count,
                                "timing " + speed);
                        ok(
                                start(overlay) == 7 && start(music) == 0 && len(music) == 120,
                                "moved another lane");
                        ok(c.optInt("timeOffset") == 7, "effect clock");
                        Timeline r = new Timeline(t.data.toString());
                        JSONObject restored = r.clips.optJSONObject(0);
                        close(ClipSpeed.rate(restored), speed, 1e-9);
                        for (int f = 0; f < len(c); f++) {
                            int elapsed = (int) Math.floor(f * speed + 1e-8);
                            int actual = source(restored, 4 + f);
                            ok(
                                    actual == 17 + (reverse ? n - 1 - elapsed : elapsed),
                                    "frame " + actual + " at " + speed + " frame " + f);
                        }
                        if (speed != 1) {
                            Retime map = Retime.of(restored);
                            close(map.boundary(restored, count), 17 + (reverse ? 0 : n), 1e-7);
                            for (double f : new double[] {0, .5, count - .25, count, count + 1.5})
                                close(map.offset(restored, map.boundary(restored, f)), f, 1e-6);
                        }
                        runs++;
                    }
                    ok(
                            !c.has(Retime.FIELD) && len(c) == n && c.optInt("in") == 17,
                            "restore budget");
                }
        System.out.println(
                "PASS "
                        + runs
                        + " fixed-speed edits · 24–120 fps, 0.05–16×, source frames, reverse,"
                        + " repeated edits, ripple, gaps and JSON reload");
    }

    static void slices() {
        Timeline t = CutEditCheck.project();
        var c = CutEditCheck.video(t, 0, 100);
        int cursor = ClipSpeed.apply(t, c, 3, 63, false);
        ok(cursor == 21 && source(c, cursor) == 80, "playhead source");
        Retime.reverse(c);
        ok(source(c, 0) == 116 && source(c, 33) == 17, "reverse partial frame");
        var right = t.split(c, 10);
        ok(source(right, 10) == 86 && source(right, 33) == 17, "tail timing");
        ClipSpeed.apply(t, right, 2, 15, false);
        ok(len(right) == 35 && source(right, 10) == 86 && source(right, 44) == 18, "split rate");
        ClipSpeed.apply(t, c, 1, 6, false);
        ok(
                len(c) == 30
                        && start(right) == 30
                        && source(c, 29) == 87
                        && source(right, 30) == 86,
                "gapless split");
        trim(right, 34, 50);
        ClipSpeed.apply(t, right, 1, 40, false);
        ok(len(right) == 32 && source(right, 34) == 78 && source(right, 65) == 47, "trim reset");
        CutVelocity.DROP.apply(right, .8f);
        ClipSpeed.apply(t, right, 4, 34, false);
        ok(len(right) == 8 && source(right, 34) == 78, "replace curve");
        Retime.reverse(right);
        ClipSpeed.apply(t, right, 1, 34, false);
        ok(
                len(right) == 32 && source(right, 34) == 47 && source(right, 65) == 78,
                "restore after curve");
        new Timeline(t.data.toString());
        System.out.println(
                "PASS partial-frame remainder, source-based playhead, trimmed reversed splits and"
                    + " curve replacement");
    }

    static void align() {
        Timeline t = CutEditCheck.project();
        var c = t.add("video", "movie", "content://pair", 0, 0, 100);
        var a = t.add("audio", "audio", "content://pair", -1, 0, 100);
        var x = t.add("audio", "later", "content://sfx", -1, 100, 20);
        var y = t.add("video", "later", "content://next", 0, 100, 25);
        CutBeats.tap(t, a, 72);
        CutBeats.tap(t, a, 99);
        ok(ClipSpeed.soundtrack(t, c) == a, "pair missing");
        ClipSpeed.apply(t, c, 3, 0, true);
        ok(len(a) == 34 && start(x) == 34 && start(y) == 34 && len(c) == 34, "paired lanes");
        ok(
                t.markers.length() == 2
                        && t.markers.optJSONObject(0).optInt("at") == 24
                        && t.markers.optJSONObject(1).optInt("at") == 33,
                "beat placement");
        ClipSpeed.apply(t, c, 1, 0, true);
        ok(
                start(x) == 100 && start(y) == 100 && t.markers.optJSONObject(1).optInt("at") == 99,
                "restore pair");
        t.markers.put(
                obj(
                        "beat",
                        true,
                        "name",
                        "Legacy",
                        "source",
                        a.optString("id"),
                        "sampleFrame",
                        99,
                        "at",
                        99));
        ClipSpeed.apply(t, c, 2, 0, false);
        ok(len(a) == 100 && len(c) == 50 && ClipSpeed.soundtrack(t, c) == null, "opt out");
        ClipSpeed.apply(t, a, 2, 0, false);
        ok(ClipSpeed.soundtrack(t, c) == a, "retime audio independently");
        ok(
                t.markers.length() == 3 && t.markers.optJSONObject(2).optInt("at") == 49,
                "last legacy beat lost");
        put(t.data, "audioTracks", 2);
        var other = t.duplicate(a, 0);
        put(other, "track", -2);
        ok(ClipSpeed.soundtrack(t, c) == null, "ambiguous audio");
        t.clips.remove(t.index(other));
        put(x, "start", 49);
        String snapshot = t.data.toString();
        reject(() -> ClipSpeed.apply(t, c, 4, 0, true));
        ok(snapshot.equals(t.data.toString()), "partial change on paired conflict");
        put(x, "start", MAX - len(x));
        snapshot = t.data.toString();
        reject(() -> ClipSpeed.apply(t, c, .5, 0, true));
        ok(snapshot.equals(t.data.toString()), "overflow");
        put(c, "freeze", 0);
        reject(() -> ClipSpeed.apply(t, c, 2, 0, false));
        reject(() -> ClipSpeed.apply(t, y, Double.NaN, 0, false));
        System.out.println(
                "PASS paired audio, beat positions, opt-out, duplicate sources and atomic conflict"
                    + " handling");
    }

    static void audio() throws Exception {
        TimelineAudio audio = new TimelineAudio(new Context());
        Timeline t = new Timeline("Sound", 960, 540, 30);
        var clip = t.add("audio", "track", "content://test/" + UUID.randomUUID(), -1, 0, 30);
        var file = audio.cacheFile(clip.optString("uri"));
        try {
            byte[] pcm = StudioCheck.sine(240, 10000);
            Files.write(file.toPath(), pcm);
            audio.load(clip, () -> false);
            for (double rate : new double[] {.5, 1.25, 2, 3, 4, 1}) {
                ClipSpeed.apply(t, clip, rate, 0, false);
                try (TimelineAudio.Mixer mixer = audio.new Mixer(t)) {
                    int num = 0, prev = 0, up = 0;
                    int samples = len(clip) * 44100 / t.fps;
                    byte[] buffer = new byte[1024 * 4];
                    while (num < samples) {
                        int n = mixer.mix(num, buffer);
                        if (n <= 0) break;
                        for (int i = 0; i < n && num < samples; i++, num++) {
                            int sample = (buffer[i * 4] & 255) | (buffer[i * 4 + 1] << 8);
                            if (prev <= 0 && sample > 0) up++;
                            prev = sample;
                        }
                    }
                    ok(
                            num == samples && Math.abs(up - 240) <= 2,
                            "PCM " + rate + " duration=" + num + " cycles=" + up);
                }
            }
        } finally {
            Files.deleteIfExists(file.toPath());
        }
        System.out.println("PASS fixed-rate stereo resampling · 0.5×, 1.25×, 2×, 3×, 4× and 1×");
    }

    static void export() throws Exception {
        MediaMetadataRetriever.w = 96;
        MediaMetadataRetriever.h = 54;
        MediaMetadataRetriever.fps = 30;
        MediaMetadataRetriever.frames = 180;
        Timeline t = new Timeline("Fixed speed", 96, 54, 30);
        for (double rate : new double[] {2, 3, 4, 1.25, .5}) {
            JSONObject c =
                    t.add(
                            "video",
                            "video",
                            "content://indexed",
                            0,
                            t.clips.length() == 0 ? 0 : t.duration(),
                            31);
            put(c, "sourceFrames", 180);
            put(c, "in", 25);
            put(c, "reverse", rate == 3);
            ClipSpeed.apply(t, c, rate, start(c), false);
        }
        TimelineCheck.exportFrames(new Timeline(t.data.toString()), 0);
    }

    public static void main(String[] args) throws Exception {
        input();
        rate();
        slices();
        align();
        audio();
        export();
    }
}
