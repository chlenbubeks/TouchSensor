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
    private final Set<String> unsupportedColor = java.util.concurrent.ConcurrentHashMap.newKeySet();

    void rejectColor(String source) { unsupportedColor.add(source); }
    boolean colorRejected(String source) { return unsupportedColor.contains(source); }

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
                long init=RenderTrace.tick();
                reader = new Reader(context, Uri.parse(source), cancelled);
                RenderTrace.span("openSource",init);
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
            RenderTrace.error("indexed.fallback",unsupported);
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
        unsupportedColor.clear();
    }

    private volatile String streamIssue="", streamInfo="";

    private void noteStreamIssue(Throwable failure) {
        streamIssue=" streamIssue="+BenchRunner.failure(failure);
        if(failure instanceof VideoStreamReader.UnsupportedOutput rejected)
            streamIssue+=" colorReject="+rejected.reason;
    }

    String stats() {
        int scaled = 0;
        for (Reader reader : readers.values()) if (reader.maxForwardStep == 0) scaled++;
        String size=readers.size()==1?" sourceSize="+readers.values().iterator().next().orientedWidth+
                "x"+readers.values().iterator().next().orientedHeight:"";
        return size+streamInfo+streamIssue+" streamFrames="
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
        private long texturePts = -1;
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

        // The decoder thread can fill one more window while the render thread takes
        // pictures from the current one. Both windows belong to this reader. Never hold
        // the reader monitor during speculative retriever IO. Before accessing metadata
        // on demand or releasing it we take or discard the outstanding job under its
        // own lock. No waiting for executor dispatch, even after shutdownNow().
        private Batch nextBatch;

        private final class Batch implements Runnable {
            final int start, count;
            private Bitmap[] images;
            private boolean claimed;
            Batch(int start, int count) {
                this.start = start;
                this.count = count;
            }

            @Override public synchronized void run() {
                if (claimed) return;
                claimed = true;
                if (cancelled.getAsBoolean()) return;
                try {
                    images = readBatch(start, count);
                } catch (IOException | RuntimeException | OutOfMemoryError optional) {
                    // Retry this timestamp on demand before switching to scaled seeks.
                }
            }

            synchronized Bitmap[] take(int target) {
                if (target < start || target >= start + count) {
                    discard();
                    return null;
                }
                if (!claimed) run(); // executor is busy with another clip
                Bitmap[] result = images;
                images = null;
                return result;
            }

            synchronized void discard() {
                claimed = true;
                if (images != null) for (Bitmap b : images) if (b != null) b.recycle();
                images = null;
            }
        }

        private Bitmap[] readBatch(int first, int count) throws IOException {
            List<Bitmap> frames = metadata.getFramesAtIndex(first, count);
            if (frames.size() == count) return frames.toArray(new Bitmap[0]);
            for (Bitmap b : frames) if (b != null) b.recycle();
            throw new IOException("Short indexed frame batch");
        }

        private void stage(ExecutorService pool, int target) {
            if (nextBatch != null || previous < 0 || !running) return;
            int step = target - previous;
            if (step == 0 || Math.abs(step) > 4) return;
            // Account for BOTH windows. Keep a hard cap across large sources even on
            // high-RAM phones. Don't speculate if one raw picture exhausts the budget.
            long bytes = 4L * orientedWidth * orientedHeight;
            long slots = Math.min(64L << 20, Runtime.getRuntime().maxMemory() / 6) / bytes;
            int count = (int) Math.min(sequentialLimit, slots / 2);
            if (count < 2) return;
            int first = target;
            if (window != null) {
                int remaining = 0;
                for (Bitmap b : window) if (b != null) remaining++;
                if (remaining + count > slots) return;
                first = step > 0 ? Math.max(target, windowStart + window.length)
                                 : Math.min(target, windowStart - 1);
            }
            if (step < 0) {
                count = Math.min(count, first + 1);
                first -= count - 1;
            } else count = Math.min(count, timestamps.length - first);
            if (count <= 0) return;
            nextBatch = new Batch(first, count);
            pool.execute(nextBatch);
        }

        void ahead(ExecutorService pool, long timeUs, int edge, BooleanSupplier cancelled) {
            if (pending || deliveredAt(timeUs) && returnedEdge == edge) return;
            if (timestamps != null && !eligible && maxForwardStep > 1 && sequentialLimit > 1) {
                stage(pool, closestIndex(timestamps, timeUs));
                return;
            }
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
                    && !delivered.isRecycled()) { RenderTrace.flag("decodedReuse"); return delivered; }
            delivered = null;
            long locking=RenderTrace.tick();
            synchronized (this) {
                ticket++;
                if (closed) throw new IOException("Reader released");
                RenderTrace.span("readerWait",locking);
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
            if (nextBatch != null) {
                nextBatch.discard();
                nextBatch = null;
                decoded = -1;
            }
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
            texturePts=-1;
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
                noteStreamIssue(unsupported);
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
                RenderTrace.flag("androidSeek");
                Bitmap result=metadata.getScaledFrameAtTime(timeUs,MediaMetadataRetriever.OPTION_CLOSEST,edge,edge);
                if(result==null)throw new IOException("No seek picture");
                lastEdge=edge;
                presentedTime=timeUs;
                return lastFrame=result;
            }
            float scale=edge/(float)Math.max(orientedWidth,orientedHeight);
            int w=Math.max(1,Math.round(orientedWidth*scale)),h=Math.max(1,Math.round(orientedHeight*scale));
            if(4L*w*h>Math.min(34L<<20,Runtime.getRuntime().maxMemory()/8))
                throw new IOException("Frame exceeds decode budget");
            if(sequential==null){
                texture=new StreamTexture();
                sequential=new WindowDecoder(uri.toString());
                try {sequential.open(context,texture.start(w,h,rotation));}
                finally {streamInfo=sequential.sourceInfo;}
                if(sequential.rotation!=rotation)throw new IOException("Conflicting rotation");
            }else if(timeUs<presentedTime && sampleCount>0){
                throw new IOException("Use indexed reverse window");
            }
            long pts=sequential.select(timeUs,cancelled);
            presentedTime=timeUs;
            if(pts<0 && lastFrame!=null && !lastFrame.isRecycled() && lastEdge==edge)
                return lastFrame;
            // Decoding is independent of the playback viewport. A repeated PTS at a
            // different quality can be read from the same full-resolution OES texture.
            long transfer=RenderTrace.tick();
            Bitmap picture;
            if(pts>=0) {
                picture=texture.read(pts,w,h,cancelled);
                texturePts=pts;
            } else {
                if(texturePts<0) throw new IOException("Decoded image unavailable");
                picture=texture.draw(texturePts,w,h,false);
                RenderTrace.flag("textureReuse");
            }
            RenderTrace.span("textureReadback",transfer);
            streamed.incrementAndGet();
            lastEdge=edge;
            return lastFrame=picture;
        }

        Bitmap frame(long timeUs, int edge) throws IOException {
            if (timestamps == null) {
                if (running && colorRejected(uri.toString())) {
                    RenderTrace.flag("knownColorFallback");
                } else {
                    try {
                        return sequentialPicture(timeUs,edge);
                    } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError unavailable) {
                        noteStreamIssue(unavailable);
                        if (unavailable instanceof VideoStreamReader.UnsupportedOutput)
                            rejectColor(uri.toString());
                        if (!cancelled.getAsBoolean()) RenderTrace.error("stream.indexFallback",unavailable);
                    }
                }
                releaseStream();
                if (cancelled.getAsBoolean()) throw new CancellationException();
                if (sampleCount==0) throw new IOException("No index available");
                streamFallbacks.incrementAndGet();
                long rebuild=RenderTrace.tick();
                timestamps=index(context,uri,sampleCount,cancelled);
                RenderTrace.span("buildIndex",rebuild);
                eligible=false;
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
                    RenderTrace.flag("byIndex");
                    picture = indexedFrame(target, edge);
                } catch (IOException | RuntimeException | OutOfMemoryError unavailable) {
                    // This decoder cannot deliver full-size indexed frames. Keep the
                    // validated PTS table so upsampling still reuses identical frames.
                    resetWindow();
                    maxForwardStep = 0;
                }
            }
            if (picture == null) {
                RenderTrace.flag("androidSeek");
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
            if (selected == null && nextBatch != null) {
                Batch job = nextBatch;
                nextBatch = null;
                long wait = RenderTrace.tick();
                Bitmap[] ready = job.take(target);
                RenderTrace.span("batchWait", wait);
                decoded = -1;
                if (ready != null) {
                    resetWindow();
                    window = ready;
                    windowStart = job.start;
                    decoded = windowStart + ready.length - 1;
                    selected = window[target - windowStart];
                    window[target - windowStart] = null;
                    RenderTrace.flag("batchHit");
                } else RenderTrace.flag("batchMiss");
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
                long read = RenderTrace.tick();
                window = readBatch(start, finish - start + 1);
                RenderTrace.span("batchRead", read);
                decoded = finish;
                windowStart = start;
                selected = window[target - start];
                window[target - start] = null;
            }
            // Reclaim skipped pictures on fast/strided playback.
            if (step != 0) {
                int delta = step > 0 ? -1 : 1;
                for (int i = target - windowStart + delta; i >= 0 && i < window.length; i += delta) {
                    if (window[i] != null) window[i].recycle();
                    window[i] = null;
                }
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
