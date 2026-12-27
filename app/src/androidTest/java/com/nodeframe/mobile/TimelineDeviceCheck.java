package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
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
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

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
            if ("all".equals(mode) || "cut".equals(mode)) cutEditor();
            if ("all".equals(mode) || "art".equals(mode)) graphics();
            if ("all".equals(mode) || "video".equals(mode)) export(false);
            if ("all".equals(mode) || "audio".equals(mode)) export(true);
            if ("all".equals(mode) || "delivery".equals(mode))
                DeliveryDeviceCheck.run(getTargetContext(), this::report);
            check(
                    "all".equals(mode)
                            || "ui".equals(mode)
                            || "cut".equals(mode)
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

    // Window rotation, the second layout pass and the preview worker finish independently.
    // Poll on the instrumentation thread, keeping the UI thread free to do all three.
    private void awaitUi(String step, BooleanSupplier ready) throws InterruptedException {
        long until = SystemClock.uptimeMillis() + 15000;
        boolean[] done = new boolean[1];
        do {
            ui(() -> done[0] = ready.getAsBoolean());
            if (done[0]) return;
            Thread.sleep(50);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Timed out waiting for " + step);
    }

    private static View control(View view, String label) {
        if (!view.isShown()) return null;
        if (view.isClickable()
                && (TextUtils.equals(label, view.getContentDescription())
                        || view instanceof TextView text && TextUtils.equals(label, text.getText())))
            return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = control(group.getChildAt(i), label);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void click(View root, String label) {
        View target = control(root, label);
        check(target != null && target.isEnabled() && target.performClick(), "button " + label);
    }

    private static boolean settled(TimelineActivity a, boolean portrait) {
        check(!a.destroyed && !a.isFinishing(), "lost TimelineActivity during rotation");
        int width = a.column.getWidth(), height = a.column.getHeight();
        return a.started && width > 0 && height > 0
                && (portrait ? height > width : width > height)
                && a.cut.active == portrait && !a.column.isLayoutRequested()
                && a.monitor.getHeight() > 0 && a.strip.getHeight() > 0
                && !a.rendering && a.monitor.picture != null;
    }

    private static int centerPixel(TimelineActivity a) {
        Bitmap picture = a.monitor.picture;
        return picture.getPixel(picture.getWidth() / 2, picture.getHeight() / 2);
    }

    private static JSONObject impact(JSONObject clip) {
        var fx = clip.optJSONArray("fx");
        check(fx.length() == 1, "expected one impact");
        JSONObject hit = fx.optJSONObject(0);
        check(CutCue.editable(hit) && CutCue.style(hit) == CutStyle.LIGHT, "flash graph");
        check(CutCue.closest(hit, clip, 16) == 16, "impact frame");
        return hit;
    }

    private static void sendTouch(View key, long down, int action, float x) {
        MotionEvent event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, x, key.getHeight() / 2f, 0);
        try {
            key.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    private void beatKey(TimelineActivity a) throws InterruptedException {
        String title = tr("Tap to mark a beat", "Поставить бит касанием");
        awaitUi("beat key", () -> {
            View key = control(a.cut.deck.root, title);
            return key != null && key.getWidth() > 0;
        });
        ui(() -> {
            View key = control(a.cut.deck.root, title);
            float x = key.getWidth() / 2f;
            long down = SystemClock.uptimeMillis();
            sendTouch(key, down, MotionEvent.ACTION_DOWN, x);
            sendTouch(key, down, MotionEvent.ACTION_CANCEL, x);
            down = SystemClock.uptimeMillis();
            sendTouch(key, down, MotionEvent.ACTION_DOWN, x);
            sendTouch(key, down, MotionEvent.ACTION_MOVE, -key.getWidth());
            sendTouch(key, down, MotionEvent.ACTION_UP, -key.getWidth());
        });
        waitForIdleSync();
        ui(() -> {
            check(a.project.markers.length() == 0, "cancelled tap wrote a marker");
            a.seek(18);
            click(a.cut.deck.root, title);
            check(a.project.markers.length() == 1
                            && a.project.markers.optJSONObject(0).optInt("at") == 18,
                    "accessible click reused an abandoned touch");
            a.undo(false);
            a.seek(16);
            View key = control(a.cut.deck.root, title);
            float x = key.getWidth() / 2f;
            long down = SystemClock.uptimeMillis();
            sendTouch(key, down, MotionEvent.ACTION_DOWN, x);
            a.seek(19);
            sendTouch(key, down, MotionEvent.ACTION_UP, x);
        });
        waitForIdleSync();
        ui(() -> {
            check(a.project.markers.length() == 1
                            && a.project.markers.optJSONObject(0).optInt("at") == 16,
                    "tap must use contact frame");
            a.undo(false);
            a.seek(16);
            check(a.project.markers.length() == 0 && a.past.size() == 1, "tap undo");
        });
    }

    private void cutEditor() throws Exception {
        Context ctx = getTargetContext();
        TimelineStore store = new TimelineStore(ctx);
        String id = TimelineStore.uid();
        Timeline t = new Timeline("Cut device test", 320, 180, 30);
        String shot = t.add("solid", "Test shot", "", 0, 7, 54).optString("id");
        int original = 0xff16243a;
        store.save(id, t.data.toString());
        try {
            Intent launch = new Intent(ctx, TimelineActivity.class)
                    .putExtra("timeline", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            TimelineActivity a = (TimelineActivity) startActivitySync(launch);
            try {
                ui(()->a.rotation.stop());
                awaitUi("initial landscape", () -> settled(a, false));
                ui(() -> {
                    a.select(a.project.byId(shot));
                    put(a.clip(), "color", original);
                    a.changed();
                    a.seek(16);
                    click(a.topbar, tr("Rotate","Поворот"));
                });
                awaitUi("portrait deck", () -> settled(a, true)
                        && a.cut.deck.root.isShown() && a.cut.deck.root.getHeight() > 0);
                ui(() -> {
                    check(shot.equals(a.selected) && a.frame == 16, "selection on entry");
                    check(a.past.size() == 1 && !a.topbar.isShown(), "history on entry");
                    float middle = (a.strip.getWidth() + a.strip.gutter) / 2;
                    check(Math.abs(a.strip.x(a.frame) - middle) <= 1, "off-center playhead");
                    check(centerPixel(a) == original, "original picture");
                    click(a.cut.deck.root, tr("Beats", "Биты"));
                });
                beatKey(a);
                ui(() -> click(a.cut.deck.root, "FX"));
                awaitUi("FX cards", () -> {
                    View tile = control(a.cut.deck.root, CutStyle.LIGHT.label());
                    return tile != null && tile.getWidth() > 0;
                });
                ui(() -> {
                    View tile = control(a.cut.deck.root, CutStyle.LIGHT.label());
                    a.cut.deck.viewport.scrollTo(tile.getLeft(), 0);
                    click(a.cut.deck.root, CutStyle.LIGHT.label());
                });
                awaitUi("impact preview", () -> settled(a, true) && a.sidebar.isShown()
                        && a.properties.getHeight() > 0);
                ui(() -> {
                    check(!impact(a.clip()).optBoolean("off"), "impact initially disabled");
                    check(centerPixel(a) != original, "no visible flash");
                    click(a.inspector, tr("Bypass", "Отключить"));
                });
                awaitUi("bypassed preview", () -> settled(a, true));
                ui(() -> {
                    check(impact(a.clip()).optBoolean("off") && centerPixel(a) == original,
                            "bypass did not restore picture");
                    click(a.column, tr("Undo", "Отменить"));
                    check(!impact(a.clip()).optBoolean("off"), "undo bypass");
                    click(a.column, tr("Undo", "Отменить"));
                    check(a.clip().optJSONArray("fx").length() == 0, "undo impact");
                    click(a.column, tr("Redo", "Повторить"));
                    check(!impact(a.clip()).optBoolean("off"), "redo impact");
                    click(a.column, tr("Loop clip", "Зациклить клип"));
                    check(new CutLoop(7, 61).equals(a.cut.loopForPlayback()) && a.frame == 7,
                            "preview range");
                    a.seek(16);
                    click(a.column, tr("Rotate","Поворот"));
                });
                awaitUi("return to landscape", () -> settled(a, false) && a.topbar.isShown());
                ui(() -> {
                    check(a.cut.loopForPlayback() == null && !a.cut.deck.root.isShown(),
                            "portrait controls leaked");
                    check(shot.equals(a.selected) && a.frame == 16 && a.past.size() == 2,
                            "session on exit");
                    check(centerPixel(a) != original, "missing flash on return");
                });
                Timeline saved = store.load(id);
                check(saved.data.optInt("width") == 320 && saved.data.optInt("height") == 180
                                && saved.fps == 30 && saved.duration() == 61,
                        "rotation changed the delivery format");
                check(!impact(saved.byId(shot)).optBoolean("off"), "saved impact");
                report("PASS Cut Edit rotation, taps, preview, bypass, history, loop and saved project");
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
