package com.nodeframe.mobile;

import static com.nodeframe.mobile.CutBeats.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.*;

import org.json.JSONObject;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/** Synthetic PCM probes for Cut Edit, independent of codecs, device playback and the screen. */
public final class BeatEditCheck {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Timeline timeline(int fps) {
        return new Timeline("Beats", 360, 640, fps);
    }

    private static JSONObject music(Timeline t, int start, int duration) {
        return t.add("audio", "PCM", "content://sample", -1, start, duration);
    }

    private static void edit() {
        Timeline t = timeline(30);
        put(t.data, "audioTracks", 2);
        JSONObject music = music(t, 10, 100);
        JSONObject piano = t.add("audio", "Other", "content://other", -2, 0, 100);
        JSONObject film = t.add("video", "Video", "content://film", 0, 0, 180);
        check(sourceAt(t, null, 33) == music, "active music lane");
        check(sourceAt(t, piano, 33) == piano, "selection overrides auto lane");
        t.toggleTrack(-1);
        check(sourceAt(t, music, 33) == piano, "muted lane");
        put(piano, "gain", 0);
        check(sourceAt(t, null, 33) == film, "video soundtrack");
        put(film, "hasAudio", false);
        check(sourceAt(t, null, 33) == null, "silent video");
        put(film, "hasAudio", true);
        t.toggleTrack(-1);
        check(tap(t, film, 120), "tap before decoding video");
        check(tap(t, music, 33) && !tap(t, music, 33), "unique on clip");
        check(tap(t, piano, 33) && tap(t, null, 5), "separate sources and free tap");
        check(!tap(t, music, 9) && !tap(t, music, 110), "clip boundaries");
        t.marker(33, "Named", 0);
        check(install(t, music, List.of(10, 25, 33, 25, 120)) == 2, "analysis merge");
        check(install(t, music, List.of(10, 25, 33)) == 2 && t.markers.length() == 7, "reanalyze");
        JSONObject manual = nearest(t, music, 34, 1);
        check(manual != null && manual.optBoolean("cutTap"), "nearest");
        check(!move(t, manual, 25) && !move(t, manual, 9), "reject collision and crossing");
        check(move(t, manual, 34) && nearest(t, music, 33, 0) == null, "single nudge");
        JSONObject detected = nearest(t, music, 24, 1);
        check(move(t, detected, 28), "auto nudge");
        check(detected.optBoolean("cutTap"), "user nudge is manual");
        check(
                install(t, music, List.of(10, 28)) == 1 && nearest(t, music, 28, 0) == detected,
                "nudged hit survives analysis");
        int[] selected = CutOps.points(t, film, CutOps.Targets.BEATS, 1, 0, false, music);
        check(Arrays.equals(selected, new int[] {5, 10, 28, 34}), "music plus global only");
        check(remove(t, detected) && !remove(t, detected) && !move(t, detected, 37), "stale hit");
        check(clear(t, music, false, true) == 1, "selective erase");
        JSONObject second = t.split(music, 34);
        put(second, "start", 50);
        t.updateBeats();
        check(nearest(t, second, 50, 0) == manual, "marker went with split and move");
        Retime.reverse(second);
        t.updateBeats();
        check(nearest(t, second, end(second) - 1, 0) == manual, "marker reversed");
        trim(second, start(second), end(second) - 1);
        t.updateBeats();
        check(nearest(t, second, 50, 1000) == null, "marker cropped out");
        check(clear(t, piano, true, false) == 1, "one lane");
        check(clear(t, null, true, true) == 2, "global and video");
        check(
                t.markers.length() == 1 && !t.markers.optJSONObject(0).optBoolean("beat"),
                "named survived");
        new Timeline(t.data.toString());
        System.out.println(
                "PASS Music markers · source selection, manual/auto merge, nudge, split, move,"
                    + " reverse, trim and erase");
    }

    private static void speed() {
        for (boolean reverse : new boolean[] {true, false}) {
            Timeline t = timeline(60);
            JSONObject clip = music(t, 11, 64);
            put(clip, "reverse", reverse);
            put(clip, Retime.FIELD, obj("rate", .125f, "base", reverse ? 8 : 0));
            for (int i = 11; i < 75; i++) check(tap(t, clip, i), "dense taps");
            t.updateBeats();
            t = new Timeline(t.data.toString());
            clip = t.clips.optJSONObject(0);
            t.split(clip, 19);
            t.updateBeats();
            for (int i = 11; i < 75; i++)
                check(nearest(t, null, i, 0) != null, "fractional tap " + i);
            check(nearest(t, clip, 19, 0) == null && nearest(t, clip, 18, 0) != null, "boundary");
            t.clips.remove(1);
            t.updateBeats();
            check(t.markers.length() == 8, "remove deleted source only");
        }
        Timeline t = timeline(60);
        JSONObject c = music(t, 0, 90);
        check(tap(t, c, 30), "manual");
        put(c, Retime.FIELD, obj("base", 0, "rate", 2));
        t.updateBeats();
        check(nearest(t, c, 15, 0) != null, "double speed");
        Retime.reset(c);
        t.updateBeats();
        check(nearest(t, c, 30, 0) != null, "speed reset");
        System.out.println(
                "PASS Beat source clock · fractional taps, retime, reversal, reload and split"
                    + " boundaries");
    }

    private static void pulse(ByteBuffer pcm, int at, int n, int hz, double gain) {
        for (int i = 0; i < n; i++) {
            short sample = (short) (gain * 32767 * Math.cos(i * 2 * Math.PI * hz / RATE));
            pcm.putShort((i + at) * STRIDE, sample);
            pcm.putShort((i + at) * STRIDE + 2, (short) -sample);
        }
    }

    private static Sound analyze(ByteBuffer pcm) throws Exception {
        File file = File.createTempFile("beat-probe", ".pcm");
        try {
            Files.write(file.toPath(), pcm.array());
            return new Sound(file, () -> false);
        } finally {
            // Later analysis runs entirely on the cached envelopes.
            Files.deleteIfExists(file.toPath());
        }
    }

    private static void expect(
            Sound s, Timeline t, JSONObject c, Band band, int sense, int gap, Integer... frames) {
        List<Integer> actual = s.beats(c, t.fps, band, sense, gap);
        check(
                actual.equals(List.of(frames)),
                band + " " + t.fps + " fps, expected " + List.of(frames) + ", got " + actual);
    }

    private static void detect() throws Exception {
        ByteBuffer pcm = ByteBuffer.allocate(2 * RATE * STRIDE).order(ByteOrder.LITTLE_ENDIAN);
        pulse(pcm, 0, RATE / 10, 70, .55);
        pulse(pcm, RATE / 2, RATE / 10, 8200, .6);
        pulse(pcm, RATE, RATE / 10, 60, .6);
        pulse(pcm, 3 * RATE / 2, RATE / 10, 6700, .6);
        Sound s = analyze(pcm);
        for (int fps : new int[] {24, 30, 60, 120, 240}) {
            Timeline t = timeline(fps);
            JSONObject c = music(t, 9, 2 * fps);
            expect(s, t, c, Band.FULL, 50, 160, 9, 9 + fps / 2, 9 + fps, 9 + 3 * fps / 2);
            expect(s, t, c, Band.BASS, 50, 160, 9, 9 + fps);
            expect(s, t, c, Band.HIGH, 50, 160, 9 + fps / 2, 9 + 3 * fps / 2);
            Retime.reverse(c);
            if (fps % 10 == 0)
                expect(s, t, c, Band.BASS, 50, 160, 9 + fps - fps / 10, 9 + 2 * fps - fps / 10);
            Retime.reverse(c);
            trim(c, 9 + fps / 4, 9 + fps + fps / 4);
            expect(s, t, c, Band.FULL, 50, 160, 9 + fps / 2, 9 + fps);
        }
        Timeline t = timeline(60);
        JSONObject c = music(t, 0, 120);
        put(c, Retime.FIELD, obj("base", 0, "rate", 4));
        expect(s, t, c, Band.BASS, 50, 100, 0, 15);
        check(install(t, c, s.beats(c, 60, Band.FULL, 50, 100)) == 4, "install at 4x");
        Retime.reset(c);
        t.updateBeats();
        for (int i : new int[] {0, 30, 60, 90})
            check(nearest(t, c, i, 0) != null, "restored source transient at frame " + i);
        System.out.println(
                "PASS Transients · bass, high and full mix, stereo antiphase, 24–240 FPS, 4x,"
                    + " reverse and trims");

        pcm = ByteBuffer.allocate(RATE * STRIDE).order(ByteOrder.LITTLE_ENDIAN);
        t = timeline(240);
        c = music(t, 0, 240);
        expect(analyze(pcm), t, c, Band.FULL, 100, 40);
        pulse(pcm, RATE / 4, RATE / 20, 85, .55);
        pulse(pcm, 7 * RATE / 20, RATE / 20, 85, .4);
        pulse(pcm, 3 * RATE / 4, RATE / 20, 85, .026);
        s = analyze(pcm);
        expect(s, t, c, Band.BASS, 50, 180, 60);
        expect(s, t, c, Band.BASS, 50, 80, 60, 84);
        expect(s, t, c, Band.BASS, 100, 80, 60, 84, 180);
        pcm = ByteBuffer.allocate(RATE * STRIDE).order(ByteOrder.LITTLE_ENDIAN);
        pulse(pcm, 37 * RATE / 240 + 2, 4, 8700, .7);
        expect(analyze(pcm), t, c, Band.FULL, 50, 80, 37);
        System.out.println(
                "PASS Beat tuning · sensitivity, spacing, silence and sub-bin high-FPS pulse");
    }

    public static void main(String[] args) throws Exception {
        edit();
        speed();
        detect();
    }
}
