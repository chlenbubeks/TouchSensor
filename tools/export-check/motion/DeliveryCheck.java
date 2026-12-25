package com.nodeframe.mobile;

import static com.nodeframe.mobile.DeliveryPlan.*;
import static com.nodeframe.mobile.DeliveryPlan.Mode.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.*;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;

import javax.imageio.ImageIO;

public final class DeliveryCheck {
    static DeliveryPlan timeline(Mode mode, int n, int rate) {
        Timeline t = new Timeline("Alpha", 80, 64, rate);
        put(t.add("solid", "Half", "", 0, 1, n - 1), "color", 0x80ff0080);
        return new DeliveryPlan(
                mode,
                "Test",
                t.settings(),
                ExportSettings.DEFAULT,
                List.of(
                        new Crop(1080, 1920, 0, 1, 2),
                        new Crop(1080, 1080),
                        new Crop(1920, 1080, 1, 0, 1.2f)),
                t.data.toString(),
                null,
                123456);
    }

    static void alpha() throws Exception {
        Context ctx = new Context();
        GraphDocument g = new GraphDocument();
        var color = g.add(GraphDocument.Type.CONSTANT, 0, 0);
        color.setValue(0, 1);
        color.setValue(1, 0);
        color.setValue(2, .5f);
        color.setValue(3, .5f);
        DeliveryPlan top =
                new DeliveryPlan(
                        PNG,
                        "Red",
                        new ProjectSettings(80, 64, 30, ProjectSettings.DurationUnit.FRAMES, "5"),
                        ExportSettings.DEFAULT,
                        null,
                        g.toJson(),
                        color.id,
                        222);
        for (DeliveryPlan original : new DeliveryPlan[] {timeline(PNG, 5, 30), top}) {
            DeliveryPlan p = DeliveryPlan.read(original.json());
            ok(p.file(0).endsWith(".zip") && !p.options.includeAudio && p.frames == 5, "png only");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ExportProgress progress = new ExportProgress(5);
            try (DeliveryFrames scene =
                    new DeliveryFrames(ctx, p, 0, new TimelineAudio(ctx), () -> false)) {
                PngSequence.write(bytes, p, scene::owned, progress, () -> false);
            }
            ok(
                    progress.snapshot().frame == 5 && progress.snapshot().previewFrame == 5,
                    "png progress");
            try (ZipInputStream in =
                    new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                for (int i = 0; i < p.frames; i++) {
                    ok(
                            in.getNextEntry().getName().equals("frames/00000" + (i + 1) + ".png"),
                            "ordered png");
                    var img = ImageIO.read(new ByteArrayInputStream(in.readAllBytes()));
                    ok(
                            img.getColorModel().hasAlpha()
                                    && img.getWidth() == 80
                                    && img.getHeight() == 64,
                            "image format");
                    int c = img.getRGB(21, 17);
                    if (i == 0 && p.cut != null) ok(c == 0, "transparent gap");
                    else
                        ok(
                                Math.abs((c >>> 24) - 128) <= 1
                                        && (c >>> 16 & 255) == 255
                                        && (c >>> 8 & 255) == 0
                                        && Math.abs((c & 255) - 128) <= 1,
                                "straight alpha " + Integer.toHexString(c));
                }
                ok(in.getNextEntry().getName().equals("sequence.json"), "manifest");
                ok(
                        new org.json.JSONObject(new String(in.readAllBytes())).getInt("fps") == 30,
                        "rate");
                ok(in.getNextEntry() == null, "frame count");
            }
        }
        int w = 513, h = 512;
        Random random = new Random(302);
        int[] raw = random.ints(w * h).toArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PngSequence.rgba(Bitmap.createBitmap(raw, w, h, Bitmap.Config.ARGB_8888), out, () -> false);
        var img = ImageIO.read(new ByteArrayInputStream(out.toByteArray()));
        ok(Arrays.equals(raw, img.getRGB(0, 0, w, h, null, 0, w)), "all components incl alpha");
        try {
            PngSequence.rgba(
                    Bitmap.createBitmap(raw, w, h, Bitmap.Config.ARGB_8888), out, () -> true);
            throw new AssertionError();
        } catch (InterruptedIOException expected) {
        }
    }

    static void journal() throws Exception {
        File root = Files.createTempDirectory("journal").toFile();
        try {
            for (int rate : new int[] {24, 25, 30, 50, 60, 90, 120, 240}) {
                DeliveryPlan p = timeline(FORMATS, 511, rate);
                RenderJournal j = RenderJournal.begin(root, p, obj());
                File dir = j.dir;
                DeliveryPlan loaded = DeliveryPlan.read(j.snapshot());
                ok(
                        loaded.total == 1533
                                && loaded.frames == 511
                                && loaded.outputs.get(2).x == 1
                                && loaded.outputs.get(0).zoom == 2,
                        "immutable crops");
                ok(
                        new HashSet<>(List.of(p.file(0), p.file(1), p.file(2))).size() == 3,
                        "unique files");
                int first = p.partSize;
                byte[] data = new byte[74145];
                for (int start = 0; start < p.frames; start = p.end(start)) {
                    new Random(start).nextBytes(data);
                    Files.write(j.staging().toPath(), data);
                    j.commit(p, start, () -> false);
                }
                Files.write(j.staging().toPath(), new byte[12]);
                ok(RenderJournal.jobs(root).size() == 1, "find job");
                j = RenderJournal.open(dir);
                ok(
                        j.recover(loaded, () -> false) == 511 && !j.staging().exists(),
                        "unpublished partial");
                try (RandomAccessFile v = new RandomAccessFile(j.part(first), "rw")) {
                    int b = v.read();
                    v.seek(0);
                    v.write(b ^ 4);
                }
                ok(
                        j.recover(loaded, () -> false) == first
                                && !j.part(first).exists()
                                && !j.part(2 * first).exists(),
                        "CRC prefix");
                Files.write(j.staging().toPath(), data);
                try {
                    j.commit(p, first, () -> true);
                    throw new AssertionError("cancel");
                } catch (InterruptedIOException expected) {
                }
                ok(j.recover(p, () -> false) == first, "stopped before commit");
                for (int start = first; start < p.frames; start = p.end(start)) {
                    Files.write(j.staging().toPath(), data);
                    j.commit(p, start, () -> false);
                }
                CRC32 published = new CRC32();
                published.update(data);
                j.publishing("folder", "name", data.length, published.getValue());
                j = RenderJournal.open(dir);
                ok(
                        j.pending().equals("name") && j.recover(p, () -> false) == 511,
                        "publish restart");
                ok(j.copied(new ByteArrayInputStream(data), () -> false), "finished before kill");
                ok(
                        !j.copied(
                                new ByteArrayInputStream(Arrays.copyOf(data, data.length - 1)),
                                () -> false),
                        "truncated destination");
                ok(
                        !j.copied(
                                new ByteArrayInputStream(Arrays.copyOf(data, data.length + 1)),
                                () -> false),
                        "larger replacement");
                data[40] ^= 1;
                ok(
                        !j.copied(new ByteArrayInputStream(data), () -> false),
                        "same length replacement");
                try {
                    j.copied(new ByteArrayInputStream(data), () -> true);
                    throw new AssertionError("cancel recovery");
                } catch (InterruptedIOException good) {
                }
                j.published(loaded);
                ok(
                        j.recover(p, () -> false) == 0 && j.ready() == 511 && j.output() == 1,
                        "next rendition");
                for (int i = 0; i < 511; i++)
                    ok(p.pts(i) == i * 1000000L / rate, "no duration drift");
                RenderJournal.remove(dir);
            }
        } finally {
            for (File dir : RenderJournal.jobs(root)) RenderJournal.remove(dir);
            root.delete();
        }
    }

    static void framing() {
        for (int w : new int[] {1080, 768, 3840, 1440})
            for (int h : new int[] {1920, 1080, 2560, 1440})
                for (float z : new float[] {1, 1.05f, 3, 8}) {
                    for (int i = 0; i <= 10; i++) {
                        var c = new Crop(1080, 1920, i / 10f, 1 - i / 10f, z);
                        RectF r = c.drawIn(w, h, c.width, c.height);
                        ok(
                                r.left <= 0 && r.top <= 0 && r.right >= 1080 && r.bottom >= 1920,
                                "no bars");
                        ok(
                                Math.abs((r.right - r.left) / (r.bottom - r.top) - (float) w / h)
                                        < .00001,
                                "uniform scale");
                    }
                }
    }

    static void inspector() throws Exception {
        List<Crop> outputs =
                List.of(
                        new Crop(1080, 1920, .2f, .4f, 1.25f),
                        new Crop(1080, 1080, .85f, .25f, 1),
                        new Crop(1920, 1080, .65f, .75f, 1.7f));
        for (Crop c : outputs)
            for (int w : new int[] {1080, 1920, 2560})
                for (int h : new int[] {1080, 1920, 2560})
                    for (int i = 1; i < 20; i++) {
                        float focus = i / 20f;
                        Crop b = c.scaleAt(w, h, 1.5f, focus, 1 - focus);
                        RectF before = c.drawIn(w, h, c.width, c.height);
                        RectF after = b.drawIn(w, h, c.width, c.height);
                        float x = c.width * focus, y = c.height * (1 - focus);
                        ok(
                                Math.abs(
                                                (x - before.left) / (before.right - before.left)
                                                        - (x - after.left)
                                                                / (after.right - after.left))
                                        < .00001,
                                "pinch x");
                        ok(
                                Math.abs(
                                                (y - before.top) / (before.bottom - before.top)
                                                        - (y - after.top)
                                                                / (after.bottom - after.top))
                                        < .00001,
                                "pinch y");
                        ok(
                                c.scaleAt(w, h, .01f, focus, focus).zoom == 1
                                        && c.scaleAt(w, h, 26f, focus, focus).zoom == 8,
                                "pinch bounds");
                    }
        Context ctx = new Context();
        DeliveryPlan t = timeline(PNG, 121, 30);
        var ready = new java.util.concurrent.LinkedBlockingQueue<int[]>();
        try (DeliveryPreview reader =
                new DeliveryPreview(
                        ctx,
                        new TimelineAudio(ctx),
                        t.project,
                        t.source,
                        null,
                        (at, b) -> {
                            ready.add(new int[] {at, b == null ? -1 : b.getPixel(5, 5) >>> 24});
                            if (b != null) b.recycle();
                        })) {
            reader.seek(120);
            ok(
                    Arrays.equals(
                            ready.poll(5, java.util.concurrent.TimeUnit.SECONDS),
                            new int[] {120, 128}),
                    "alpha preview");
            for (int i = 0; i < 2000; i++) reader.seek((i % 119) + 1);
            reader.seek(0);
            long deadline = System.nanoTime() + 5000000000L;
            int[] seen = null;
            while (System.nanoTime() < deadline) {
                seen = ready.poll(1, java.util.concurrent.TimeUnit.SECONDS);
                if (seen != null && seen[0] == 0) break;
            }
            ok(Arrays.equals(seen, new int[] {0, 0}), "scrub to transparent frame");
        }
        ready.clear();
        var g = new GraphDocument();
        var color = g.add(GraphDocument.Type.CONSTANT, 0, 0);
        color.setValue(3, .5f);
        try (DeliveryPreview reader =
                new DeliveryPreview(
                        ctx,
                        null,
                        t.project,
                        g.toJson(),
                        color.id,
                        (at, b) -> {
                            ready.add(new int[] {at, b == null ? -1 : b.getPixel(6, 6) >>> 24});
                            if (b != null) b.recycle();
                        })) {
            reader.seek(17);
            ok(
                    Arrays.equals(
                            ready.poll(5, java.util.concurrent.TimeUnit.SECONDS),
                            new int[] {17, 128}),
                    "transparent graph preview");
        }
        System.out.println(
                "PASS export inspector · 513 pinch points, 2,000 rapid seeks and independent alpha"
                        + " preview for both project types");
    }

    static void pixels() throws Exception {
        Context ctx = new Context();
        List<Crop> outputs =
                List.of(
                        new Crop(1080, 1920, .05f, 1, 1.1f),
                        new Crop(1080, 1080, .85f, .25f, 1),
                        new Crop(1920, 1080, 1, .75f, 1.7f));
        for (int angle : new int[] {0, 90}) {
            GraphDocument g = new GraphDocument();
            var ramp = g.add(GraphDocument.Type.RAMP, 0, 0);
            ramp.setValue(1, angle);
            for (int i = 7; i <= 9; i++) ramp.setValue(i, .25f);
            var project =
                    new ProjectSettings(320, 180, 30, ProjectSettings.DurationUnit.FRAMES, "3");
            var snapshot =
                    new DeliveryPlan(
                            FORMATS,
                            "RGB",
                            project,
                            ExportSettings.DEFAULT,
                            outputs,
                            g.toJson(),
                            ramp.id,
                            216);
            var plan = DeliveryPlan.read(snapshot.json());
            for (int j = 0; j < outputs.size(); j++)
                try (var renderer =
                        new DeliveryFrames(ctx, plan, j, new TimelineAudio(ctx), () -> false)) {
                    Bitmap b = renderer.owned(0);
                    Crop c = outputs.get(j);
                    ok(b.getWidth() == c.width && b.getHeight() == c.height, "encoded canvas size");
                    double cover = Math.max(c.width / 320., c.height / 180.) * c.zoom;
                    int[] row = new int[c.width];
                    for (int y = 0; y < c.height; y++) {
                        b.getPixels(row, 0, c.width, 0, y, c.width, 1);
                        for (int x = 0; x < c.width; x++) {
                            double t =
                                    angle == 0
                                            ? (x + .5 + c.x * (320 * cover - c.width))
                                                    / (320 * cover)
                                            : (y + .5 + c.y * (180 * cover - c.height))
                                                    / (180 * cover);
                            if ((row[x] >>> 24) != 255
                                    || Math.abs((row[x] & 255) - (64 + 191 * t)) > 2)
                                throw new AssertionError(
                                        "incorrect crop or bars "
                                                + c.dimensions()
                                                + " at "
                                                + x
                                                + ","
                                                + y);
                        }
                    }
                    b.recycle();
                }
        }
        DeliveryPlan t = timeline(FORMATS, 5, 30);
        for (int j = 0; j < outputs.size(); j++)
            try (var renderer =
                    new DeliveryFrames(ctx, t, j, new TimelineAudio(ctx), () -> false)) {
                Bitmap b = renderer.owned(1);
                int center = b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
                ok((center >>> 24) == 255 && ((center >> 16) & 255) > 120, "alpha over black");
                for (int y : new int[] {0, b.getHeight() - 1})
                    for (int x : new int[] {0, b.getWidth() - 1})
                        ok(b.getPixel(x, y) == center, "solid reaches all corners");
                b.recycle();
            }
        System.out.println(
                "PASS raster crops · checked every pixel in two gradients at 1080×1920, 1080×1080,"
                        + " 1920×1080, plus timeline alpha");
    }

    static void statefulResume() throws Exception {
        Context ctx = new Context();
        GraphDocument g = new GraphDocument();
        var mod = g.add(GraphDocument.Type.MATH_ANIMATION, 0, 0);
        mod.setCurve(
                AnimationCurve.single(0, .27f, AnimationCurve.Shape.SMOOTH)
                        .put(new AnimationCurve.Key(77, 2.4f, AnimationCurve.Shape.CUBIC))
                        .put(new AnimationCurve.Key(151, .75f, AnimationCurve.Shape.LINEAR)));
        var lfo = g.add(GraphDocument.Type.AUDIO_LFO, 200, 0);
        var solid = g.add(GraphDocument.Type.CONSTANT, 400, 0);
        ok(g.bindParameter(lfo.id, 1, mod.id, "chan1"), "frequency modulation");
        ok(g.bindParameter(solid.id, 0, lfo.id, "chan1"), "signal input");
        solid.setBindingGain(0, .5f);
        solid.setBindingOffset(0, .5f);
        DeliveryPlan plan =
                new DeliveryPlan(
                        RECOVERABLE,
                        "Restart",
                        new ProjectSettings(80, 64, 30, ProjectSettings.DurationUnit.FRAMES, "151"),
                        ExportSettings.DEFAULT,
                        null,
                        g.toJson(),
                        solid.id,
                        187);
        DeliveryPlan copy = DeliveryPlan.read(plan.json());
        ok(copy.warm, "LFO needs phase history");
        TimelineAudio audio = new TimelineAudio(ctx);
        try (var a = new DeliveryFrames(ctx, plan, 0, audio, () -> false);
                var b = new DeliveryFrames(ctx, copy, 0, audio, () -> false)) {
            for (int i = 0; i < 120; i++) a.owned(i).recycle();
            b.warm(120, i -> {});
            Set<Integer> colors = new HashSet<>();
            for (int i = 120; i < 151; i++) {
                Bitmap x = a.owned(i), y = b.owned(i);
                ok(x.sameAs(y), "oscillator phase jump at " + i);
                colors.add(x.getPixel(7, 7));
                x.recycle();
                y.recycle();
            }
            ok(colors.size() > 10, "oscillator did not animate");
        }
        System.out.println(
                "PASS checkpoint · modulated oscillator matches uninterrupted render for all 31"
                        + " remaining frames");
    }

    static Bitmap compareNoise(DeliveryPlan p) throws Exception {
        Context ctx = new Context();
        try (var frames = new DeliveryFrames(ctx, p, 0, new TimelineAudio(ctx), () -> false)) {
            return frames.owned(3);
        }
    }

    static void policy() throws Exception {
        EngineOptions defaults = EngineOptions.current;
        GraphDocument g = new GraphDocument();
        var noise = g.add(GraphDocument.Type.NOISE, 0, 0);
        noise.setValue(9, 2);
        // Auto and compatible modes use the historical 480px grid.
        // Precision keeps the project grid even on hosts with no Vulkan.
        EngineOptions fp = new EngineOptions(EngineOptions.PRECISION, EngineOptions.AUTO, 3, false);
        DeliveryPlan plan;
        Bitmap reference;
        try (EngineOptions.Scope ignored = fp.applyToWorker()) {
            plan =
                    new DeliveryPlan(
                            RECOVERABLE,
                            "Policy",
                            new ProjectSettings(
                                    640, 72, 30, ProjectSettings.DurationUnit.FRAMES, "180"),
                            ExportSettings.DEFAULT,
                            null,
                            g.toJson(),
                            noise.id,
                            10);
            reference = compareNoise(plan);
        }
        ok(EngineOptions.effective() == defaults, "capture must not leak to UI");
        DeliveryPlan copy = DeliveryPlan.read(plan.json());
        ok(
                copy.engine.mode == EngineOptions.PRECISION
                        && copy.engine.decoder == EngineOptions.AUTO,
                "restore renderer and decoder");
        ok(copy.engine.cache == defaults.cache, "retain current RAM budget");
        Bitmap changed = compareNoise(copy);
        ok(!changed.sameAs(reference), "sensitive renderer fixture");
        changed.recycle();
        try (EngineOptions.Scope ignored = copy.engine.applyToWorker()) {
            Bitmap resumed = compareNoise(copy);
            ok(resumed.sameAs(reference), "grid changed across a resume");
            resumed.recycle();
            try (EngineOptions.Scope nested = defaults.applyToWorker()) {
                ok(EngineOptions.effective() == defaults, "nested scope");
            }
            ok(EngineOptions.effective() == copy.engine, "restore after nesting");
            var other = new java.util.concurrent.FutureTask<>(EngineOptions::effective);
            new Thread(other).start();
            ok(other.get() == defaults, "cross-thread contamination");
        }
        reference.recycle();
        ok(EngineOptions.effective() == defaults, "restore worker");
        var json = plan.json();
        json.remove("engine");
        ok(DeliveryPlan.read(json).engine == defaults, "upgrade old manifest");
        put(json, "engine", obj("mode", 9000, "decoder", 1));
        try {
            DeliveryPlan.read(json);
            throw new AssertionError("invalid policy");
        } catch (IllegalArgumentException expected) {
        }
        System.out.println(
                "PASS checkpoint policy · exact noise pixels across renderer change, decoder,"
                    + " thread isolation and legacy jobs");
    }

    static void inputs() throws Exception {
        var graph = new GraphDocument();
        var video = graph.add(GraphDocument.Type.VIDEO, 0, 0);
        video.uri = "content://input";
        var skip = graph.add(GraphDocument.Type.VIDEO, 0, 0);
        skip.uri = "content://obsolete";
        var plan =
                new DeliveryPlan(
                        RECOVERABLE,
                        "Input",
                        timeline(PNG, 5, 30).project,
                        ExportSettings.DEFAULT,
                        null,
                        graph.toJson(),
                        video.id,
                        0);
        var set = DeliveryInputs.collect(plan);
        ok(set.size() == 1 && set.containsKey(video.uri), "unconnected media");
        byte[] raw = new byte[2 * 1024 * 1024];
        new Random(781).nextBytes(raw);
        DeliveryInputs.Open source =
                (id, lut) ->
                        new ByteArrayInputStream(raw) {
                            public int read(byte[] b, int off, int count) {
                                return super.read(b, off, Math.min(701, count));
                            }
                        };
        DeliveryInputs.Status status = (i, n, b) -> {};
        var before = DeliveryInputs.scan(plan, source, status, () -> false);
        var context = new Context();
        var initial =
                new TimelineAudio(context, new DeliveryInputs.Versions(before))
                        .cacheFile(video.uri);
        ok(
                !initial.equals(new TimelineAudio(context).cacheFile(video.uri)),
                "preview cannot seed a verified mix");
        raw[317230] ^= 7;
        var replacement = DeliveryInputs.scan(plan, source, status, () -> false);
        ok(
                !initial.equals(
                        new TimelineAudio(context, new DeliveryInputs.Versions(replacement))
                                .cacheFile(video.uri)),
                "same-address replacement must invalidate verified PCM");
        ok(
                !DeliveryInputs.same(
                        before, DeliveryInputs.scan(plan, source, status, () -> false)),
                "same-size replacement between samples");
        raw[317230] ^= 7;
        ok(
                DeliveryInputs.same(before, DeliveryInputs.scan(plan, source, status, () -> false)),
                "restored source");
        try {
            DeliveryInputs.scan(plan, (id, lut) -> null, status, () -> false);
            throw new AssertionError("unreadable file");
        } catch (IOException expected) {
        }
        ok(
                initial.equals(
                        new TimelineAudio(
                                        context,
                                        new DeliveryInputs.Versions(
                                                DeliveryInputs.scan(
                                                        plan, source, status, () -> false)))
                                .cacheFile(video.uri)),
                "verified PCM reuse");
        File root = Files.createTempDirectory("source-pause").toFile();
        RenderJournal j = RenderJournal.begin(root, plan, null);
        try {
            boolean[] cancel = {false};
            try {
                j.checkInputs(
                        DeliveryInputs.scan(
                                plan, source, (i, n, b) -> cancel[0] = b > 0, () -> cancel[0]));
                throw new AssertionError("ignored cancel");
            } catch (InterruptedIOException expected) {
            }
            j = RenderJournal.open(j.dir);
            ok(
                    j.checkingInputs() && j.ready() == 0 && RenderJournal.jobs(root).size() == 1,
                    "pause while provider streams");
            try {
                j.recover(plan, () -> false);
                throw new AssertionError("no scan, no output");
            } catch (IOException expected) {
            }
            var copy = DeliveryPlan.read(j.snapshot());
            ok(
                    copy.title.equals(plan.title) && copy.target.equals(plan.target),
                    "frozen before reading");
            j.checkInputs(DeliveryInputs.scan(copy, source, status, () -> false));
            j = RenderJournal.open(j.dir);
            ok(!j.checkingInputs() && j.recover(plan, () -> false) == 0, "first verified scan");
            raw[100007] ^= 3;
            try {
                j.checkInputs(DeliveryInputs.scan(copy, source, status, () -> false));
                throw new AssertionError("source replaced after first scan");
            } catch (IOException expected) {
            }
            raw[100007] ^= 3;
            j.checkInputs(before);
            Files.write(new File(j.dir, "sources.json").toPath(), new byte[] {0});
            try {
                j.checkInputs(before);
                throw new AssertionError("retrusted damaged identity map");
            } catch (IOException expected) {
            }
        } finally {
            RenderJournal.remove(j.dir);
            root.delete();
        }
        System.out.println(
                "PASS pause before first part · interrupted scan, saved scene, restart, recheck,"
                    + " bad source map");
        Timeline cut = new Timeline("Cut", 640, 360, 30);
        String cube = UUID.randomUUID().toString();
        put(cut.add("video", "Shot", "content://input", 0, 0, 30), "colorGrade", obj("lut", cube));
        cut.add("video", "Other", "content://input", 0, 30, 30);
        cut.add("audio", "Track", "content://muted", -1, 0, 60);
        put(cut.data, "disabledTracks", obj("-1", true));
        var project =
                new DeliveryPlan(
                        RECOVERABLE,
                        "Cut",
                        cut.settings(),
                        ExportSettings.DEFAULT,
                        null,
                        cut.data.toString(),
                        null,
                        1);
        var refs = DeliveryInputs.collect(project);
        ok(
                refs.size() == 2 && refs.get(cube) && !refs.get(video.uri),
                "timeline dependency union " + refs);
        System.out.println(
                "PASS checkpoint inputs · all bytes, pipes, interrupted scan, source replacement,"
                        + " restored original, disabled tracks, LUTs");
    }

    public static void main(String[] args) throws Exception {
        inputs();
        policy();
        alpha();
        journal();
        framing();
        inspector();
        pixels();
        statefulResume();
        System.out.println(
                "PASS export · graph + timeline RGBA PNG (262,656 random pixels), 8 rates, CRC +"
                        + " interruption, queue, crop");
    }
}
