package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Supplies exact indexed frames for local MP4/MOV clips on the export worker. */
final class IndexedExportVideo implements TopProgram.VideoFrameProvider, AutoCloseable {
    private static final int MAX_READERS = 2;
    // At most ~1.65 MiB per timestamp table. Retain the time budget for slow providers.
    private static final int MAX_FRAMES = 216_000;
    private static final int MAX_SOURCE_PIXELS = 4096 * 2160;
    private static final int MAX_BATCH_PIXELS = 5_000_000;
    private static final int MAX_FORWARD_STEP = 3;
    private static final long INDEX_BUDGET_MS = 650;

    private final Context context;
    private final BooleanSupplier cancelled;
    private final Map<String, Reader> readers = new LinkedHashMap<>(4, .75f, true);
    private final Set<String> inPicture = new HashSet<>();
    private final Set<String> fallback = new HashSet<>();

    IndexedExportVideo(Context context, BooleanSupplier cancelled) {
        this.context = context;
        this.cancelled = cancelled;
    }

    /** One call per output picture, shared by all local clip clocks and overlapping shots. */
    void beginPicture() { inPicture.clear(); }

    @Override public Bitmap frame(String source, long timeMs, int width, int height) {
        return frame(source, timeMs, width, height, false);
    }

    Bitmap frame(String source, long timeMs, int width, int height, boolean cover) {
        if (cancelled.getAsBoolean()) throw new CancellationException();
        if (Build.VERSION.SDK_INT < 28 || fallback.contains(source)) return null;
        try {
            Reader reader = readers.get(source);
            if (reader == null) {
                if (readers.size() == MAX_READERS) {
                    // A new shot can evict a past one. Never evict a reader needed for this blend.
                    String idle = null;
                    for (String key : readers.keySet()) {
                        if (!inPicture.contains(key)) { idle = key; break; }
                    }
                    if (idle == null) return null;
                    readers.remove(idle).close();
                }
                reader = new Reader(context, Uri.parse(source), cancelled);
                readers.put(source, reader);
            }
            inPicture.add(source);
            int edge = cover ? DecodeSize.cover(reader.orientedWidth, reader.orientedHeight, width, height, false)
                    : Math.max(width, height);
            return reader.frame(timeMs * 1_000L, edge);
        } catch (IOException | RuntimeException unsupported) {
            Reader reader = readers.remove(source);
            if (reader != null) reader.close();
            if (cancelled.getAsBoolean()) throw new CancellationException();
            fallback.add(source);
            return null;
        }
    }

    @Override public void close() {
        for (Reader reader : readers.values()) reader.close();
        readers.clear();
        inPicture.clear();
        fallback.clear();
    }

    String stats() {
        int scaled = 0;
        for (Reader reader : readers.values()) if (reader.maxForwardStep == 0) scaled++;
        return " indexedSources=" + (readers.size() - scaled) + " scaledPtsSources=" + scaled
                + " fallbackSources=" + fallback.size();
    }

    /** Chooses the same timestamp as Android's closest-frame seek, including its forward tie break. */
    static int closestIndex(long[] timestamps, long timeUs) {
        int index = Arrays.binarySearch(timestamps, timeUs);
        if (index >= 0) return index;
        int next = -index - 1;
        if (next == 0) return 0;
        if (next == timestamps.length) return next - 1;
        return timeUs - timestamps[next - 1] < timestamps[next] - timeUs ? next - 1 : next;
    }

    static int batchLimit(int pixels, long heapBytes) {
        // Full-size UHD pictures are ~32 MiB each. On small heaps decode a scaled
        // picture at the indexed PTS instead of materializing a full-resolution bitmap.
        if (pixels > 2_500_000) return pixels * 4L <= heapBytes / 8 ? 1 : 0;
        return Math.min(MAX_FORWARD_STEP, MAX_BATCH_PIXELS / pixels);
    }

    // Kept behind an API 28 construction check because frame-index decoding was added in Android 9.
    @android.annotation.TargetApi(28)
    private static final class Reader implements AutoCloseable {
        private final MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        private final long[] timestamps;
        private final int orientedWidth;
        private final int orientedHeight;
        private int maxForwardStep;
        private int decoded = -1;
        private int lastIndex = -1;
        private int lastEdge = -1;
        private Bitmap lastFrame;

        Reader(Context context, Uri uri, BooleanSupplier cancelled) throws IOException {
            try {
                metadata.setDataSource(context, uri);
                String mime = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
                int count = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT);
                int width = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                int height = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                int rotation = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                if ((!"video/mp4".equals(mime) && !"video/quicktime".equals(mime))
                        || count < 2 || count > MAX_FRAMES || width <= 0 || height <= 0
                        || (long) width * height > MAX_SOURCE_PIXELS) {
                    throw new IOException("Indexed frame access unavailable");
                }
                boolean rotated = rotation == 90 || rotation == 270;
                orientedWidth = rotated ? height : width;
                orientedHeight = rotated ? width : height;
                maxForwardStep = batchLimit(width * height, Runtime.getRuntime().maxMemory());
                timestamps = index(context, uri, count, cancelled);
            } catch (IOException | RuntimeException error) {
                close();
                throw error;
            }
        }

        Bitmap frame(long timeUs, int edge) throws IOException {
            int target = closestIndex(timestamps, timeUs);
            if (lastIndex == target && lastEdge == edge) return lastFrame;
            lastFrame = null;
            Bitmap picture = null;
            if (maxForwardStep > 0) {
                try {
                    picture = indexedFrame(target, edge);
                } catch (IOException | RuntimeException | OutOfMemoryError unavailable) {
                    // This decoder cannot deliver full-size indexed frames. Keep the
                    // validated PTS table so upsampling still reuses identical frames.
                    maxForwardStep = 0;
                }
            }
            if (picture == null) {
                picture = metadata.getScaledFrameAtTime(timestamps[target],
                        MediaMetadataRetriever.OPTION_CLOSEST, edge, edge);
                if (picture == null) throw new IOException("Could not decode the selected timestamp");
            }
            lastIndex = target;
            lastEdge = edge;
            lastFrame = picture;
            return picture;
        }

        private Bitmap indexedFrame(int target, int edge) throws IOException {
            int start = decoded >= 0 && target > decoded && target - decoded <= maxForwardStep
                    ? decoded + 1 : target;
            List<Bitmap> batch = metadata.getFramesAtIndex(start, target - start + 1);
            Bitmap selected = batch.size() == target - start + 1 ? batch.get(batch.size() - 1) : null;
            for (Bitmap frame : batch) {
                if (frame != null && frame != selected) frame.recycle();
            }
            if (selected == null) throw new IOException("Could not decode the indexed frame");
            if (selected.getWidth() != orientedWidth || selected.getHeight() != orientedHeight) {
                selected.recycle();
                throw new IOException("Indexed and scaled frame dimensions differ");
            }
            // Same bounding square and bilinear scaling used by getScaledFrameAtTime.
            float scale = edge / (float) Math.max(orientedWidth, orientedHeight);
            Bitmap picture;
            try {
                picture = Bitmap.createScaledBitmap(selected, Math.max(1, Math.round(orientedWidth * scale)),
                        Math.max(1, Math.round(orientedHeight * scale)), true);
            } catch (RuntimeException | OutOfMemoryError error) {
                selected.recycle();
                throw error;
            }
            if (picture != selected) selected.recycle();
            decoded = target;
            return picture;
        }

        private int readInt(int key) {
            String value = metadata.extractMetadata(key);
            return value == null ? 0 : Integer.parseInt(value);
        }

        private static long[] index(Context context, Uri uri, int count, BooleanSupplier cancelled)
                throws IOException {
            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(context, uri, null);
                selectVideoTrack(extractor);
                long[] times = new long[count];
                long deadline = SystemClock.elapsedRealtime() + INDEX_BUDGET_MS;
                for (int i = 0; i < count; i++) {
                    if ((i & 63) == 0 && (cancelled.getAsBoolean() || SystemClock.elapsedRealtime() >= deadline)) {
                        throw new IOException("Video timestamp index exceeded its budget");
                    }
                    long timestamp = extractor.getSampleTime();
                    int flags = extractor.getSampleFlags();
                    if (timestamp < 0 || (flags & ~MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        throw new IOException("Unsupported indexed video samples");
                    }
                    times[i] = timestamp;
                    if (extractor.advance() != (i < count - 1)) {
                        throw new IOException("Video sample count differs from frame count");
                    }
                }
                Arrays.sort(times);
                if (times[0] != 0) throw new IOException("Video uses a shifted timestamp origin");
                for (int i = 1; i < times.length; i++) {
                    if (times[i] == times[i - 1]) throw new IOException("Video repeats presentation timestamps");
                }
                return times;
            } finally {
                extractor.release();
            }
        }

        private static void selectVideoTrack(MediaExtractor extractor) throws IOException {
            int selected = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    if (selected >= 0) throw new IOException("The clip has multiple video tracks");
                    selected = i;
                }
            }
            if (selected == -1) throw new IOException("No video track");
            extractor.selectTrack(selected);
        }

        @Override public void close() {
            lastFrame = null;
            try { metadata.release(); } catch (Exception ignored) { }
        }
    }
}
