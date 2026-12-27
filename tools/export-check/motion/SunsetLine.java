package com.nodeframe.mobile;

import static com.nodeframe.mobile.CutStyle.*;
import static com.nodeframe.mobile.SunsetArt.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Portable Cut Edit example. Only the camera plates are baked. Each impact is a normal Timeline FX.
 */
public final class SunsetLine {
    static final String URI = "content://studio/Coast07.mp4";
    static final int COUNT = LENGTH * SHOTS;

    private static void impact(
            JSONObject shot, CutStyle style, int duration, float amount, int... at) {
        JSONObject fx = CutCue.make(style, shot, at, duration, CutCue.Shape.HIT);
        put(fx, fx.optString("cutNode") + ".1", amount);
        shot.optJSONArray("fx").put(fx);
    }

    static Timeline project() {
        Timeline t = new Timeline("Sunset Line", W, H, 30);
        String[] names = {
            "01 · Westbound", "02 · Golden hour", "03 · Window seat", "04 · Last train"
        };
        JSONObject[] clips = new JSONObject[SHOTS];
        for (int i = 0; i < SHOTS; i++) {
            JSONObject c = clips[i] = t.add("video", names[i], URI, 0, LENGTH * i, LENGTH);
            put(c, "id", "plate" + (i + 1));
            put(c, "sourceFrames", TAKE * SHOTS);
            put(c, "in", i * TAKE + HANDLE);
            put(c, "hasAudio", false);
        }
        CutVelocity.DROP.apply(clips[0], .58f);
        CutVelocity.KICK.apply(clips[1], .85f);
        CutVelocity.DIVE.apply(clips[2], .71f);
        CutVelocity.BUILD.apply(clips[3], .34f);
        put(clips[1], "transition", TimelineLooks.transition(13, 8));
        put(clips[2], "transition", TimelineLooks.transition(17, 9));
        put(clips[3], "transition", TimelineLooks.transition(15, 12));
        impact(clips[0], PUNCH, 10, .39f, 15, 45);
        impact(clips[0], RAYS, 14, .69f, 30);
        impact(clips[1], MANGA, 12, .84f, 75);
        impact(clips[1], JOLT, 9, .33f, 90, 105);
        impact(clips[2], RGB, 7, .55f, 135, 165);
        impact(clips[2], CutStyle.INK, 7, .88f, 150);
        impact(clips[3], HALO, 27, .62f, 195);
        BeatGrid.set(t, 0, 120);
        put(t.data.optJSONObject("beatGrid"), "snap", false);
        for (int f = 0; f < t.duration(); f += 15) CutOps.tap(t, f);
        return new Timeline(t.data.toString());
    }

    static void pack(Path video, Path archive) throws Exception {
        try (OutputStream out = Files.newOutputStream(archive)) {
            PortableProject.write(
                    out,
                    project().data.toString(),
                    new PortableProject.Source() {
                        public InputStream open(String uri, boolean lut) throws IOException {
                            ok(URI.equals(uri) && !lut, "unexpected asset");
                            return Files.newInputStream(video);
                        }

                        public String name(String uri) {
                            return "Coast07.mp4";
                        }

                        public String mime(String uri) {
                            return "video/mp4";
                        }
                    },
                    (i, n, k) -> {});
        }
    }

    static Timeline read(Path archive, Path video) throws Exception {
        Path dir = Files.createTempDirectory("sunset");
        try (InputStream in = Files.newInputStream(archive)) {
            var saved = PortableProject.read(in, dir.toFile(), (i, n, b) -> {});
            Path file = new File(saved.dir(), "0").toPath();
            if (video != null) ok(Files.mismatch(file, video) == -1, "media integrity");
            try (var stream = Files.newInputStream(file)) {
                byte[] signature = stream.readNBytes(8);
                ok(
                        signature[4] == 'f'
                                && signature[5] == 't'
                                && signature[6] == 'y'
                                && signature[7] == 'p',
                        "MP4 missing");
            }
            Timeline t = new Timeline(saved.project());
            ok(
                    t.duration() == COUNT && t.fps == 30 && t.video() == 2 && t.clips.length() == 4,
                    "example length");
            int signals = 0;
            String shared = t.clips.optJSONObject(0).optString("uri");
            ok(
                    shared.startsWith("content://" + PortableProject.AUTHORITY + "/"),
                    "unresolved media");
            for (JSONObject c : t.ordered()) {
                ok(c.optString("uri").equals(shared), "duplicate media");
                ok(c.has(Retime.FIELD), "missing velocity");
                JSONArray fx = c.optJSONArray("fx");
                for (int i = 0; i < fx.length(); i++) {
                    JSONObject spec = fx.optJSONObject(i);
                    ok(CutCue.editable(spec), "uneditable graph");
                    signals += CutCue.clocks(spec).length;
                }
            }
            ok(signals == 10 && t.markers.length() == 16, "cues and beat markers");
            return t;
        } finally {
            try (var paths = Files.walk(dir)) {
                paths.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
            }
        }
    }

    // Match the Android decoder hand-off and load only frames requested by the timeline.
    static Bitmap render(
            TimelineRenderer r,
            Timeline t,
            int at,
            RandomAccessFile media,
            byte[] bytes,
            int[] pixels)
            throws Exception {
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject c = t.clips.optJSONObject(i);
            if (at < start(c) - 6 || at >= end(c) + 6) continue;
            int f = (int) Retime.of(c).position(c, at - start(c));
            ok(
                    f >= i * TAKE && f < (i + 1) * TAKE,
                    "ran past shot handles " + i + " " + at + " " + f);
            long us = f * 1000000L / t.fps;
            String path = (r.export ? "fill:" + W + "x" + H + ":" : "") + c.optString("uri");
            if (r.seekCache.get(path, us, H, H) != null) continue;
            media.seek((long) f * bytes.length);
            media.readFully(bytes);
            int j = 0;
            for (int k = 0; k < pixels.length; k++)
                pixels[k] =
                        0xff000000
                                | (bytes[j++] & 255) << 16
                                | (bytes[j++] & 255) << 8
                                | bytes[j++] & 255;
            r.seekCache.put(
                    path, us, H, H, Bitmap.createBitmap(pixels, W, H, Bitmap.Config.ARGB_8888));
        }
        return r.render(t, at, W, H);
    }

    static void movie(Timeline t, String rgb, String out) throws Exception {
        Context ctx = new Context();
        EngineOptions.Frames.setCapacity(40L << 20);
        int[] pixels = new int[W * H], hashes = new int[COUNT];
        byte[] bytes = new byte[W * H * 3];
        try (var media = new RandomAccessFile(rgb, "r");
                var export = new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false);
                var preview =
                        new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false);
                var stream = new BufferedOutputStream(new FileOutputStream(out))) {
            for (int i = 0; i < COUNT; i++) {
                Bitmap b = render(export, t, i, media, bytes, pixels);
                int j = 0;
                int[] result = TopRaster.pixels(b);
                hashes[i] = Arrays.hashCode(result);
                for (int px : result) {
                    if (px >>> 24 != 255) throw new AssertionError("unexpected alpha " + i);
                    bytes[j++] = (byte) (px >> 16);
                    bytes[j++] = (byte) (px >> 8);
                    bytes[j++] = (byte) px;
                }
                stream.write(bytes);
            }
            for (int i = COUNT - 1; i >= 0; i--) {
                Bitmap b = render(preview, t, i, media, bytes, pixels);
                ok(Arrays.hashCode(TopRaster.pixels(b)) == hashes[i], "preview drift " + i);
            }
            System.err.println(
                    "PASS Sunset Line · 240 exported frames vs. 240 reverse-seek previews");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            read(Path.of("../../examples/sunset-line.touchsensor.zip"), null);
            System.out.println(
                    "PASS Sunset Line · portable Cut Edit, one MP4, four shots, 10 hits, tempo and"
                        + " ramps");
            return;
        }
        if (args[0].equals("--pack")) pack(Path.of(args[1]), Path.of(args[2]));
        Timeline t = read(Path.of(args[2]), Path.of(args[1]));
        if (args.length > 3) movie(t, args[3], args[4]);
    }
}
