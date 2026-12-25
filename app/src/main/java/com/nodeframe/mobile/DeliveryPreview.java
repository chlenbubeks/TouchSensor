package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.IOException;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/**
 * Export inspector. Only the latest scrub request wins. Keep the GL session and its teardown on one
 * thread. Use transparent project frames here, before MP4 background compositing.
 */
final class DeliveryPreview implements AutoCloseable {
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "TouchSensor-framing"));
    private final Context app;
    private final TimelineAudio sound;
    private final String raw, target;
    private final int w, h, fps;
    private final BiConsumer<Integer, Bitmap> display;
    private Timeline timeline;
    private TimelineRenderer renderer;
    private TopProgram.Session session;
    private TopProgram graph;
    private volatile boolean closed;
    private volatile int wanted = -1;
    private boolean running;

    DeliveryPreview(
            Context ctx,
            TimelineAudio sound,
            ProjectSettings project,
            String raw,
            String target,
            BiConsumer<Integer, Bitmap> display) {
        this.app = ctx.getApplicationContext();
        this.sound = sound;
        this.raw = raw;
        this.target = target;
        this.display = display;
        int[] dims = project.previewSize(640);
        w = dims[0];
        h = dims[1];
        fps = project.frameRate;
    }

    synchronized void seek(int frame) {
        if (closed) return;
        wanted = frame;
        if (!running) {
            running = true;
            worker.execute(this::drain);
        }
    }

    private void drain() {
        while (!closed) {
            int at = wanted;
            Bitmap image = null;
            try {
                image = render(at);
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                release();
            }
            synchronized (this) {
                if (closed || wanted != at) {
                    if (image != null) image.recycle();
                    continue;
                }
                running = false;
            }
            display.accept(at, image);
            return;
        }
    }

    private Bitmap render(int at) throws IOException {
        if (target == null) {
            if (renderer == null) {
                timeline = new Timeline(raw);
                renderer = new TimelineRenderer(app, sound, true, () -> closed);
            }
            return renderer.render(timeline, at, w, h, true);
        }
        if (session == null) {
            graph = TopProgram.compile(GraphDocument.fromJson(raw), target);
            if (graph == null || graph.liveInput || graph.screenGrab) return null;
            session = new TopProgram.Session(app, true, null, true);
        }
        Bitmap b = session.render(graph, w, h, (long) at * 1000 / fps, at, fps);
        return b == null || closed ? null : b.copy(Bitmap.Config.ARGB_8888, false);
    }

    private void release() {
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
        if (session != null) {
            session.close();
            session = null;
        }
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        worker.execute(this::release);
        worker.shutdown();
    }
}
