package com.nodeframe.mobile;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import java.io.*;
import java.util.function.BooleanSupplier;

/** Local, descriptor-only FFmpeg audio for Timeline. The caller owns the worker
 * and cancellation. The native side has no paths, URL protocols or file writes. */
final class SoftwareAudio implements AutoCloseable {
    private long handle;
    final long durationMs;

    private static native long openNative(int fd, long start, long length, long[] duration);
    private static native int readNative(long handle, byte[] data);
    private static native void closeNative(long handle);

    private SoftwareAudio(long handle, long durationMs) {
        this.handle = handle;
        this.durationMs = durationMs;
    }

    static SoftwareAudio open(Context app, Uri uri) {
        if (!"content".equals(uri.getScheme()) || !SoftwareVideo.available()) return null;
        long handle = 0;
        long[] info = new long[1];
        try (AssetFileDescriptor afd = app.getContentResolver().openAssetFileDescriptor(uri, "r")) {
            if (afd == null) return null;
            handle = openNative(afd.getParcelFileDescriptor().getFd(), afd.getStartOffset(),
                    afd.getDeclaredLength(), info);
        } catch (IOException | RuntimeException | LinkageError unsupported) {
            if (handle != 0) closeNative(handle);
            return null;
        }
        return handle == 0 ? null : new SoftwareAudio(handle, info[0]);
    }

    static long duration(Context app, Uri uri) {
        try (SoftwareAudio audio = open(app, uri)) {
            return audio == null ? -1 : audio.durationMs;
        }
    }

    boolean decode(File output, BooleanSupplier stop) throws IOException {
        if (handle == 0) return false;
        byte[] data = new byte[16384];
        long bytes = 0;
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(output), 65536)) {
            while (true) {
                if (stop.getAsBoolean()) throw new InterruptedIOException();
                int n = readNative(handle, data);
                if (n <= 0) return n == 0 && bytes > 0;
                bytes += n;
                if (bytes > 0xffffffc0L) throw new IOException("Audio cache too large");
                out.write(data, 0, n);
            }
        }
    }
    @Override public void close() {
        if (handle != 0) closeNative(handle);
        handle = 0;
    }
}
