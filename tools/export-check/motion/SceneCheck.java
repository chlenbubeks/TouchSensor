package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionScenes.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class SceneCheck {
    private static void invalidInput(Runnable task) {
        try {
            task.run();
        } catch (IllegalArgumentException ex) {
            return;
        }
        throw new AssertionError("Invalid input accepted");
    }

    private static void handles() throws Exception {
        JSONArray xy = new JSONArray();
        for (float f : MotionPaths.preset(2, 1920, 1080)) xy.put((Object) f);
        JSONObject route = obj("xy", xy, "frames", 120);
        JSONArray p = MotionCurvePath.handles(route, 1920, 1080);
        ok(p.length() <= 48 && p.length() > 4, "simplified route");
        ok(
                xy == route.optJSONArray("xy") && !route.has("knots"),
                "opening control editor is nondestructive");
        JSONArray line = new JSONArray("[0,0,0.5,0.5,1,1]");
        ok(MotionCurvePath.nearest(line, .51f, .5f, 100, 100, 2) == 1, "hit control");
        ok(MotionCurvePath.nearest(line, .51f, .5f, 1024, 100, 2) == -1, "aspect-aware hit test");
        int idx = MotionCurvePath.insertion(line, .74f, .79f, 160, 90, false);
        ok(idx == 2, "nearest segment");
        JSONArray more = MotionCurvePath.edit(line, idx, .75f, .91f, true, false);
        ok(more.length() == 8 && line.length() == 6, "insert non-destructively");
        JSONArray moved = MotionCurvePath.edit(more, idx, .6f, .2f, false, false);
        ok(moved.length() == 8 && Math.abs(moved.optDouble(4) - .6) < .00001, "move control");
        JSONArray less = MotionCurvePath.edit(moved, idx, 0, 0, false, true);
        ok(less.toString().equals(line.toString()), "delete control");
        JSONArray poly = new JSONArray("[0,0,1,0,1,1,0,1]");
        int seam = MotionCurvePath.insertion(poly, .02f, .54f, 160, 90, true);
        ok(
                seam == 4
                        && MotionCurvePath.edit(poly, seam, .02f, .54f, true, false).length() == 10,
                "close segment hit");
        MotionCurvePath.store(route, moved, true, true);
        ok(MotionCurvePath.closes(route.optJSONArray("xy")), "closed curve");
        String raw = route.toString();
        MotionCurvePath.reverse(route);
        ok(
                route.optJSONArray("knots").optDouble(0) == route.optJSONArray("xy").optDouble(0),
                "seam after reverse");
        MotionCurvePath.reverse(route);
        ok(route.toString().equals(raw), "double reverse");
        MotionCurvePath.store(route, line, false, false);
        ok(
                route.optJSONArray("xy").length() == 6
                        && !MotionCurvePath.closes(route.optJSONArray("xy")),
                "open polyline");
        JSONArray many = new JSONArray();
        for (int i = 0; i < MotionCurvePath.CAP; i++) {
            many.put((Object) (i / 50f));
            many.put(i % 2);
        }
        ok(MotionCurvePath.edit(many, 4, 0, 0, true, false) == many, "handle limit");
        MotionCurvePath.store(route, many, true, true);
        ok(MotionCurvePath.safe(route.optJSONArray("xy"), 512), "smoothed closed sample bound");
        Timeline t = new Timeline("Path", 320, 180, 30);
        JSONObject c = MotionClip.add(t, MotionClip.LIBRARY[2], 0, 120);
        put(c, "path", route);
        new Timeline(t.data.toString());
        put(route, "knots", new JSONArray("[0,0,0.2]"));
        invalidInput(() -> new Timeline(t.data.toString()));
        System.out.println(
                "PASS Control points · simplify, hit-test, insert, edit, delete, smooth, close,"
                        + " reverse, reload");
    }

    private static void easing() {
        ok(
                MotionEase.EN.length == MotionEase.KEYS.length
                        && MotionEase.RU.length == MotionEase.KEYS.length,
                "easing labels");
        Set<Integer> unique = new HashSet<>();
        for (String key : MotionEase.KEYS) {
            if (key.equals("Bezier")) continue;
            float[] series = new float[201];
            for (int i = 0; i < series.length; i++) {
                series[i] = ease(key, i / 200f);
                ok(Float.isFinite(series[i]) && Math.abs(series[i]) < 1.6, "safe ease " + key);
            }
            ok(
                    Math.abs(series[0]) < .000001 && Math.abs(1 - series[200]) < .000001,
                    "exact endpoints " + key);
            ok(unique.add(Arrays.hashCode(series)), "duplicate easing " + key);
        }
        JSONObject from = obj("frame", 0, "shape", "Bezier", "value", 0, "out", 0);
        JSONObject to = obj("frame", 100, "value", 1, "in", 1);
        JSONArray keys = new JSONArray().put(from).put(to);
        ok(curve(keys, 25, 0) == .15625f, "legacy Bezier");
        put(from, "outTime", .8);
        put(to, "inTime", .1);
        ok(curve(keys, 50, 0) < .24, "eased x control");
        for (float first : new float[] {0, .25f, .8f, 1})
            for (float second : new float[] {0, .33f, .98f, 1}) {
                put(from, "outTime", first);
                put(to, "inTime", second);
                float prev = -1;
                for (int i = 0; i <= 100; i++) {
                    float value = curve(keys, i, 0);
                    ok(Float.isFinite(value) && value >= prev, "monotone unit curve");
                    prev = value;
                }
            }
        System.out.println(
                "PASS 26 easing options · endpoints, weighted Bezier, legacy interpolation");
    }

    private static void trace() throws Exception {
        Timeline src = new Timeline("Line", 1280, 720, 30);
        JSONObject c = MotionClip.add(src, MotionClip.LIBRARY[2], 16, 120);
        put(c, "x", .05);
        put(c, "anchorX", .31);
        put(c, "y", -.04);
        put(c, "anchorY", .62);
        JSONArray xy = new JSONArray("[0.24,0.12,0.48,0.44,0.81,0.72]");
        JSONObject path = obj("xy", xy, "start", 5, "frames", 101, "ease", "BackOut", "repeat", 2);
        put(c, "path", path);
        for (int brush = 0; brush < 8; brush++) {
            JSONObject layer = MotionTrace.draw(src, c, 47, brush);
            JSONObject art = layer.optJSONObject("art");
            ok(start(layer) == 16 && len(layer) == 120, "trace range");
            ok(
                    art.optInt("intro") == 101
                            && art.optInt("delay") == 5
                            && art.optInt("repeat") == 2,
                    "trace envelope");
            JSONObject route = MotionTrace.follow(src, c, layer, 0, 47);
            JSONArray copy = route.optJSONArray("xy");
            ok(copy.length() == xy.length(), "point count");
            for (int i = 0; i < xy.length(); i++)
                ok(Math.abs(copy.optDouble(i) - xy.optDouble(i)) < .00001, "path to line and back");
            put(art, "backward", true);
            JSONArray flipped = MotionTrace.follow(src, c, layer, 0, 47).optJSONArray("xy");
            ok(Math.abs(flipped.optDouble(0) - .81) < .00001, "stroke direction");
            put(art, "trim", .42);
            put(art, "trimStart", .18);
            ok(
                    !flipped.toString()
                            .equals(
                                    MotionTrace.follow(src, c, layer, 0, 47)
                                            .optJSONArray("xy")
                                            .toString()),
                    "trimmed path");
        }
        JSONObject custom =
                MotionClip.add(src, MotionClip.LIBRARY[MotionClip.index("neon")], 0, 120);
        JSONObject art = custom.optJSONObject("art");
        put(art, "size", .92);
        put(custom, "angle", 43);
        put(custom, "zoom", .68);
        put(custom, "anchorY", .49);
        put(custom, "x", .073);
        put(art, "lines", new JSONArray("[[0.21,0.32,0.86,0.53]]"));
        JSONObject still = MotionClip.add(src, MotionClip.LIBRARY[0], 0, 120);
        JSONArray result = MotionTrace.follow(src, still, custom, 0, 15).optJSONArray("xy");
        float[] local =
                MotionStroke.fromScreen(
                        custom,
                        15,
                        MotionRig.at(custom, 15, 30, 1280, 720, null),
                        1280,
                        720,
                        (float) result.optDouble(0),
                        (float) result.optDouble(1));
        ok(
                Math.abs(local[0] - .21) < .00001 && Math.abs(local[1] - .32) < .00001,
                "screen-space round trip");
        new Timeline(src.data.toString());
        System.out.println(
                "PASS Motion trace · paths to all eight brushes and back, trim, reverse, clock and"
                        + " transforms");
    }

    private static void savedScenes() throws Exception {
        Timeline src = new Timeline("Current", 1280, 720, 30);
        JSONObject media = src.add("video", "Media", "content://input", 0, 0, 180);
        JSONObject lead = insert(src, new Draft(ALL[0], 120, true).build(1280, 720, 30), 18);
        List<JSONObject> group = MotionCollection.members(src, lead);
        ok(group.size() == 4, "all Flow layers");
        Set<String> selected = new HashSet<>();
        for (JSONObject c : src.ordered()) selected.add(c.optString("id"));
        put(
                lead,
                "nodes",
                obj("graph", obj("nodes", new JSONArray()), "uri", "content://private-data"));
        put(lead, "x", .04);
        put(
                lead.optJSONObject("art"),
                "curves",
                obj(
                        "size",
                        new JSONArray()
                                .put(obj("frame", 10, "value", .3))
                                .put(obj("frame", 50, "value", .4))));
        put(lead, "loop", obj("style", "Float", "rate", .25, "origin", 10));
        Timeline saved = MotionCollection.capture(src, selected, "My flow");
        ok(
                !saved.data.toString().contains("content://")
                        && !saved.data.toString().contains("sceneId"),
                "no private IDs, graphs or URIs");
        ok(
                saved.duration() == 120 && saved.video() == 4 && saved.clips.length() == 4,
                "trim and pack");
        Timeline other = new Timeline("Other", 1080, 1920, 60);
        Timeline pasted = MotionCollection.adapt(saved, other);
        ok(
                pasted.duration() == 240 && pasted.data.optInt("width") == 1080 && pasted.fps == 60,
                "adapt fps");
        JSONObject fresh = insert(other, pasted, 22);
        ok(fresh.optJSONObject("loop").optInt("origin") == 20, "loop phase offset");
        ok(
                fresh.optJSONObject("art")
                                .optJSONObject("curves")
                                .optJSONArray("size")
                                .optJSONObject(1)
                                .optInt("frame")
                        == 100,
                "scaled graphic keys");
        ok(
                saved.duration() == 120 && lead.optJSONObject("loop").optInt("origin") == 10,
                "no source mutation");
        JSONObject mask = other.ordered().get(1);
        ok(mask.optInt("matteTrack") == track(fresh), "saved matte remap");
        JSONObject second = insert(other, pasted, 262);
        ok(MotionCollection.members(other, second).size() == 4, "separate group id");
        String before = other.data.toString();
        ok(
                !MotionCollection.move(other, second, 33) && before.equals(other.data.toString()),
                "reject collision");
        ok(MotionCollection.move(other, second, 340) && start(second) == 340, "move as group");
        for (JSONObject member : MotionCollection.members(other, second))
            ok(start(member) == 340, "moved");
        JSONObject tail = other.split(second, 400);
        ok(MotionCollection.members(other, tail).size() == 5, "split keeps membership");
        ok(!other.duplicate(tail, 600).has("sceneId"), "ordinary copy is independent");
        new Timeline(other.data.toString());
        selected.remove(lead.optString("id"));
        Timeline partial = MotionCollection.capture(src, selected, "Partial");
        ok(!partial.data.toString().contains("matteTrack"), "remove unselected dependencies");
        selected.clear();
        selected.add(media.optString("id"));
        invalidInput(() -> MotionCollection.capture(src, selected, "Only media"));
        System.out.println(
                "PASS User scenes · capture, trim, weights, graph exclusion, matte remap, FPS"
                        + " adaptation, independent groups, atomic move, split, clone");
    }

    static void run(String folder) throws Exception {
        trace();
        savedScenes();
        easing();
        handles();
        Context ctx = new Context();
        Set<String> names = new HashSet<>();
        if (folder != null) Files.createDirectories(Path.of(folder));
        Set<Integer> hashes = new HashSet<>();
        try (TimelineRenderer r =
                        new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false);
                TimelineRenderer e =
                        new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false)) {
            int i = 0;
            for (Recipe recipe : ALL) {
                String id = recipe.id();
                ok(names.add(id), "duplicate recipe " + id);
                Draft draft = new Draft(recipe, 120, true);
                for (int[] size : new int[][] {{320, 180}, {180, 320}, {210, 210}}) {
                    int w = size[0], h = size[1];
                    Timeline design = draft.build(w * 4, h * 4, 30);
                    Timeline clone = new Timeline(design.data.toString());
                    ok(clone.duration() == 120, "duration " + id);
                    Bitmap still = r.render(design, 60, w, h);
                    ok(still.sameAs(e.render(clone, 60, w, h)), "preview & export " + id);
                    ok(!still.sameAs(r.render(design, 2, w, h)), "animated " + id);
                    if (w == 320) ok(hashes.add(MotionCheck.hash(still)), "duplicate scene " + id);
                    if (folder != null)
                        MotionCheck.save(
                                still,
                                String.format(Locale.ROOT, "%s/%d-%02d-%s.png", folder, w, i, id));
                    r.render(design, 119, w, h);
                }
                Draft custom = new Draft(recipe, 91, false);
                custom.main = "ЩУКА";
                custom.sub = "ТЕСТ";
                custom.palette = i % THEMES.length;
                Timeline scene = custom.build(1080, 1920, 24);
                Timeline dest = new Timeline("Edit", 1080, 1920, 24);
                JSONObject orig = dest.add("solid", "Page", "", 0, 15, 24);
                String before = orig.toString();
                dest.toggleTrack(1);
                JSONObject lead = insert(dest, scene, 9);
                ok(
                        orig.toString().equals(before)
                                && dest.duration() == 100
                                && start(lead) == 9,
                        "insertion extent " + id);
                ok(
                        lead.optJSONObject("art").optString("text").equals("ЩУКА"),
                        "custom title " + id);
                Set<Integer> lanes = new HashSet<>();
                for (JSONObject c : dest.ordered()) {
                    if (c == orig) continue;
                    ok(
                            track(c) > 1 && lanes.add(track(c)) && MotionClip.graphic(c),
                            "safe lane " + id);
                    ok(scene.byId(c.optString("id")) == null, "fresh unique ID");
                    if (c.has("matteTrack"))
                        ok(c.optInt("matteTrack") == track(lead), "remap matte " + id);
                }
                JSONObject next = insert(dest, scene, dest.duration());
                ok(start(next) == 100 && dest.duration() == 191 && next != lead, "append " + id);
                put(lead.optJSONObject("art"), "text", "Changed");
                ok(
                        !next.optJSONObject("art").optString("text").equals("Changed"),
                        "independent copies " + id);
                e.render(new Timeline(dest.data.toString()), 38, 90, 160);
                String unchanged = dest.data.toString();
                invalidInput(() -> insert(dest, scene, MAX - 84));
                ok(unchanged.equals(dest.data.toString()), "atomic failure");
                Draft brief = new Draft(recipe, 1, true);
                Timeline shortShot = new Timeline(brief.build(1080, 1080, 1).data.toString());
                r.render(shortShot, 0, 32, 32);
                i++;
            }
        }
        ok(names.size() == 24, "scene count");
        System.out.println(
                "PASS 24 editable scenes · 3 aspect ratios, overlays, duplicate, muted tracks,"
                        + " matte references, atomic insert and append");
    }

    public static void main(String[] args) throws Exception {
        run(args.length == 0 ? null : args[0]);
    }
}
