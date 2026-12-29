package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.SystemClock;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;

/** Run the compiled scheduler, renderer and store with two independently stepped queues. */
public final class PreviewScheduleCheck {
    public static void main(String[] args) {
        SystemClock.timeMs = 1000;
        TimelineActivity a = new TimelineActivity();
        TimelinePreview p = a.preview;
        a.frame = 7;
        a.preparingAudio = 1;
        p.schedule();
        a.drain();
        ok(p.status.frames() == 0, "blocked by pending audio");
        a.preparingAudio = 0;
        ExportService.busy = true;
        p.schedule();
        a.drain();
        ok(p.status.frames() == 0, "blocked by export");
        ExportService.busy = false;
        p.schedule();
        a.drain();
        ok(p.status.covers(0, 30) && a.starts == 0, "auto cache entire timeline without playing");
        int hits = MediaMetadataRetriever.returned + MediaMetadataRetriever.scaled;
        for (int i = 0; i < 30; i++) ok(p.read(p.sync(), i) != null, "missing frame");
        ok(MediaMetadataRetriever.returned + MediaMetadataRetriever.scaled == hits, "source re-read");
        p.clear();
        a.drain();
        ok(!p.automatic && p.status.frames() == 0, "clear and suspend");
        p.configure(4,128);
        a.cut.loop = new CutLoop(12, 18);
        p.prepareAndPlay();
        a.drain();
        ok(a.playing && a.starts == 1 && p.status.frames() == 6
                && p.status.covers(12,18), "auto-play only prepared loop");
        a.pause();
        a.cut.loop = null;
        p.prepareAndPlay();
        a.drain();
        ok(a.playing && a.starts == 2 && p.status.frames() == 30, "fill remaining frames");
        a.pause();
        PreviewProfile old = p.sync();
        a.revision++;
        a.request();
        a.drain();
        ok(!p.current(old) && p.read(old, 0) == null && p.status.frames() == 0, "edit isolation");
        p.prepareAndPlay();
        a.main.tasks.remove().run();
        a.started = false;
        a.pause();
        a.drain();
        ok(!p.waiting && a.starts == 2 && p.status.frames() == 0, "stopped activity");
        a.started = true;
        p.setAutomatic(true);
        a.main.tasks.remove().run();
        a.jobs.runOne();
        p.configure(8,512);
        a.drain();
        ok(p.read(p.sync(),15).getWidth() == 16 && p.status.frames() == 30, "late delivery");
        p.close();
        a.renderer.close();
        System.out.println("PASS Viewer scheduler · idle fill, no auto-start, A–B play, pause, clear, audio/export gates and stale callbacks");
    }
}

final class QueueWorker extends AbstractExecutorService {
    final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    public void execute(Runnable r) { tasks.add(r); }
    void runOne() { tasks.remove().run(); }
    public void shutdown() {}
    public List<Runnable> shutdownNow() { return List.of(); }
    public boolean isShutdown() { return false; }
    public boolean isTerminated() { return false; }
    public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
}

class TimelineActivity extends Context {
    final Handler main = new Handler();
    final QueueWorker jobs = new QueueWorker();
    final ExecutorService worker = jobs;
    final Timeline project = new Timeline("Scheduler",128,72,30);
    final TimelineRenderer renderer = FastPathCheck.renderer(false);
    final TimelineAudio sound = renderer.audio;
    final CutWorkspace cut = new CutWorkspace();
    final TimelineStrip strip = new TimelineStrip();
    final TimelineMonitor monitor = new TimelineMonitor();
    final TimelinePreview preview;
    final String current;
    BeatPanel beatPanel;
    TimelineGallery gallery;
    boolean started=true, playing, destroyed, rendering, pendingEdit;
    int starts, frame, revision, playback, preparingAudio;

    TimelineActivity() {
        project.add("video","movie","content://test",0,0,30);
        MediaMetadataRetriever.w=128;
        MediaMetadataRetriever.h=72;
        MediaMetadataRetriever.fps=30;
        MediaMetadataRetriever.frames=30;
        current = project.data.toString();
        var loader = getClass().getClassLoader();
        Object editor = Proxy.newProxyInstance(loader, new Class[]{SharedPreferences.Editor.class},
                (self, method, args) -> method.getName().startsWith("put") ? self : null);
        var prefs = (SharedPreferences) Proxy.newProxyInstance(loader,
                new Class[]{SharedPreferences.class},
                (self, method, args) -> method.getName().equals("edit") ? editor : args[1]);
        preview = new TimelinePreview(this, prefs);
    }

    Timeline previewDocument(String model, int revision) { return project; }
    void pause() { preview.interrupt(); playing=false; }
    void toggle() { preview.interrupt(); playing=true; starts++; }
    boolean hasWindowFocus() { return true; }
    void closePanel() {}
    void request() { preview.demand(); preview.schedule(); }
    void message(String text) { throw new AssertionError(text); }

    void drain() {
        for (int i=0; i<1000; i++) {
            if (main.tasks.isEmpty() && jobs.tasks.isEmpty()) return;
            SystemClock.timeMs += 16;
            if (!main.tasks.isEmpty()) main.tasks.remove().run();
            if (!jobs.tasks.isEmpty()) jobs.runOne();
        }
        throw new AssertionError("scheduler never idle");
    }
}

class TimelineStrip { boolean dragging; void invalidate() {} }
class TimelineMonitor { CutFocus focus; MotionGizmo gizmo; WarpEditor warp; TimelineRegion region; }
class CutWorkspace { CutLoop loop; CutDeck deck = new CutDeck(); CutLoop loopForPlayback(){ return loop; } }
class CutDeck { boolean moving; }
class ExportService { static boolean busy; static boolean isRunning(){ return busy; } }
