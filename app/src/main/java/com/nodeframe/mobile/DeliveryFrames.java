package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.*;

import java.io.*;
import java.util.function.BooleanSupplier;

/** One scene session per rendition, including temporal effects across checkpoint boundaries. */
final class DeliveryFrames implements AutoCloseable {
    private final DeliveryPlan plan;
    private final BooleanSupplier stop;
    private final DeliveryPlan.Crop crop;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final TopProgram.Session session;
    private final IndexedExportVideo media;
    private final TimelineRenderer renderer;

    DeliveryFrames(
            Context app, DeliveryPlan plan, int output, TimelineAudio sound, BooleanSupplier stop) {
        this(app, plan, output, sound, stop, DeliveryInputs.Versions.UNCHECKED);
    }

    DeliveryFrames(
            Context app,
            DeliveryPlan plan,
            int output,
            TimelineAudio sound,
            BooleanSupplier stop,
            DeliveryInputs.Versions versions) {
        this.plan = plan;
        this.stop = stop;
        crop = plan.outputs.get(output);
        if (plan.cut != null) {
            renderer = new TimelineRenderer(app, sound, true, stop);
            renderer.prepare(plan.cut);
            if (!plan.options.turbo) renderer.video.streaming(false);
            media = null;
            session = null;
        } else {
            renderer = null;
            boolean optimized = plan.options.useOptimizedProcessing();
            media =
                    optimized && plan.program.firstVideo != null
                            ? new IndexedExportVideo(app, stop)
                            : null;
            if (media != null) media.streaming(EngineOptions.effective().mode != EngineOptions.COMPATIBLE);
            session = new TopProgram.Session(app, true, media, optimized, versions);
        }
    }

    int runLength(int at, int end) {
        if (renderer == null || !plan.options.useOptimizedProcessing()) return 1;
        return renderer.runLength(plan.cut, at, Math.min(end, at + plan.cut.fps));
    }

    private Bitmap render(int at, boolean alpha) throws IOException {
        RenderJournal.check(stop);
        int w = plan.project.width, h = plan.project.height;
        return renderer == null
                ? session.render(
                        plan.program, w, h, plan.pts(at) / 1000L, at, plan.project.frameRate)
                : renderer.render(plan.cut, at, w, h, alpha);
    }

    void warm(int frames, java.util.function.IntConsumer progress) throws IOException {
        if (plan.warm)
            for (int i = 0; i < frames; i++) {
                Bitmap frame = render(i, false);
                if (renderer != null) frame.recycle();
                if ((i & 7) == 0) progress.accept(i + 1);
            }
    }

    /** Each returned bitmap belongs to the caller, never to the TOP cache. */
    Bitmap owned(int at) throws IOException {
        RenderTrace.Frame trace=RenderTrace.begin(renderer==null?"graphDelivery":"delivery",
                at,crop.width,crop.height,plan.project.frameRate);
        boolean success=false;
        try {
            Bitmap out=rendition(at);
            success=true;
            return out;
        } finally { RenderTrace.end(trace,success?plan.mode.name():"error"); }
    }
    private Bitmap rendition(int at) throws IOException {
        boolean alpha = plan.mode == DeliveryPlan.Mode.PNG;
        Bitmap original = render(at, alpha);
        boolean exact =
                crop.zoom == 1
                        && original.getWidth() == crop.width
                        && original.getHeight() == crop.height;
        if (exact && renderer != null) return original;
        if (exact && alpha) {
            Bitmap rgba = original.copy(Bitmap.Config.ARGB_8888, false);
            if (rgba == null) throw new IOException("Frame allocation failed");
            return rgba;
        }
        try {
            Bitmap result = Bitmap.createBitmap(crop.width, crop.height, Bitmap.Config.ARGB_8888);
            if (!alpha) result.eraseColor(Color.BLACK);
            new Canvas(result)
                    .drawBitmap(
                            original,
                            null,
                            crop.drawIn(
                                    original.getWidth(),
                                    original.getHeight(),
                                    crop.width,
                                    crop.height),
                            paint);
            if (!alpha) result.setHasAlpha(false);
            return result;
        } finally {
            if (renderer != null) original.recycle();
        }
    }

    @Override
    public void close() {
        if (renderer != null) renderer.close();
        try {
            if (session != null) session.close();
        } finally {
            if (media != null) media.close();
        }
    }
}
