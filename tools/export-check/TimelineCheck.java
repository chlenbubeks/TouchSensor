package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.*;

public final class TimelineCheck {
    static void ok(boolean b, String msg) {
        if (!b) throw new AssertionError(msg);
    }

    static void timing() throws Exception {
        for (boolean reverse : new boolean[] {false, true}) {
            Timeline t = new Timeline("A", 1080, 1080, 30);
            JSONObject c = t.add("video", "test", "content://a", 0, 3, 100);
            put(c, "reverse", reverse);
            int[] expected = new int[103];
            for (int i = 3; i < 103; i++) expected[i] = source(c, i);
            JSONObject right = t.split(c, 35);
            for (int i = 3; i < 103; i++)
                ok(source(i < 35 ? c : right, i) == expected[i], "cut continuity " + i);
            trim(right, 41, 95);
            for (int i = 41; i < 95; i++)
                ok(source(right, i) == expected[i], "trim continuity " + i);
            ok(
                    t.duration() == 95 && t.free(null, 0, 8, 9) == 95 && t.free(null, 2, 5, 9) == 5,
                    "lanes");
            Timeline round = new Timeline(t.data.toString());
            ok(round.settings().durationFrames() == 95 && round.clips.length() == 2, "round trip");
        }
        for (boolean reverse : new boolean[] {false, true}) {
            Timeline edges = new Timeline("Edges", 1280, 720, 24);
            JSONObject clip = edges.add("video", "Video", "content://detail", 0, 10, 100);
            put(clip, "reverse", reverse);
            int expected = source(clip, 61);
            edges.edge(clip, true, 40);
            edges.edge(clip, false, 80);
            ok(source(clip, 61) == expected, "edge trim continuity");
            edges.edge(clip, true, 0);
            edges.edge(clip, false, 150);
            ok(
                    start(clip) == 10
                            && end(clip) == 110
                            && source(clip, 61) == expected
                            && clip.optInt("timeOffset") == 0,
                    "recover source range");
            JSONObject photo = edges.add("image", "Picture", "content://other", 0, 130, 40);
            edges.edge(photo, true, 83);
            ok(start(photo) == 110, "edge stops at neighbor");
        }
        Timeline beats = new Timeline("Cuts", 640, 360, 24);
        JSONObject clip = beats.add("audio", "Beat", "content://beat", -1, 5, 50);
        beats.markers.put(
                obj("beat", true, "source", clip.optString("id"), "sampleFrame", 30, "at", 35));
        JSONObject tail = beats.split(clip, 25);
        put(tail, "start", 38);
        beats.updateBeats();
        ok(beats.markers.optJSONObject(0).optInt("at") == 48, "beat follows split & move");
        put(tail, "reverse", true);
        beats.updateBeats();
        ok(beats.markers.optJSONObject(0).optInt("at") == 57, "beat follows reverse");
        trim(tail, 38, 55);
        beats.updateBeats();
        ok(beats.markers.length() == 0, "cut beat removed");
        JSONArray keys = new JSONArray();
        key(keys, obj("frame", 10, "value", 1));
        key(keys, obj("frame", 0, "value", 0));
        ok(curve(keys, 5, 0) == .5f, "smooth");
        key(keys, obj("frame", 0, "value", 0, "out", 1, "shape", "Bezier"));
        ok(curve(keys, 5, 0) == .875f, "bezier");
        for (String e : new String[] {"Smooth", "Ease", "Elastic", "Bounce", "Out", "Linear"})
            ok(Math.abs(ease(e, 0)) < .0001f && Math.abs(ease(e, 1) - 1) < .0001f, e);
        JSONObject c = obj("bands", obj("v", obj("gain", 3, "band", 1)), "v", 1);
        ok(value(c, "v", 0, 2, new float[] {0, .5f, 0}) == 2.5, "band modulation");
        put(
                c,
                "masks",
                new JSONArray()
                        .put(obj("frame", 0, "points", new JSONArray("[0,0,1,0,0,1]")))
                        .put(obj("frame", 2, "points", new JSONArray("[1,0,1,1,0,0]"))));
        ok(polygon(c, 1)[0] == .5f, "mask");
    }

    static void graphs() throws Exception {
        Context ctx = new Context();
        Bitmap left = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        left.eraseColor(0xffff0000);
        Bitmap right = left.copy(Bitmap.Config.ARGB_8888, true);
        right.eraseColor(0xff0000ff);
        JSONObject tr = TimelineGraph.make(null, true);
        try (TimelineGraph g = new TimelineGraph(ctx, tr)) {
            for (int i : new int[] {0, 1, 2, 1, 0}) {
                Bitmap result = g.render(left, right, i * .5f, 3, 30, null, null);
                int pixel = result.getPixel(0, 0);
                ok(
                        Math.abs((pixel & 255) - 127.5f * i) < 1.01
                                && Math.abs((pixel >> 16 & 255) - 127.5f * (2 - i)) < 1.01,
                        "transition " + i + " · " + Integer.toHexString(pixel));
            }
        }
        try (TimelineGraph passthrough = new TimelineGraph(ctx, TimelineGraph.make(null, false))) {
            ok(passthrough.render(left, null, 0, 1, 24, null, null).sameAs(left), "pass-through");
        }
        for (GraphDocument.Type type : TimelineGraph.LIBRARY) {
            try (TimelineGraph fx = new TimelineGraph(ctx, TimelineGraph.make(type, false))) {
                ok(fx.program != null, "graph " + type);
            }
        }
        JSONObject spec = TimelineGraph.make(GraphDocument.Type.INVERT, false);
        try (TimelineGraph fx = new TimelineGraph(ctx, spec)) {
            String key =
                    fx.doc.nodes().stream()
                                    .filter(n -> n.type == GraphDocument.Type.INVERT)
                                    .findFirst()
                                    .get()
                                    .id
                            + ".0";
            put(spec, key, 0);
            ok(
                    fx.render(left, null, 0, 1, 30, null, null).sameAs(left),
                    "static strength without keyframes");
            put(spec, key, 1);
            ok(
                    fx.render(left, null, 0, 1, 30, null, null).getPixel(0, 0) == 0xff00ffff,
                    "changed static strength");
        }
        Timeline t = new Timeline("Mix", 32, 32, 30);
        put(t.add("solid", "A", "", 0, 0, 20), "color", 0xffff0000);
        JSONObject b = put(t.add("solid", "B", "", 0, 20, 20), "color", 0xff0000ff);
        put(b, "transition", put(tr, "frames", 5));
        Timeline saved = new Timeline(t.data.toString());
        try (TimelineRenderer render =
                new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false)) {
            ok(render.render(saved, 18, 32, 32).getPixel(4, 4) == 0xffff0000, "A");
            int pixel = render.render(saved, 20, 32, 32).getPixel(4, 4);
            ok(Math.abs((pixel & 255) - 128) <= 1, "mixture");
            ok(render.render(saved, 22, 32, 32).getPixel(4, 4) == 0xff0000ff, "B");
            saved.toggleTrack(0);
            ok(!new Timeline(saved.data.toString()).enabled(0), "visibility survives reopening");
            ok(render.render(saved, 22, 32, 32).getPixel(4, 4) == 0xff000000, "hidden track");
            saved.toggleTrack(0);
            JSONObject adjust = saved.add("adjust", "Layer", "", 1, 0, 40);
            list(adjust, "fx").put(TimelineGraph.make(GraphDocument.Type.INVERT, false));
            ok(render.render(saved, 22, 32, 32).getPixel(4, 4) == 0xffffff00, "layer");
        }
    }

    static void colorAndTrack() throws Exception {
        String identity = "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";
        TimelineGrade.Cube lut = new TimelineGrade.Cube(new StringReader(identity));
        ok(lut.sample(55, 233, 19, 1) == 0x37e913, "3D LUT interpolation");
        try {
            new TimelineGrade.Cube(new StringReader("LUT_3D_SIZE 2\n1 0 0"));
            throw new AssertionError("missing entries");
        } catch (IllegalArgumentException expected) {
        }
        Bitmap img = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        img.eraseColor(0xff37e913);
        ok(new TimelineGrade(obj(), lut).apply(img).sameAs(img), "grade identity");
        ok(!new TimelineGrade(obj("LiftX", .5), null).apply(img).sameAs(img), "lift");
        TimelineTracker tracker = new TimelineTracker(64, 64, 22, 30);
        for (int i = 0; i < 5; i++) {
            img.eraseColor(0xff000000);
            for (int x = -3; x <= 3; x++)
                for (int y = -3; y <= 3; y++)
                    img.setPixel(22 + x + i * 4, 30 + y - i * 3, 0xffffffff);
            tracker.frame(img);
            if (i == 0) tracker.seed();
            else
                ok(
                        tracker.advance() && tracker.x == 22 + i * 4 && tracker.y == 30 - i * 3,
                        "tracker");
        }
    }

    static void audio() throws Exception {
        Context ctx = new Context();
        TimelineAudio a = new TimelineAudio(ctx);
        String src = "content://timeline/" + UUID.randomUUID();
        File f = a.cacheFile(src);
        File wav = null;
        try {
            Timeline t = new Timeline("Sound", 640, 360, 30);
            JSONObject c = t.add("audio", "Kick", src, -1, 15, 30);
            ByteBuffer samples = ByteBuffer.allocate(176400).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < 44100; i++) {
                short left = (short) (i % 14700 < 3500 ? Math.sin(.012 * i) * 17500 : 0);
                samples.putShort(left).putShort((short)-left);
            }
            Files.write(f.toPath(), samples.array());
            a.load(c, () -> false);
            ok(a.get(c).beats(c, 30).size() == 3, "beat positions");
            ok(a.bands(t, 0)[0] == 0 && a.bands(t, 15)[0] > .4, "band timing");
            wav = a.wave(t, () -> false);
            byte[] bytes = Files.readAllBytes(wav.toPath());
            ok(bytes.length == 44 + 264600 && bytes[22]==2 && bytes[32]==4 && bytes[0] == 'R', "duration");
            ok(
                    Arrays.equals(
                            Arrays.copyOfRange(bytes, 44 + 88200, bytes.length), samples.array()),
                    "stereo audio offset");
            put(c, "reverse", true);
            try (TimelineAudio.Mixer mix = a.new Mixer(t)) {
                byte[] part = new byte[77*4];
                ok(mix.mix(mix.pos(15)+500, part)==77,"reverse sample count");
                for (int j=0;j<77;j++) {
                    int srcPos=(44100-501-j)*4;
                    for (int bit=0;bit<4;bit++)
                        ok(part[j*4+bit]==samples.array()[srcPos+bit],"reverse retains stereo pair");
                }
            }
            put(c, "reverse", false);
            t.toggleTrack(-1);
            ok(
                    a.wave(t, () -> false) == null && a.bands(t, 15)[0] == 0,
                    "muted audio ignored for export and bands");
            t.toggleTrack(-1);
            ok(a.bands(t, 15)[0] > .4, "unmuted audio reactivated");
        } finally {
            f.delete();
            if (wav != null) wav.delete();
        }
    }

    static void history() throws Exception {
        File base = Files.createTempDirectory("timeline-history-").toFile();
        Context context =
                new Context() {
                    @Override
                    public File getFilesDir() {
                        return base;
                    }
                };
        TimelineStore store = new TimelineStore(context);
        String project = TimelineStore.uid();
        try {
            for (int i = 0; i < 45; i++) {
                Timeline data = new Timeline("Version " + i, 640, 360, 30);
                data.add("solid", "Clip", "", 0, 0, 5 + i);
                store.save(project, data.data.toString());
            }
            List<File> versions = store.history(project);
            ok(versions.size() == 40, "history cap");
            ok(store.load(project).duration() == 49, "latest history");
            ok(
                    store.projects().size() == 1
                            && store.projects().get(0).name().equals("Version 44"),
                    "project index");
            Files.write(versions.get(0).toPath(), new byte[] {'{'});
            ok(store.load(project).duration() == 48, "recover previous state");
            store.save(project, TimelineStore.read(versions.get(39)));
            ok(store.load(project).duration() == 10, "restore snapshot");
            store.saveEffect("My blur", TimelineGraph.make(GraphDocument.Type.BLUR, false));
            ok(store.effects().optJSONObject("My blur").has("graph"), "preset persistence");
        } finally {
            store.delete(project);
            new File(store.root, "effects.json").delete();
            store.root.delete();
            base.delete();
        }
        ok(!base.exists(), "project cleanup");
    }

    public static void main(String[] args) throws Exception {
        timing();
        graphs();
        colorAndTrack();
        audio();
        history();
        Context context = new Context();
        Timeline demo =
                new Timeline(
                        new String(
                                Files.readAllBytes(
                                        new File("../../examples/tidal-shift.touchsensor.json")
                                                .toPath()),
                                java.nio.charset.StandardCharsets.UTF_8));
        ok(demo.duration() == 180, "sample length");
        try (TimelineRenderer renderer =
                new TimelineRenderer(context, new TimelineAudio(context), true, () -> false)) {
            Bitmap first = renderer.render(demo, 0, 64, 36).copy(Bitmap.Config.ARGB_8888, true);
            Bitmap mid = renderer.render(demo, 60, 64, 36).copy(Bitmap.Config.ARGB_8888, true);
            Bitmap last = renderer.render(demo, 179, 64, 36);
            ok(
                    !first.sameAs(mid) && !last.sameAs(mid) && !first.sameAs(last),
                    "Tidal Shift sample frames");
        }
        exportFrames(demo);
        Timeline signal =
                new Timeline(
                        Files.readString(
                                java.nio.file.Path.of(
                                        "../../examples/signal-bloom.touchsensor.json")));
        ok(signal.clips.length() == 9 && signal.duration() == 486, "Signal Bloom structure");
        exportFrames(signal);
        System.out.println(
                "PASS Timeline: history, presets, Tidal Shift, cuts, JSON, curves, masks, 16"
                        + " effects, transition graphs, layers, LUT, tracking, beats and WAV sync");
    }

    static void exportFrames(Timeline sample) throws Exception {
        exportFrames(sample, 360);
    }

    static void exportFrames(Timeline sample, int proxy) throws Exception {
        Timeline small = new Timeline(sample.data.toString());
        put(small.data, "width", 96);
        put(small.data, "height", 54);
        put(small.data, "proxy", proxy);
        Context context = new Context();
        ProjectSettings settings = small.settings();
        ExportSettings options =
                new ExportSettings(
                        96,
                        54,
                        small.fps,
                        ExportSettings.Codec.H264,
                        12000000,
                        false,
                        5000,
                        true,
                        true,
                        true);
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<String> failure =
                new java.util.concurrent.atomic.AtomicReference<>();
        try (TimelineRenderer monitor =
                        new TimelineRenderer(
                                context, new TimelineAudio(context), false, () -> false);
                AdvancedExport job =
                        new AdvancedExport(
                                context,
                                null,
                                options,
                                settings,
                                null,
                                new ExportProgress(small.duration(), true),
                                small)) {
            job.prepare(
                    ready::countDown,
                    message -> {
                        failure.set(message);
                        ready.countDown();
                    });
            ok(
                    ready.await(5, java.util.concurrent.TimeUnit.SECONDS) && failure.get() == null,
                    "timeline prepare " + failure.get());
            java.lang.reflect.Method render =
                    AdvancedExport.class.getDeclaredMethod("frame", long.class, long.class);
            render.setAccessible(true);
            for (int i = 0; i < small.duration(); i++) {
                Bitmap exported = (Bitmap) render.invoke(job, i * 1000000L / small.fps, (long) i);
                Bitmap preview = monitor.render(small, i, 96, 54);
                ok(
                        exported.getWidth() == 96
                                && exported.getHeight() == 54
                                && exported.sameAs(preview),
                        "preview / export " + i);
            }
        }
        System.out.println(
                "PASS Timeline · "
                        + small.duration()
                        + "/"
                        + small.duration()
                        + " "
                        + sample.data.optString("name")
                        + " frames via preview and AdvancedExport");
    }
}
