package com.nodeframe.mobile;

import static com.nodeframe.mobile.LayerWarp.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.graphics.*;

import org.json.*;

import java.util.*;

public final class WarpCheck {
    static void near(double x, double y, double eps, String name) {
        ok(Math.abs(x - y) <= eps, name + " " + x + " != " + y);
    }

    static void track() {
        int w = 320, h = 192;
        int[] pixels = new int[w * h];
        Random r = new Random(17);
        for (int i = 0; i < pixels.length; i++)
            pixels[i] = 0xff000000 | (r.nextInt(240) + 10) * 0x10101;
        for (int k = 0; k < 2; k++) {
            int[] previous = pixels.clone();
            for (int y = 1; y < h - 1; y++)
                for (int x = 1; x < w - 1; x++) {
                    int i = y * w + x,
                            s =
                                    (previous[i] & 255) * 4
                                            + (previous[i - 1] & 255)
                                            + (previous[i + 1] & 255)
                                            + (previous[i + w] & 255)
                                            + (previous[i - w] & 255);
                    pixels[i] = 0xff000000 | (s / 8) * 0x10101;
                }
        }
        float[] input = {.11f, .12f, .84f, .15f, .89f, .84f, .07f, .8f};
        PlanarTracker.Frame a = new PlanarTracker.Frame(w, h, pixels.clone(), true);
        for (float[] dest :
                new float[][] {
                    {.03f, -.025f, 1.03f, -.025f, 1.03f, .975f, .03f, .975f},
                    {.03f, .01f, .988f, -.012f, 1.02f, .96f, -.02f, 1.02f}
                }) {
            PlanarTracker.Frame b =
                    new PlanarTracker.Frame(w, h, project(pixels, w, h, dest), true);
            double[] mat = fit(UNIT, dest, null, 4);
            float[] expect = transform(mat, input);
            float[] moved = PlanarTracker.follow(a, b, input);
            ok(moved != null, "lost corners");
            float max = 0;
            for (int j = 0; j < 8; j++)
                max = Math.max(max, Math.abs(moved[j] - expect[j]) * (j % 2 == 0 ? w : h));
            ok(max < 1.3, "max corner error " + max);
            System.out.printf(Locale.ROOT, "Plane at 320x192, max component error %.3f px%n", max);
        }
        ok(
                PlanarTracker.follow(a, new PlanarTracker.Frame(w, h, new int[w * h], false), input)
                        == null,
                "hold on loss");
        PlanarTracker.Camera[] path = new PlanarTracker.Camera[46];
        for (int i = 0; i < path.length; i++) {
            path[i] = new PlanarTracker.Camera();
            path[i].x += i * .003 + (i % 2 == 0 ? .018 : -.018);
        }
        JSONObject smooth = PlanarTracker.smooth(path, 8, w, h, 10);
        for (int i = 8; i < 36; i++) {
            float[] corners = at(smooth, i + 10, 0);
            near(corners[0] + path[i].x, .5 + i * .003, .001, "steady pan");
            float[] crop = stabilize(smooth, i + 10, null);
            ok(zoom(crop) < 1.0001, "safe crop");
        }
        ok(f(smooth, "crop", 1) > 1, "crop");
    }

    static void pixels() {
        int w = 100, h = 64;
        int[] data = new int[w * h];
        for (int i = 0; i < data.length; i++) data[i] = 0xffff0000 | (i % w);
        int[] red = project(data, w, h, new float[] {.2f, .2f, .8f, .2f, .8f, .8f, .2f, .8f});
        ok(red[0] == 0 && (red[32 * w + 50] & 255) == 50, "transparent homography");
        JSONObject mesh = new JSONObject();
        float[] xy = base(3);
        key(list(mesh, "keys"), point(0, xy));
        xy[8] = .8f;
        key(list(mesh, "keys"), point(10, xy));
        float[] mid = at(mesh, 5, 3);
        near(mid[8], .65, .001, "fractional mesh");
        int[] warped = warp(data, w, h, 3, mid, base(3));
        for (int p : warped) ok((p >>> 24) == 255, "triangle seam");
        near(warped[32 * w + 65] & 255, 50, 2, "warp");
    }

    static void motion() {
        Timeline t = new Timeline("Motion", 320, 180, 30);
        JSONObject p = t.add("solid", "Parent", "", 0, 0, 100),
                c = t.add("solid", "Child", "", 1, 0, 100);
        put(p, "angle", 15);
        put(c, "angle", 11);
        LayerMotion.parent(t, c, p);
        boolean bad = false;
        try {
            LayerMotion.parent(t, p, c);
        } catch (IllegalArgumentException e) {
            bad = true;
        }
        ok(bad, "cycle refused");
        JSONObject tail = t.split(p, 45);
        put(tail, "angle", 23);
        for (int frame : new int[] {10, 44, 45, 57, 99}) {
            List<MotionRig.Pose> poses = LayerMotion.stack(t, c, frame, 320, 180, null);
            ok(
                    poses.size() == 2
                            && poses.get(0).angle == (frame < 45 ? 15 : 23)
                            && poses.get(1).angle == 11,
                    "parent after trim");
        }
        new Timeline(t.data.toString());
        put(c, "parentId", tail.optString("id"));
        new Timeline(t.data.toString());
        put(tail, "parentId", c.optString("id"));
        try {
            new Timeline(t.data.toString());
            throw new AssertionError("cycle via split ID");
        } catch (IllegalArgumentException expected) {
        }
        tail.remove("parentId");
        put(c, "parentId", "missing");
        try {
            new Timeline(t.data.toString());
            throw new AssertionError("orphaned link");
        } catch (IllegalArgumentException expected) {
        }
        LayerMotion.cleanup(t);
        ok(!c.has("parentId"), "clean detached link");
        LayerMotion.parent(t, c, null);
        c.remove("angle");
        writeValue(c, "x", 0, -.4f, true);
        writeValue(c, "x", 10, .4f, true);
        put(c, "shutterSamples", 16);
        put(c, "shutter", 360);
        Bitmap src = TimelineRenderer.blank(320, 180);
        src.setPixel(160, 90, 0xffff0000);
        Bitmap b = LayerMotion.render(t, c, src, null, 5, null, new Paint());
        int count = 0, alpha = 0;
        for (int pixel : read(b))
            if ((pixel >>> 24) > 0) {
                alpha += pixel >>> 24;
                count++;
                ok((pixel >> 16 & 255) == 255, "motion blur fringe");
            }
        ok(count >= 8 && Math.abs(alpha - 255) < 12, "motion coverage " + count + " " + alpha);
        JSONObject art = MotionClip.settings(MotionClip.LIBRARY[1], 30);
        put(art, "text", "AДБВ😀Z");
        put(art, "letterField", true);
        put(art, "letterSweep", false);
        Bitmap mid = MotionArt.render(art, 40, 30, 320, 180, null);
        put(art, "letterCenter", 1);
        ok(!mid.sameAs(MotionArt.render(art, 40, 30, 320, 180, null)), "range");
    }

    static void exposure() {
        final int w = 384, h = 256;
        for (String kind : new String[] {"mesh", "plane", "stabilize"}) {
            var t = new Timeline("Warp", w, h, 30);
            var parent = t.add("solid", "Controller", "", 0, 0, 20);
            var c = t.add("solid", "Stamp", "", 1, 0, 20);
            put(parent, "angle", 90);
            put(parent, "opacity", .5);
            LayerMotion.parent(t, c, parent);
            put(c, "inheritOpacity", true);
            put(c, "shutterSamples", 16);
            put(c, "shutter", 360);
            put(c, "x", 16f / w);
            JSONObject field = obj("side", 5, "keys", new JSONArray(), "auto", false);
            for (int key : new int[] {0, 10}) {
                float[] xy = base(kind.equals("mesh") ? 5 : 0);
                for (int j = 0; j < xy.length; j += 2) xy[j] += (key == 0 ? -80f : 80f) / w;
                key(list(field, "keys"), point(key, xy));
            }
            put(c, kind, field);
            Bitmap src = TimelineRenderer.blank(w, h);
            src.setPixel(w / 2, h / 2, 0xffff007f);
            Bitmap out = LayerMotion.render(t, c, src, null, 5, null, new Paint());
            double weight = 0, x = 0, y = 0;
            int touched = 0;
            for (int j = 0; j < h; j++)
                for (int i = 0; i < w; i++) {
                    int color = out.getPixel(i, j), alpha = color >>> 24;
                    if (alpha == 0) continue;
                    ok((color >> 16 & 255) == 255, "unassociated edge");
                    weight += alpha;
                    x += i * alpha;
                    y += j * alpha;
                    touched++;
                }
            near(weight, 128, 5, kind + " alpha");
            near(x / weight, w / 2 - 1, .02, kind + " anchor x");
            near(y / weight, h / 2 + 16, .02, kind + " anchor y");
            ok(touched >= 16, kind + " sampled between frames " + touched);
            JSONObject tail = t.split(c, 5);
            ok(
                    out.sameAs(LayerMotion.render(t, tail, src, null, 0, null, new Paint())),
                    "split " + kind);
        }
        {
            var t = new Timeline("Cut", w, h, 30);
            JSONObject parent = t.add("solid", "Arm", "", 0, 0, 20);
            JSONObject child = t.add("solid", "Accent", "", 1, 0, 20);
            LayerMotion.parent(t, child, parent);
            writeValue(parent, "angle", 0, 0, true);
            writeValue(parent, "angle", 19, 350, true);
            writeValue(parent, "zoom", 0, .45f, true);
            writeValue(parent, "zoom", 19, 1.3f, true);
            put(child, "shutterSamples", 12);
            put(child, "shutter", 720);
            Bitmap src = TimelineRenderer.blank(w, h);
            src.setPixel(245, 165, 0xffffffff);
            Bitmap before = LayerMotion.render(t, child, src, null, 9, null, new Paint());
            Bitmap after = LayerMotion.render(t, child, src, null, 10, null, new Paint());
            t.split(parent, 10);
            ok(
                    before.sameAs(LayerMotion.render(t, child, src, null, 9, null, new Paint())),
                    "no parent step before split");
            ok(
                    after.sameAs(LayerMotion.render(t, child, src, null, 10, null, new Paint())),
                    "no parent step after split");
        }
        // Verify that crossing a scratch buffer boundary cannot leave a transparent row.
        int vw = 720, vh = 538;
        Timeline t = new Timeline("Strips", vw, vh, 30);
        var c = t.add("solid", "Grid", "", 0, 0, 5);
        put(c, "shutterSamples", 2);
        put(c, "shutter", 720);
        put(c, "plane", obj("keys", new JSONArray().put(point(0, UNIT))));
        put(c, "mesh", obj("side", 12, "keys", new JSONArray().put(point(0, base(12)))));
        put(c, "stabilize", obj("keys", new JSONArray().put(point(0, UNIT))));
        Bitmap src = TimelineRenderer.blank(vw, vh);
        int[] pixels = read(src);
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0x55000000 | ((i * 1871) & 0xffffff);
        src.setPixels(pixels, 0, vw, 0, 0, vw, vh);
        ok(
                LayerMotion.render(t, c, src, null, 3, null, new Paint()).sameAs(src),
                "combined identity with alpha");
        System.out.println(
                "PASS shutter · animated 5×5 mesh, perspective and stabilization, rotated parent,"
                    + " split, 12×12 grid and alpha across strips");
    }

    static void typography() {
        String[] parts = {"A", "и́", "👍🏽", "👨‍👩‍👧‍👦", "🇧🇷", "🇰🇷", "©️", "ж"};
        ok(
                Arrays.equals(parts, LetterField.clusters(String.join("", parts))),
                "grapheme boundaries");
        int count = 0;
        for (var item : MotionClip.LIBRARY) {
            JSONObject art = MotionClip.settings(item, 30);
            int k = MotionClip.group(art);
            if (k != 0 && k != MotionClip.TYPE) continue;
            put(art, "text", "Якорь\nSOUND");
            put(art, "intro", 30);
            put(art, "letterField", true);
            put(art, "letterSweep", false);
            put(art, "letterRadius", .44);
            put(art, "letterCenter", .5);
            put(art, "letterAngle", 14);
            put(art, "letterTint", .9);
            Bitmap mid = MotionArt.render(art, 29, 30, 360, 196, null);
            put(art, "letterCenter", 2.5);
            Bitmap idle = MotionArt.render(art, 29, 30, 360, 196, null);
            ok(!mid.sameAs(idle), "field on " + item.id());
            put(art, "text", "Bи́ 👨‍👩‍👧‍👦F");
            Bitmap intro = MotionArt.render(art, 6, 30, 280, 144, null);
            ok(
                    !intro.sameAs(MotionArt.render(art, 29, 30, 280, 144, null)),
                    "preset on " + item.id());
            count++;
        }
        System.out.println(
                "PASS range animator over "
                        + count
                        + " type presets, two lines, accents, skin tones, flags, ZWJ");
    }

    public static void main(String[] a) {
        track();
        pixels();
        motion();
        exposure();
        typography();
        System.out.println("PASS WarpCheck");
    }
}
