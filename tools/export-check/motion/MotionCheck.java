package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

import javax.imageio.ImageIO;

public final class MotionCheck {
    static int hash(Bitmap frame) {
        return Arrays.hashCode(TopRaster.pixels(frame));
    }

    static void save(Bitmap frame, String path) throws Exception {
        BufferedImage out =
                new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_ARGB);
        out.setRGB(
                0, 0, out.getWidth(), out.getHeight(), TopRaster.pixels(frame), 0, out.getWidth());
        ImageIO.write(out, "png", new File(path));
    }

    static void templates(String folder) throws Exception {
        Set<String> styles = new HashSet<>();
        Set<Integer> pixels = new HashSet<>();
        for (MotionClip.Template item : MotionClip.LIBRARY) {
            ok(styles.add(item.id()), "duplicate ID " + item.id());
            JSONObject art = MotionClip.settings(item, 30);
            Bitmap a = MotionArt.render(art, 40, 30, 320, 180, null);
            Bitmap b = MotionArt.render(parse(art.toString()), 40, 30, 320, 180, null);
            ok(a.sameAs(b), "template reload " + item.id());
            ok(pixels.add(hash(a)), "duplicate template " + item.id());
            int drawn = 0, clear = 0;
            for (int p : TopRaster.pixels(a)) {
                if ((p >>> 24) != 0) drawn++;
                else clear++;
            }
            ok(drawn > 10 && clear > 100, "visible on alpha " + item.id() + " / " + drawn);
            ok(!a.sameAs(MotionArt.render(art, 4, 30, 320, 180, null)), "static " + item.id());
            for (int[] size : new int[][] {{90, 160}, {93, 93}, {2, 2}}) {
                Bitmap check = MotionArt.render(art, 46, 30, size[0], size[1], null);
                ok(
                        check.getWidth() == size[0] && check.getHeight() == size[1],
                        "canvas dimensions");
            }
            if (folder != null) save(a, folder + "/" + item.id() + ".png");
            if (item.id().equals("bars"))
                ok(
                        !a.sameAs(
                                MotionArt.render(
                                        art, 40, 30, 320, 180, new float[] {.4f, .3f, .6f})),
                        "sound modulation");
            put(art, "delay", 50);
            for (int pixel : TopRaster.pixels(MotionArt.render(art, 49, 30, 80, 46, null)))
                ok(pixel == 0, "delay");
        }
        ok(styles.size() == 32, "expected 32 templates");
        System.out.println(
                "PASS 32 graphics · animation, transparency, audio, reload, landscape, square,"
                    + " portrait");
    }

    static void repeater() throws Exception {
        JSONObject art = MotionClip.settings(MotionClip.LIBRARY[MotionClip.index("star")], 30);
        put(art, "intro", 0);
        Set<Integer> result = new HashSet<>();
        for (String style : new String[] {"Row", "Grid", "Ring", "Spiral"}) {
            JSONObject group =
                    obj(
                            "layout", style, "lag", 2, "copies", 7, "spin", 12, "zoom", .2, "angle",
                            18);
            put(art, "repeater", group);
            Bitmap first = MotionArt.render(art, 0, 30, 300, 200, null);
            Bitmap complete = MotionArt.render(art, 12, 30, 300, 200, null);
            ok(!first.sameAs(complete), "staggered copies " + style);
            ok(result.add(hash(complete)), "unique layout " + style);
            ok(
                    complete.sameAs(
                            MotionArt.render(parse(art.toString()), 12, 30, 300, 200, null)),
                    "repeater reload " + style);
            put(group, "curves", obj("spin", new JSONArray().put(obj("frame", 0, "value", -30))));
            ok(
                    !complete.sameAs(MotionArt.render(art, 12, 30, 300, 200, null)),
                    "animated rotation " + style);
        }
        System.out.println("PASS Repeater · row, grid, ring, spiral, stagger and rotation key");
    }

    static void graphicsClock() throws Exception {
        Timeline t = new Timeline("Clock", 320, 180, 30);
        JSONObject c = MotionClip.add(t, MotionClip.LIBRARY[MotionClip.index("wave")], 0, 90);
        Context ctx = new Context();
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            Bitmap.reset();
            Bitmap sample = r.render(t, 31, 320, 180);
            ok(Bitmap.allocCount == 1, "simple graphic draws directly into final canvas");
            put(c, "reverse", true);
            ok(sample.sameAs(r.render(t, 58, 320, 180)), "reverse artwork");
            put(c, "freeze", 31);
            ok(sample.sameAs(r.render(t, 0, 320, 180)), "freeze artwork");
            put(
                    c.optJSONObject("art"),
                    "curves",
                    obj(
                            "size",
                            new JSONArray()
                                    .put(obj("frame", 0, "value", .025))
                                    .put(obj("frame", 31, "value", .21))));
            ok(
                    !sample.sameAs(r.render(t, 0, 320, 180)),
                    "clip-clock keys remain editable on frozen artwork");
            ok(sample.sameAs(r.render(t, 31, 320, 180)), "authored parameter time");
            put(c, "opacity", .33);
            ok(!sample.sameAs(r.render(t, 31, 320, 180)), "opacity uses isolated layer");
        }
        System.out.println(
                "PASS Artwork · direct vector draw, reverse, freeze, parameter clock, layer"
                    + " opacity");
    }

    static void rig() throws Exception {
        Timeline t = new Timeline("Move", 320, 180, 30);
        put(t.add("solid", "Paper", "", 0, 0, 90), "color", 0xff153353);
        JSONObject c = MotionClip.add(t, MotionClip.LIBRARY[2], 0, 90);
        JSONObject art = c.optJSONObject("art");
        put(art, "text", "Привет\nМОУШН");
        put(art, "intro", 0);
        ok(track(c) == 1, "layer above footage");
        JSONObject clone = MotionClip.insert(t, c, 15);
        ok(
                track(clone) == 2 && !clone.optString("id").equals(c.optString("id")),
                "independent template");
        put(clone.optJSONObject("art"), "text", "changed");
        ok(!art.optString("text").equals("changed"), "referential integrity");
        t.clips.remove(2);
        t.toggleTrack(2);
        ok(track(MotionClip.add(t, MotionClip.LIBRARY[8], 1, 2)) == 3, "hidden track");
        t.clips.remove(2);
        for (int i = 1; i < MotionRig.STYLES.length; i++) {
            String style = MotionRig.STYLES[i];
            put(c, "loop", obj("style", style));
            MotionRig.Pose p = MotionRig.at(c, 0, 30, 320, 180, new float[] {0, 0, 0});
            boolean moved = false;
            for (int f = 1; f <= 60; f++) {
                MotionRig.Pose q = MotionRig.at(c, f, 30, 320, 180, new float[] {.5f, .2f, 0});
                if (p.x != q.x
                        || p.y != q.y
                        || p.sx != q.sx
                        || p.sy != q.sy
                        || p.angle != q.angle
                        || p.opacity != q.opacity) moved = true;
            }
            ok(moved, "loop " + style);
        }
        c.remove("loop");
        for (String side : new String[] {"enter", "exit"}) {
            for (int i = 1; i < MotionRig.SIDES.length; i++) {
                put(c, side, obj("style", MotionRig.SIDES[i], "frames", 12));
                ok(
                        MotionRig.at(c, 40, 30, 320, 180, null).identity(),
                        "rest pose " + side + " " + MotionRig.SIDES[i]);
                ok(
                        !MotionRig.at(c, side.equals("enter") ? 0 : 89, 30, 320, 180, null)
                                .identity(),
                        "animation " + side);
            }
            c.remove(side);
        }
        JSONArray list = new JSONArray("[0.1,0.3,0.5,0.3,0.5,0.7]");
        float[] point = MotionRig.point(list, .5f, 200, 100);
        ok(Math.abs(point[0] - .4f) < 1e-4 && Math.abs(point[1] - .3f) < 1e-4, "physical distance");
        put(c, "path", obj("xy", list, "start", 0, "frames", 31, "orient", true, "repeat", 2));
        MotionRig.Pose first = MotionRig.at(c, 0, 30, 320, 180, null);
        MotionRig.Pose again = MotionRig.at(c, 60, 30, 320, 180, null);
        ok(first.x == again.x && first.y == again.y, "ping-pong");
        JSONObject route = c.optJSONObject("path");
        put(route, "repeat", 1);
        ok(
                Math.abs(MotionRig.at(c, 30, 30, 320, 180, null).y - .2f) < 1e-5,
                "loop includes last point");
        ok(Math.abs(MotionRig.at(c, 31, 30, 320, 180, null).x - first.x) < 1e-5, "loop restart");
        put(route, "repeat", 2);
        put(c, "trail", 3);
        put(c, "trailLag", 3);
        put(c, "loop", obj("style", "Swing", "rate", .75));
        Context ctx = new Context();
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            Bitmap a = r.render(t, 42, 320, 180);
            ok(!a.sameAs(r.render(t, 11, 320, 180)), "moving clip");
            ok(a.sameAs(r.render(t, 42, 320, 180)), "seek");
            r.render(t, 70, 180, 320);
            Bitmap seam = r.render(t, 30, 320, 180);
            t.split(c, 30);
            ok(seam.sameAs(r.render(t, 30, 320, 180)), "trail at split boundary");
            Bitmap after = r.render(new Timeline(t.data.toString()), 42, 320, 180);
            ok(a.sameAs(after), "split with trajectory, loop, text and trail");
        }
        boolean bad = false;
        try {
            put(c, "path", obj("xy", new JSONArray("[1,2,3]"), "frames", 24));
            new Timeline(t.data.toString());
        } catch (IllegalArgumentException ex) {
            bad = true;
        }
        ok(bad, "malformed path");
        System.out.println(
                "PASS Motion · 12 loops, 17 in/out poses, path distance, placement, trail, split"
                    + " and seek");
    }

    public static void main(String[] args) throws Exception {
        templates(args.length > 0 ? args[0] : null);
        repeater();
        graphicsClock();
        rig();
        Timeline demo =
                new Timeline(Files.readString(Path.of("../../examples/kinetic.touchsensor.json")));
        TimelineCheck.exportFrames(demo);
    }
}
