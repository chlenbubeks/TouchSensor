package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Runs in the test APK only. Uses temporary projects, real Android Canvas and the AVC encoder. */
public final class TimelineDeviceCheck extends Instrumentation {
    private String mode;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        mode = arguments == null ? "all" : arguments.getString("mode", "all");
        start();
    }

    private void report(String text) {
        Bundle note = new Bundle();
        note.putString("stream", text + "\n");
        sendStatus(0, note);
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            if ("all".equals(mode) || "ui".equals(mode) || "regression".equals(mode)) editor();
            if ("all".equals(mode) || "art".equals(mode)) graphics();
            if ("all".equals(mode) || "video".equals(mode)) export(false);
            if ("all".equals(mode) || "audio".equals(mode)) export(true);
            if ("all".equals(mode) || "delivery".equals(mode))
                DeliveryDeviceCheck.run(getTargetContext(), this::report);
            check(
                    "all".equals(mode)
                            || "ui".equals(mode)
                            || "art".equals(mode)
                            || "video".equals(mode)
                            || "audio".equals(mode)
                            || "delivery".equals(mode)
                            || "regression".equals(mode),
                    "unknown mode");
            result.putString("stream", "PASS TimelineDeviceCheck " + mode + "\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAILED " + Log.getStackTraceString(failure) + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void ui(Runnable test) {
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(
                () -> {
                    try {
                        test.run();
                    } catch (Throwable failure) {
                        error.set(failure);
                    }
                });
        if (error.get() != null) throw new AssertionError(error.get());
    }

    private SeekBar slider(View view) {
        if (view instanceof SeekBar bar && "Test X".contentEquals(bar.getContentDescription()))
            return bar;
        if (view instanceof ViewGroup parent) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                SeekBar found = slider(parent.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void regression(TimelineActivity a) {
        Timeline t = new Timeline("Test", 320, 180, 30);
        JSONObject c = t.add("solid", "Green", "", 0, 0, 30);
        put(c, "enter", obj("frames", 12, "style", "Fade"));
        put(c, "exit", obj("frames", 12, "style", "Fade"));
        float[] opacity = new float[30];
        for (int i = 0; i < 30; i++) opacity[i] = MotionRig.at(c, i, 30, 160, 90, null).opacity;
        t.split(t.split(c, 4), 26);
        int changed = 0;
        for (JSONObject part : t.ordered()) {
            for (int i = Timeline.start(part); i < end(part); i++) {
                if (opacity[i] != MotionRig.at(part, local(part, i), 30, 160, 90, null).opacity)
                    changed++;
            }
        }
        report("Split fades, changed frames " + changed + " of 30 (expected 0)");
        JSONObject graphic = MotionClip.add(t, MotionClip.LIBRARY[0], 0, 60);
        put(graphic, "templateFps", 30);
        Timeline dest = new Timeline("Test 60", 320, 180, 60);
        JSONObject copy = MotionClip.insert(dest, graphic, 0);
        report("Two-second template at 60 fps, frames " + len(copy) + " (expected 120)");
        JSONObject lead = a.project.clips.optJSONObject(0);
        a.select(lead);
        writeValue(lead, "x", 0, 0, true);
        writeValue(lead, "x", len(lead) - 1, 1, true);
        a.changed();
        a.seek(Timeline.start(lead));
        a.panel("Test");
        a.tools.param(lead, "x", "Test X", 0, 1, 0, a::inspect);
        SeekBar slider = slider(a.inspector);
        check(slider != null && slider.getProgress() == 0, "initial slider");
        a.seek(end(lead) - 1);
        report("Keyframed slider after seek " + slider.getProgress() + " (expected 1000)");
        check(
                changed == 0 && len(copy) == 120 && slider.getProgress() == 1000,
                "timing regression");
        report("PASS split, template FPS and inspector synchronization");
    }

    private void editor() throws Exception {
        Context ctx = getTargetContext();
        TimelineStore store = new TimelineStore(ctx);
        String id = TimelineStore.uid();
        Timeline t = new Timeline("Device test", 320, 180, 30);
        store.save(id, t.data.toString());
        try {
            Intent launch =
                    new Intent(ctx, TimelineActivity.class)
                            .putExtra("timeline", id)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            TimelineActivity a = (TimelineActivity) startActivitySync(launch);
            try {
                waitForIdleSync();
                ui(
                        () -> {
                            check(a.column.getWidth() > a.column.getHeight(), "not landscape");
                            check(a.project.clips.length() == 0, "new project");
                            a.scenes.open();
                        });
                waitForIdleSync();
                Timeline scene =
                        new MotionScenes.Draft(MotionScenes.ALL[0], 30, true).build(320, 180, 30);
                ui(
                        () -> {
                            JSONObject lead = MotionScenes.insert(a.project, scene, 0);
                            a.changed();
                            a.select(lead);
                            a.seek(14);
                            a.graphics.edit();
                            check(a.clip() == lead, "selection");
                            a.split();
                            check(a.project.clips.length() == scene.clips.length() + 1, "split");
                            a.undo(false);
                            check(a.project.clips.length() == scene.clips.length(), "undo");
                            a.undo(true);
                            check(a.project.clips.length() == scene.clips.length() + 1, "redo");
                            a.fullscreen();
                            a.fullscreen();
                        });
                waitForIdleSync();
                check(store.load(id).clips.length() == scene.clips.length() + 1, "saved edit");
                report("PASS landscape editor, scene, split, undo, redo, full screen and reload");
                ui(() -> regression(a));
            } finally {
                ui(a::finish);
                waitForIdleSync();
            }
        } finally {
            store.delete(id);
        }
    }

    private void graphics() throws Exception {
        Context ctx = getTargetContext();
        int[] pixels = new int[160 * 90];
        for (MotionClip.Template spec : MotionClip.LIBRARY) {
            Bitmap image = MotionArt.render(MotionClip.settings(spec, 30), 40, 30, 160, 90, null);
            image.getPixels(pixels, 0, 160, 0, 0, 160, 90);
            int visible = 0;
            for (int p : pixels) if ((p >>> 24) > 0) visible++;
            check(visible > 0, "empty graphic " + spec.id());
            image.recycle();
        }
        report("PASS Android Canvas graphics " + MotionClip.LIBRARY.length);
        TimelineAudio audio = new TimelineAudio(ctx);
        try (TimelineRenderer preview = new TimelineRenderer(ctx, audio, false, () -> false);
                TimelineRenderer video = new TimelineRenderer(ctx, audio, true, () -> false)) {
            for (MotionScenes.Recipe recipe : MotionScenes.ALL) {
                Timeline scene = new MotionScenes.Draft(recipe, 30, true).build(160, 90, 30);
                Bitmap a = preview.render(scene, 15, 160, 90);
                Bitmap b = video.render(new Timeline(scene.data.toString()), 15, 160, 90);
                check(a.sameAs(b), "scene mismatch " + recipe.label());
                a.recycle();
                b.recycle();
            }
        }
        report("PASS scene midpoints, preview vs. export renderer " + MotionScenes.ALL.length);
    }

    private void export(boolean includeAudio) throws Exception {
        Context ctx = getTargetContext();
        File dest = File.createTempFile("check-", ".mp4", ctx.getCacheDir());
        String uri = "content://device-check/" + UUID.randomUUID();
        File tone = new TimelineAudio(ctx).cacheFile(uri);
        try {
            int size = 256, fps = 30, frames = 12;
            Timeline cut =
                    new MotionScenes.Draft(MotionScenes.ALL[0], frames, true)
                            .build(size, size, fps);
            if (includeAudio) {
                // Start with a known decoded 44.1 kHz buffer and test mixing and encoding
                // independently of a picker.
                int samples = TimelineAudio.RATE * frames / fps;
                ByteBuffer pcm =
                        ByteBuffer.allocate(samples * TimelineAudio.STRIDE)
                                .order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0; i < samples; i++) {
                    short sample =
                            (short) (10000 * Math.sin(2 * Math.PI * i * 440 / TimelineAudio.RATE));
                    pcm.putShort(sample).putShort((short) -sample);
                }
                try (FileOutputStream out = new FileOutputStream(tone)) {
                    out.write(pcm.array());
                }
                JSONObject audio = cut.add("audio", "Tone", uri, -1, 0, frames);
                put(audio, "reverse", true);
                cut.split(audio, 5);
            }
            CountDownLatch end = new CountDownLatch(1);
            AtomicReference<String> failure = new AtomicReference<>();
            ExportSettings options =
                    new ExportSettings(
                            size,
                            size,
                            fps,
                            ExportSettings.Codec.H264,
                            1000000,
                            includeAudio,
                            5000,
                            true,
                            true,
                            true);
            ui(
                    () ->
                            new VideoExporter(ctx)
                                    .startProject(
                                            null,
                                            null,
                                            Uri.fromFile(dest),
                                            options,
                                            cut.settings(),
                                            null,
                                            new ExportProgress(frames, true),
                                            cut,
                                            new VideoExporter.Listener() {
                                                public void onCompleted() {
                                                    end.countDown();
                                                }

                                                public void onError(String error) {
                                                    failure.set(error);
                                                    end.countDown();
                                                }
                                            }));
            check(end.await(180, TimeUnit.SECONDS), "export timeout");
            check(failure.get() == null, "AVC export " + failure.get());
            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(dest.getAbsolutePath());
                check(extractor.getTrackCount() == (includeAudio ? 2 : 1), "track count");
                int videoIndex = 0;
                if (includeAudio) {
                    if (extractor
                            .getTrackFormat(0)
                            .getString(MediaFormat.KEY_MIME)
                            .startsWith("audio/")) videoIndex = 1;
                    MediaFormat audio = extractor.getTrackFormat(1 - videoIndex);
                    check(
                            "audio/mp4a-latm".equals(audio.getString(MediaFormat.KEY_MIME)),
                            "AAC track");
                    check(
                            audio.getInteger(MediaFormat.KEY_SAMPLE_RATE) == TimelineAudio.RATE,
                            "audio sample rate");
                    extractor.selectTrack(1 - videoIndex);
                    check(
                            extractor.getSampleTime() >= 0 && extractor.advance(),
                            "non-empty AAC stream");
                    extractor.unselectTrack(1 - videoIndex);
                }
                MediaFormat fmt = extractor.getTrackFormat(videoIndex);
                check("video/avc".equals(fmt.getString(MediaFormat.KEY_MIME)), "AVC track");
                check(
                        fmt.getInteger(MediaFormat.KEY_WIDTH) == size
                                && fmt.getInteger(MediaFormat.KEY_HEIGHT) == size,
                        "square dimensions");
                extractor.selectTrack(videoIndex);
                extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                int count = 0;
                while (extractor.getSampleTime() >= 0) {
                    check(
                            Math.abs(extractor.getSampleTime() - count * 1000000L / fps) < 100,
                            "PTS at " + count);
                    count++;
                    if (!extractor.advance()) break;
                }
                check(count == frames, "encoded " + count + " frames");
                report(
                        "PASS AVC 256x256, 30 FPS, 12 timestamps in MP4, "
                                + (includeAudio ? "AAC 44100 Hz" : "silent")
                                + ", bytes "
                                + dest.length());
            } finally {
                extractor.release();
            }
        } finally {
            dest.delete();
            if (includeAudio) tone.delete();
        }
    }
}
