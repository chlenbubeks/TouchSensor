package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * An actual video inside a Timeline package. The CSV and eight animated channels are editable in
 * the clip graph, and the camera plate uses a speed map.
 */
public final class RidgeFilm {
    private static final String uri = "content://studio/First-Light.mp4";
    private static final int W = 1280, H = 720;

    static Timeline scene() throws Exception {
        var clipPlan =
                Studio16Examples.plan(
                        Files.readString(Path.of("../../examples/ridge-line.touchsensor.json")),
                        "ridge-line");
        GraphDocument g = clipPlan.graph;
        JSONObject effect = obj("name", "Ridge Line");
        var curve = g.find("a").curve();
        for (var node : g.nodes()) {
            for (var binding : new HashMap<>(node.bindings()).entrySet()) {
                if (!binding.getValue().contains("Lift.")) continue;
                int index = binding.getKey();
                float initial = node.value(index);
                g.setBinding(node.id, index, null);
                String key = node.id + "." + index;
                for (int at : new int[] {0, 16, 22, 157, 162, 179})
                    key(
                            list(child(effect, "curves"), key),
                            obj(
                                    "frame",
                                    at,
                                    "value",
                                    initial + curve.sample(at, 0, 0),
                                    "shape",
                                    "Smooth"));
            }
        }
        g.remove("a");
        var video = g.add(GraphDocument.Type.IMAGE, 520, 1410);
        video.uri = "clip:A";
        g.renameNode(video.id, "ClipA");
        ok(g.connect(video.id, "finish", 3), "background socket");
        put(effect, "graph", parse(g.toJson()));
        Timeline t = new Timeline("North Ridge", W, H, 30);
        var c = t.add("video", "First Light", uri, 0, 0, 180);
        put(c, "nodes", effect);
        BeatGrid.set(t, 0, 120);
        put(child(t.data, "beatGrid"), "sub", 2);
        t.marker(30, "Lookout", 0xff5bede7);
        t.marker(90, "Ridge", 0xffffbc67);
        t.marker(150, "Summit", 0xffdd9dff);
        var rates = Retime.childKeys(Retime.create(c));
        double[] values = {1, .55, .63, 1.82, 1.37, .63, 1};
        while (rates.length() > 0) rates.remove(0);
        for (int i = 0; i < values.length; i++)
            rates.put(obj("frame", i * 30, "value", values[i], "shape", "Smooth"));
        t = new Timeline(t.data.toString());
        var shot = t.clips.optJSONObject(0);
        ok(Math.abs(Retime.of(shot).boundary(shot, 180) - 180) < .00001, "speed ramp duration");
        return t;
    }

    static void pack(Path video, Path archive) throws Exception {
        try (OutputStream output = Files.newOutputStream(archive)) {
            PortableProject.write(
                    output,
                    scene().data.toString(),
                    new PortableProject.Source() {
                        public InputStream open(String ref, boolean lut) throws IOException {
                            ok(ref.equals(uri) && !lut, "unexpected dependency");
                            return Files.newInputStream(video);
                        }

                        public String name(String key) {
                            return "First-Light.mp4";
                        }

                        public String mime(String key) {
                            return "video/mp4";
                        }
                    },
                    (i, n, k) -> {});
        }
    }

    static Timeline reload(Path file, Path video) throws Exception {
        File temp = Files.createTempDirectory("ridge-film").toFile();
        try (InputStream input = Files.newInputStream(file)) {
            PortableProject.Saved saved = PortableProject.read(input, temp, (i, n, b) -> {});
            ok(saved.timeline(), "expected Timeline archive");
            ok(Files.mismatch(video, new File(saved.dir(), "0").toPath()) == -1, "unmodified MP4");
            var t = new Timeline(saved.project());
            String mapped = t.clips.optJSONObject(0).optString("uri");
            ok(
                    mapped.startsWith("content://" + PortableProject.AUTHORITY + "/")
                            && !mapped.equals(uri),
                    "video relink");
            return t;
        } finally {
            try (var files = Files.walk(temp.toPath())) {
                files.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
            }
        }
    }

    /**
     * Supply FFmpeg-decoded RGB at the cache boundary. Timing, composition and clip transforms
     * still run in TouchSensor's production renderer.
     */
    static void render(Timeline t, RandomAccessFile frames, String path, int[] picks)
            throws Exception {
        var c = t.clips.optJSONObject(0);
        Context ctx = new Context();
        EngineOptions.Frames.setCapacity(24L << 20);
        try (var r = new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false);
                OutputStream out =
                        picks == null
                                ? new BufferedOutputStream(new FileOutputStream(path))
                                : null) {
            byte[] data = new byte[W * H * 3];
            int[] pixels = new int[W * H];
            Map<Integer, Integer> signatures = new HashMap<>();
            for (int i = 0; i < (picks == null ? 180 : picks.length); i++) {
                int f = picks == null ? i : picks[i], sample = source(c, f);
                frames.seek((long) sample * data.length);
                frames.readFully(data);
                int j = 0;
                for (int p = 0; p < pixels.length; p++) {
                    pixels[p] =
                            0xff000000
                                    | ((data[j++] & 255) << 16)
                                    | ((data[j++] & 255) << 8)
                                    | (data[j++] & 255);
                }
                Bitmap input = Bitmap.createBitmap(pixels, W, H, Bitmap.Config.ARGB_8888);
                r.seekCache.put(
                        "fill:1280x720:" + c.optString("uri"),
                        sample * 1_000_000L / 30,
                        W,
                        W,
                        input);
                Bitmap b = r.render(t, f, W, H);
                ok(
                        b.getPixel(W / 2, 120) == input.getPixel(W / 2, 120),
                        "video changed outside overlay");
                int[] rgb = TopRaster.pixels(b);
                if (f == 0 || f == 179) ok(Arrays.equals(rgb, pixels), "residual opacity at " + f);
                if (f >= 22 && f <= 157) ok(!Arrays.equals(rgb, pixels), "missing overlay at " + f);
                Integer earlier = signatures.put(f, Arrays.hashCode(rgb));
                if (earlier != null)
                    ok(earlier.equals(signatures.get(f)), "non-deterministic seek");
                if (out == null) MotionCheck.save(b, path + "-" + f + ".png");
                else {
                    j = 0;
                    for (int px : rgb) {
                        data[j++] = (byte) (px >> 16);
                        data[j++] = (byte) (px >> 8);
                        data[j++] = (byte) px;
                    }
                    out.write(data);
                }
                b.recycle();
            }
            System.err.println(
                    "PASS restored portable video · "
                            + signatures.size()
                            + " clip frames · speed map, overlays and CSV");
        } finally {
            EngineOptions.Frames.setCapacity(0);
        }
    }

    static void exampleAssets() throws Exception {
        for (String name : new String[] {"first-light", "north-ridge"}) {
            Path directory = Files.createTempDirectory("import-check");
            try (InputStream input =
                    Files.newInputStream(Path.of("../../examples/" + name + ".touchsensor.zip"))) {
                var saved = PortableProject.read(input, directory.toFile(), (i, n, k) -> {});
                byte[] data = Files.readAllBytes(new File(saved.dir(), "0").toPath());
                if (name.equals("first-light")) {
                    var project = Studio16Examples.plan(saved.project(), name);
                    String mapped = project.graph.find("model").uri;
                    var resolver = new android.content.ContentResolver(mapped, data);
                    Context ctx =
                            new Context() {
                                public android.content.ContentResolver getContentResolver() {
                                    return resolver;
                                }
                            };
                    try (TopProgram.Session render =
                            new TopProgram.Session(ctx, true, null, true)) {
                        int[] start =
                                TopRaster.pixels(
                                        render.render(project.program, 480, 270, 0, 0, 30));
                        int[] end =
                                TopRaster.pixels(
                                        render.render(project.program, 480, 270, 5966, 179, 30));
                        ok(!Arrays.equals(start, end), "camera motion");
                        for (int color : start) ok((color >>> 24) == 255, "holes in the sky");
                        System.out.println(
                                "PASS "
                                        + name
                                        + " · "
                                        + GlbModel.load(ctx, mapped, false).describe());
                    }
                } else {
                    ok(
                            data.length > 10000
                                    && data[4] == 'f'
                                    && data[5] == 't'
                                    && data[6] == 'y'
                                    && data[7] == 'p',
                            "MP4 container");
                    Timeline t = new Timeline(saved.project());
                    var c = t.clips.optJSONObject(0);
                    ok(
                            c.optString("uri")
                                    .startsWith("content://" + PortableProject.AUTHORITY + "/"),
                            "local clip");
                    ok(
                            source(c, 60) != 60
                                    && t.markers.length() == 3
                                    && new BeatGrid(t).nearest(14) == 15,
                            "retiming and grid");
                    try (var graph = new TimelineGraph(new Context(), c.optJSONObject("nodes"))) {
                        ok(graph.doc.find("t").text.contains("NORTH RIDGE"), "embedded table");
                        ok(
                                graph.doc.find("finish").input(3) != null,
                                "clip is underneath the title");
                    }
                    System.out.println(
                            "PASS "
                                    + name
                                    + " · archived MP4, 3 markers, beat grid and clip graph");
                }
            } finally {
                try (var files = Files.walk(directory)) {
                    files.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            exampleAssets();
            Timeline t = scene();
            try (var effect =
                    new TimelineGraph(
                            new Context(), t.clips.optJSONObject(0).optJSONObject("nodes"))) {
                Bitmap bg = TimelineRenderer.blank(640, 360);
                bg.eraseColor(0xff8899aa);
                ok(bg.sameAs(effect.render(bg, null, 0, 0, 30, null, null)), "frame 0");
                ok(!bg.sameAs(effect.render(bg, null, 0, 90, 30, null, null)), "overlay");
                ok(bg.sameAs(effect.render(bg, null, 0, 179, 30, null, null)), "frame 179");
            }
            System.out.println(
                    "PASS North Ridge · clip graph with 8 animated channels, table and speed map");
            return;
        }
        Path video = Path.of(args[0]), archive = Path.of(args[1]);
        pack(video, archive);
        try (var frames = new RandomAccessFile(args[2], "r")) {
            int[] picks =
                    args.length > 4
                            ? Arrays.stream(args).skip(4).mapToInt(Integer::parseInt).toArray()
                            : null;
            render(reload(archive, video), frames, args[3], picks);
        }
    }
}
