package com.nodeframe.mobile;

import static android.media.MediaMetadataRetriever.*;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;

import org.json.JSONObject;

import java.util.Arrays;

public final class Studio162Check {
    private static void stack() {
        Timeline t = CutEditCheck.project();
        JSONObject base = CutEditCheck.video(t, 0, 120);
        for (int i = 1; i <= 1024; i++) {
            int id = TrackStack.above(t, 0, 50, false);
            ok(id == i, "monotone layer " + i);
            t.add("image", "P" + i, "content://still", id, 0, 50);
        }
        ok(TrackStack.above(t, 50, 10, false) == 1, "reuse idle span");
        var next = TrackStack.lift(t, base, true);
        ok(
                track(next) == 1025
                        && track(base) == 0
                        && !next.optString("id").equals(base.optString("id")),
                "copy layer");
        var sound = t.add("audio", "music", "content://audio", -1, 0, 45);
        ok(track(TrackStack.lift(t, sound, true)) == -2, "sound layer");
        ok(TrackStack.lift(t, next, false) == next && track(next) == 1026, "up");
        var re = new Timeline(t.data.toString());
        ok(re.video() == 1027 && re.audio() >= 2 && re.clips.length() == 1028, "reload");
        System.out.println(
                "PASS 1027 picture tracks, sound, sparse span reuse, lift and duplicate with JSON"
                    + " reload");
    }

    private static void timing() {
        Timeline t = CutEditCheck.project();
        var clip = CutEditCheck.video(t, 10, 90);
        for (int f : new int[] {4, 12, 35, 51, 83, 96}) CutOps.tap(t, f);
        var loop = new CutLoop(30, 83);
        int[][] expected = {
            {16}, {12, 35, 51, 83, 96}, {12, 51, 96}, {4, 12, 35, 51, 83, 96}, {35, 51}
        };
        for (int mode = 0; mode < expected.length; mode++) {
            var plan = CutStamp.plan(t, clip, null, 16, mode, loop);
            ok(
                    plan.overlay() == (mode >= 3) && Arrays.equals(plan.frames(), expected[mode]),
                    "stamp " + mode);
            var on =
                    mode < 3
                            ? CutStamp.apply(t, plan, CutStyle.JOLT, null)
                            : CutStamp.apply(t, plan, null, CutCombo.ALL[0]);
            ok(
                    mode < 3 ? on == clip : track(on) > 0 && on.optJSONArray("fx").length() >= 2,
                    "destination");
            if (mode == 4) ok(start(on) == 30 && end(on) == 83, "loop length");
        }
        ok(new Timeline(t.data.toString()).duration() == 100, "stamp duration drift");
        ok(CutStyle.values().length == 42 && CutCombo.values().length == 19, "style catalog");
        System.out.println(
                "PASS 42 Impact FX, 19 combos, 5 timing targets, A–B exclusive end and overlay"
                    + " reload");
    }

    private static void layout() {
        for (int i = 0; i < 360; i++) {
            int d = i % 180;
            ok(
                    CutLayout.orientation(i)
                            == (Math.min(d, 180 - d) <= 25 ? 1 : Math.abs(d - 90) <= 25 ? 0 : -1),
                    "angle " + i);
        }
        ok(CutLayout.orientation(-1) == -1, "flat");
        for (int w : new int[] {280, 360, 412, 540, 600, 760, 1024})
            for (int h : new int[] {320, 345, 380, 400, 430, 550, 630, 810, 1024})
                for (int tab = 0; tab < 6; tab++)
                    for (float ratio : new float[] {.1f, .24f, .6f}) {
                        var p = CutLayout.plan(w, h, ratio, false, tab);
                        ok(
                                p.tracks() >= 52
                                        && p.tracks()
                                                        + p.transport()
                                                        + p.deck()
                                                        + CutLayout.HANDLE
                                                        + 58
                                                <= h,
                                "fit " + w + " " + h + " " + tab + " " + ratio);
                    }
        var pace = new PreviewPace();
        pace.reset(640);
        for (int i=0;i<23;i++) pace.rendered(640,30,634_370_000L,632_730_000L);
        ok(pace.edge(640,true)==640,"a seek must not shrink the next frame");
        pace.rendered(640,14,3_857_910_000L,498_140_000L);
        ok(pace.edge(640,true)==320 && pace.edge(640,false)==640,"slow composite should adapt immediately");
        pace.reset(1080);
        for (int i = 0; i < 30; i++) pace.rendered(1080, 60, 50_000_000);
        ok(pace.edge(1080, true) == 320 && pace.edge(1080, false) == 1080, "full quality paused");
        for (int i = 0; i < 160; i++) pace.rendered(1080, 60, 1_000_000);
        ok(pace.edge(1080, true) == 1080, "recovered");
        System.out.println(
                "PASS sensor diagonals, 1134 layout combinations and playback-only preview"
                    + " adaptation");
    }

    private static void read(boolean backwards) {
        w = 320;
        h = 180;
        fps = 30;
        frames = 120;
        batch = scaled = returned = 0;
        shift = 0;
        mime = "video/mp4";
        failIndex = false;
        String path = "content://clip";
        try (var reader = new IndexedExportVideo(new Context(), () -> false)) {
            reader.streaming(true);
            for (int n = 0; n < frames; n++) {
                int i = backwards ? frames - n - 1 : n;
                reader.beginPicture();
                var picture = reader.frame(path, i * 1000L / fps, w, h);
                ok(picture != null && (picture.getPixel(0, 0) & 255) == i, "pts " + i);
                if (n + 1 < frames)
                    reader.ahead(path, (i + (backwards ? -1 : 1)) * 1000L / fps, w, h, false);
                ok(reader.frame(path, i * 1000L / fps, w, h) == picture, "reuse last");
            }
            ok(batch < frames / 2 && scaled == 0, "excess batches " + batch);
            System.out.println(
                    "PASS "
                            + (backwards ? "reverse" : "forward")
                            + " streaming "
                            + frames
                            + " frames via "
                            + batch
                            + " indexed requests (decoder double)");
            int size = 320;
            for (int i : new int[] {57, 87, 85, 0, 115, 117, 117, 29, 60, 80, 115, 25}) {
                reader.beginPicture();
                size = 480 - size;
                var picture = reader.frame(path, i * 1000L / fps, size, 90);
                ok(
                        picture != null
                                && picture.getWidth() == size
                                && (picture.getPixel(0, 0) & 255) == i,
                        "seek " + i);
                reader.ahead(path, (i + 1) * 1000L / fps, size, 90, false);
            }
        }
    }

    public static void main(String[] args) {
        stack();
        timing();
        layout();
        read(false);
        read(true);
    }
}
