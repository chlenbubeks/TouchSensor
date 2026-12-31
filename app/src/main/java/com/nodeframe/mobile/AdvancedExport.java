package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.annotation.OptIn;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.Clock;
import androidx.media3.common.util.ConstantRateTimestampIterator;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.TimestampIterator;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.MatrixTransformation;
import androidx.media3.transformer.AssetLoader;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultAssetLoaderFactory;
import androidx.media3.transformer.DefaultDecoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.SampleConsumer;
import androidx.media3.transformer.Transformer;

import com.google.common.collect.ImmutableMap;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Supplies rendered TOP frames to Transformer and optionally adds the first clip's audio track. */
@OptIn(markerClass = UnstableApi.class)
final class AdvancedExport implements AutoCloseable {
    private static final String TAG = "TouchSensorExport";
    private static final Uri FRAME_SOURCE = Uri.parse("touchsensor-export://graph/frames");
    private static final int WAIT_MS = 8;
    private static final int TURBO_WAIT_MS = 2;
    private static final int DEFAULT_IN_FLIGHT = 2;
    private static final int MAX_IN_FLIGHT = 4;
    private static final long MAX_QUEUED_BITMAP_BYTES = 32L << 20;
    private final Context context;
    private final TopProgram program;
    private final ExportSettings settings;
    private final ProjectSettings project;
    private final GraphDocument.AudioRoute audioRoute;
    private final ExportProgress exportProgress;
    private final boolean animated;
    private final int waitMs;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            work -> new Thread(work, "touchsensor-export-frames"));
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Semaphore frameCapacity = new Semaphore(DEFAULT_IN_FLIGHT);
    // One permit per uploaded bitmap, not per output timestamp. The GL callback and the
    // renderer have different owners and the callback can fire before queueInputBitmap returns.
    private final java.util.concurrent.ConcurrentLinkedQueue<Long> uploadEnds =
            new java.util.concurrent.ConcurrentLinkedQueue<>();
    private long timelineUploads;
    private final Paint picturePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF outputBounds = new RectF();

    // Session rendering, history, and shader resources all live on the frame worker.
    private TopProgram.Session session;
    private IndexedExportVideo indexedVideo;
    private volatile int progress = -1;
    private volatile String renderStats = "";

    private GraphDocument.RenderPlan candidate;
    private volatile GraphDocument.RenderPlan surface;
    private volatile boolean window;
    private String graphMovie;
    private volatile String copy;
    private final AtomicBoolean pendingThumbnail = new AtomicBoolean();
    private long lastThumbnailNs = Long.MIN_VALUE;

    private volatile boolean gpuActive;
    private volatile boolean retried;
    boolean copyingVideo(){return copy!=null;}
    boolean windowInput(){return window;}

    String detail(){
        if(copy!=null)return tr("Original video · no re-encode","Исходное видео · без перекодирования");
        if(surface!=null)return tr("GPU · Nodes","GPU · ноды");
        if(window && gpuActive)return tr("GPU · direct video","GPU · прямое видео");
        if(retried)return tr("Compatibility renderer · retry","Совместимый рендер · повтор");
        return window ? tr("Compositor","Композиция") : null;
    }

    String renderStats() { return copy!=null ? " path=original-packets" : surface == null ? renderStats : " path=android-surface"; }

    void considerSurface(GraphDocument.RenderPlan plan) {
        EngineOptions options = EngineOptions.current;
        if (project!=null && animated && settings.useOptimizedProcessing() && EngineOptions.direct()) {
            if(cut==null && VideoLane.plainGraph(plan) && plan.uri.equals(program.firstVideo)){
                graphMovie=plan.uri;
                window=true;
            } else if (cut!=null && settings.turbo) {
                window=cut.ordered().stream().anyMatch(c->cut.enabled(Timeline.track(c)) && VideoLane.plain(c));
            }
        }
        if (options.surfaces && options.mode == EngineOptions.AUTO && options.decoder != EngineOptions.SOFTWARE
                && settings.useOptimizedProcessing() && cut == null && project != null && animated
                && SurfaceExport.supports(plan) && plan.uri.equals(program.firstVideo)) candidate = plan;
    }

    boolean usesSurface() { return surface != null || window || copy!=null; }

    synchronized boolean retryWithBitmaps() {
        if (!usesSurface() || closed.get()) return false;
        RenderTrace.event("export.retry.bitmap");
        surface = null;
        copy=null;
        window=false;
        renderStats="";
        retried=true;
        progress = 0;
        exportProgress.restartRendering();
        return true;
    }

    // The encoding thread never waits for a bitmap. Only the progress thumbnail
    // is rendered separately, at low resolution, on the existing frame worker.
    private synchronized void onSurfaceFrame(long count, long timeUs) {
        if (surface == null || closed.get()) return;
        EngineOptions.directFrames.incrementAndGet();
        exportProgress.rendering(count, totalFrames);
        progress = (int)Math.min(99, count * 100d / totalFrames);
        long now = System.nanoTime();
        if (lastThumbnailNs != Long.MIN_VALUE && now - lastThumbnailNs < 1_500_000_000L
                || !pendingThumbnail.compareAndSet(false, true)) return;
        lastThumbnailNs = now;
        try {
            worker.execute(() -> {
                try {
                    if (closed.get() || surface == null) return;
                    float k = Math.min(1f, 256f / Math.max(width, height));
                    Bitmap preview = session.render(program, Math.max(1, Math.round(width * k)),
                            Math.max(1, Math.round(height * k)), timeUs / 1000, count - 1, project.frameRate);
                    synchronized (AdvancedExport.this) {
                        if (!closed.get() && surface != null) exportProgress.rendered(count, preview);
                    }
                } catch (IOException | RuntimeException | OutOfMemoryError unavailable) {
                    // A preview failure never interrupts encoding.
                } finally { pendingThumbnail.set(false); }
            });
        } catch (java.util.concurrent.RejectedExecutionException closedWorker) {
            pendingThumbnail.set(false);
        }
    }
    private long durationUs;
    private long totalFrames;
    private float frameRate;
    private boolean hasAudio;
    private AudioTrack projectAudio;
    private int width;
    private int height;
    private int sceneWidth;
    private int sceneHeight;
    private final Timeline cut;
    private TimelineRenderer editorRenderer;
    private java.io.File mixedAudio;

    AdvancedExport(Context context, TopProgram program, ExportSettings settings,
                   ProjectSettings project, GraphDocument.AudioRoute audioRoute, ExportProgress exportProgress) {
        this(context, program, settings, project, audioRoute, exportProgress, null);
    }

    AdvancedExport(Context context, TopProgram program, ExportSettings settings,
                   ProjectSettings project, GraphDocument.AudioRoute audioRoute, ExportProgress exportProgress,
                   Timeline timeline) {
        cut = timeline;
        this.context = context.getApplicationContext();
        this.program = program;
        this.settings = settings;
        this.project = project;
        this.audioRoute = audioRoute;
        this.exportProgress = exportProgress;
        // The regular timeline analysis is deliberately conservative. Reuse a single upload when
        // the graph compiler can also prove that every evaluated dependency is time independent.
        animated = cut != null || program.animated && (!settings.turbo || !program.root.frameInvariant);
        waitMs = settings.turbo ? TURBO_WAIT_MS : WAIT_MS;
    }

    void prepare(Runnable onReady, Consumer<String> onError) {
        worker.execute(() -> {
            try {
                boolean optimized = settings.useOptimizedProcessing();
                if (cut == null && optimized && program.firstVideo != null) {
                    indexedVideo = new IndexedExportVideo(context, closed::get);
                    indexedVideo.streaming(EngineOptions.effective().mode != EngineOptions.COMPATIBLE);
                }
                if (cut == null) session = new TopProgram.Session(context, true, indexedVideo, optimized);
                prepareTimeline();
                if (window && settings.copySource) {
                    String original=cut==null?graphMovie:VideoLane.original(cut);
                    if(SurfaceExport.copyable(context,original,settings,project,closed::get)){
                        copy=original;
                        window=false;
                    }
                }
                if (copy==null && !window && candidate != null && SurfaceExport.matches(context, candidate, project, closed::get)) {
                    surface = candidate;
                }
                totalFrames = project == null ? Math.max(1, Math.round(frameRate * (durationUs / 1_000_000f)))
                        : project.durationFrames();
                outputBounds.set(0, 0, width, height);
                if(RenderTrace.recording())RenderTrace.event("export.ready "+width+"x"+height+" fps="+frameRate+
                        " frames="+totalFrames+" route="+(copy!=null?"packet-copy":window?"window":surface!=null?"surface":"bitmap"));
                if (settings.turbo && animated) {
                    frameCapacity.release(turboCapacity(width, height, Runtime.getRuntime().maxMemory())
                            - DEFAULT_IN_FLIGHT);
                }
                if (!closed.get()) {
                    progress = 0;
                    onReady.run();
                }
            } catch (IOException | RuntimeException error) {
                RenderTrace.error("export.prepare",error);
                Log.w(TAG, "Could not prepare the graph for export", error);
                if (!closed.get()) {
                    onError.accept(tr("Could not prepare the graph sources for export", "Не удалось подготовить источники графа к экспорту"));
                }
            }
        });
    }

    static int turboCapacity(int width, int height, long heapBytes) {
        long budget = Math.min(MAX_QUEUED_BITMAP_BYTES, heapBytes / 8);
        long pixels = (long) width * height;
        return (int) Math.max(DEFAULT_IN_FLIGHT, Math.min(MAX_IN_FLIGHT, budget / 4 / Math.max(1, pixels)));
    }

    private void prepareTimeline() throws IOException {
        if (project != null) {
            durationUs = project.timelineMicros();
            frameRate = project.frameRate;
            sceneWidth = width = project.width;
            sceneHeight = height = project.height;
            if (cut != null) {
                TimelineAudio sound = new TimelineAudio(context);
                boolean analyze=VideoLane.needsAnalysis(cut);
                if(settings.includeAudio || analyze){
                    for (org.json.JSONObject c : cut.ordered()) {
                        if (Timeline.track(c) < 0 && cut.enabled(Timeline.track(c)))
                            sound.load(c,closed::get,analyze);
                    }
                }
                editorRenderer = new TimelineRenderer(context, sound, true, closed::get);
                editorRenderer.prepare(cut);
                if (!settings.turbo) editorRenderer.video.streaming(false);
                if (settings.includeAudio) {
                    mixedAudio = sound.wave(cut, closed::get);
                    if (mixedAudio != null) projectAudio = new AudioTrack(Uri.fromFile(mixedAudio).toString(),
                            (durationUs + 999) / 1000, 1, 1);
                }
            } else prepareProjectAudio();
            return;
        }
        int sourceWidth = 1280;
        int sourceHeight = 720;
        long durationMs = settings.stillDurationMs;
        float sourceRate = ExportSettings.DEFAULT_STILL_FRAME_RATE;
        if (program.firstVideo != null) {
            durationMs = session.duration(program);
            if (durationMs <= 0) {
                throw new IOException(tr("The first clip has no known duration", "Не удалось определить длительность первого клипа"));
            }

            MediaMetadataRetriever metadata = new MediaMetadataRetriever();
            try {
                metadata.setDataSource(context, Uri.parse(program.firstVideo));
                sourceWidth = Math.max(2, readInt(metadata, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, sourceWidth));
                sourceHeight = Math.max(2, readInt(metadata, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT, sourceHeight));
                if (readInt(metadata, MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, 0) % 180 != 0) {
                    int previousWidth = sourceWidth;
                    sourceWidth = sourceHeight;
                    sourceHeight = previousWidth;
                }
                sourceRate = readRate(metadata);
                if (Build.VERSION.SDK_INT >= 28) {
                    int decodedFrames = readInt(metadata, MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT, 0);
                    if (decodedFrames > 1) {
                        float measuredRate = decodedFrames * 1_000f / durationMs;
                        if (measuredRate >= 1f && measuredRate <= 240f) {
                            sourceRate = measuredRate;
                        }
                    }
                }
                hasAudio = settings.includeAudio && "yes".equalsIgnoreCase(metadata.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
            } finally {
                metadata.release();
            }
        }

        durationUs = durationMs * 1_000L;
        frameRate = settings.frameRate == 0 ? sourceRate : program.firstVideo == null
                ? settings.frameRate : Math.min(settings.frameRate, sourceRate);
        Size size = settings.hasCustomSize() ? new Size(settings.width, settings.height)
                : VideoExporter.GraphFrame.outputSize(sourceWidth, sourceHeight);
        width = size.getWidth();
        height = size.getHeight();
        sceneWidth = width;
        sceneHeight = height;
    }

    private void prepareProjectAudio() throws IOException {
        if (!settings.includeAudio || audioRoute == null || audioRoute.muted || audioRoute.gain <= 0f) {
            return;
        }
        long trackDuration = audioLength(audioRoute.uri);
        if (trackDuration <= 0) {
            throw new IOException(tr("Audio File contains no readable track", "В Audio File In нет доступной аудиодорожки"));
        }
        projectAudio = new AudioTrack(audioRoute.uri, trackDuration, audioRoute.gain, audioRoute.speed);
    }

    private long audioLength(String source) throws IOException {
        MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        try {
            metadata.setDataSource(context, Uri.parse(source));
            if (!"yes".equalsIgnoreCase(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))) {
                return 0;
            }
            String duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return duration == null ? 0 : Long.parseLong(duration);
        } finally {
            metadata.release();
        }
    }

    static final class AudioTrack {
        final String uri;
        final long durationMs;
        final float gain;
        final float speed;

        AudioTrack(String uri, long durationMs, float gain, float speed) {
            this.uri = uri;
            this.durationMs = durationMs;
            this.gain = gain;
            this.speed = speed;
        }
    }

    private static int readInt(MediaMetadataRetriever metadata, int key, int fallback) {
        try {
            return Integer.parseInt(metadata.extractMetadata(key));
        } catch (NumberFormatException error) {
            return fallback;
        }
    }

    private static float readRate(MediaMetadataRetriever metadata) {
        String value = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE);
        if (value != null) {
            try {
                float rate = Float.parseFloat(value);
                if (rate >= 1f && rate <= 240f) {
                    return rate;
                }
            } catch (NumberFormatException ignored) { }
        }
        return ExportSettings.DEFAULT_STILL_FRAME_RATE;
    }

    AssetLoader.Factory assetLoaderFactory() {
        DefaultAssetLoaderFactory clipFactory = new DefaultAssetLoaderFactory(
                context, new DefaultDecoderFactory.Builder(context).build(), Clock.DEFAULT);
        return (item, looper, listener, compositionSettings) -> {
            if (FRAME_SOURCE.equals(item.mediaItem.localConfiguration.uri)) {
                return new FrameLoader(listener);
            }
            return clipFactory.createAssetLoader(item, looper, listener, compositionSettings);
        };
    }

    void timelineFrameConsumed(long count) {
        exportProgress.rendering(count, totalFrames);
        progress = (int) Math.min(99, count * 100d / totalFrames);
        Long end = uploadEnds.peek();
        if (end != null && count >= end) {
            uploadEnds.poll();
            frameCapacity.release();
        }
    }

    Composition composition() {
        if(copy!=null){
            // Retain the source packets only. Sound still follows the project's independent mix.
            EditedMediaItem source=new EditedMediaItem.Builder(MediaItem.fromUri(copy))
                    .setRemoveAudio(true).setDurationUs(durationUs).build();
            EditedMediaItemSequence movie=new EditedMediaItemSequence.Builder(source).build();
            Composition.Builder builder=projectAudio==null ? new Composition.Builder(movie)
                    : new Composition.Builder(movie,audioSequence(projectAudio,durationUs));
            exportProgress.phase(ExportProgress.Phase.ENCODING);
            return builder.setTransmuxVideo(true).build();
        }
        boolean gl=window;
        GraphDocument.RenderPlan route = surface;
        MediaItem item = route != null ? MediaItem.fromUri(route.uri)
                : gl ? new MediaItem.Builder().setUri(FRAME_SOURCE).setMimeType(settings.codec.mimeType).build()
                : new MediaItem.Builder().setUri(FRAME_SOURCE)
                .setImageDurationMs(Math.max(1L, (durationUs + 999L) / 1_000L))
                .setMimeType(MimeTypes.IMAGE_RAW).build();
        EditedMediaItem.Builder frames = new EditedMediaItem.Builder(item)
                .setDurationUs(durationUs).setRemoveAudio(true);
        if (route == null) frames.setFrameRate(Math.max(1, Math.round(frameRate)));
        // Media3 calls this after uploading the bitmap. A static graph uploads one bitmap, then
        // sends it through the effect chain at every output timestamp.
        Matrix identity = new Matrix();
        MatrixTransformation frameConsumed = new MatrixTransformation() {
            private long lastTimestampUs = Long.MIN_VALUE;
            private long framesConsumed;

            @Override public Matrix getMatrix(long timestampUs) {
                if (!gl && !closed.get() && timestampUs > lastTimestampUs) {
                    lastTimestampUs = timestampUs;
                    if (route != null) {
                        onSurfaceFrame(Math.min(totalFrames, ++framesConsumed), timestampUs);
                    } else if (cut != null) {
                        timelineFrameConsumed(++framesConsumed);
                    } else if (animated) {
                        frameCapacity.release();
                    } else {
                        long count = Math.min(totalFrames, ++framesConsumed);
                        exportProgress.rendering(count, totalFrames);
                        progress = (int) Math.min(99, count * 100d / totalFrames);
                    }
                }
                return identity;
            }
        };
        List<androidx.media3.common.Effect> videoEffects = new ArrayList<>();
        if (route != null) videoEffects.addAll(TopGlEffects.build(route, width, height));
        videoEffects.add(frameConsumed);
        frames.setEffects(new Effects(Collections.emptyList(), videoEffects));
        EditedMediaItemSequence video = new EditedMediaItemSequence.Builder(frames.build()).build();
        if (project != null) {
            return projectAudio == null ? new Composition.Builder(video).build()
                    : new Composition.Builder(video, audioSequence(projectAudio,durationUs)).build();
        }
        if (!hasAudio) {
            return new Composition.Builder(video).build();
        }
        EditedMediaItem audio = new EditedMediaItem.Builder(MediaItem.fromUri(program.firstVideo))
                .setDurationUs(durationUs).setRemoveVideo(true).build();
        return new Composition.Builder(video, new EditedMediaItemSequence.Builder(audio).build()).build();
    }

    static EditedMediaItemSequence audioSequence(AudioTrack track,long durationUs) {
        long lengthMs = Math.max(1, (long) Math.ceil(durationUs * (double) track.speed / 1_000d));
        MediaItem.Builder source = new MediaItem.Builder().setUri(track.uri);
        if (track.durationMs > lengthMs) {
            source.setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                    .setEndPositionMs(lengthMs).build());
        }
        EditedMediaItem.Builder audio = new EditedMediaItem.Builder(source.build()).setRemoveVideo(true);
        List<AudioProcessor> audioEffects = new ArrayList<>(2);
        if (track.gain != 1f) {
            ChannelMixingAudioProcessor gain = new ChannelMixingAudioProcessor();
            for (int channels = 1; channels <= 8; channels++) {
                gain.putChannelMixingMatrix(ChannelMixingMatrix.create(channels, channels).scaleBy(track.gain));
            }
            audioEffects.add(gain);
        }
        if (track.speed != 1f) {
            StereoTempo speed = new StereoTempo();
            speed.setSpeed(track.speed);
            audioEffects.add(speed);
        }
        if (!audioEffects.isEmpty()) {
            audio.setEffects(new Effects(audioEffects, Collections.emptyList()));
        }
        return new EditedMediaItemSequence.Builder(audio.build())
                .setIsLooping(track.durationMs < lengthMs).build();
    }

    int getProgress() {
        return progress;
    }

    private TimestampIterator timeline() {
        return project == null ? new ConstantRateTimestampIterator(durationUs, frameRate)
                : new ProjectFrames(project.durationFrames(), project.frameRate);
    }

    private static final class ProjectFrames implements TimestampIterator {
        private final long first, count;
        private final int fps;
        private long index;

        ProjectFrames(long count, int fps) {
            this(0, count, fps);
        }

        ProjectFrames(long first, long count, int fps) {
            this.first = index = first;
            this.count = count;
            this.fps = fps;
        }

        @Override public boolean hasNext() { return index < count; }

        @Override public long next() { return timestamp(index++); }

        @Override public TimestampIterator copyOf() { return new ProjectFrames(first, count, fps); }

        @Override public long getLastTimestampUs() { return timestamp(count - 1); }

        private long timestamp(long frame) { return frame * 1_000_000L / fps; }
    }

    private Bitmap frame(long timestampUs, long frameIndex) throws IOException {
        double projectRate = project == null ? frameRate : (double) project.frameRate;
        if (cut != null) return editorRenderer.render(cut, (int) frameIndex, width, height);
        Bitmap source = session.render(program, sceneWidth, sceneHeight, timestampUs / 1_000L, frameIndex, projectRate);
        boolean matches = source.getWidth() == width && source.getHeight() == height;
        if (settings.useOptimizedProcessing() && matches && source.getConfig() == Bitmap.Config.ARGB_8888
                && !source.hasAlpha()
                && (Build.VERSION.SDK_INT < 26 || source.getColorSpace() != null && source.getColorSpace().isSrgb())) {
            // Media3 recycles queued inputs. A copy leaves the render session's cache intact.
            Bitmap copy = source.copy(Bitmap.Config.ARGB_8888, false);
            if (copy != null) return copy;
        }
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.drawColor(Color.BLACK);
        if (matches) {
            canvas.drawBitmap(source, null, outputBounds, picturePaint);
            return result;
        }
        float scale = VideoExporter.GraphFrame.coverScale(width, height, source.getWidth(), source.getHeight());
        float contentWidth = source.getWidth() * scale;
        float contentHeight = source.getHeight() * scale;
        float x = (width - contentWidth) / 2f;
        float y = (height - contentHeight) / 2f;
        canvas.drawBitmap(source, null, new RectF(x, y, x + contentWidth, y + contentHeight), picturePaint);
        return result;
    }

    @Override public void close() {
        if (closed.compareAndSet(false, true)) {
            worker.execute(() -> {
                try {
                    if (editorRenderer != null) editorRenderer.close();
                    if (mixedAudio != null) mixedAudio.delete();
                    if (session != null) session.close();
                } finally {
                    session = null;
                    if (indexedVideo != null) indexedVideo.close();
                    indexedVideo = null;
                }
            });
            worker.shutdown();
        }
    }

    private final class FrameLoader implements AssetLoader {
        private final Listener listener;
        private final boolean gl=window;
        private volatile boolean detached;
        private boolean stopped(){return detached || closed.get() || gl&&!window;}
        private long renderNs;
        private long previewNs;
        private long retries;

        FrameLoader(Listener listener) {
            this.listener = listener;
        }

        @Override public void start() {
            listener.onDurationUs(durationUs);
            listener.onTrackCount(1);
            if (closed.get()) return;
            try {
                worker.execute(this::queueFrames);
            } catch (RejectedExecutionException stopped) {
                if (!closed.get()) throw stopped;
            }
        }

        @Override public int getProgress(ProgressHolder holder) {
            holder.progress = Math.max(0, progress);
            return Transformer.PROGRESS_STATE_AVAILABLE;
        }

        @Override public ImmutableMap<Integer, String> getDecoderNames() {
            return ImmutableMap.of();
        }

        @Override public void release() {
            detached=true;
            // Keep the session and the mixed audio alive until retry or final job cleanup.
            if(!gl)close();
        }

        private void feedWindow(SampleConsumer consumer) throws IOException,InterruptedException {
            long start=System.nanoTime();
            int fps=project.frameRate;
            Semaphore ready=new Semaphore(0);
            consumer.setOnInputSurfaceReadyListener(ready::release);
            for(int i=0;!ready.tryAcquire(20,TimeUnit.MILLISECONDS);i++){
                if(stopped())return;
                if(i>=300)throw new IOException("Video pipeline did not connect");
            }
            if(stopped())return;
            try(WindowBridge bridge=new WindowBridge(context,consumer.getInputSurface(),this::stopped)){
                if (cut != null) bridge.videoPolicy = editorRenderer.video;
                bridge.start();
                for(long first=0;first<totalFrames&&!stopped();){
                    RenderTrace.Frame trace=RenderTrace.begin(cut==null?"graphExport":"export",first,width,height,fps);
                    try {
                        int run=cut==null?1:editorRenderer.runLength(cut,(int)first,
                                (int)Math.min(totalFrames,first+fps));
                        long timestamp=first*1_000_000L/fps;
                        VideoLane lane=cut==null?new VideoLane(graphMovie,timestamp/1000*1000,false,.5f,.5f)
                                :editorRenderer.videoLane(cut,(int)first,width,height);
                        gpuActive=bridge.prepare(lane,width,height,cut==null);
                        if(!gpuActive){
                            if(cut==null)throw new IOException("Movie surface unavailable");
                            // Transitions, titles, effects and overlaps use the complete compositor.
                            Bitmap b=frame(timestamp,first);
                            long upload=RenderTrace.tick();
                            try {bridge.image(b);} finally {b.recycle();}
                            RenderTrace.span("upload",upload);
                        }
                        for(long end=first+run;first<end;first++){
                            boolean reuse=trace==null;
                            if(reuse && RenderTrace.recording()) trace=RenderTrace.begin("export",first,width,height,fps);
                            long waitForEncoder=RenderTrace.tick();
                            long pts=first*1_000_000L/fps;
                            long limit=System.nanoTime()+6_000_000_000L;
                            while(!stopped() && (consumer.getPendingVideoFrameCount()>=3 ||
                                    !consumer.registerVideoFrame(pts))){
                                if(System.nanoTime()>limit)throw new IOException("Encoder input stalled");
                                Thread.sleep(1);
                            }
                            if(stopped())return;
                            RenderTrace.span("encoderQueue",waitForEncoder);
                            exportProgress.rendering(first+1,totalFrames);
                            bridge.present(pts,exportProgress,first+1,totalFrames);
                            progress=(int)Math.min(99,(first+1)*100d/totalFrames);
                            RenderTrace.end(trace,reuse?"reuse":gpuActive?"direct":"compositor");
                            trace=null;
                        }
                    } finally { RenderTrace.end(trace,"error"); }
                }
                if(stopped())return;
                renderStats=" path=video-window directFrames="+bridge.direct+" bitmapUploads="+bridge.uploads
                        +" submitMs="+(System.nanoTime()-start)/1_000_000;
                exportProgress.phase(ExportProgress.Phase.ENCODING);
                consumer.signalEndOfVideoInput();
            }
        }

        private void queueFrames() {
            try {
                // A decoded movie track uses registered Surface frames. In Media3 1.6
                // VIDEO_RAW selects texture IDs instead, which would bypass Surface registration.
                Format format = new Format.Builder().setWidth(width).setHeight(height)
                        .setFrameRate(frameRate).setSampleMimeType(gl ? settings.codec.mimeType : MimeTypes.IMAGE_RAW)
                        .setColorInfo(gl ? ColorInfo.SDR_BT709_LIMITED : ColorInfo.SRGB_BT709_FULL).build();
                listener.onTrackAdded(format, SUPPORTED_OUTPUT_TYPE_DECODED);
                SampleConsumer consumer = null;
                while (!stopped() && consumer == null) {
                    consumer = listener.onOutputFormat(format);
                    if (consumer == null) {
                        Thread.sleep(waitMs);
                    }
                }
                if (consumer == null || stopped()) {
                    return;
                }
                if(gl){feedWindow(consumer);return;}
                if(retried && cut!=null){
                    // Rewind stateful effects and reader clocks on their own worker. Keep the
                    // immutable document and the already verified PCM cache for the retry.
                    TimelineAudio sound=editorRenderer.audio;
                    editorRenderer.close();
                    editorRenderer=new TimelineRenderer(context,sound,true,closed::get);
                    editorRenderer.prepare(cut);
                    if(!settings.turbo)editorRenderer.video.streaming(false);
                    exportProgress.restartRendering();
                }
                long started = System.nanoTime();
                if (cut != null) {
                    int count = Math.toIntExact(totalFrames);
                    for (int first = 0; first < count && waitForFrameCapacity();) {
                        int length = settings.useOptimizedProcessing()
                                ? editorRenderer.runLength(cut, first, Math.min(count, first + cut.fps))
                                : 1;
                        long timestampUs = first * 1_000_000L / cut.fps;
                        uploadEnds.add((long) first + length);
                        if (!queueFrame(consumer, timestampUs, first + 1L, length)) return;
                        timelineUploads++;
                        first += length;
                    }
                } else if (animated) {
                    TimestampIterator times = timeline();
                    long frameIndex = 0;
                    while (times.hasNext() && waitForFrameCapacity()) {
                        long timestampUs = times.next();
                        if (timestampUs >= durationUs) {
                            break;
                        }
                        if (!queueFrame(consumer, timestampUs, ++frameIndex, 1)) return;
                        progress = (int) Math.min(99, frameIndex * 100d / totalFrames);
                    }
                } else {
                    if (!queueFrame(consumer, 0, 1, 0)) return;
                }
                if (!stopped()) {
                    if (animated) progress = 99;
                    long elapsed = System.nanoTime() - started;
                    // Report once per completed job. Do not retain source paths or per-frame events.
                    renderStats = " renderMs=" + renderNs / 1_000_000 + (session == null ? " timelineUploads=" + timelineUploads + editorRenderer.video.stats() : session.exportStats())
                            + " thumbnailMs=" + previewNs / 1_000_000
                            + " queueAndLoopMs=" + (elapsed - renderNs - previewNs) / 1_000_000
                            + " queueRetries=" + retries
                            + (indexedVideo == null ? "" : indexedVideo.stats());
                    exportProgress.phase(ExportProgress.Phase.ENCODING);
                    consumer.signalEndOfVideoInput();
                }
            } catch (ExportException error) {
                if (!stopped()) {
                    listener.onError(error);
                }
            } catch (IOException | InterruptedException | RuntimeException | OutOfMemoryError error) {
                if (!stopped()) {
                    RenderTrace.error("export.frame",error);
                    listener.onError(ExportException.createForAssetLoader(error, ExportException.ERROR_CODE_IO_UNSPECIFIED));
                }
            }
        }

        private long capacityWait;
        private boolean waitForFrameCapacity() throws InterruptedException {
            capacityWait=RenderTrace.tick();
            while (!closed.get()) {
                if (frameCapacity.tryAcquire(WAIT_MS, TimeUnit.MILLISECONDS)) {
                    return !closed.get();
                }
            }
            return false;
        }

        private boolean queueFrame(SampleConsumer consumer, long timestampUs, long frameIndex, int length)
                throws IOException, InterruptedException {
            if (closed.get()) return false;
            exportProgress.rendering(frameIndex, totalFrames);
            RenderTrace.Frame trace=RenderTrace.begin(cut==null?"graphExport":"export",frameIndex-1,width,height,frameRate);
            if(trace!=null){
                trace.queued(capacityWait);
                if(length!=1)RenderTrace.flag("run="+(length==0?totalFrames:length));
            }
            try {
                boolean ok=submitBitmap(consumer,timestampUs,frameIndex,length);
                RenderTrace.end(trace,"bitmap");
                return ok;
            } catch (IOException | InterruptedException | RuntimeException | Error failure) {
                RenderTrace.end(trace,"error");
                throw failure;
            }
        }

        private boolean submitBitmap(SampleConsumer consumer,long timestampUs,long frameIndex,int length)
                throws IOException,InterruptedException {
            long before = System.nanoTime();
            Bitmap bitmap = frame(timestampUs, frameIndex - 1);
            renderNs += System.nanoTime() - before;
            RenderTrace.span("compose",before);
            TimestampIterator times = length > 1
                    ? new ProjectFrames(frameIndex - 1, frameIndex - 1 + length, cut.fps)
                    : length == 1 ? new ConstantRateTimestampIterator(timestampUs, timestampUs + 1, 1f)
                    : timeline();
            boolean handedOff = false;
            try {
                before = System.nanoTime();
                if (!closed.get()) exportProgress.rendered(frameIndex, bitmap);
                previewNs += System.nanoTime() - before;
                RenderTrace.span("thumbnail",before);
                before=System.nanoTime();
                while (!closed.get()) {
                    int result = consumer.queueInputBitmap(bitmap, times);
                    if (result != SampleConsumer.INPUT_RESULT_TRY_AGAIN_LATER) {
                        handedOff = true;
                        return result != SampleConsumer.INPUT_RESULT_END_OF_STREAM;
                    }
                    retries++;
                    Thread.sleep(waitMs);
                }
                return false;
            } finally {
                RenderTrace.span("encoderQueue",before);
                if (!handedOff) {
                    bitmap.recycle();
                }
            }
        }
    }
}
