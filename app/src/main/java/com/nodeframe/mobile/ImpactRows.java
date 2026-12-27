package com.nodeframe.mobile;

import android.graphics.Bitmap;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A shared, bounded set of helpers for independent scanlines. Bitmap I/O stays on the requesting
 * thread. Workers operate on disjoint ranges of one stripe of straight ARGB pixels. Neither jobs
 * nor image storage survive a frame. Small tiles stay on the requesting thread.
 */
final class ImpactRows {
    private ImpactRows() {}

    private static final int HELPERS =
            Math.min(3, Math.max(0, Runtime.getRuntime().availableProcessors() - 1));
    private static final int STRIPE = 192 * 1024;

    // Lazily create the pool only for a multi-core device and a large enough render.
    private static final class Pool {
        static final ThreadPoolExecutor INSTANCE = create();

        private static ThreadPoolExecutor create() {
            ThreadPoolExecutor pool =
                    new ThreadPoolExecutor(
                            HELPERS,
                            HELPERS,
                            8,
                            TimeUnit.SECONDS,
                            new SynchronousQueue<>(),
                            run -> {
                                Thread t = new Thread(run, "TouchSensor-Impact");
                                t.setDaemon(true);
                                return t;
                            },
                            // When export and preview overlap, use the current thread.
                            new ThreadPoolExecutor.CallerRunsPolicy());
            pool.allowCoreThreadTimeOut(true);
            return pool;
        }
    }

    /** For transforms whose independent work units are digital lines or cell rows. */
    interface Range {
        void draw(int first, int end);
    }

    static void ranges(int size, int area, Range op) {
        if (HELPERS == 0 || area < 64 * 1024 || size < 8) {
            op.draw(0, size);
            return;
        }
        int parts = Math.min(size, 4 * (HELPERS + 1));
        new Band(
                        null,
                        0,
                        0,
                        parts,
                        (p, off, i) -> op.draw(size * i / parts, size * (i + 1) / parts))
                .draw();
    }

    static Bitmap render(TopEdit f, boolean copy, TopEdit.Row draw) {
        int width = f.w, height = f.h;
        if (HELPERS == 0 || height < 8 || width * height < 64 * 1024) return f.rows(copy, draw);
        int stripe = Math.min(height, Math.max(1, STRIPE / width));
        int[] pixels = new int[stripe * width];
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < height; y += stripe) {
            int count = Math.min(stripe, height - y);
            if (copy) f.src.getPixels(pixels, 0, width, 0, y, width, count);
            if (count < 8 || count * width < 24 * 1024) {
                for (int i = 0; i < count; i++) draw.draw(pixels, i * width, y + i);
            } else {
                new Band(pixels, width, y, count, draw).draw();
            }
            output.setPixels(pixels, 0, width, 0, y, width, count);
        }
        return output;
    }

    private static final class Band implements Runnable {
        final int[] pixels;
        final TopEdit.Row row;
        final int width, start, count, block;
        final AtomicInteger next = new AtomicInteger();
        final CountDownLatch finished = new CountDownLatch(HELPERS + 1);
        volatile Throwable failure;

        Band(int[] pixels, int width, int start, int count, TopEdit.Row row) {
            this.pixels = pixels;
            this.row = row;
            this.width = width;
            this.start = start;
            this.count = count;
            block = Math.max(1, count / (8 * (HELPERS + 1)));
        }

        @Override
        public void run() {
            try {
                int from;
                while (failure == null && (from = next.getAndAdd(block)) < count) {
                    int limit = Math.min(count, from + block);
                    for (int i = from; i < limit; i++) row.draw(pixels, i * width, start + i);
                }
            } catch (Throwable t) {
                failure = t;
            } finally {
                finished.countDown();
            }
        }

        void draw() {
            for (int i = 0; i < HELPERS; i++) Pool.INSTANCE.execute(this);
            run();
            boolean interrupted = false;
            for (; ; ) {
                try {
                    finished.await();
                    break;
                } catch (InterruptedException ex) {
                    // Do not publish or reuse a stripe while a helper might still be writing.
                    interrupted = true;
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
            if (failure instanceof Error err) throw err;
            if (failure instanceof RuntimeException ex) throw ex;
            if (failure != null) throw new IllegalStateException(failure);
        }
    }
}
