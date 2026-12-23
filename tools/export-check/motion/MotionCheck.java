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
            ok(
                    drawn > 10
                            && (MotionClip.group(art) == MotionClip.BACKDROPS
                                    ? clear == 0
                                    : clear > 100),
                    "visible on alpha " + item.id() + " / " + drawn);
            ok(!a.sameAs(MotionArt.render(art, 4, 30, 320, 180, null)), "static " + item.id());
            for (int[] size : new int[][] {{90, 160}, {93, 93}, {2, 2}}) {
                Bitmap check = MotionArt.render(art, 46, 30, size[0], size[1], null);
                ok(
                        check.getWidth() == size[0] && check.getHeight() == size[1],
                        "canvas dimensions");
            }
            if (folder != null) save(a, folder + "/" + item.id() + ".png");
            if (item.id().equals("bars") || MotionClip.group(art) == MotionClip.SOUND)
                ok(
                        !a.sameAs(
                                MotionArt.render(
                                        art, 40, 30, 320, 180, new float[] {.4f, .3f, .6f})),
                        "sound modulation");
            put(art, "delay", 50);
            for (int pixel : TopRaster.pixels(MotionArt.render(art, 49, 30, 80, 46, null)))
                ok(pixel == 0, "delay");
        }
        ok(styles.size() == 112, "expected 112 templates");
        System.out.println(
                "PASS 112 graphics · animation, transparency, audio, reload, landscape, square,"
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
                "PASS Motion · 24 loops, 17 in/out poses, path distance, placement, trail, split"
                        + " and seek");
    }

    static void transfer() throws Exception {
        JSONObject source =
                obj(
                        "frames",
                        31,
                        "timeOffset",
                        4,
                        "name",
                        "Orig",
                        "angle",
                        23,
                        "loop",
                        obj("style", "Float", "rate", .39, "phase", .14),
                        "trail",
                        3,
                        "trailLag",
                        3,
                        "path",
                        obj("xy", new JSONArray("[0.1,0.2,0.7,0.8]"), "frames", 27, "start", 5),
                        "exit",
                        obj("style", "Rise", "frames", 11),
                        "bands",
                        obj("zoom", obj("band", 1, "gain", .2)));
        writeValue(source, "x", 4, -.17f, true);
        writeValue(source, "x", 34, .21f, true);
        JSONObject sample = MotionTransfer.capture(source, 30);
        Timeline target = new Timeline("Destination", 1920, 1080, 24);
        JSONObject c = MotionClip.add(target, MotionClip.LIBRARY[1], 0, 61);
        put(c, "timeOffset", 10);
        put(c, "blend", "Add");
        put(c, "scaleY", .3);
        String art = c.optString("art");
        MotionTransfer.paste(c, sample, 24);
        ok(
                !c.has("scaleY")
                        && c.optString("blend").equals("Add")
                        && art.equals(c.optString("art")),
                "only motion is pasted");
        ok(
                c.optInt("trailLag") == 6 && c.optJSONObject("path").optInt("frames") == 53,
                "retime spans");
        for (int i = 0; i < 31; i++) {
            float[] bands = {0, .42f, 0};
            MotionRig.Pose p = MotionRig.at(source, i, 30, 1920, 1080, bands);
            MotionRig.Pose q = MotionRig.at(c, i * 2, 24, 1920, 1080, bands);
            ok(
                    Math.abs(p.x - q.x)
                                    + Math.abs(p.y - q.y)
                                    + Math.abs(p.opacity - q.opacity)
                                    + Math.abs(p.sy - q.sy)
                            < 1e-4,
                    "retime frame " + i);
        }
        new Timeline(target.data.toString());
        put(c.optJSONObject("path"), "frames", 2);
        ok(sample.optJSONObject("path").optInt("frames") == 27, "preset isolation");
        MotionTransfer.reset(c);
        ok(
                !c.has("loop")
                        && !c.has("curves")
                        && !c.has("path")
                        && c.has("art")
                        && c.has("blend"),
                "reset only motion");
        System.out.println(
                "PASS Motion presets · retiming 31 to 61 frames, 30 to 24 FPS, trim, curves, bands,"
                        + " isolation");
    }

    static void compositing() throws Exception {
        for (int mode = 0; mode < MotionLayers.MODES.length; mode++)
            for (int x = 0; x < 256; x++)
                for (int y = 0; y < 256; y++) {
                    int out = MotionLayers.channel(x, y, mode);
                    ok(out >= 0 && out <= 255, "channel outside 0-255");
                }
        ok(
                MotionLayers.channel(64, 128, 3) == 32
                        && MotionLayers.channel(128, 255, 1) == 255
                        && MotionLayers.channel(23, 105, 9) == 82,
                "multiply/add/difference");
        Timeline t = new Timeline("Stack", 192, 108, 30);
        int color = 0xffed1757;
        JSONObject fill = put(t.add("solid", "Picture", "", 0, 0, 90), "color", color);
        JSONObject mask = MotionClip.add(t, MotionClip.LIBRARY[MotionClip.index("disc")], 0, 70);
        JSONObject art = mask.optJSONObject("art");
        put(art, "color", 0xff000000);
        put(art, "intro", 0);
        put(fill, "matteTrack", track(mask));
        int w = 192, h = 108, center = h / 2 * w + w / 2;
        Context ctx = new Context();
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            for (int i = 0; i < 4; i++) {
                put(fill, "matteMode", MotionLayers.MATTES[i]);
                int[] pixels = TopRaster.pixels(r.render(t, 31, w, h));
                ok(pixels[center] == (i == 0 || i == 3 ? color : 0xff000000), "matte center " + i);
                ok(pixels[0] == (i % 2 == 1 ? color : 0xff000000), "matte edge " + i);
            }
            put(fill, "matteMode", "Alpha");
            ok(TopRaster.pixels(r.render(t, 70, w, h))[center] == 0xff000000, "empty track matte");
            t.toggleTrack(1);
            ok(TopRaster.pixels(r.render(t, 0, w, h))[center] == 0xff000000, "muted mask");
            JSONObject bg =
                    MotionClip.add(t, MotionClip.LIBRARY[MotionClip.index("gradient")], 0, 90);
            MotionLayers.behind(t, bg);
            ok(
                    track(bg) == 0
                            && track(fill) == 1
                            && track(mask) == 2
                            && !t.enabled(2)
                            && t.enabled(1)
                            && fill.optInt("matteTrack") == 2,
                    "insert behind + track references");
            t.toggleTrack(2);
            put(fill, "blend", "Multiply");
            int[] mixed = TopRaster.pixels(r.render(t, 35, w, h));
            ok(
                    mixed[center] != color && mixed[center] != 0xff000000,
                    "blend with generated gradient");
            ok(
                    Arrays.equals(
                            mixed,
                            TopRaster.pixels(r.render(new Timeline(t.data.toString()), 35, w, h))),
                    "stack reload");
        }
        System.out.println(
                "PASS Layer compositing, 12 blend modes, 4 matte modes, empty ranges and track"
                        + " insertion");
    }

    static void paths() throws Exception {
        Set<Integer> ids = new HashSet<>();
        for (int i = 0; i < MotionPaths.EN.length; i++) {
            float[] points = MotionPaths.preset(i, 1920, 1080);
            ok(ids.add(Arrays.hashCode(points)), "duplicate trajectory");
            for (float q : points) ok(Float.isFinite(q) && q >= 0 && q <= 1, "invalid preset " + i);
        }
        Timeline t = new Timeline("Ink", 320, 180, 30);
        JSONObject c = MotionClip.add(t, MotionClip.LIBRARY[MotionClip.index("neon")], 0, 120),
                art = c.optJSONObject("art");
        put(c, "angle", 90);
        put(c, "x", .125);
        put(c, "scaleY", .75);
        MotionRig.Pose pose = MotionRig.at(c, 45, 30, 320, 180, null);
        float[] local = MotionStroke.fromScreen(c, 45, pose, 320, 180, .625f, .5f + 64 / 180f);
        ok(
                Math.abs(local[0] - .7f) < 1e-5 && Math.abs(local[1] - .5f) < 1e-5,
                "inverse pen transform");
        put(art, "lines", new JSONArray("[[0.1,0.1,0.9,0.1],[0.2,0.7,0.6,0.8]]"));
        put(art, "intro", 41);
        put(art, "ease", "Linear");
        Bitmap first = MotionArt.render(art, 20, 30, 320, 180, null);
        put(art, "together", true);
        ok(!first.sameAs(MotionArt.render(art, 20, 30, 320, 180, null)), "stroke timing");
        new Timeline(t.data.toString());
        put(art, "lines", new JSONArray("[[0,1,1]]"));
        boolean bad = false;
        try {
            new Timeline(t.data.toString());
        } catch (IllegalArgumentException ex) {
            bad = true;
        }
        ok(bad, "odd stroke rejected");
        for (String invalid : new String[] {"", "2", "1 NaN", "-1 0", "0,0", "9 Infinity"}) {
            bad = false;
            try {
                MotionStudio.values(invalid);
            } catch (IllegalArgumentException ex) {
                bad = true;
            }
            ok(bad, "bad chart data " + invalid);
        }
        ok(MotionStudio.values("0 33 0.6,21").length == 4, "custom data series");
        System.out.println(
                "PASS 16 motion paths, inverse stylus mapping, multi-stroke timing and chart"
                        + " validation");
    }

    private static void guide() throws Exception {
        String guide = Files.readString(Path.of("../../SKILL.md"));
        int scene = guide.indexOf("**Portable test scene**");
        ok(scene >= 0, "portable Trace section");
        int begin = guide.indexOf("\n```json\n", scene);
        ok(begin >= 0, "portable Trace example");
        Timeline t = new Timeline(guide.substring(begin + 9, guide.indexOf("\n```", begin + 9)));
        ok(t.duration() == 120, "guide scene length");
        for (MotionClip.Template spec : MotionClip.LIBRARY)
            ok(guide.contains("`" + spec.id() + "`"), "missing style " + spec.id());
        Context ctx = new Context();
        try (TimelineRenderer r =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            for (int i = 0; i < 120; i++) {
                MotionRig.Pose p = MotionRig.at(t.byId("tip"), i, t.fps, 320, 180, null);
                int x = Math.round(320 * (.5f + p.x)), y = Math.round(180 * (.5f + p.y));
                int[] pixels = TopRaster.pixels(r.render(t, i, 320, 180));
                ok(pixels[y * 320 + x] == 0xffffffff, "trace tip in SKILL.md " + i);
            }
        }
        System.out.println(
                "PASS SKILL.md · Trace project, all 120 tip positions and 112 graphic IDs");
    }

    public static void main(String[] args) throws Exception {
        guide();
        templates(args.length > 0 ? args[0] : null);
        repeater();
        graphicsClock();
        rig();
        Timeline demo =
                new Timeline(Files.readString(Path.of("../../examples/kinetic.touchsensor.json")));
        compositing();
        paths();
        transfer();
        SceneCheck.run(null);
        TimelineCheck.exportFrames(demo);
        TimelineCheck.exportFrames(
                new Timeline(
                        Files.readString(Path.of("../../examples/motion-lab.touchsensor.json"))));
    }
}
