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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    private ExecutorService decoder;
    private boolean stopped;
    private boolean streaming;
    private final boolean rolling=EngineOptions.direct();
    private final boolean auto =
            EngineOptions.effective().decoder == EngineOptions.AUTO
                    && EngineOptions.effective().mode != EngineOptions.COMPATIBLE;
    private final java.util.concurrent.atomic.AtomicLong streamed =
            new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong streamFallbacks =
            new java.util.concurrent.atomic.AtomicLong();

    /** Timeline owns the reader map. The IO worker only sees the reader it has borrowed. */
    void streaming(boolean enabled) {
        if (streaming && !enabled) for (Reader reader : readers.values()) reader.pause();
        streaming = enabled;
    }

    boolean streaming() {
        return streaming;
    }

    void ahead(String source, long nextMs, int width, int height, boolean cover) {
        if (!streaming || stopped || Build.VERSION.SDK_INT < 28 || cancelled.getAsBoolean()) return;
        Reader reader = readers.get(source);
        if (reader == null) return;
        int edge =
                cover
                        ? DecodeSize.cover(
                                reader.orientedWidth, reader.orientedHeight, width, height, false)
                        : Math.max(width, height);
        // Limit extra allocations on low-RAM devices, including extreme cover crops.
        long bytes = (long) edge * edge * 4;
        if (bytes > Runtime.getRuntime().maxMemory() / 9 || bytes > (48L << 20)) return;
        if (decoder == null)
            decoder =
                    Executors.newSingleThreadExecutor(r -> new Thread(r, "TouchSensor-next-frame"));
        reader.ahead(decoder, nextMs * 1000L, edge, cancelled);
    }

    IndexedExportVideo(Context context, BooleanSupplier cancelled) {
        this.context = context;
        this.cancelled = cancelled;
    }

    /** One call per output picture, shared by all local clip clocks and overlapping shots. */
    void beginPicture() {
        inPicture.clear();
    }

    @Override
    public Bitmap frame(String source, long timeMs, int width, int height) {
        return frame(source, timeMs, width, height, false);
    }

    Bitmap frame(String source, long timeMs, int width, int height, boolean cover) {
        if (cancelled.getAsBoolean()) throw new CancellationException();
        if (stopped || Build.VERSION.SDK_INT < 28 || fallback.contains(source)) return null;
        try {
            Reader reader = readers.get(source);
            if (reader == null) {
                if (readers.size() == MAX_READERS) {
                    // A new shot can evict a past one. Never evict a reader needed for this blend.
                    String idle = null;
                    for (String key : readers.keySet()) {
                        if (!inPicture.contains(key)) {
                            idle = key;
                            break;
                        }
                    }
                    if (idle == null) return null;
                    readers.remove(idle).close();
                }
                reader = new Reader(context, Uri.parse(source), cancelled);
                readers.put(source, reader);
            }
            inPicture.add(source);
            int edge =
                    cover
                            ? DecodeSize.cover(
                                    reader.orientedWidth,
                                    reader.orientedHeight,
                                    width,
                                    height,
                                    false)
                            : Math.max(width, height);
            return reader.take(timeMs * 1_000L, edge, streaming);
        } catch (IOException | RuntimeException unsupported) {
            Reader reader = readers.remove(source);
            if (reader != null) reader.close();
            if (cancelled.getAsBoolean()) throw new CancellationException();
            fallback.add(source);
            return null;
        }
    }

    @Override
    public void close() {
        stopped = true;
        if (decoder != null) decoder.shutdownNow();
        for (Reader reader : readers.values()) reader.close();
        readers.clear();
        inPicture.clear();
        fallback.clear();
    }

    String stats() {
        int scaled = 0;
        for (Reader reader : readers.values()) if (reader.maxForwardStep == 0) scaled++;
        return " streamFrames="
                + streamed.get()
                + " streamFallbacks="
                + streamFallbacks.get()
                + " indexedSources="
                + (readers.size() - scaled)
                + " scaledPtsSources="
                + scaled
                + " fallbackSources="
                + fallback.size();
    }

    /**
     * Chooses the same timestamp as Android's closest-frame seek, including its forward tie break.
     */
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
    private final class Reader implements AutoCloseable {
        private final Uri uri;
        private final int rotation;
        private boolean eligible, running;
        private VideoStreamReader live;
        private final MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        // A paused seek and the first streaming picture must not wait for a full-file scan.
        private volatile long[] timestamps;
        private int sampleCount;
        private WindowDecoder sequential;
        private StreamTexture texture;
        private long presentedTime=-1,returnedTime=-1;
        private int decoderEdge;
        private final int orientedWidth;
        private final int orientedHeight;
        private int maxForwardStep;
        private int decoded = -1;
        private int lastIndex = -1;
        private int lastEdge = -1;
        private Bitmap lastFrame;
        private boolean closed;
        private volatile boolean pending;
        private int previous = -1, direction, windowStart;
        private Bitmap[] window;
        private volatile long ticket;
        private int sequentialLimit = 1;
        private int returnedIndex = -1, returnedEdge;
        private Bitmap delivered;

        void ahead(ExecutorService pool, long timeUs, int edge, BooleanSupplier cancelled) {
            if (pending || deliveredAt(timeUs) && returnedEdge == edge) return;
            pending = true;
            long expected = ticket;
            pool.execute(
                    () -> {
                        synchronized (this) {
                            try {
                                if (!closed && ticket == expected && !cancelled.getAsBoolean())
                                    frame(timeUs, edge);
                            } catch (IOException | RuntimeException | OutOfMemoryError optional) {
                                resetWindow(); // Only a demand read can switch to a different
                                // decoder.
                            } finally {
                                pending = false;
                            }
                        }
                    });
        }

        private boolean deliveredAt(long timeUs) {
            long[] table=timestamps;
            return table==null ? returnedTime==timeUs : closestIndex(table,timeUs)==returnedIndex;
        }

        Bitmap take(long timeUs, int edge, boolean sequential) throws IOException {
            if (deliveredAt(timeUs)
                    && edge == returnedEdge
                    && delivered != null
                    && !delivered.isRecycled()) return delivered;
            delivered = null;
            synchronized (this) {
                ticket++;
                if (closed) throw new IOException("Reader released");
                running = sequential;
                if (!running && (live != null || this.sequential!=null)) releaseStream();
                if (sequential && maxForwardStep > 1) {
                    long frameBytes = 4L * orientedWidth * orientedHeight;
                    sequentialLimit =
                            (int)
                                    Math.max(
                                            1,
                                            Math.min(
                                                    12,
                                                    Math.min(
                                                                    40L << 20,
                                                                    Runtime.getRuntime().maxMemory()
                                                                            / 10)
                                                            / frameBytes));
                } else sequentialLimit = 1;
                Bitmap result = frame(timeUs, edge);
                returnedTime = timeUs;
                returnedIndex = timestamps==null ? -1 : closestIndex(timestamps,timeUs);
                returnedEdge = edge;
                return delivered = result;
            }
        }

        private void resetWindow() {
            if (window != null) for (Bitmap b : window) if (b != null) b.recycle();
            window = null;
        }

        Reader(Context context, Uri uri, BooleanSupplier cancelled) throws IOException {
            try {
                this.uri = uri;
                metadata.setDataSource(context, uri);
                String mime =
                        metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
                int count = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT);
                int width = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                int height = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                rotation = readInt(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                boolean canIndex=("video/mp4".equals(mime)||"video/quicktime".equals(mime))
                        && count>=2 && count<=MAX_FRAMES;
                if ((!canIndex && !rolling) || width <= 0
                        || height <= 0
                        || (long) width * height > MAX_SOURCE_PIXELS) {
                    throw new IOException("Indexed frame access unavailable");
                }
                boolean rotated = rotation == 90 || rotation == 270;
                orientedWidth = rotated ? height : width;
                orientedHeight = rotated ? width : height;
                maxForwardStep = batchLimit(width * height, Runtime.getRuntime().maxMemory());
                sampleCount=canIndex?count:0;
                if(!rolling)timestamps = index(context, uri, count, cancelled);
            } catch (IOException | RuntimeException error) {
                close();
                throw error;
            }
        }

        synchronized void pause() {
            ticket++;
            running = false;
            releaseStream();
            resetWindow();
        }

        private void releaseStream() {
            if(sequential!=null)sequential.close();
            sequential=null;
            if(texture!=null)texture.close();
            texture=null;
            presentedTime=-1;
            if (live != null) live.close();
            live = null;
        }

        private Bitmap stream(int index, int edge) {
            if (!eligible
                    || !running
                    || (lastIndex >= 0 && index <= lastIndex)
                    || cancelled.getAsBoolean()) return null;
            float scale = edge / (float) Math.max(orientedWidth, orientedHeight);
            int w = Math.max(1, Math.round(orientedWidth * scale));
            int h = Math.max(1, Math.round(orientedHeight * scale));
            long heap = Runtime.getRuntime().maxMemory();
            if (4L * w * h > Math.min(34L << 20, heap / 8)
                    || 4L * orientedWidth * orientedHeight > heap / 5) return null;
            try {
                if (live == null) {
                    resetWindow();
                    live = new VideoStreamReader();
                    live.open(context, uri, w, h, rotation);
                }
                Bitmap frame = live.read(timestamps[index], w, h, cancelled);
                streamed.incrementAndGet();
                decoded = previous = -1;
                return frame;
            } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError unsupported) {
                releaseStream();
                eligible = false;
                streamFallbacks.incrementAndGet();
                return null;
            }
        }

        /** Keep a sequential decoder even when the effect pipeline needs a CPU picture.
         * A random seek still uses the retriever. Once a reverse run needs batching or the
         * device rejects a texture we return to the original indexed reader. */
        private Bitmap sequentialPicture(long timeUs,int edge)throws IOException {
            if(!running){
                if(lastFrame!=null && lastEdge==edge && presentedTime==timeUs && !lastFrame.isRecycled())
                    return lastFrame;
                Bitmap result=metadata.getScaledFrameAtTime(timeUs,MediaMetadataRetriever.OPTION_CLOSEST,edge,edge);
                if(result==null)throw new IOException("No seek picture");
                lastEdge=edge;
                presentedTime=timeUs;
                return lastFrame=result;
            }
            if(edge!=decoderEdge && sequential!=null)releaseStream();
            float scale=edge/(float)Math.max(orientedWidth,orientedHeight);
            int w=Math.max(1,Math.round(orientedWidth*scale)),h=Math.max(1,Math.round(orientedHeight*scale));
            if(4L*w*h>Math.min(34L<<20,Runtime.getRuntime().maxMemory()/8))
                throw new IOException("Frame exceeds decode budget");
            if(sequential==null){
                texture=new StreamTexture();
                sequential=new WindowDecoder(uri.toString());
                sequential.open(context,texture.start(w,h,rotation));
                if(sequential.rotation!=rotation)throw new IOException("Conflicting rotation");
                decoderEdge=edge;
            }else if(timeUs<presentedTime && sampleCount>0){
                throw new IOException("Use indexed reverse window");
            }
            long pts=sequential.select(timeUs,cancelled);
            presentedTime=timeUs;
            if(pts<0){
                if(lastFrame==null||lastFrame.isRecycled()||lastEdge!=edge)
                    throw new IOException("Decoded image unavailable");
                return lastFrame;
            }
            Bitmap picture=texture.read(pts,w,h,cancelled);
            streamed.incrementAndGet();
            lastEdge=edge;
            return lastFrame=picture;
        }

        Bitmap frame(long timeUs, int edge) throws IOException {
            if(timestamps==null){
                try{
                    return sequentialPicture(timeUs,edge);
                }catch(IOException|RuntimeException|LinkageError|OutOfMemoryError unavailable){
                    releaseStream();
                    if(cancelled.getAsBoolean())throw new CancellationException();
                    if(sampleCount==0)throw new IOException("No index available",unavailable);
                    streamFallbacks.incrementAndGet();
                    timestamps=index(context,uri,sampleCount,cancelled);
                    eligible=false;
                }
            }
            int target = closestIndex(timestamps, timeUs);
            if (lastIndex == target
                    && lastEdge == edge
                    && lastFrame != null
                    && !lastFrame.isRecycled()) return lastFrame;
            lastFrame = null;
            Bitmap picture = stream(target, edge);
            if (cancelled.getAsBoolean()) throw new CancellationException();
            if (picture == null && maxForwardStep > 0) {
                try {
                    picture = indexedFrame(target, edge);
                } catch (IOException | RuntimeException | OutOfMemoryError unavailable) {
                    // This decoder cannot deliver full-size indexed frames. Keep the
                    // validated PTS table so upsampling still reuses identical frames.
                    resetWindow();
                    maxForwardStep = 0;
                }
            }
            if (picture == null) {
                picture =
                        metadata.getScaledFrameAtTime(
                                timestamps[target],
                                MediaMetadataRetriever.OPTION_CLOSEST,
                                edge,
                                edge);
                if (picture == null)
                    throw new IOException("Could not decode the selected timestamp");
            }
            lastIndex = target;
            lastEdge = edge;
            lastFrame = picture;
            return picture;
        }

        private Bitmap indexedFrame(int target, int edge) throws IOException {
            int step = previous < 0 ? 0 : target - previous;
            previous = target;
            // Group strided reads as well as consecutive ones, without decoding an unused
            // tail. Never inflate a batch for a random seek or an unstable velocity ramp.
            int stride = Math.abs(step);
            int count =
                    stride >= 1 && stride <= 4 && step == direction
                            ? 1 + (sequentialLimit - 1) / stride * stride
                            : 1;
            direction = step;
            Bitmap selected = null;
            if (window != null && target >= windowStart && target < windowStart + window.length) {
                selected = window[target - windowStart];
                window[target - windowStart] = null;
            }
            if (selected == null) {
                resetWindow();
                int start =
                        decoded >= 0
                                        && target > decoded
                                        && target - decoded <= maxForwardStep
                                        && (count == 1
                                                || target - decoded + count - 1 <= sequentialLimit)
                                ? decoded + 1
                                : target;
                int finish = target;
                if (count > 1 && step < 0) start = Math.max(0, target - count + 1);
                if (count > 1 && step > 0)
                    finish = Math.min(timestamps.length - 1, target + count - 1);
                List<Bitmap> batch = metadata.getFramesAtIndex(start, finish - start + 1);
                decoded = finish;
                if (batch.size() == finish - start + 1) {
                    window = batch.toArray(new Bitmap[0]);
                    windowStart = start;
                    selected = window[target - start];
                    window[target - start] = null;
                    for (int i = 0; i < target - start && step >= 0; i++) {
                        if (window[i] != null) window[i].recycle();
                        window[i] = null;
                    }
                } else for (Bitmap b : batch) if (b != null) b.recycle();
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
                picture =
                        Bitmap.createScaledBitmap(
                                selected,
                                Math.max(1, Math.round(orientedWidth * scale)),
                                Math.max(1, Math.round(orientedHeight * scale)),
                                true);
            } catch (RuntimeException | OutOfMemoryError error) {
                selected.recycle();
                throw error;
            }
            if (picture != selected) selected.recycle();
            return picture;
        }

        private int readInt(int key) {
            String value = metadata.extractMetadata(key);
            return value == null ? 0 : Integer.parseInt(value);
        }

        private long[] index(Context context, Uri uri, int count, BooleanSupplier cancelled)
                throws IOException {
            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(context, uri, null);
                int track = selectVideoTrack(extractor);
                if (auto
                        && (rotation == 0
                                || rotation == 90
                                || rotation == 180
                                || rotation == 270)) {
                    try {
                        eligible = VideoStreamReader.supports(extractor.getTrackFormat(track));
                    } catch (RuntimeException metadataMissing) {
                        eligible = false;
                    }
                }
                long[] times = new long[count];
                long deadline = SystemClock.elapsedRealtime() + INDEX_BUDGET_MS;
                for (int i = 0; i < count; i++) {
                    if ((i & 63) == 0
                            && (cancelled.getAsBoolean()
                                    || SystemClock.elapsedRealtime() >= deadline)) {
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
                    if (times[i] == times[i - 1])
                        throw new IOException("Video repeats presentation timestamps");
                }
                return times;
            } finally {
                extractor.release();
            }
        }

        private static int selectVideoTrack(MediaExtractor extractor) throws IOException {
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
            return selected;
        }

        @Override
        public synchronized void close() {
            closed = true;
            releaseStream();
            delivered = null;
            resetWindow();
            lastFrame = null;
            try {
                metadata.release();
            } catch (Exception ignored) {
            }
        }
    }
}
