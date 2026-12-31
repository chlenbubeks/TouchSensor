package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;

/** One local clip with lazily opened system and software decoders. */
final class MovieSource implements AutoCloseable {
    private final Context context;
    private final Uri uri;
    private final int mode;
    private MediaMetadataRetriever reader;
    private SoftwareVideo software;
    private boolean triedSoftware;
    int duration;
    private int orientedWidth, orientedHeight;
    float frameRate = 30;

    MovieSource(Context context, Uri uri, int mode) {
        this.context = context;
        this.uri = uri;
        this.mode = mode;
        if (mode == EngineOptions.SOFTWARE) {
            if (!trySoftware()) throw new IllegalArgumentException(AppLanguage.tr("FFmpeg cannot open this video", "FFmpeg не удалось открыть видео"));
            return;
        }
        reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, uri);
            duration = (int)Math.max(0, Math.min(Integer.MAX_VALUE, metadata(MediaMetadataRetriever.METADATA_KEY_DURATION)));
            int width = (int)metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            int height = (int)metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            int rotation = (int)metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            boolean turn = Math.abs(rotation % 180) == 90;
            orientedWidth = turn ? height : width;
            orientedHeight = turn ? width : height;
            double rate = metadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE);
            if (rate <= 0 && Build.VERSION.SDK_INT >= 28 && duration > 0)
                rate = metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT) * 1000 / duration;
            if (rate > 0) frameRate = (float)Math.min(1000, rate);
            if (duration <= 0 && mode != EngineOptions.SYSTEM) trySoftware();
        } catch (RuntimeException error) {
            releaseSystem();
            if (!trySoftware()) throw error;
        }
    }
    private boolean trySoftware() {
        if (mode == EngineOptions.SYSTEM || triedSoftware) return software != null;
        triedSoftware = true;
        software = SoftwareVideo.open(context, uri);
        if (software != null) {
            if (software.duration > 0) duration = software.duration;
            orientedWidth = software.width;
            orientedHeight = software.height;
            if (software.rate > 0) frameRate = software.rate;
            releaseSystem();
        }
        return software != null;
    }
    private double metadata(int key) {
        String v = reader.extractMetadata(key);
        try {
            double n = v == null ? 0 : Double.parseDouble(v);
            return Double.isFinite(n) ? n : 0;
        } catch (NumberFormatException ignored) { return 0; }
    }
    int coverEdge(int w, int h, boolean splitAlpha) {
        return DecodeSize.cover(orientedWidth, orientedHeight, w, h, splitAlpha);
    }
    long clamp(long ms) {
        return duration > 0 ? Math.min(duration - 1L, Math.max(0, ms)) : Math.max(0, ms);
    }
    Bitmap read(long ms, int width, int height) {
        return at((duration > 0 ? Math.floorMod(ms, (long) duration) : Math.max(0, ms)) * 1000L, Math.max(width,height));
    }
    Bitmap at(long us, int edge) {
        long decoding=RenderTrace.tick();
        try { return decodePicture(us,edge); } finally { RenderTrace.span("movieRead",decoding); }
    }
    private Bitmap decodePicture(long us,int edge) {
        if (software == null && reader != null) {
            if (Build.VERSION.SDK_INT >= 27) {
                try {
                    Bitmap scaled = reader.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, edge, edge);
                    if (scaled != null) { RenderTrace.flag("androidScaled"); return scaled; }
                } catch (RuntimeException unsupported) { /* try full frame */ }
            }
            try {
                Bitmap raw = reader.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST);
                if (raw != null) { RenderTrace.flag("androidFull"); return VideoPreview.limitBitmap(raw, edge); }
            } catch (RuntimeException unsupported) { /* try software */ }
        }
        if(!trySoftware())return null;
        RenderTrace.flag("FFmpeg");
        return software.frame(us,edge);
    }
    private void releaseSystem() {
        if (reader != null) try { reader.release(); } catch (Exception ignored) {}
        reader = null;
    }
    @Override public void close() {
        releaseSystem();
        if (software != null) software.close();
        software = null;
        triedSoftware = true;
    }
}
