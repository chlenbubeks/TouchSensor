package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;

import androidx.media3.common.Format;
import androidx.media3.common.util.TimestampIterator;
import androidx.media3.transformer.AssetLoader;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.SampleConsumer;

import org.json.JSONObject;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Host regression for the active-layer sweep, repeated timestamps, UI cache and exact kernels. */
public final class FastPathCheck {
    static final Context context = new Context();

    static TimelineRenderer renderer(boolean export) {
        return new TimelineRenderer(context, new TimelineAudio(context), export, () -> false);
    }

    static void schedule() throws Exception {
        Timeline t = new Timeline("Layers", 96, 54, 30);
        Random random = new Random(766);
        for (int i = 0; i < 150; i++) {
            int track = random.nextInt(5) - 2;
            t.add(
                    track < 0 ? "audio" : "solid",
                    "item",
                    "content://test",
                    track,
                    random.nextInt(400),
                    1 + random.nextInt(50));
        }
        t.toggleTrack(1);
        t.toggleTrack(-2);
        TimelineFrames plan = new TimelineFrames(t, t.ordered());
        for (int i = 0; i < 1500; i++) {
            int at = i < 500 ? i : i < 1000 ? 1000 - i : random.nextInt(450);
            plan.seek(at);
            var expected = new ArrayList<JSONObject>();
            for (JSONObject c : plan.ordered)
                if (track(c) >= 0 && t.enabled(track(c)) && active(c, at)) expected.add(c);
            ok(expected.equals(plan.visible), "visual order at " + at);
            expected.clear();
            for (int j = 0; j < t.clips.length(); j++) {
                JSONObject c = t.clips.optJSONObject(j);
                if (track(c) < 0 && t.enabled(track(c)) && active(c, at)) expected.add(c);
            }
            ok(expected.equals(plan.audio), "audio order at " + at);
        }
        System.out.println(
                "PASS active layers and original audio summation order across 1500 forward, reverse"
                        + " and random seeks");
    }

    static void runGuard() throws Exception {
        Timeline t = new Timeline("Runs", 96, 54, 30);
        JSONObject base = t.add("solid", "BG", "", 0, 0, 180);
        base.optJSONArray("fx").put(TimelineGraph.make(GraphDocument.Type.LEVEL, false));
        JSONObject top = t.add("solid", "top", "", 1, 40, 30);
        put(top, "opacity", .5f);
        put(top, "color", 0xff62cc84);
        JSONObject b = t.add("solid", "next", "", 0, 180, 60);
        put(b, "transition", obj("frames", 10, "type", "DISSOLVE"));
        put(b, "color", 0xff202041);
        TimelineFrames plan = new TimelineFrames(t, t.ordered());
        ok(
                plan.run(0, 240) == 40 && plan.run(40, 240) == 30 && plan.run(70, 240) == 105,
                "run boundaries");
        ok(
                plan.run(175, 240) == 1 && plan.run(180, 240) == 1 && plan.run(185, 240) == 55,
                "transition handles");
        try (var fast = renderer(true);
                var ref = renderer(true)) {
            for (int i = 0; i < t.duration(); ) {
                int n = fast.runLength(t, i, t.duration());
                Bitmap held = fast.render(t, i, 96, 54);
                for (int j = 0; j < n; j++)
                    ok(held.sameAs(ref.render(t, i + j, 96, 54)), "run mismatch " + i + "+" + j);
                i += n;
            }
        }
        for (String key :
                new String[] {
                    "curves",
                    "bands",
                    "xyRoutes",
                    "masks",
                    "mesh",
                    "path",
                    "loop",
                    "enter",
                    "exit",
                    "parentId",
                    "plane",
                    "stabilize"
                }) {
            put(base, key, obj());
            ok(new TimelineFrames(t, t.ordered()).run(0, 40) == 1, "invalid static " + key);
            base.remove(key);
        }
        put(base, "shutterSamples", 3);
        ok(new TimelineFrames(t, t.ordered()).run(0, 40) == 1, "animated shutter");
        base.remove("shutterSamples");
        put(base.optJSONArray("fx").optJSONObject(0), "bands", obj());
        ok(new TimelineFrames(t, t.ordered()).run(0, 40) == 1, "audio-driven effect");
        Timeline slow = new Timeline("slow", 96, 54, 30);
        JSONObject c = slow.add("video", "v", "content://v", 0, 0, 40);
        ClipSpeed.apply(slow, c, .25, 0, false);
        plan = new TimelineFrames(slow, slow.ordered());
        for (int i = 0; i < 160; i++) ok(plan.run(i, 160) == 4 - i % 4, "slow clock " + i);
        System.out.println(
                "PASS 240/240 grouped frames against independent renders, transition handles,"
                        + " 0.25x, layered holds and dynamic guards");
    }

    static void plate() throws Exception {
        Timeline t = new Timeline("Moving foreground", 96, 54, 30);
        JSONObject bg = t.add("solid", "Background", "", 0, 0, 40);
        bg.optJSONArray("fx").put(TimelineGraph.make(GraphDocument.Type.BLUR, false));
        JSONObject layer = t.add("solid", "Overlay", "", 1, 0, 40);
        put(layer, "color", 0xfffd8000);
        put(
                layer,
                "curves",
                obj(
                        "opacity",
                        new org.json.JSONArray()
                                .put(obj("frame", 0, "value", 0))
                                .put(obj("frame", 39, "value", 1))));
        EngineOptions.Frames.setCapacity(8L << 20);
        long before = EngineOptions.cacheHits.get();
        try (var renderer = renderer(true);
                var reference = renderer(true)) {
            renderer.prepare(t);
            for (int j = 0; j < 40; j++) {
                ok(renderer.runLength(t, j, 40) == 1, "animated layer grouped");
                Bitmap a = renderer.render(t, j, 96, 54);
                ok(
                        a.sameAs(reference.render(t, j, 96, 54)),
                        "cached background changed composition");
                a.recycle();
            }
            ok(EngineOptions.cacheHits.get() - before == 39, "background was not reused");
        }
        ok(EngineOptions.Frames.bytes() == 0, "released plates");
        System.out.println(
                "PASS static layer reused 39 times behind a moving foreground, 40/40 identical"
                    + " pictures");
    }

    static void preview() throws Exception {
        EngineOptions.Frames.setCapacity(8L << 20);
        Timeline t = new Timeline("Replay", 96, 54, 30);
        JSONObject c = t.add("video", "movie", "content://test", 0, 0, 32);
        MediaMetadataRetriever.w = 96;
        MediaMetadataRetriever.h = 54;
        MediaMetadataRetriever.fps = 30;
        MediaMetadataRetriever.frames = 45;
        JSONObject fx = CutCue.make(CutStyle.JOLT, c, new int[] {0, 12, 24}, 10, CutCue.Shape.HIT);
        c.optJSONArray("fx").put(fx);
        CutLoop loop = new CutLoop(0, 32);
        try (var player = renderer(false);
                var ref = renderer(true)) {
            Bitmap[] rendered = new Bitmap[32];
            for (int i = 0; i < 32; i++) {
                rendered[i] = player.preview(t, i, 96, 54, loop);
                ok(rendered[i].sameAs(ref.render(t, i, 96, 54)), "first frame " + i);
            }
            Bitmap.reset();
            for (int i = 31; i >= 0; i--)
                ok(player.preview(t, i, 96, 54, loop) == rendered[i], "replay " + i);
            ok(player.previewHits == 32 && Bitmap.allocCount == 0, "no rerender on hit");
            ok(player.preview(t, 12, 48, 26, null).getWidth() == 48, "size");
            Timeline changed = new Timeline(t.data.toString());
            put(changed.clips.optJSONObject(0), "opacity", .25);
            ok(!player.preview(changed, 12, 96, 54, null).sameAs(rendered[12]), "edit");
            EngineOptions.Frames.setCapacity(0);
            long hits = player.previewHits;
            player.preview(changed, 12, 96, 54, null);
            ok(hits == player.previewHits && EngineOptions.Frames.bytes() == 0, "disabled");
        }
        System.out.println(
                "PASS A–B replay 32/32 hits with zero bitmap allocations, cache off, editor"
                        + " revision and size invalidation");
    }

    static void queue(boolean turbo) throws Exception {
        Timeline t = new Timeline("Queue", 96, 54, 59);
        for (int i = 0; i < 5; i++) {
            JSONObject c = t.add("solid", "Color", "", 0, i * 83, 83);
            put(c, "color", 0xff2e3700 + i);
        }
        ExportSettings opts =
                new ExportSettings(
                        96,
                        54,
                        59,
                        ExportSettings.Codec.H264,
                        8000000,
                        false,
                        5000,
                        true,
                        true,
                        turbo);
        ExportProgress progress = new ExportProgress(t.duration(), turbo);
        try (AdvancedExport job =
                new AdvancedExport(context, null, opts, t.settings(), null, progress, t)) {
            CountDownLatch ready = new CountDownLatch(1), done = new CountDownLatch(1);
            AtomicReference<Throwable> issue = new AtomicReference<>();
            job.prepare(
                    ready::countDown,
                    error -> {
                        issue.set(new AssertionError(error));
                        ready.countDown();
                    });
            ok(ready.await(4, TimeUnit.SECONDS) && issue.get() == null, "prepare " + issue.get());
            int[] frames = {0, 0};
            SampleConsumer consumer =
                    new SampleConsumer() {
                        Bitmap stalled;
                        TimestampIterator pending;

                        public int queueInputBitmap(Bitmap b, TimestampIterator times) {
                            try {
                                if (stalled == null) {
                                    stalled = b;
                                    pending = times;
                                    return INPUT_RESULT_TRY_AGAIN_LATER;
                                }
                                ok(b == stalled && times == pending, "retry");
                                frames[0]++;
                                stalled = null;
                                long start = frames[1] * 1_000_000L / t.fps;
                                ok(times.copyOf().next() == start, "copy start");
                                long last = -1;
                                while (times.hasNext()) {
                                    last = times.next();
                                    ok(last == frames[1] * 1_000_000L / t.fps, "timestamp " + last);
                                    ok(
                                            b.getPixel(0, 0) == 0xff2e3700 + frames[1] / 83,
                                            "wrong plate " + frames[1]);
                                    job.timelineFrameConsumed(++frames[1]);
                                }
                                ok(times.getLastTimestampUs() == last, "end");
                                return INPUT_RESULT_SUCCESS;
                            } catch (Throwable error) {
                                issue.set(error);
                                done.countDown();
                                return INPUT_RESULT_END_OF_STREAM;
                            }
                        }

                        public void signalEndOfVideoInput() {
                            done.countDown();
                        }
                    };
            AssetLoader.Listener listener =
                    new AssetLoader.Listener() {
                        public void onDurationUs(long us) {}

                        public void onTrackCount(int n) {}

                        public boolean onTrackAdded(Format f, int type) {
                            return true;
                        }

                        public SampleConsumer onOutputFormat(Format f) {
                            return consumer;
                        }

                        public void onError(ExportException e) {
                            issue.set(e);
                            done.countDown();
                        }
                    };
            var ctor =
                    Class.forName("com.nodeframe.mobile.AdvancedExport$FrameLoader")
                            .getDeclaredConstructor(
                                    AdvancedExport.class, AssetLoader.Listener.class);
            ctor.setAccessible(true);
            ((AssetLoader) ctor.newInstance(job, listener)).start();
            ok(done.await(5, TimeUnit.SECONDS), "frame credit deadlock");
            if (issue.get() != null) throw new AssertionError(issue.get());
            ok(
                    frames[0] == 10 && frames[1] == 415 && progress.snapshot().frame == 415,
                    "group count");
            System.out.println(
                    "PASS Media3 frame loader · 415/415 timestamps at 59 fps in 10 uploads, retry"
                            + " ownership and progress, turbo="
                            + turbo);
        }
    }

    static void pixels() {
        Random rnd = new Random(9622);
        for (int i = 0; i < 300000; i++) {
            int a = rnd.nextInt() | 0xff000000, b = rnd.nextInt() | 0xff000000;
            float t = i < 65536 ? i / 65536f : rnd.nextFloat();
            ok(RadialSampler.rgb(a, b, t) == ImpactRaster.opaqueMix(a, b, t), "byte interpolation");
        }
        for (int op = 0; op <= 20; op++)
            for (float mix : new float[] {.315f, 1}) {
                var table = new CompositePixels.Table(mix, op);
                for (int i = 0; i < 10000; i++) {
                    int a = rnd.nextInt() | 0xff000000, b = rnd.nextInt() | 0xff000000;
                    ok(
                            table.opaque(a, b) == CompositePixels.apply(a, b, mix, op),
                            "composite mode " + op);
                }
            }
        System.out.println(
                "PASS 300000 exact RGB interpolations and 420000 Composite checks across 21 blend"
                        + " modes");
    }

    static void formats() {
        MediaFormat f = new MediaFormat();
        MediaFormat.fields.clear();
        MediaFormat.fields.put("width", 1920);
        MediaFormat.fields.put("height", 1080);
        ok(VideoStreamReader.supports(f), "H264");
        MediaFormat.fields.put("color-transfer", 6);
        ok(!VideoStreamReader.supports(f), "PQ");
        MediaFormat.fields.remove("color-transfer");
        MediaFormat.codec = "video/hevc";
        MediaFormat.fields.put("profile", 2);
        ok(!VideoStreamReader.supports(f), "Main 10");
        MediaFormat.fields.put("profile", 1);
        ok(VideoStreamReader.supports(f), "Main 8");
        MediaFormat.fields.clear();
        MediaFormat.codec = "video/avc";
        float[][] corners = {{1, -1}, {-1, -1}, {-1, 1}, {1, 1}};
        for (int i = 0; i < 4; i++) {
            float[] b = StreamTexture.basis(i * 90);
            ok(b[0] - b[1] == corners[i][0] && b[2] - b[3] == corners[i][1], "orientation");
        }
        System.out.println(
                "PASS AVC/HEVC stream eligibility, HDR, Main 10 exclusions and four orientation"
                        + " matrices");
    }

    public static void main(String[] args) throws Exception {
        schedule();
        runGuard();
        plate();
        preview();
        pixels();
        formats();
        queue(false);
        queue(true);
    }
}
