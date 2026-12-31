package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/** UI scheduling and status for both editor layouts. All storage and rendering stay on worker. */
final class TimelinePreview {
    private final TimelineActivity a;
    private final SharedPreferences prefs;
    private final PreviewStore store;
    private final ArrayList<TextView> buttons = new ArrayList<>();
    private PreviewSheet sheet;
    private final Runnable step = this::prepareOne;
    private boolean queued, working, streaming;
    boolean automatic, waiting, preparedPlayback;
    int choice, diskMB;
    private int waitingAt;
    private long lastInput, lastReport;
    private volatile long generation;
    private volatile PreviewProfile profile;
    PreviewStore.Status status = PreviewStore.Status.EMPTY;

    TimelinePreview(TimelineActivity a, SharedPreferences prefs) {
        this.a = a;
        this.prefs = prefs;
        choice = PreviewProfile.divisor(prefs.getInt("previewDivisor", 0));
        diskMB = PreviewProfile.limit(prefs.getInt("previewStorage", 512));
        automatic = prefs.getBoolean("autoPrepare", true);
        store = new PreviewStore(a.getCacheDir());
        sync();
    }

    PreviewProfile size(int d) {
        return PreviewProfile.make(a.project.settings(), a.revision, a.sound.loadedSources(),
                d, diskMB, Runtime.getRuntime().maxMemory());
    }

    static String name(int d) {
        return d == 0 ? tr("Auto", "Авто") : d == 1 ? tr("Full", "Полн.") : "1/" + d;
    }

    PreviewProfile sync() {
        if (profile == null || profile.revision() != a.revision) reset();
        else if (profile.audio() != a.sound.loadedSources()) {
            // An audio-driven effect changes once samples arrive. Preserve a pending play command.
            boolean resume = waiting;
            reset();
            waiting = resume;
        }
        return profile;
    }

    void button(LinearLayout parent) {
        TextView view = a.text("", 11, MINT);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(MEDIUM);
        view.setMaxLines(2);
        view.setBackground(ripple(a, TINT, 10));
        view.setOnClickListener(v -> show());
        view.setOnLongClickListener(v -> { prepareAndPlay(); return true; });
        buttons.add(view);
        parent.addView(view, a.dp(49), a.dp(35));
        parent.addView(new android.widget.Space(a), a.dp(4), 1);
        update();
    }

    private void update() {
        if (a.destroyed) return;
        boolean issue = status.problem() != PreviewStore.Problem.NONE;
        String count = issue ? "!" : a.project.clips.length() == 0
                || status.frames() == 0 && !automatic && !waiting ? ""
                : status.percent(profile.length()) + "%";
        String label = (waiting ? "▶" : name(choice)) + (count.isEmpty() ? "" : "\n" + count);
        for (TextView v : buttons) {
            if (!label.contentEquals(v.getText())) v.setText(label);
            v.setTextColor(issue ? ORANGE : waiting ? WHITE : MINT);
            v.setContentDescription(tr("Preview", "Предпросмотр") + " · " + label);
        }
        if (a.strip != null) a.strip.invalidate();
        if (sheet != null) sheet.update();
    }

    private void reset() {
        generation++;
        waiting = false;
        profile = size(choice);
        status = PreviewStore.Status.EMPTY;
        lastReport = 0;
        PreviewProfile key = profile;
        if (!a.destroyed) a.worker.execute(() -> { if (profile == key) store.select(key); });
        update();
    }

    void configure(int divisor, int megabytes) {
        if(RenderTrace.recording())RenderTrace.event("preview.quality divisor="+divisor+" storageMiB="+megabytes);
        choice = PreviewProfile.divisor(divisor);
        diskMB = PreviewProfile.limit(megabytes);
        prefs.edit().putInt("previewDivisor", choice).putInt("previewStorage", diskMB).apply();
        reset();
        a.request();
    }

    void setAutomatic(boolean enabled) {
        RenderTrace.event(enabled?"preview.auto.on":"preview.auto.off");
        automatic = enabled;
        prefs.edit().putBoolean("autoPrepare", enabled).apply();
        interrupt();
        update();
        schedule();
    }

    void clear() {
        RenderTrace.event("preview.clear");
        // A user-initiated clear must not instantly refill the temporary file.
        setAutomatic(false);
        reset();
        a.request();
    }

    void show() {
        RenderTrace.event("preview.settings");
        if (sheet != null || a.destroyed || a.isFinishing()) return;
        a.pause();
        sync();
        sheet = new PreviewSheet(a, this);
        sheet.show();
    }

    void dismissed(PreviewSheet target) {
        if (target == sheet) sheet = null;
    }

    void prepareAndPlay() {
        RenderTrace.event("preview.prepareAndPlay");
        if (a.playing) a.pause();
        if (waiting) {
            interrupt();
            return;
        }
        if (a.project.clips.length() == 0) { a.addMedia(); return; }
        if (ExportService.isRunning()) {
            a.message(tr("Wait for export to finish", "Дождись окончания экспорта"));
            return;
        }
        a.closePanel();
        sync();
        if (status.problem() != PreviewStore.Problem.NONE) reset();
        waiting = true;
        waitingAt = a.frame;
        lastInput = 0;
        update();
        schedule();
    }

    // Called on UI changes, including play/pause, dragging and switching editors.
    void interrupt() {
        generation++;
        a.main.removeCallbacks(step);
        queued = false;
        if (waiting) { waiting = false; update(); }
        stopStreaming();
    }

    private void stopStreaming() {
        if (!streaming || a.destroyed) return;
        streaming = false;
        a.worker.execute(() -> {
            if (a.renderer != null) a.renderer.video.streaming(false);
        });
    }

    PreviewProfile demand() {
        if (!a.playing) {
            lastInput = SystemClock.uptimeMillis();
            if (waiting && a.frame != waitingAt) waiting = false;
            if (working || queued || streaming) {
                generation++;
                a.main.removeCallbacks(step);
                queued = false;
                stopStreaming();
            }
        }
        return sync();
    }

    boolean current(PreviewProfile key) {
        return profile == key && key.audio() == a.sound.loadedSources();
    }

    private boolean allowed() {
        return (automatic || waiting) && a.started && !a.destroyed && !a.playing
                && a.project.clips.length() != 0 && a.beatPanel == null
                && !a.pendingEdit && a.preparingAudio == 0
                && a.monitor.focus == null && a.monitor.warp == null
                && a.monitor.region == null && a.monitor.gizmo == null
                && !a.strip.dragging && !a.cut.deck.moving && a.gallery == null
                && !ExportService.isRunning();
    }

    private boolean ready() {
        CutLoop loop = a.cut.loopForPlayback();
        return waiting && loop != null ? status.covers(loop.first(), loop.end())
                : status.frames() == profile.length();
    }

    /** The existing UI poll also re-arms us after an export, panel or edit has finished. */
    void schedule() {
        if (a.destroyed || !a.started) return;
        if (!allowed()) { stopStreaming(); return; }
        if (working || queued || a.rendering) return;
        sync();
        if (ready()) {
            stopStreaming();
            if (waiting && a.hasWindowFocus()) {
                waiting = false;
                update();
                preparedPlayback=true;
                a.toggle();
            }
            return;
        }
        if (status.problem() != PreviewStore.Problem.NONE) {
            stopStreaming();
            if (waiting) {
                waiting = false;
                update();
                a.message(PreviewSheet.problem(status.problem()));
            }
            return;
        }
        queued = true;
        long delay = waiting ? 0 : Math.max(0, lastInput + 400 - SystemClock.uptimeMillis());
        a.main.postDelayed(step, delay);
    }

    private void prepareOne() {
        queued = false;
        if (!allowed() || a.rendering || working) { stopStreaming(); return; }
        PreviewProfile key = sync();
        long token = generation;
        int cursor = a.frame;
        CutLoop loop = a.cut.loopForPlayback();
        boolean loopOnly = waiting && loop != null;
        String snapshot = a.current;
        boolean report = SystemClock.uptimeMillis() - lastReport >= 100;
        streaming = working = true;
        // Yield after each distinct frame so a seek never waits behind an entire movie.
        a.worker.execute(() -> {
            PreviewStore.Status next = null;
            if (token == generation && !a.destroyed && current(key)) {
                store.select(key);
                try {
                    int at = store.next(cursor, loop, loopOnly);
                    if (at >= 0 && !ExportService.isRunning()) {
                        Timeline frozen = a.previewDocument(snapshot, key.revision());
                        int end = Math.min(store.boundary(at), at + frozen.fps * 10);
                        if (loopOnly) end = Math.min(end, loop.end());
                        TimelineRenderer r = a.renderer;
                        RenderTrace.Frame trace=RenderTrace.begin("precompute",at,key.width(),key.height(),frozen.fps);
                        boolean ok=false;
                        try {
                            int run = r.runLength(frozen, at, end);
                            r.video.streaming(r.options.mode != EngineOptions.COMPATIBLE);
                            Bitmap frame = r.precompute(frozen, at, key.width(), key.height());
                            long writing=RenderTrace.tick();
                            if(trace!=null)RenderTrace.flag("run="+run);
                            if (token == generation && current(key) && !a.destroyed)
                                store.put(at, at + run, frame);
                            RenderTrace.span("store",writing);
                            ok=true;
                        } finally { RenderTrace.end(trace,ok?"bitmap":"error"); }
                    } else if (a.renderer != null) a.renderer.video.streaming(false);
                    if (report || at < 0 || store.problem != PreviewStore.Problem.NONE)
                        next = store.status();
                } catch (OutOfMemoryError memory) {
                    store.trim();
                    RenderTrace.error("precompute.oom",memory);
                    store.problem = PreviewStore.Problem.MEMORY;
                    next = store.status();
                } catch (Exception failure) {
                    if (token == generation) {
                        RenderTrace.error("precompute.failed",failure);
                        store.problem = PreviewStore.Problem.RENDER;
                        next = store.status();
                    }
                }
            }
            PreviewStore.Status progress = next;
            a.main.post(() -> {
                working = false;
                if (a.destroyed) return;
                if (profile == key && progress != null) {
                    status = progress;
                    lastReport = SystemClock.uptimeMillis();
                    update();
                }
                schedule();
            });
        });
    }

    /** Worker only. The ordinary live viewer takes over whenever the spool misses. */
    Bitmap resident(PreviewProfile key,int frame){
        return current(key) && store.profile==key ? store.resident(frame) : null;
    }

    Bitmap read(PreviewProfile key, int frame) {
        if (!current(key) || store.profile != key) return null;
        PreviewStore.Problem before = store.problem;
        Bitmap result = store.get(frame);
        if (before != store.problem) {
            PreviewStore.Status s = store.status();
            a.main.post(() -> { if (!a.destroyed && profile == key) { status = s; update(); } });
        }
        return result;
    }

    void prefetch(PreviewProfile key, int at, CutLoop loop, int session) {
        if (EngineOptions.Frames.budget() < 4L * key.width() * key.height()) return;
        int next = loop == null ? at + 1 : loop.frame(at, 1);
        if (next >= key.length()) return;
        a.worker.execute(() -> {
            if (!a.destroyed && a.playback == session && current(key)) read(key, next);
        });
    }

    void trim() { store.trim(); }
    void close() { store.close(); }
}
