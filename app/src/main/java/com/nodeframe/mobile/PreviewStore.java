package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.TreeMap;

/**
 * Owned exclusively by the serial preview worker. A session has a private, unlinked spool.
 * Memory pressure can evict any picture without losing its disk copy or the green range.
 */
final class PreviewStore implements AutoCloseable {
    enum Problem { NONE, LIMIT, SPACE, IO, MEMORY, RENDER }

    record Status(int frames, int[] ranges, long bytes, Problem problem) {
        static final Status EMPTY = new Status(0, new int[0], 0, Problem.NONE);
        int percent(int length) { return (int) (100L * frames / Math.max(1, length)); }
        boolean covers(int start, int end) {
            for (int i = 0; i < ranges.length; i += 2)
                if (ranges[i] <= start && ranges[i + 1] >= end) return true;
            return false;
        }
    }

    // Disjoint half-open intervals. Do not allocate an array sized by the project duration.
    private final TreeMap<Integer, Integer> spans = new TreeMap<>();
    private record Picture(int until, long offset, int size, boolean raw) {}
    private final TreeMap<Integer, Picture> pictures = new TreeMap<>();
    private final EngineOptions.Frames memory = new EngineOptions.Frames();
    private final File directory;
    private final long reserve;
    private RandomAccessFile file;
    private File path;
    private int count;
    private long bytes, checkAfter, available;
    private static final class Compressed extends ByteArrayOutputStream {
        byte[] data() { return buf; }
    }
    private Compressed encoded;
    private byte[] buffer;
    PreviewProfile profile;
    Problem problem = Problem.NONE;

    PreviewStore(File cacheDir) {
        this(cacheDir, 128 * PreviewProfile.MB);
    }

    PreviewStore(File cacheDir, long reserve) {
        this.directory = cacheDir;
        this.reserve = reserve;
    }

    void select(PreviewProfile next) {
        if (next == profile) return;
        close();
        profile = next;
    }

    private void open() throws IOException {
        if (file != null) return;
        path = File.createTempFile("ts-review-", ".bin", directory);
        file = new RandomAccessFile(path, "rw");
        // Android's private cache is POSIX storage. No project paths or persistent media copies.
        if (path.delete()) path = null;
    }

    private int hole(int from, int until) {
        Map.Entry<Integer, Integer> previous = spans.floorEntry(from);
        if (previous != null && previous.getValue() > from) from = previous.getValue();
        return from < until ? from : -1;
    }

    /** Work forward from the playhead, wrapping once. Give an active loop first priority. */
    int next(int cursor, CutLoop loop, boolean onlyLoop) {
        if (profile == null || problem != Problem.NONE) return -1;
        int length = profile.length();
        int first = Math.max(0, Math.min(cursor, length - 1));
        if (loop != null) {
            CutLoop range = loop.within(length);
            if (range != null) {
                int pivot = range.contains(first) ? first : range.first();
                int gap = hole(pivot, range.end());
                if (gap < 0) gap = hole(range.first(), pivot);
                if (gap >= 0 || onlyLoop) return gap;
            }
        }
        int gap = hole(first, length);
        return gap >= 0 ? gap : hole(0, first);
    }

    int boundary(int at) {
        Integer next = spans.ceilingKey(at);
        return next == null ? profile.length() : next;
    }

    private void include(int from, int until) {
        count += until - from;
        Map.Entry<Integer, Integer> left = spans.lowerEntry(from);
        if (left != null && left.getValue() == from) {
            from = left.getKey();
            spans.remove(from);
        }
        Integer right = spans.remove(until);
        spans.put(from, right == null ? until : right);
    }

    Status status() {
        int[] ranges = new int[2 * spans.size()];
        int n = 0;
        for (var e : spans.entrySet()) {
            ranges[n++] = e.getKey();
            ranges[n++] = e.getValue();
        }
        return new Status(count, ranges, bytes, problem);
    }

    private byte[] buffer(int size) {
        if (buffer == null || buffer.length < size) buffer = new byte[size + 4096];
        return buffer;
    }

    // A disposable preview must never count space Android could reclaim by evicting
    // other apps' caches. Use immediately writable space and leave a safety reserve.
    @android.annotation.SuppressLint("UsableSpace")
    private void checkSpace() {
        available = Math.max(0, directory.getUsableSpace() - reserve);
        checkAfter = bytes + Math.min(4 * PreviewProfile.MB, available / 2);
    }

    /** Commit the index only after all bytes have been written. Failed appends leave prior frames. */
    void put(int at, int end, Bitmap frame) {
        if (problem != Problem.NONE) return;
        if (at < 0 || end <= at || end > boundary(at) || hole(at, at + 1) != at
                || frame.getWidth() != profile.width() || frame.getHeight() != profile.height())
            throw new IllegalArgumentException("Preview frame outside its range");
        try {
            if (pictures.size() >= 200_000) {
                problem = Problem.LIMIT;
                return;
            }
            if (bytes >= checkAfter) checkSpace();
            if (available <= 0) {
                problem = Problem.SPACE;
                return;
            }
            int length = frame.getByteCount();
            // For short, small previews, a straight memory copy is faster and lossless.
            // Larger timelines use independent JPEGs for cheap arbitrary seeking.
            boolean raw = length <= 2 * PreviewProfile.MB
                    && (long) length * profile.length() <= Math.min(profile.budget(), available + bytes)
                    && frame.getConfig() == Bitmap.Config.ARGB_8888
                    && length == 4L * profile.width() * profile.height();
            byte[] data;
            if (raw) {
                data = buffer(length);
                frame.copyPixelsToBuffer(ByteBuffer.wrap(data, 0, length));
            } else {
                if (encoded == null) encoded = new Compressed();
                encoded.reset();
                if (!frame.compress(Bitmap.CompressFormat.JPEG, 94, encoded) || encoded.size() == 0)
                    throw new IOException("Preview encode");
                length = encoded.size();
                data = encoded.data();
            }
            if (length > available || bytes + length > profile.budget()) {
                problem = length > available ? Problem.SPACE : Problem.LIMIT;
                return;
            }
            open();
            file.seek(bytes);
            file.write(data, 0, length);
            pictures.put(at, new Picture(end, bytes, length, raw));
            bytes += length;
            available -= length;
            include(at, end);
            memory.put("review", at, profile.width(), profile.height(), frame);
        } catch (IOException | RuntimeException ex) {
            problem = Problem.IO;
        } catch (OutOfMemoryError ex) {
            trim();
            problem = Problem.MEMORY;
        }
    }

    Bitmap resident(int at) {
        Map.Entry<Integer,Picture> entry=pictures.floorEntry(at);
        if(entry==null || at>=entry.getValue().until())return null;
        return memory.get("review",entry.getKey(),profile.width(),profile.height());
    }

    Bitmap get(int at) {
        Map.Entry<Integer, Picture> entry = pictures.floorEntry(at);
        if (entry == null || at >= entry.getValue().until()) return null;
        int key = entry.getKey(), w = profile.width(), h = profile.height();
        Bitmap result = memory.get("review", key, w, h);
        if (result != null) return result;
        try {
            Picture pic = entry.getValue();
            byte[] data = buffer(pic.size());
            file.seek(pic.offset());
            file.readFully(data, 0, pic.size());
            if (pic.raw()) {
                result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                result.copyPixelsFromBuffer(ByteBuffer.wrap(data, 0, pic.size()));
            } else {
                result = BitmapFactory.decodeByteArray(data, 0, pic.size(), new BitmapFactory.Options());
            }
            if (result == null || result.getWidth() != w || result.getHeight() != h)
                throw new IOException("Damaged preview");
            memory.put("review", key, w, h, result);
            return result;
        } catch (IOException | RuntimeException ex) {
            unreadable(Problem.IO);
        } catch (OutOfMemoryError ex) {
            unreadable(Problem.MEMORY);
        }
        return null;
    }

    // A failed disk decode must not be retried on every playback tick or shown as ready.
    private void unreadable(Problem reason) {
        PreviewProfile keep = profile;
        close();
        profile = keep;
        problem = reason;
    }

    void trim() {
        memory.clear();
        encoded = null;
        buffer = null;
    }

    @Override public void close() {
        trim();
        if (file != null) {
            try { file.close(); } catch (IOException ignored) {}
            file = null;
        }
        if (path != null) {
            path.delete();
            path = null;
        }
        profile = null;
        pictures.clear();
        spans.clear();
        count = 0;
        bytes = checkAfter = available = 0;
        problem = Problem.NONE;
    }
}
