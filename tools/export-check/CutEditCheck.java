package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import org.json.*;

import java.util.*;

public final class CutEditCheck {
    static JSONObject video(Timeline t, int start, int n) {
        JSONObject c = t.add("video", "Source", "content://demo/source", 0, start, n);
        put(c, "sourceFrames", n + 53);
        put(c, "in", 17);
        put(c, "timeOffset", 7);
        return c;
    }

    static Timeline project() {
        return new Timeline("Cut Edit", 1080, 1920, 30);
    }

    static void same(int[] left, int[] right) {
        ok(Arrays.equals(left, right), Arrays.toString(left) + " != " + Arrays.toString(right));
    }

    static void repeatAndVelocity() {
        int tested = 0;
        for (CutVelocity ramp : CutVelocity.values())
            for (int n : new int[] {3, 7, 12, 23, 58, 139, 371, 64800}) {
                for (boolean reverse : new boolean[] {false, true}) {
                    Timeline t = project();
                    JSONObject c = video(t, 8, n);
                    put(c, "reverse", reverse);
                    ramp.apply(c, 1);
                    Retime speed = Retime.of(c);
                    double l = speed.boundary(c, 0), r = speed.boundary(c, n);
                    ok(
                            Math.abs(l - (17 + (reverse ? n : 0))) < .01
                                    && Math.abs(r - (17 + (reverse ? 0 : n))) < .01,
                            "velocity fit " + ramp + " " + l + " " + r);
                    ok(len(c) == n && start(c) == 8, "span changed");
                    if (n >= 23) {
                        int[] samples = new int[n];
                        for (int f = 0; f < n; f++) samples[f] = source(c, 8 + f);
                        CutOps.repeat(t, c, 14, 4, 4, false);
                        Timeline restored = new Timeline(t.data.toString());
                        for (int f = 0; f < n; f++) {
                            int s = f >= 6 && f < 22 ? 6 + (f - 6) % 4 : f;
                            JSONObject current = CutOps.under(restored, 0, f + 8);
                            ok(
                                    source(current, f + 8) == samples[s],
                                    "repeat "
                                            + ramp
                                            + " "
                                            + reverse
                                            + " at "
                                            + f
                                            + " "
                                            + samples[s]
                                            + " "
                                            + source(current, f + 8));
                            ok(
                                    local(current, f + 8) + current.optInt("timeOffset") == 7 + f,
                                    "animation drift");
                        }
                        CutOps.repeat(restored, restored.clips.optJSONObject(0), 9, 4, 1, true);
                        for (int i = 9; i < 13; i++)
                            ok(source(CutOps.under(restored, 0, i), i) == samples[1], "freeze");
                    }
                    tested++;
                }
            }
        System.out.println(
                "PASS Cut Edit velocity and repeats · "
                        + tested
                        + " forward/reverse, trimmed clips, 3–64800 frames");
    }

    static void rhythm() {
        Timeline t = project();
        JSONObject c = video(t, 10, 90);
        for (int f : new int[] {9, 10, 12, 23, 38, 53, 68, 83, 98, 100, 103}) CutOps.tap(t, f);
        ok(!CutOps.tap(t, 23), "duplicate");
        t.marker(35, "Scene", 0xffaabbcc);
        same(
                CutOps.points(t, c, CutOps.Targets.MARKERS, 1, 1, false),
                new int[] {10, 12, 23, 35, 38, 53, 68, 83, 98});
        same(CutOps.points(t, c, CutOps.Targets.BEATS, 1, 4, true), new int[] {23, 38, 53, 68, 83});
        same(CutOps.points(t, c, CutOps.Targets.BEATS, 2, 1, false), new int[] {10, 23, 53, 83});
        BeatGrid.set(t, 10, 120);
        BeatGrid.set(t, 47, 90);
        int[] points = CutOps.points(t, c, CutOps.Targets.GRID, 1, 1, true);
        same(points, new int[] {25, 40, 47, 67, 87});
        JSONObject next = CutOps.slice(t, c, points, 48);
        ok(start(next) == 47 && len(next) == 20, "select at cut");
        ok(CutOps.joint(t, next, 66) == CutOps.under(t, 0, 67), "near next");
        ok(CutOps.joint(t, next, 48) == next, "near prev");
        for (int i = 10; i < 100; i++)
            ok(source(CutOps.under(t, 0, i), i) == 17 + i - 10, "frame drift");
        ok(CutOps.clearTaps(t) == 9 && t.markers.length() == 1, "retain manual markers");
        ok(
                t.duration() == 100 && new Timeline(t.data.toString()).clips.length() == 6,
                "cut serialization");
        System.out.println(
                "PASS Cut Edit beat cuts · mixed tempo, stride, gaps, boundaries, tap"
                    + " deduplication");
    }

    static void ripple() {
        Timeline t = project();
        JSONObject c = video(t, 10, 75), b = video(t, 85, 40);
        JSONObject music = t.add("audio", "Sound", "content://demo/a", -1, 0, 195);
        JSONObject text = t.add("solid", "Title", "", 1, 40, 108);
        JSONObject copy = CutOps.insertCopy(t, c);
        ok(start(b) == 160 && start(copy) == 85 && len(copy) == 75, "insert ripple");
        CutOps.trimAt(t, copy, 95, true, true);
        ok(
                start(b) == 150 && start(copy) == 85 && len(copy) == 65 && source(copy, 85) == 27,
                "left ripple");
        CutOps.trimAt(t, copy, 94, false, true);
        ok(start(b) == 95 && start(copy) == 85 && len(copy) == 10, "right ripple");
        ok(CutOps.remove(t, copy, true) == b && start(b) == 85, "close gap");
        ok(
                start(text) == 40 && end(text) == 148 && start(music) == 0 && end(music) == 195,
                "other tracks moved");
        ok(new Timeline(t.data.toString()).clips.length() == 4, "ripple save");
        System.out.println(
                "PASS Cut Edit ripple · insert, trim, delete, independent overlays and music");
    }

    static void layout() {
        int cases = 0;
        for (int w : new int[] {280, 320, 360, 400, 480, 600, 840, 1200})
            for (int h :
                    new int[] {
                        192, 232, 296, 344, 360, 412, 480, 525, 560, 625, 720, 864, 960, 1260
                    })
                for (float ratio : new float[] {.01f, .1f, .24f, .39f, .6f, 2})
                    for (boolean panel : new boolean[] {false, true}) {
                        CutLayout p = CutLayout.plan(w, h, ratio, panel);
                        int left =
                                h
                                        - p.tracks()
                                        - p.transport()
                                        - p.deck()
                                        - (p.bottom() ? p.inspector() : 0)
                                        - (p.tracks() > 0 ? CutLayout.HANDLE : 0);
                        ok(left >= 36, "lost monitor " + w + "x" + h + " " + p);
                        ok(
                                (p.deck() > 0) != panel && (p.inspector() > 0) == panel,
                                "tools or inspector " + p);
                        if (panel && !p.bottom()) ok(w - p.inspector() >= 310, "lost sidebar " + p);
                        if (h >= 480) ok(p.tracks() >= 52, "unreachable tracks " + p);
                        if (p.deck() > 0) ok(p.deck() - CutLayout.TAB >= 54, "unreachable shelf");
                        cases++;
                    }
        for (float zoom : new float[] {.01f, .5f, 3.8f, 28, 150}) {
            float width = 940;
            for (int frame : new int[] {0, 6, 137, 28477, 108000}) {
                float origin = CutLayout.scroll(frame, zoom, width);
                ok(Math.abs(frame * zoom - origin - width / 2) < .01f, "unfixed cursor");
                ok(CutLayout.drag(frame, -zoom * 3, zoom, 250000) == frame + 3, "drag forward");
                ok(
                        CutLayout.drag(frame, zoom * 8, zoom, 250000) == Math.max(0, frame - 8),
                        "drag back");
                ok(CutLayout.drag(frame, -zoom * 1000000, zoom, 120000) == 119999, "drag extent");
            }
        }
        CutLoop loop = new CutLoop(37, 84);
        ok(
                loop.within(37) == null && loop.within(38).end() == 38 && loop.within(100) == loop,
                "trim preview loop");
        for (int at = 37; at < 84; at++)
            for (long elapsed : new long[] {0, 1, 2, 47, 190, 399991L, 4260000000L}) {
                int frame = loop.frame(at, elapsed);
                ok(frame == 37 + ((at + elapsed - 37) % 47) && loop.contains(frame), "loop drift");
            }
        ok(
                !loop.contains(84)
                        && loop.contains(83)
                        && new CutLoop(12, 13).frame(12, 3000000) == 12,
                "loop edge");
        System.out.println(
                "PASS Cut Edit layout · "
                        + cases
                        + " viewport/inspector settings, cursor, drag limits and A–B loops");
    }

    static void geometry() {
        for (int[] s :
                new int[][] {
                    {1920, 1080}, {1080, 1920}, {2048, 2048}, {4031, 2011}, {1, 90}, {90, 1}
                })
            for (int[] d :
                    new int[][] {{1080, 1920}, {1280, 720}, {1080, 1080}, {403, 682}, {13, 11}})
                for (float x : new float[] {0, .17f, .5f, .91f, 1})
                    for (float y : new float[] {0, .2f, .5f, .9f, 1}) {
                        int w = d[0], h = d[1];
                        CutFraming f = CutFraming.place(s[0], s[1], w, h, false, x, y);
                        ok(
                                f.left() <= 0
                                        && f.top() <= 0
                                        && f.width() + f.left() >= w - .01
                                        && f.height() + f.top() >= h - .01,
                                "unfilled " + f);
                        ok(f.width() == w || f.height() == h, "unexpected rescale");
                        ok(Math.abs((f.width() / w - 1) * (1 - 2 * x) - f.glX(w)) < .0001, "GL X");
                        ok(Math.abs((f.height() / h - 1) * (2 * y - 1) - f.glY(h)) < .0001, "GL Y");
                        CutFraming fit = CutFraming.place(s[0], s[1], w, h, true, x, y);
                        ok(
                                fit.top() >= 0
                                        && fit.left() >= 0
                                        && Math.abs(fit.glX(w)) < .00001
                                        && Math.abs(fit.glY(h)) < .00001,
                                "fit should remain centered");
                    }
        ok(
                CutFraming.drag(.5f, .5f, 2) == .25f
                        && CutFraming.drag(.5f, 1, 0) == .5f
                        && CutFraming.drag(0, -2, .1f) == 1,
                "crop drag");
        System.out.println(
                "PASS Fill and Fit · 750 crop anchor combinations, Canvas/OpenGL geometry");
    }

    static void failureBoundaries() {
        Timeline t = project();
        JSONObject c = video(t, 0, 500);
        for (int[] bad : new int[][] {{}, {0}, {5, 17, 17}, {8, 6}, {127, 500}}) {
            String before = t.data.toString();
            boolean stopped = false;
            try {
                CutOps.slice(t, c, bad, 11);
            } catch (IllegalArgumentException ex) {
                stopped = true;
            }
            ok(stopped && before.equals(t.data.toString()), "partial cuts on invalid input");
        }
        for (int i = 1; i < 200; i += 1) CutOps.tap(t, i);
        try {
            CutOps.points(t, c, CutOps.Targets.BEATS, 1, 1, true);
            throw new AssertionError("ignored batch bound");
        } catch (IllegalArgumentException expected) {
        }
        same(CutOps.points(t, c, CutOps.Targets.BEATS, 50, 1, true), new int[] {1, 51, 101, 151});
        for (boolean reverse : new boolean[] {false, true}) {
            Timeline q = project();
            JSONObject shot = video(q, 22, 44);
            put(shot, "reverse", reverse);
            int[] ref = new int[44];
            for (int i = 0; i < 44; i++) ref[i] = source(shot, 22 + i);
            CutOps.repeat(q, shot, 26, 4, 4, false);
            Timeline save = new Timeline(q.data.toString());
            for (int i = 0; i < 44; i++) {
                int wanted = i >= 4 && i < 20 ? 4 + (i - 4) % 4 : i;
                ok(
                        source(CutOps.under(save, 0, 22 + i), 22 + i) == ref[wanted],
                        "plain stutter " + reverse + " " + i);
            }
        }
        System.out.println(
                "PASS Cut Edit invalid batches atomic, plain and reversed stutters retain adjacent"
                    + " frames");
    }

    public static void main(String[] args) {
        layout();
        geometry();
        failureBoundaries();
        repeatAndVelocity();
        rhythm();
        ripple();
    }
}
