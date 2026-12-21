package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.util.LruCache;

import org.json.JSONObject;

import java.util.*;
import java.util.concurrent.*;

/** Small, disposable source thumbnails. Never seek the monitor or export decoder from the strip. */
final class TimelineFilm {
    private static final int W = 96, H = 54;
    private final TimelineActivity host;
    private final TimelineStrip view;
    private final ExecutorService decode = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> frames = new LruCache<>(168);
    private final Set<String> pending = new HashSet<>(), failures = new HashSet<>();
    private String previous;
    private MediaMetadataRetriever movie;
    private boolean closed;

    TimelineFilm(TimelineActivity a, TimelineStrip view) {
        host = a;
        this.view = view;
    }

    Bitmap get(JSONObject c, int at) {
        String uri = c.optString("uri"), kind = c.optString("kind");
        boolean art = MotionClip.graphic(c);
        boolean generated = art || "solid".equals(kind) && c.has("nodes");
        if (uri.isEmpty() && !generated) return null;
        int fps = host.project.fps;
        int frame = "video".equals(kind) ? source(c, at) : 0;
        int interval = Math.max(1, fps / 3);
        frame -= frame % interval;
        String key =
                generated ? c.optString("id") + "#" + host.revision : uri + "#" + frame + "@" + fps;
        Bitmap cached = frames.get(key);
        if (cached != null
                || closed
                || host.destroyed
                || !host.started
                || host.playing
                || pending.size() >= 3
                || pending.contains(key)
                || failures.contains(key)
                || ExportService.isRunning()) return cached;
        pending.add(key);
        final int offset = frame;
        int color = c.optInt("color", 0xff648de0);
        String graph = generated && !art ? c.optString("nodes") : null;
        String design = art ? c.optString("art") : null;
        int still =
                art
                        ? MotionClip.time(
                                c,
                                start(c)
                                        + Math.min(
                                                len(c) - 1,
                                                Math.max(
                                                        0,
                                                        c.optJSONObject("art").optInt("intro", fps)
                                                                - 1
                                                                + c.optJSONObject("art")
                                                                        .optInt("delay"))))
                        : 0;
        int localTime = local(c, at) + c.optInt("timeOffset");
        decode.execute(
                () -> {
                    Bitmap thumb = null;
                    if (!host.destroyed) {
                        try {
                            Bitmap raw;
                            if (design != null)
                                thumb = MotionArt.render(parse(design), still, fps, W, H, null);
                            else if (graph != null) {
                                Bitmap src = TimelineRenderer.blank(W, H);
                                src.eraseColor(color);
                                try (TimelineGraph fx = new TimelineGraph(host, parse(graph))) {
                                    thumb =
                                            crop(
                                                    fx.render(
                                                            src, null, 0, localTime, fps, null,
                                                            null));
                                }
                            } else if ("image".equals(kind)) {
                                raw = VideoPreview.decodeLocalImage(host, Uri.parse(uri), 148);
                                thumb = crop(raw);
                            } else {
                                if (!uri.equals(previous)) {
                                    releaseMovie();
                                    movie = new MediaMetadataRetriever();
                                    movie.setDataSource(host, Uri.parse(uri));
                                    previous = uri;
                                }
                                long us = offset * 1000000L / fps;
                                raw =
                                        Build.VERSION.SDK_INT >= 27
                                                ? movie.getScaledFrameAtTime(
                                                        us,
                                                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                                        150,
                                                        150)
                                                : movie.getFrameAtTime(
                                                        us,
                                                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                                if (raw != null) {
                                    thumb = crop(raw);
                                    raw.recycle();
                                }
                            }
                        } catch (Exception | OutOfMemoryError ignored) {
                            releaseMovie();
                        }
                    }
                    Bitmap result = thumb;
                    host.main.post(
                            () -> {
                                if (closed || host.destroyed) return;
                                pending.remove(key);
                                if (result == null) {
                                    if (failures.size() < 512) failures.add(key);
                                } else frames.put(key, result);
                                view.postInvalidateOnAnimation();
                            });
                });
        return null;
    }

    static Bitmap crop(Bitmap b) {
        Bitmap result = TimelineRenderer.blank(W, H);
        float s = Math.max(W / (float) b.getWidth(), H / (float) b.getHeight());
        float dx = (W - b.getWidth() * s) / 2, dy = (H - b.getHeight() * s) / 2;
        new Canvas(result)
                .drawBitmap(
                        b,
                        null,
                        new RectF(dx, dy, W - dx, H - dy),
                        new Paint(Paint.FILTER_BITMAP_FLAG));
        return result;
    }

    void releaseMovie() {
        previous = null;
        if (movie != null)
            try {
                movie.release();
            } catch (Exception ignored) {
            } finally {
                movie = null;
            }
    }

    void idle() {
        if (!closed) decode.execute(this::releaseMovie);
    }

    void close() {
        closed = true;
        frames.evictAll();
        decode.execute(this::releaseMovie);
        decode.shutdown();
    }
}
