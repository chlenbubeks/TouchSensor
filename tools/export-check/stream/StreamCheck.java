package com.nodeframe.mobile;

import static android.media.MediaCodec.*;
import static android.media.MediaMetadataRetriever.*;

import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.media.MediaFormat;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

final class StreamCheck {
    static final String KEY = "content://camera";

    static void request(IndexedExportVideo reader, int frame) {
        reader.beginPicture();
        var picture = reader.frame(KEY, 1000L * frame / fps, w, h);
        ok(
                picture != null && (picture.getPixel(0, 0) & 255) == frame,
                "unexpected picture " + frame);
    }

    public static void main(String[] args) {
        android.os.Build.VERSION.SDK_INT = 27;
        MediaFormat.fields.put("width", 320);
        MediaFormat.fields.put("height", 180);
        ok(!VideoStreamReader.supports(new MediaFormat()), "older platform");
        android.os.Build.VERSION.SDK_INT = 28;
        w = 320;
        h = 180;
        fps = 60;
        frames = 240;
        MediaFormat.fields.put("width", w);
        MediaFormat.fields.put("height", h);
        EngineOptions.current = new EngineOptions(0, 0, 1, false);
        AtomicBoolean cancel = new AtomicBoolean();
        try (var reader = new IndexedExportVideo(new Context(), cancel::get)) {
            reader.streaming(true);
            for (int i = 0; i < 96; i += 4) request(reader, i);
            ok(
                    starts == 1 && outputs == 93 && uploads == 24 && batch == 0,
                    "decode once, release unneeded outputs");
            request(reader, 92);
            ok(uploads == 24, "duplicate timestamp");
            request(reader, 201);
            ok(seeks == 1, "seek to keyframe");
            request(reader, 58);
            ok(batch == 1, "reverse");
            request(reader, 62);
            ok(uploads == 26 && seeks == 2, "return to forward");
            missing = 1000000L * 80 / fps;
            request(reader, 80);
            request(reader, 81);
            ok(starts == 1 && releases == 1 && batch >= 3, "fall back after dropped sample");
            cancel.set(true);
            try {
                request(reader, 100);
                throw new AssertionError("cancel");
            } catch (CancellationException expected) {
            }
        }
        cancel.set(false);
        StreamTexture.reject = true;
        missing = -1;
        try (var reader = new IndexedExportVideo(new Context(), cancel::get)) {
            reader.streaming(true);
            request(reader, 0);
            request(reader, 1);
            ok(starts == 2 && stops == 2 && releases == 2, "texture error must release codec");
        }
        StreamTexture.reject = false;
        try (var reader = new IndexedExportVideo(new Context(), cancel::get)) {
            reader.streaming(true);
            request(reader, 4);
            reader.streaming(false);
            reader.streaming(false);
            ok(starts == 3 && releases == 3, "pause releases exactly once without a new frame");
            reader.streaming(true);
            request(reader, 5);
            ok(starts == 4, "resume on next frame");
        }
        ok(releases == 4, "close after resume");
        System.out.println("PASS stream pause, idempotent release, resume and API 27 exclusion");
        EngineOptions.current = new EngineOptions(0, EngineOptions.SYSTEM, 1, false);
        try (var reader = new IndexedExportVideo(new Context(), cancel::get)) {
            reader.streaming(true);
            int before = batch;
            for (int i = 0; i < 240; i += 3) request(reader, i);
            ok(batch - before < 30 && starts == 4, "batched stride or decoder opt-out");
            System.out.println(
                    "PASS indexed 3x fallback · 80 frames via " + (batch - before) + " requests");
        }
        System.out.println(
                "PASS codec loop double · 24 out of 93 pictures presented at 4x, one start, seeks,"
                    + " exact fallback, release and cancel");
    }
}
