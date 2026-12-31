package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.os.SystemClock;

/** Publishes a bounded preview and frame counts from the exporter to the main thread. */
public final class ExportProgress {
    public enum Phase { PREPARING, RENDERING, ENCODING, SAVING, COMPLETE }

    private static final long PREVIEW_INTERVAL_MS = 334L;
    private static final int PREVIEW_MAX_EDGE = 320;
    private static final long TURBO_PREVIEW_INTERVAL_MS = 1_500L;
    private static final int TURBO_PREVIEW_MAX_EDGE = 192;

    private final long previewIntervalMs;
    private final int previewMaxEdge;

    private long frame;
    private long totalFrames;
    private long previewFrame;
    private Bitmap preview;
    private Phase phase = Phase.PREPARING;
    private long previewAttemptAt = Long.MIN_VALUE;
    private boolean stopped;
    private long copiedBytes;
    private long totalBytes;

    public ExportProgress() {
        this(0L);
    }

    public ExportProgress(long totalFrames) {
        this(totalFrames, false);
    }

    ExportProgress(long totalFrames, boolean turbo) {
        this.totalFrames = Math.max(0L, totalFrames);
        previewIntervalMs = turbo ? TURBO_PREVIEW_INTERVAL_MS : PREVIEW_INTERVAL_MS;
        previewMaxEdge = turbo ? TURBO_PREVIEW_MAX_EDGE : PREVIEW_MAX_EDGE;
    }

    public synchronized void rendering(long frame, long totalFrames) {
        if (stopped || phase.ordinal() >= Phase.SAVING.ordinal()) return;
        if (totalFrames > 0) this.totalFrames = totalFrames;
        if (frame > 0) {
            this.frame = Math.max(this.frame, frame);
            phase(Phase.RENDERING);
        }
    }

    /** Call before the renderer transfers ownership of its frame. The full frame stays with the caller. */
    public void rendered(long frame, Bitmap source) {
        if (frame <= 0 || source == null || source.isRecycled()) return;
        synchronized (this) {
            if (stopped || phase.ordinal() >= Phase.SAVING.ordinal() || frame <= previewFrame) return;
            rendering(frame, 0);
            long now = SystemClock.elapsedRealtime();
            boolean finalFrame = totalFrames > 0 && frame == totalFrames;
            if (!finalFrame && previewAttemptAt != Long.MIN_VALUE && now - previewAttemptAt < previewIntervalMs) return;
            previewAttemptAt = now;
        }
        Bitmap thumbnail;
        try {
            int width = source.getWidth();
            int height = source.getHeight();
            float scale = Math.min(1f, previewMaxEdge / (float) Math.max(width, height));
            thumbnail = Bitmap.createScaledBitmap(source, Math.max(1, Math.round(width * scale)),
                    Math.max(1, Math.round(height * scale)), true);
            if (thumbnail == source) thumbnail = source.copy(Bitmap.Config.ARGB_8888, false);
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            return;
        }
        if (thumbnail == null) return;
        synchronized (this) {
            if (!stopped && frame > previewFrame && phase.ordinal() < Phase.SAVING.ordinal()) {
                preview = thumbnail;
                previewFrame = frame;
            } else {
                thumbnail.recycle();
            }
        }
    }

    public synchronized void phase(Phase next) {
        if (!stopped && next.ordinal() > phase.ordinal()) {
            phase=next;
            if(RenderTrace.recording())RenderTrace.event("export.phase "+next.name()+" #"+frame+"/"+totalFrames);
        }
    }

    synchronized void restartRendering() {
        if (stopped || phase.ordinal() >= Phase.SAVING.ordinal()) return;
        phase = Phase.PREPARING;
        frame = previewFrame = 0;
        preview = null;
        previewAttemptAt = Long.MIN_VALUE;
    }

    synchronized void saving(long encodedFrames) {
        if (stopped) return;
        if (encodedFrames > 0) {
            frame = encodedFrames;
            totalFrames = encodedFrames;
        }
        phase(Phase.SAVING);
    }

    synchronized void copying(long copiedBytes, long totalBytes) {
        if (stopped || phase != Phase.SAVING) return;
        this.copiedBytes = copiedBytes;
        this.totalBytes = totalBytes;
    }

    synchronized void stop() {
        stopped = true;
    }

    synchronized Snapshot snapshot() {
        return new Snapshot(frame, totalFrames, previewFrame, preview, phase, copiedBytes, totalBytes);
    }

    static final class Snapshot {
        final long frame;
        final long totalFrames;
        final long previewFrame;
        final Bitmap preview;
        final Phase phase;
        final long copiedBytes;
        final long totalBytes;

        Snapshot(long frame, long totalFrames, long previewFrame, Bitmap preview, Phase phase,
                 long copiedBytes, long totalBytes) {
            this.frame = frame;
            this.totalFrames = totalFrames;
            this.previewFrame = previewFrame;
            this.preview = preview;
            this.phase = phase;
            this.copiedBytes = copiedBytes;
            this.totalBytes = totalBytes;
        }
    }
}
