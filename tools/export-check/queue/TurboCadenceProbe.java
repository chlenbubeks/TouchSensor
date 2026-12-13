package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import androidx.media3.common.Format;
import androidx.media3.common.util.TimestampIterator;
import androidx.media3.transformer.AssetLoader;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.SampleConsumer;
import java.util.ArrayList;
import java.util.List;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicReference;

final class TurboCadenceProbe {
    private static final ExportSettings.Codec CODEC = ExportSettings.Codec.H264;
    private static final int BITRATE = 8_000_000;
    private static final long STILL_MILLIS = 6789;

    public static void main(String[] args) throws Exception {
        boolean baseline = args.length == 1 && args[0].equals("--baseline");
        if (!baseline) {
            check(!((Boolean) get(ExportSettings.DEFAULT, "turbo")), "defaults use standard export");
            ExportSettings compat = new ExportSettings(0, 0, 0, CODEC, 0, true, 5000, true, true);
            check(!((Boolean) get(compat, "turbo")), "legacy constructor is not turbo");
            for (boolean optimized : new boolean[]{false, true}) {
                for (boolean turbo : new boolean[]{false, true}) {
                    ExportSettings option = options(ProjectSettings.DEFAULT, optimized, turbo, false);
                    boolean processing = (Boolean) invoke(option, "useOptimizedProcessing");
                    check(processing == (optimized || turbo), "optimized/turbo bit mapping");
                }
            }
        }

        GraphDocument graph = new GraphDocument();
        GraphDocument.Node solid = graph.add(GraphDocument.Type.CONSTANT, 0, 0);
        GraphDocument.Node animate = graph.add(GraphDocument.Type.LFO, 0, 0);
        check(graph.bindParameter(solid.id, 0, animate.id, "chan1"), "animated test graph binding");
        TopProgram program = graph.resolve(solid.id).program;
        check(program.animated, "test graph is animated");

        ProjectSettings[] projects = {
            ProjectSettings.DEFAULT,
            new ProjectSettings(1000, 1000, 60, ProjectSettings.DurationUnit.SECONDS, "2.375"),
            new ProjectSettings(720, 1280, 24, ProjectSettings.DurationUnit.FRAMES, "1"),
            new ProjectSettings(1366, 768, 59, ProjectSettings.DurationUnit.FRAMES, "371"),
            new ProjectSettings(1920, 1080, 120, ProjectSettings.DurationUnit.SECONDS, "0.001"),
            new ProjectSettings(1280, 720, 30, ProjectSettings.DurationUnit.FRAMES, "2147483647")
        };
        for (ProjectSettings project : projects) {
            for (boolean turbo : baseline ? new boolean[]{false} : new boolean[]{false, true}) {
                ExportSettings options = options(project, false, turbo, baseline);
                assertCadence(program, project, options, baseline);
            }
        }
        if (!baseline) {
            assertPreviewCostsOnly();
            assertCapacityLimits();
            assertReusesConservativeShader();
        }
        if (Boolean.getBoolean("touchsensor.probeQueue")) assertFrameLoader(program, baseline);
        if (Boolean.getBoolean("touchsensor.probeCover")) assertExportCover(baseline);
        System.out.println("PASS " + (baseline ? "baseline" : "Turbo/normal")
                + " exact frame timestamps, duration, rate/dimensions and settings");
    }

    private static ExportSettings options(ProjectSettings p, boolean optimized, boolean turbo, boolean baseline)
            throws Exception {
        if (baseline) return new ExportSettings(p.width, p.height, p.frameRate, CODEC,
                BITRATE, false, STILL_MILLIS, optimized, false);
        Constructor<ExportSettings> ctor = ExportSettings.class.getConstructor(int.class, int.class, int.class,
                ExportSettings.Codec.class, int.class, boolean.class, long.class, boolean.class,
                boolean.class, boolean.class);
        ExportSettings result = ctor.newInstance(p.width, p.height, p.frameRate, CODEC, BITRATE, false,
                STILL_MILLIS, optimized, false, turbo);
        check((Boolean) get(result, "turbo") == turbo, "turbo persistence flag");
        check(result.width == p.width && result.height == p.height && result.frameRate == p.frameRate,
                "options use unchanged project dimensions and rate");
        check(result.codec == CODEC && result.bitrateBitsPerSecond == BITRATE && !result.includeAudio
                && result.stillDurationMs == STILL_MILLIS && !result.suspendNodePreviews, "immutable export options");
        return result;
    }

    private static ExportProgress progress(long frames, boolean turbo, boolean baseline) throws Exception {
        if (baseline) return new ExportProgress(frames);
        Constructor<ExportProgress> ctor = ExportProgress.class.getDeclaredConstructor(long.class, boolean.class);
        ctor.setAccessible(true);
        return ctor.newInstance(frames, turbo);
    }

    private static void assertCadence(TopProgram program, ProjectSettings project,
                                      ExportSettings options, boolean baseline) throws Exception {
        boolean turbo = !baseline && (Boolean) get(options, "turbo");
        try (AdvancedExport export = new AdvancedExport(new Context(), program, options, project, null,
                progress(project.durationFrames(), turbo, baseline))) {
            CountDownLatch done = new CountDownLatch(1);
            AtomicReference<String> failure = new AtomicReference<>();
            export.prepare(done::countDown, message -> {
                failure.set(message);
                done.countDown();
            });
            check(done.await(5, TimeUnit.SECONDS), "preparation callback missing");
            check(failure.get() == null, String.valueOf(failure.get()));
            if (!baseline) {
                check((Boolean) get(export, "animated"), "real animation is always rendered at every frame");
                check((Integer) get(export, "waitMs") == (turbo ? 2 : 8), "shorter Turbo backpressure polling");
                check((get(get(export, "session"), "staticFrames") != null) == turbo, "Turbo forces optimized session");
                int expectedCapacity = turbo ? turboCapacity(project.width, project.height,
                        Runtime.getRuntime().maxMemory()) : 2;
                check(((Semaphore) get(export, "frameCapacity")).availablePermits() == expectedCapacity,
                        "bounded queue capacity selected on the real worker");
            }
            long count = project.durationFrames();
            long expectedDuration = (count * 1_000_000L + project.frameRate - 1) / project.frameRate;
            check((int) get(export, "width") == project.width && (int) get(export, "height") == project.height,
                    "encoded dimensions match original project");
            check((int) get(export, "sceneWidth") == project.width && (int) get(export, "sceneHeight") == project.height,
                    "rendered scene dimensions match original project");
            check((float) get(export, "frameRate") == project.frameRate, "whole FPS preserved");
            check((long) get(export, "totalFrames") == count, "frame count preserved");
            check((long) get(export, "durationUs") == expectedDuration, "project-span duration");
            TimestampIterator timestamps = (TimestampIterator) invoke(export, "timeline");
            check(timestamps.getLastTimestampUs() == (count - 1) * 1_000_000L / project.frameRate,
                    "last timestamp is exact and does not overflow");
            check(timestamps.getLastTimestampUs() < expectedDuration, "last timestamp lies inside project");
            long sampled = Math.min(count, 10000);
            for (long i = 0; i < sampled; i++) {
                check(timestamps.hasNext() && timestamps.next() == i * 1_000_000L / project.frameRate,
                        "exact presentation timestamp #" + i + " at " + project.frameRate + " fps");
            }
            check(timestamps.hasNext() == (sampled < count), "no frame count off-by-one");
            check(timestamps.copyOf().next() == 0L, "timestamp iterator copy restarts");
        }
    }

    private static void assertFrameLoader(TopProgram program, boolean baseline) throws Exception {
        ProjectSettings project = new ProjectSettings(320, 180, 59, ProjectSettings.DurationUnit.FRAMES, "31");
        for(boolean pressure : new boolean[]{false,true}) {
        for(int iter=0;iter<=5;iter++) {
        List<Long> baselinePts = null;
        for (boolean turbo : baseline ? new boolean[]{false} : new boolean[]{false, true}) {
            ExportProgress progress = progress(project.durationFrames(), turbo, baseline);
            try (AdvancedExport export = new AdvancedExport(new Context(), program,
                    options(project, true, turbo, baseline), project, null, progress)) {
                CountDownLatch ready = new CountDownLatch(1);
                export.prepare(ready::countDown, ignored -> ready.countDown());
                check(ready.await(5, TimeUnit.SECONDS) && export.getProgress() == 0, "fake loader preparation");
                Semaphore capacity = (Semaphore) get(export, "frameCapacity");
                List<Long> actual = new ArrayList<>();
                CountDownLatch done = new CountDownLatch(1);
                AtomicReference<Throwable> error = new AtomicReference<>();
                SampleConsumer consumer = new SampleConsumer() {
                    private boolean waiting;
                    private Bitmap stalled;
                    private TimestampIterator stalls;

                    @Override public int queueInputBitmap(Bitmap bitmap, TimestampIterator times) {
                        if (!waiting && pressure) {
                            waiting = true;
                            stalled = bitmap;
                            stalls = times;
                            return INPUT_RESULT_TRY_AGAIN_LATER;
                        }
                        if (pressure && (bitmap != stalled || times != stalls)) error.set(new AssertionError("retry changed ownership"));
                        waiting = false;
                        while (times.hasNext()) actual.add(times.next());
                        capacity.release();
                        return INPUT_RESULT_SUCCESS;
                    }

                    @Override public void signalEndOfVideoInput() { done.countDown(); }
                };
                AssetLoader.Listener listener = new AssetLoader.Listener() {
                    @Override public void onDurationUs(long duration) {
                        check(duration == project.timelineMicros(), "loader-reported duration");
                    }
                    @Override public void onTrackCount(int count) { check(count == 1, "loader-reported track count"); }
                    @Override public boolean onTrackAdded(Format format, int support) {
                        check(format.frameRate == 59f && format.width == 320 && format.height == 180,
                                "loader-reported FPS and dimensions");
                        return true;
                    }
                    @Override public SampleConsumer onOutputFormat(Format format) { return consumer; }
                    @Override public void onError(ExportException failure) {
                        error.set(failure);
                        done.countDown();
                    }
                };
                Class<?> loaderClass = Class.forName("com.nodeframe.mobile.AdvancedExport$FrameLoader");
                Constructor<?> constructor = loaderClass.getDeclaredConstructor(AdvancedExport.class, AssetLoader.Listener.class);
                constructor.setAccessible(true);
                long start=System.nanoTime();
                ((AssetLoader) constructor.newInstance(export, listener)).start();
                check(done.await(5, TimeUnit.SECONDS), "fake loader reached video EOS after forced retries");
                System.out.printf(java.util.Locale.US,"QUEUE\t%s\t%s\t%d\t%.3f%n",pressure,turbo,iter,(System.nanoTime()-start)/1e6);
                if (error.get() != null) throw new AssertionError(error.get());
                check(actual.size() == 31 && progress.snapshot().frame == 31, "fake loader queued every output frame");
                for (int frame = 0; frame < 31; frame++) {
                    check(actual.get(frame) == frame * 1_000_000L / 59, "fake loader production timestamp #" + frame);
                }
                if (baselinePts != null) check(baselinePts.equals(actual), "Turbo and normal deliver identical stream");
                baselinePts = actual;
            }
        }
        }}
        System.out.println("PASS actual frame loader under artificial consumer backpressure");
    }

    private static void assertExportCover(boolean baseline) throws Exception {
        int[][] cases = {
                {1080, 1080, 16, 9, 3, 0, 12, 8},
                {720, 1280, 16, 9, 5, 0, 10, 8},
                {1920, 1080, 9, 16, 0, 5, 8, 10},
                {1920, 1080, 16, 9, 0, 0, 15, 8},
        };
        Method scale = VideoExporter.GraphFrame.class.getDeclaredMethod("coverScale",
                int.class, int.class, int.class, int.class);
        scale.setAccessible(true);
        for (int[] test : cases) {
            int width = test[0], height = test[1], sw = test[2], sh = test[3];
            float computed = (Float) scale.invoke(null, width, height, sw, sh);
            check(Math.abs(computed - Math.max(width / (float) sw, height / (float) sh)) < 0.0001f,
                    "aspect-independent cover scale " + width + "x" + height);
            VideoPreview.fixture = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) {
                VideoPreview.fixture.setPixel(x, y, marker(x, y));
            }
            GraphDocument graph = new GraphDocument();
            GraphDocument.Node image = graph.add(GraphDocument.Type.IMAGE, 0, 0);
            image.uri = "content://host-fixture/image";
            GraphDocument.Node fit = graph.add(GraphDocument.Type.FIT, 0, 0);
            fit.setValue(4, width);
            fit.setValue(5, height);
            check(graph.connect(image.id, fit.id), "connect media to authored Fit");
            ProjectSettings settings = new ProjectSettings(width, height, 30,
                    ProjectSettings.DurationUnit.FRAMES, "1");
            for (boolean turbo : baseline ? new boolean[]{false} : new boolean[]{false, true}) {
                Bitmap exported = renderOne(TopProgram.compile(graph, image.id), settings, turbo, baseline);
                check(exported.getPixel(0, 0) == marker(test[4], test[5]), "first pixel center crop");
                check(exported.getPixel(width - 1, height - 1) == marker(test[6], test[7]), "last pixel center crop");
                check(exported.getWidth() == width && exported.getHeight() == height, "cover exact dimensions");
                if ((long) width * sh != (long) height * sw) {
                    Bitmap authored = renderOne(TopProgram.compile(graph, fit.id), settings, turbo, baseline);
                    check(authored.getPixel(0, 0) == 0xff000000, "authored Fit contain background still encodes");
                    check(authored.getPixel(width / 2, height / 2) != 0xff000000,
                            "authored Fit preserves visible content");
                }
            }
        }
        System.out.println("PASS square, portrait and 16:9 cover center crops through actual exporter, preserving authored Fit");
    }

    private static int marker(int x, int y) { return 0xff000025 | (x + 1) << 16 | (y + 1) << 8; }

    private static Bitmap renderOne(TopProgram program, ProjectSettings project,
                                    boolean turbo, boolean baseline) throws Exception {
        try (AdvancedExport export = new AdvancedExport(new Context(), program,
                options(project, false, turbo, baseline), project, null, progress(1, turbo, baseline))) {
            CountDownLatch ready = new CountDownLatch(1);
            export.prepare(ready::countDown, ignored -> ready.countDown());
            check(ready.await(5, TimeUnit.SECONDS) && export.getProgress() == 0, "cover renderer preparation");
            Method frame = AdvancedExport.class.getDeclaredMethod("frame", long.class, long.class);
            frame.setAccessible(true);
            return (Bitmap) frame.invoke(export, 0L, 0L);
        }
    }

    private static void assertCapacityLimits() throws Exception {
        check(turboCapacity(1920, 1080, 256L << 20) == 4, "1080p 256 MiB gains queue capacity");
        check(turboCapacity(1920, 1080, 64L << 20) == 2, "low heap keeps normal capacity");
        check(turboCapacity(3840, 2160, 256L << 20) == 2, "4K keeps normal capacity");
        check(turboCapacity(4096, 2048, 512L << 20) == 2, "byte cap bounds high heap");
        check(turboCapacity(640, 360, 512L << 20) == 4, "permit cap bounds even a small frame");
        check(turboCapacity(Integer.MAX_VALUE, Integer.MAX_VALUE, Long.MAX_VALUE) == 2,
                "capacity arithmetic does not overflow for dimensions outside current codec support");
    }

    private static int turboCapacity(int width, int height, long heapBytes) throws Exception {
        Method capacity = AdvancedExport.class.getDeclaredMethod("turboCapacity", int.class, int.class, long.class);
        capacity.setAccessible(true);
        return (Integer) capacity.invoke(null, width, height, heapBytes);
    }

    private static void assertReusesConservativeShader() throws Exception {
        GraphDocument graph = new GraphDocument();
        GraphDocument.Node shader = graph.add(GraphDocument.Type.GLSL, 0, 0);
        shader.text = "precision mediump float; void main() { gl_FragColor = vec4(1.0); }";
        TopProgram program = graph.resolve(shader.id).program;
        check(program.animated && program.root.frameInvariant, "compiler recognizes conservative shader case");
        ProjectSettings project = ProjectSettings.DEFAULT;
        for (boolean turbo : new boolean[]{false, true}) {
            try (AdvancedExport export = new AdvancedExport(new Context(), program,
                    options(project, false, turbo, false), project, null,
                    progress(project.durationFrames(), turbo, false))) {
                check((Boolean) get(export, "animated") != turbo, "Turbo can reuse provably unchanged shader");
                TimestampIterator fps = (TimestampIterator) invoke(export, "timeline");
                long count = 0;
                while (fps.hasNext()) {
                    long pts = fps.next();
                    check(pts == count++ * 1_000_000L / project.frameRate, "same cadence with single bitmap reuse");
                }
                check(count == project.durationFrames(), "single bitmap repeats at all project timestamps");
            }
        }
    }

    private static void assertPreviewCostsOnly() throws Exception {
        int sourceWidth = 720;
        int sourceHeight = 480;
        Bitmap raster = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888);
        for (boolean turbo : new boolean[]{false, true}) {
            ExportProgress progress = progress(13, turbo, false);
            SystemClock.timeMs = 10;
            progress.rendered(1, raster);
            int previewEdge = turbo ? 192 : 320;
            check(progress.snapshot().preview.getWidth() == previewEdge, "preview dimensions differ by throughput mode");
            SystemClock.timeMs = 510;
            progress.rendered(2, raster);
            check(progress.snapshot().previewFrame == (turbo ? 1 : 2), "preview throttle differs by mode");
            SystemClock.timeMs = 511;
            progress.rendered(13, raster);
            check(progress.snapshot().previewFrame == 13 && progress.snapshot().totalFrames == 13,
                    "final preview and full progress are preserved");
            check(raster.getWidth() == sourceWidth && raster.getHeight() == sourceHeight,
                    "thumbnail generation did not resize input encoded bitmap");
        }
    }

    private static Object get(Object instance, String name) throws Exception {
        Field field = instance.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(instance);
    }

    private static Object invoke(Object instance, String name) throws Exception {
        Method method = instance.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(instance);
    }

    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
}
