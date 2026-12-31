package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.Bitmap;

import java.io.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Keep the encoder EGL context on its own thread. Scene GLSL can make another context current. */
final class DeliveryVideo implements AutoCloseable {
    private final ExecutorService codec =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "touchsensor-segment"));
    private final DeliveryPlan plan;
    private final RenderJournal journal;
    private final BooleanSupplier stop;
    private final ExportProgress progress;
    private final ExportSettings output;
    private LiveRecording.Encoder instance;
    private Future<?> pending;

    DeliveryVideo(
            DeliveryPlan p, RenderJournal job, ExportProgress progress, BooleanSupplier stop) {
        plan = p;
        journal = job;
        this.stop = stop;
        this.progress = progress;
        output = p.output(job.output());
    }

    private void join() throws IOException {
        if (pending == null) return;
        try {
            pending.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        } catch (ExecutionException e) {
            Throwable reason = e.getCause();
            if (reason instanceof IOException failure) throw failure;
            throw new IOException(
                    tr(
                            "Video encoder failed. Try a different codec or size.",
                            "Ошибка кодирования. Попробуй другой кодек или размер кадра."),
                    reason);
        } finally {
            pending = null;
        }
    }

    void encode(DeliveryFrames session, int start) throws IOException {
        int limit = plan.end(start);
        RenderJournal.check(stop);
        pending =
                codec.submit(
                        () -> {
                            instance = LiveRecording.segment(output, journal.staging());
                            return null;
                        });
        join();
        try {
            final long outputBase = (long) journal.output() * plan.frames;
            for (int index = start; index < limit;) {
                RenderJournal.check(stop);
                final int i = index;
                final int count = session.runLength(i, limit);
                Bitmap image = session.owned(i);
                index += count;
                boolean submitted = false;
                try {
                    join();
                    RenderJournal.check(stop);
                    pending =
                            codec.submit(
                                    () -> {
                                        try {
                                            for (int j = 0; j < count; j++) {
                                                RenderJournal.check(stop);
                                                progress.rendered(outputBase + i + j + 1, image);
                                                long pts = LiveRecording.frameTimeNs(i + j - start, output.frameRate);
                                                long encoding=RenderTrace.tick();
                                                if (j == 0) instance.encode(image, pts);
                                                else instance.repeat(pts);
                                                RenderTrace.metric(j==0?"delivery.encode":"delivery.repeat",encoding,i+j);
                                            }
                                        } finally {
                                            image.recycle();
                                        }
                                        return null;
                                    });
                    submitted = true;
                } finally {
                    if (!submitted) image.recycle();
                }
            }
            join();
            pending =
                    codec.submit(
                            () -> {
                                instance.finish(stop, plan.pts(limit - start), limit - start);
                                return null;
                            });
            join();
        } finally {
            release();
        }
        RenderJournal.check(stop);
        DeliveryMux.validate(journal.staging(), output, limit - start, stop);
        journal.commit(plan, start, stop);
    }

    private void release() throws IOException {
        try {
            join();
        } finally {
            pending =
                    codec.submit(
                            () -> {
                                if (instance != null)
                                    try {
                                        instance.close();
                                    } finally {
                                        instance = null;
                                    }
                            });
            join();
        }
    }

    @Override
    public void close() throws IOException {
        try {
            release();
        } finally {
            codec.shutdown();
        }
    }
}
