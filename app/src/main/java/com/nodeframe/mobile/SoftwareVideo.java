package com.nodeframe.mobile;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.net.Uri;
import java.io.IOException;
import java.lang.ref.WeakReference;

/** Optional, video-only FFmpeg reader. All native operations run on the owner's media worker. */
final class SoftwareVideo implements AutoCloseable {
    private static final boolean loaded = load();
    static boolean available() { return loaded; }
    private static boolean load() {
        try { System.loadLibrary("tscodec"); return true; }
        catch (UnsatisfiedLinkError unsupported) { return false; }
    }
    private static native long openNative(int fd, long start, long length, long[] info);
    private static native long selectNative(long ptr, long us);
    private static native int copyNative(long ptr, long id, Bitmap dest);
    private static native void closeNative(long ptr);

    private long pointer, lastId;
    private WeakReference<Bitmap> last = new WeakReference<>(null);
    final int duration, width, height;
    final float rate;

    private SoftwareVideo(long ptr, long[] data) {
        pointer = ptr;
        duration = (int)Math.min(Integer.MAX_VALUE, data[0]);
        rate = data[1] / 1000f;
        boolean swap = (data[4] & 1) != 0;
        width = (int)data[swap ? 3 : 2];
        height = (int)data[swap ? 2 : 3];
    }

    static SoftwareVideo open(Context app, Uri uri) {
        if (!loaded || !"content".equals(uri.getScheme())) return null;
        long handle = 0;
        long[] info = new long[5];
        try (AssetFileDescriptor afd = app.getContentResolver().openAssetFileDescriptor(uri, "r")) {
            if (afd == null) return null;
            handle = openNative(afd.getParcelFileDescriptor().getFd(), afd.getStartOffset(),
                    afd.getDeclaredLength(), info);
        } catch (IOException | RuntimeException | LinkageError error) {
            if (handle != 0) closeNative(handle);
            return null;
        }
        return handle == 0 ? null : new SoftwareVideo(handle, info);
    }
    synchronized Bitmap frame(long us, int edge) {
        if (pointer == 0 || edge < 1) return null;
        long id = selectNative(pointer, us);
        if (id <= 0) return null;
        float scale = Math.min(1f, (float)edge / Math.max(width, height));
        int w = Math.max(1, Math.round(width * scale));
        int h = Math.max(1, Math.round(height * scale));
        Bitmap cached = last.get();
        if (lastId == id && cached != null && !cached.isRecycled()
                && cached.getWidth() == w && cached.getHeight() == h) {
            EngineOptions.cacheHits.incrementAndGet();
            return cached;
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        int kind = copyNative(pointer, id, b);
        if (kind != 0) {
            if (kind == 2) b.setHasAlpha(false);
            lastId = id;
            last = new WeakReference<>(b);
            EngineOptions.softwareFrames.incrementAndGet();
            return b;
        }
        b.recycle();
        return null;
    }
    @Override public synchronized void close() {
        last.clear();
        if (pointer != 0) { closeNative(pointer); pointer = 0; }
    }
}
