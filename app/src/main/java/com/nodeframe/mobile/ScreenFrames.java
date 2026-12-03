package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** The newest screen image for preview sessions. The capture service owns publication. */
final class ScreenFrames {
    static final class Snapshot {
        final Bitmap bitmap;
        final long generation;

        private Snapshot(Bitmap bitmap, long generation) {
            this.bitmap = bitmap;
            this.generation = generation;
        }
    }

    private static volatile Snapshot latest = new Snapshot(null, 0);
    private static volatile Notifications notifications;

    private ScreenFrames() { }

    /** Transfers read-only use to the graph. The published bitmap must never be recycled or mutated. */
    static synchronized void publish(Bitmap frame) {
        if (frame == null || frame.isRecycled()) {
            throw new IllegalArgumentException("A live screen bitmap is required");
        }
        frame.setDensity(Bitmap.DENSITY_NONE);
        latest = new Snapshot(frame, latest.generation);
        Notifications events = notifications;
        if (events != null) events.enqueue(false);
    }

    static synchronized void clear() {
        latest = new Snapshot(null, latest.generation + 1);
        Notifications events = notifications;
        if (events != null) events.enqueue(true);
    }

    static Snapshot snapshot() {
        return latest;
    }

    static Bitmap current() {
        return latest.bitmap;
    }

    /** Called by previews from the main thread while they are visible. */
    static void subscribe(Consumer<Snapshot> observer) {
        if (notifications == null) notifications = new Notifications();
        notifications.observers.add(observer);
    }

    static void unsubscribe(Consumer<Snapshot> observer) {
        Notifications events = notifications;
        if (events != null) events.observers.remove(observer);
    }

    private static final class Notifications {
        private static final long UPDATE_INTERVAL_MS = 150;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final CopyOnWriteArraySet<Consumer<Snapshot>> observers = new CopyOnWriteArraySet<>();
        private final AtomicBoolean queued = new AtomicBoolean();
        private final Runnable dispatch = () -> {
            queued.set(false);
            Snapshot snapshot = latest;
            for (Consumer<Snapshot> observer : observers) observer.accept(snapshot);
        };

        private void enqueue(boolean immediate) {
            if (observers.isEmpty()) return;
            if (immediate) {
                main.removeCallbacks(dispatch);
                queued.set(true);
                main.post(dispatch);
            } else if (queued.compareAndSet(false, true)) {
                main.postDelayed(dispatch, UPDATE_INTERVAL_MS);
            }
        }
    }
}
