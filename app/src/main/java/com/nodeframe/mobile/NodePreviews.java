package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Renders a batch of graph previews at a shared timeline position. */
public final class NodePreviews implements GraphEditor.PreviewProvider {
    private static final int DEFAULT_WIDTH = 160;
    private static final int DEFAULT_FPS = 30;
    private static final int MAX_VIDEO_READERS = 4;
    private static final int MAX_SEQUENTIAL_READERS = 2;
    private static final long VIDEO_WARMUP_MS = 1_200;
    private static final long VIDEO_RETRY_MS = 50;
    private static final long OFFSCREEN_BYTES = 12L * 1024L * 1024L;

    public static final class Frame {
        private static final Paint PAINT = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final int stageWidth;
        private final int stageHeight;
        private final Bitmap bitmap;
        private final Matrix transform;
        private final RectF destination;
        final int activeStep;
        private float[] channels;
        private static final Paint ALPHA_ONLY=new Paint(Paint.FILTER_BITMAP_FLAG);
        static {
            ALPHA_ONLY.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{
                0,0,0,1,0, 0,0,0,1,0, 0,0,0,1,0, 0,0,0,0,255}));
        }

        Frame(Bitmap bitmap, GraphDocument.RenderPlan plan, boolean baked, int stageWidth, int stageHeight,
                      int activeStep) {
            this.activeStep = activeStep;
            this.stageWidth = stageWidth;
            this.stageHeight = stageHeight;
            this.bitmap = bitmap;
            transform = baked ? null : plan.matrix(stageWidth, stageHeight);
            float fit = Math.min(stageWidth / (float) bitmap.getWidth(), stageHeight / (float) bitmap.getHeight());
            float width = bitmap.getWidth() * fit;
            float height = bitmap.getHeight() * fit;
            destination = new RectF((stageWidth - width) / 2, (stageHeight - height) / 2,
                    (stageWidth + width) / 2, (stageHeight + height) / 2);
        }

        public void draw(Canvas canvas, RectF bounds) {draw(canvas,bounds,false,false);}
        void draw(Canvas canvas, RectF bounds,boolean transparent,boolean alphaOnly) {
            float scale = Math.min(bounds.width() / stageWidth, bounds.height() / stageHeight);
            int saved = canvas.save();
            canvas.clipRect(bounds);
            if(!transparent)canvas.drawColor(Color.rgb(6, 9, 13));
            canvas.translate(bounds.centerX() - stageWidth * scale / 2,
                    bounds.centerY() - stageHeight * scale / 2);
            canvas.scale(scale, scale);
            canvas.clipRect(0, 0, stageWidth, stageHeight);
            if (transform != null) {
                canvas.concat(transform);
            }
            canvas.drawBitmap(bitmap, null, destination, alphaOnly?ALPHA_ONLY:PAINT);
            canvas.restoreToCount(saved);
        }
    }

    private static final class CachedFrame {
        private final Bitmap input;
        private final Frame frame;

        CachedFrame(Bitmap input, Frame frame) {
            this.input = input;
            this.frame = frame;
        }
    }

    private final Context context;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        task.run();
    }, "touchsensor-node-previews"));
    private final Runnable tick = this::renderNext;
    private final Consumer<ScreenFrames.Snapshot> screenObserver = this::screenFrameChanged;
    private final Runnable cameraObserver = this::cameraFrameChanged;
    private final long startedAt = SystemClock.elapsedRealtime();
    private LongSupplier timelineClock;
    private IntSupplier projectFrameRate;
    private BooleanSupplier timelinePlaying;
    private long settleUntil;
    private long videoWarmupUntil;
    private final Map<String, Bitmap> images = new LinkedHashMap<>(16, .75f, true);
    private final Map<String, VideoReader> videos = new LinkedHashMap<>(8, .75f, true);
    private final Map<String, Bitmap> videoBatch = new HashMap<>();
    private final Map<GraphDocument.RenderPlan, CachedFrame> rendered = new HashMap<>();
    private Map<String, GraphDocument.RenderPlan> plans = new LinkedHashMap<>();
    private Map<String, Frame> frames = new LinkedHashMap<>();
    private Set<String> visibleIds;
    private String focusedOutput;
    private GraphDocument curveDraft;
    private int draftFrame;
    private TopProgram.Session session;
    private final boolean exactMovies;
    private IndexedExportVideo movieIndex;
    private int workerWidth;
    private int workerHeight;
    private ProjectSettings projectCanvas = ProjectSettings.DEFAULT;
    private int frameRate = DEFAULT_FPS;
    private int renderWidth;
    private int revision;
    private long timelineRevision;
    private int workerRevision = -1;
    private volatile int renderGeneration;
    private int batchGeneration;
    private long batchTimelineTime;
    private long visibleScreenGeneration;
    private long workerScreenGeneration;
    private boolean hasScreenSources;
    private boolean hasCameraSources;
    private boolean started;
    private boolean exportSuspended;
    private boolean released;
    private boolean requested;
    private boolean rendering;
    private boolean renderingPaused;
    private boolean sourceRefreshPending;

    public NodePreviews(Context context, Runnable changed) { this(context, changed, false); }

    NodePreviews(Context context, Runnable changed, boolean exactMovies) {
        this.exactMovies = exactMovies;
        this.context = context.getApplicationContext();
        this.changed = changed;
    }

    void setTimelineClock(LongSupplier frame, IntSupplier fps, BooleanSupplier playing) {
        timelineClock = frame;
        projectFrameRate = fps;
        timelinePlaying = playing;
        updateTimelinePosition();
    }

    void updateTimelinePosition() {
        timelineRevision++;
        settleUntil = SystemClock.elapsedRealtime() + 500;
        requestNow();
    }

    @Override public Frame getPreview(String nodeId) {
        if (hasScreenSources && visibleScreenGeneration != ScreenFrames.snapshot().generation
                && usesScreen(plans.get(nodeId))) return null;
        return frames.get(nodeId);
    }

    @Override public void setVisibleNodes(Set<String> ids) {
        if (!released && !Objects.equals(visibleIds, ids)) {
            visibleIds = new HashSet<>(ids);
            revision++;
            requestWithVideoWarmup();
        }
    }

    /** A modal keyframe editor only needs the selected result, even if its card is offscreen. */
    void focusOutput(String id) {
        if (released || Objects.equals(focusedOutput, id)) return;
        curveDraft = null;
        focusedOutput = id;
        revision++;
        requestWithVideoWarmup();
    }

    /** Keep only the latest drag position. Compile a snapshot when the renderer is ready for it. */
    void showCurveDraft(GraphDocument draft, int frame) {
        if (released || focusedOutput == null || (curveDraft == null && draft == null)) return;
        // Let intermediate frames finish while dragging. On release discard any last in-flight draft.
        if (draft == null) revision++;
        curveDraft = draft;
        draftFrame = frame;
        sourceRefreshPending = true;
        requestNow();
    }

    /** Positive values set a frame cap. Zero renders the next batch as soon as it is ready. */
    public void setFrameRate(int fps) {
        if (released) {
            return;
        }
        int rate = Math.max(0, Math.min(120, fps));
        if (frameRate != rate) {
            frameRate = rate;
            requestNow();
        }
    }

    void setProjectCanvas(ProjectSettings settings) {
        if (projectCanvas.width == settings.width && projectCanvas.height == settings.height) return;
        projectCanvas = settings;
        revision++;
        requestWithVideoWarmup();
    }

    /** Zero uses the default maximum edge for card previews. */
    public void setRenderWidth(int width) {
        if (released) {
            return;
        }
        int selected = width <= 0 ? 0 : Math.max(32, Math.min(1280, width));
        if (renderWidth != selected) {
            renderWidth = selected;
            revision++;
            requestWithVideoWarmup();
        }
    }

    private final Map<String,WireSignal> signals=new HashMap<>();
    WireSignal trace(String id){return signals.get(id);}
    public void setDocument(GraphDocument document) {
        setDocument(document, null);
    }

    /** A dedicated editor monitor only needs the graph rooted at the edited node. */
    void setDocument(GraphDocument document, String onlyOutput) {
        if (released) {
            return;
        }
        Map<String, GraphDocument.RenderPlan> latest = new LinkedHashMap<>();
        for (GraphDocument.Node node : document.nodes()) {
            if (onlyOutput != null && !node.id.equals(onlyOutput)) continue;
            GraphDocument.RenderPlan plan = document.resolve(node.id);
            if (plan.available()) {
                latest.put(node.id, plan);
            }
        }
        if (latest.equals(plans)) {
            return;
        }
        if (frames.keySet().removeIf(id -> !latest.containsKey(id)
                || !Objects.equals(plans.get(id).uri, latest.get(id).uri)
                || (usesScreen(plans.get(id)) || usesScreen(latest.get(id)))
                    && !Objects.equals(plans.get(id), latest.get(id)))) {
            changed.run();
        }
        signals.keySet().retainAll(latest.keySet());
        plans = latest;
        hasScreenSources = latest.values().stream().anyMatch(NodePreviews::usesScreen);
        hasCameraSources = latest.values().stream().anyMatch(NodePreviews::usesCamera);
        revision++;
        requestWithVideoWarmup();
    }

    public void onHostStart() {
        if (!released && !started) {
            started = true;
            if (canRender()) startRendering();
        }
    }

    public void onHostStop() {
        if (started) {
            boolean wasRendering = canRender();
            started = false;
            if (wasRendering) stopRendering();
        }
    }

    /** Call on the main thread. Keeps existing cards while releasing thumbnail render resources. */
    public void setExportSuspended(boolean suspended) {
        if (released || exportSuspended == suspended) return;
        exportSuspended = suspended;
        if (started) {
            if (suspended) stopRendering();
            else startRendering();
        }
    }

    private void startRendering() {
        ScreenFrames.subscribe(screenObserver);
        LiveInputs.shared(context).addCameraObserver(cameraObserver);
        screenFrameChanged(ScreenFrames.snapshot());
        requestWithVideoWarmup();
    }

    private void stopRendering() {
        renderGeneration++;
        main.removeCallbacks(tick);
        requested = false;
        sourceRefreshPending = false;
        ScreenFrames.unsubscribe(screenObserver);
        LiveInputs.shared(context).removeCameraObserver(cameraObserver);
        worker.execute(this::closeWorker);
        discardScreenPreviews();
    }

    private boolean canRender() {
        return started && !exportSuspended && !released;
    }

    public void release() {
        if (!released) {
            onHostStop();
            released = true;
            curveDraft = null;
            plans.clear();
            frames.clear();
            worker.shutdown();
        }
    }

    void refreshExternalSources() {
        sourceRefreshPending = true;
        requestNow();
    }

    private void requestNow() {
        main.removeCallbacks(tick);
        requested = false;
        schedule(0);
    }

    private void requestWithVideoWarmup() {
        videoWarmupUntil = SystemClock.elapsedRealtime() + VIDEO_WARMUP_MS;
        requestNow();
    }

    private void screenFrameChanged(ScreenFrames.Snapshot snapshot) {
        boolean generationChanged = visibleScreenGeneration != snapshot.generation;
        visibleScreenGeneration = snapshot.generation;
        if (!canRender() || !hasScreenSources) return;
        if (generationChanged) {
            revision++;
            discardScreenPreviews();
            requestNow();
        } else if (snapshot.bitmap != null && timelinePlaying != null && !timelinePlaying.getAsBoolean()) {
            sourceRefreshPending = true;
            requestNow();
        }
    }

    private void discardScreenPreviews() {
        if (hasScreenSources && frames.keySet().removeIf(id -> usesScreen(plans.get(id)))) changed.run();
    }

    private static boolean usesScreen(GraphDocument.RenderPlan plan) {
        return plan != null && plan.program != null && plan.program.screenInput;
    }

    private static boolean usesCamera(GraphDocument.RenderPlan plan) {
        return plan.program != null && plan.program.cameraInput;
    }

    private void cameraFrameChanged() {
        if (canRender() && hasCameraSources && timelinePlaying != null && !timelinePlaying.getAsBoolean()) {
            sourceRefreshPending = true;
            requestNow();
        }
    }

    private void schedule(long delay) {
        if (canRender() && !rendering && !requested && !plans.isEmpty()
                && (focusedOutput != null || visibleIds == null || !visibleIds.isEmpty())) {
            requested = true;
            main.postDelayed(tick, delay);
        }
    }

    private void renderNext() {
        requested = false;
        if (!canRender() || plans.isEmpty()) {
            return;
        }
        boolean drafting = curveDraft != null && focusedOutput != null;
        Map<String, GraphDocument.RenderPlan> snapshot = visibleIds == null && focusedOutput == null
                ? plans : new LinkedHashMap<>();
        if (focusedOutput != null) {
            GraphDocument.RenderPlan result = drafting ? curveDraft.resolve(focusedOutput) : plans.get(focusedOutput);
            if (result != null && result.available()) snapshot.put(focusedOutput, result);
        } else if (visibleIds != null) {
            for (Map.Entry<String, GraphDocument.RenderPlan> item : plans.entrySet()) {
                if (visibleIds.contains(item.getKey())) {
                    snapshot.put(item.getKey(), item.getValue());
                }
            }
        }
        if (snapshot.isEmpty()) {
            return;
        }
        int version = revision;
        long timelineVersion = timelineRevision;
        int generation = renderGeneration;
        long captureGeneration = ScreenFrames.snapshot().generation;
        int[] stage = projectCanvas.previewSize(renderWidth == 0 ? DEFAULT_WIDTH : renderWidth);
        int width = stage[0];
        int height = stage[1];
        long clock = SystemClock.elapsedRealtime();
        long projectFrame = drafting ? draftFrame : timelineClock == null ? -1 : timelineClock.getAsLong();
        int projectRate = projectFrameRate == null ? 0 : projectFrameRate.getAsInt();
        long elapsed = projectRate > 0 ? projectFrame * 1_000L / projectRate : clock - startedAt;
        boolean paused = timelinePlaying != null && !timelinePlaying.getAsBoolean();
        sourceRefreshPending = false;
        rendering = true;
        worker.execute(() -> {
            Map<String, Frame> result = new LinkedHashMap<>();
            boolean moving = false;
            boolean videoPending = false;
            try {
                batchGeneration = generation;
                if (!isBatchActive()) return;
                batchTimelineTime = elapsed;
                renderingPaused = paused;
                if (workerScreenGeneration != captureGeneration) {
                    rendered.keySet().removeIf(NodePreviews::usesScreen);
                    workerScreenGeneration = captureGeneration;
                }
                if (workerWidth != width || workerHeight != height) {
                    images.clear();
                    rendered.clear();
                    workerWidth = width;
                    workerHeight = height;
                }
                videoBatch.clear();
                if (workerRevision != version || drafting) {
                    workerRevision = version;
                    rendered.keySet().retainAll(new HashSet<>(snapshot.values()));
                    discardUnusedReaders(snapshot);
                }
                Map<GraphDocument.RenderPlan, Frame> batch = new HashMap<>();
                for (Map.Entry<String, GraphDocument.RenderPlan> item : snapshot.entrySet()) {
                    if (!isBatchActive()) break;
                    GraphDocument.RenderPlan plan = item.getValue();
                    moving |= moving(plan);
                    Frame frame = batch.computeIfAbsent(plan,
                            key -> render(key, elapsed, width, height, projectFrame, projectRate));
                    if (frame != null) {
                        result.put(item.getKey(), frame);
                    } else if (plan.sourceType == GraphDocument.Type.VIDEO) {
                        videoPending = true;
                    }
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // Retain the previous result for a card whose source is temporarily unavailable.
            } finally {
                boolean animated = moving;
                boolean waitingForVideo = videoPending || videoBatch.containsValue(null);
                main.post(() -> accept(version, timelineVersion, generation, snapshot, clock, result, animated,
                        waitingForVideo, captureGeneration));
            }
        });
    }

    private boolean isBatchActive() {
        return batchGeneration == renderGeneration;
    }

    private static boolean moving(GraphDocument.RenderPlan plan) {
        return plan.program == null ? plan.sourceType == GraphDocument.Type.VIDEO : plan.program.animated;
    }

    private Frame render(GraphDocument.RenderPlan plan, long elapsed, int width, int height, long projectFrame,
                         int projectRate) {
        CachedFrame previous = rendered.get(plan);
        if (previous != null && !moving(plan) && (plan.program == null || !plan.program.screenGrab)) {
            return previous.frame;
        }
        RenderTrace.Frame trace=RenderTrace.begin("card",projectFrame,width,height,projectRate);
        String path="bitmap";
        try {
            Bitmap input;
            Bitmap bitmap;
            if (plan.program != null) {
                if (session == null) {
                    if (exactMovies) movieIndex = new IndexedExportVideo(context, () -> !isBatchActive());
                    session = TopProgram.Session.monitor(context, movieIndex != null ? movieIndex : this::timelineVideoFrame);
                }
                if (movieIndex != null) movieIndex.streaming(!renderingPaused
                        && EngineOptions.effective().mode != EngineOptions.COMPATIBLE);
                session.scriptCanvas(projectCanvas.width,projectCanvas.height);
                input = session.render(plan.program, width, height, elapsed, projectFrame, projectRate);
                bitmap = input;
            } else {
                input = plan.sourceType == GraphDocument.Type.VIDEO
                        ? videoFrame(plan.uri, elapsed, width, height) : imageFrame(plan.uri, Math.max(width, height));
                if (previous != null && previous.input == input) {
                    return previous.frame;
                }
                bitmap = input == null || !plan.hasEffects() ? input : TopEffects.render(input, plan, width, height);
            }
            if (bitmap != null) {
                if (previous != null && previous.frame.bitmap == bitmap) {
                    return previous.frame;
                }
                Frame frame = new Frame(bitmap, plan, plan.program != null || plan.hasEffects(), width, height,
                        session == null ? -1 : session.displayedStep(plan.program));
                if(session!=null)frame.channels=session.displayedChannels(plan.program);
                rendered.put(plan, new CachedFrame(input, frame));
                return frame;
            }
        } catch (Exception | OutOfMemoryError ignored) {
            // The floating preview reports the errors for a node when it is inspected.
            path="error";
            RenderTrace.error("node.card",ignored);
        } finally {
            RenderTrace.end(trace,path);
        }
        return previous == null ? null : previous.frame;
    }

    private Bitmap imageFrame(String source, int width) throws IOException {
        Bitmap bitmap = images.get(source);
        if (bitmap == null) {
            bitmap = VideoPreview.decodeLocalImage(context, Uri.parse(source), width);
            if (bitmap != null) {
                if (images.size() >= 12) images.remove(images.keySet().iterator().next());
                images.put(source, bitmap);
            }
        }
        return bitmap;
    }

    private Bitmap timelineVideoFrame(String source, long timeMs, int width, int height) {
        // Offset, indexed and interpolated samples must use the graph's position-aware decoder.
        return timeMs == batchTimelineTime ? videoFrame(source, timeMs, width, height) : null;
    }

    private Bitmap videoFrame(String source, long timeMs, int width, int height) {
        if (!isBatchActive()) return null;
        if (videoBatch.containsKey(source)) {
            return videoBatch.get(source);
        }
        VideoReader reader = videos.get(source);
        if (reader == null) {
            if (videos.size() >= MAX_VIDEO_READERS) {
                videos.remove(videos.keySet().iterator().next()).close();
            }
            reader = new VideoReader(context, Uri.parse(source));
            videos.put(source, reader);
        }
        boolean mayStream = reader.stream != null || videos.values().stream()
                .filter(readerItem -> readerItem.stream != null).count() < MAX_SEQUENTIAL_READERS;
        Bitmap frame = reader.frame(timeMs, Math.max(width, height), renderingPaused, mayStream, this::isBatchActive);
        videoBatch.put(source, frame);
        return frame;
    }

    private void accept(int version, long timelineVersion, int generation,
                        Map<String, GraphDocument.RenderPlan> snapshot, long batchStartedAt,
                        Map<String, Frame> result, boolean moving, boolean waitingForVideo, long captureGeneration) {
        rendering = false;
        if (!canRender()) {
            return;
        }
        if (version != revision || timelineVersion != timelineRevision || generation != renderGeneration) {
            schedule(0);
            return;
        }
        ScreenFrames.Snapshot currentScreen = ScreenFrames.snapshot();
        if (hasScreenSources && currentScreen.generation != captureGeneration) {
            screenFrameChanged(currentScreen);
            return;
        }
        for(Map.Entry<String,Frame> item:result.entrySet()){
            if(item.getValue().channels!=null&&item.getValue().channels.length>0)
                signals.computeIfAbsent(item.getKey(),k->new WireSignal()).append(batchStartedAt,item.getValue().channels);
        }
        long remaining = OFFSCREEN_BYTES;
        for (Map.Entry<String, Frame> item : frames.entrySet()) {
            String id = item.getKey();
            if (snapshot.containsKey(id)) {
                result.putIfAbsent(id, item.getValue());
            } else if (plans.containsKey(id)) {
                int bytes = item.getValue().bitmap.getAllocationByteCount();
                if (bytes <= remaining) {
                    remaining -= bytes;
                    result.put(id, item.getValue());
                }
            }
        }
        boolean updated = !frames.equals(result);
        if (updated) {
            frames = result;
            changed.run();
        }
        if (sourceRefreshPending) {
            schedule(0);
        } else if (moving && (timelinePlaying == null || timelinePlaying.getAsBoolean()
                || snapshot.values().stream().anyMatch(p->p.program!=null&&p.program.deviceInput)
                || SystemClock.elapsedRealtime() < settleUntil)) {
            long interval = frameRate == 0 ? 0 : (1_000L + frameRate - 1) / frameRate;
            long work = SystemClock.elapsedRealtime() - batchStartedAt;
            schedule(Math.max(updated ? 0 : 4, interval - work));
        } else if (TopHttpSources.hasActiveInputs()
                && snapshot.values().stream().anyMatch(plan -> plan.program != null && plan.program.networkInput)) {
            schedule(Math.max(125, frameRate == 0 ? 0 : (1_000L + frameRate - 1) / frameRate));
        } else if (waitingForVideo && SystemClock.elapsedRealtime() < videoWarmupUntil) {
            schedule(VIDEO_RETRY_MS);
        }
    }

    private void discardUnusedReaders(Map<String, GraphDocument.RenderPlan> snapshot) {
        Set<String> used = new HashSet<>();
        Set<TopProgram.Operation> visited = new HashSet<>();
        for (GraphDocument.RenderPlan plan : snapshot.values()) {
            if (plan.program != null) {
                collectVideoSources(plan.program.root, used, visited);
            } else if (plan.sourceType == GraphDocument.Type.VIDEO) {
                used.add(plan.uri);
            }
        }
        videos.entrySet().removeIf(item -> {
            if (used.contains(item.getKey())) {
                return false;
            }
            item.getValue().close();
            return true;
        });
    }

    private static void collectVideoSources(TopProgram.Operation operation, Set<String> used,
                                            Set<TopProgram.Operation> visited) {
        if (operation == null || !visited.add(operation)) {
            return;
        }
        if (operation.step.type == GraphDocument.Type.VIDEO && operation.uri != null) {
            used.add(operation.uri);
        }
        for (TopProgram.Operation input : operation.inputs) {
            collectVideoSources(input, used, visited);
        }
    }

    private void closeWorker() {
        for (VideoReader reader : videos.values()) {
            reader.close();
        }
        videos.clear();
        videoBatch.clear();
        images.clear();
        rendered.clear();
        if (session != null) {
            session.close();
            session = null;
        }
        if (movieIndex != null) {
            movieIndex.close();
            movieIndex = null;
        }
    }

    private static final class VideoReader implements AutoCloseable {
        private final Context context;
        private final Uri uri;
        private StreamDecoder stream;
        private boolean streamAttempted;
        private MediaMetadataRetriever fallback;
        private boolean unavailable;
        private long durationMs;
        private long lastFallback;
        private long firstAttempt;
        private long fallbackPositionUs = -1;
        private int lastEdge;
        private Bitmap fallbackBitmap;
        private Bitmap frame;

        private SoftwareVideo software;
        private boolean probed;
        private final int mode = EngineOptions.current.decoder;

        private Bitmap softwareFrame(long timeMs, int edge) {
            if (mode == EngineOptions.SYSTEM) return null;
            if (!probed) {
                software = SoftwareVideo.open(context, uri);
                probed = true;
            }
            if (software == null) return null;
            long ms = software.duration > 0 ? Math.floorMod(timeMs, (long) software.duration) : Math.max(0, timeMs);
            return software.frame(ms * 1000L, edge);
        }
        VideoReader(Context context, Uri uri) {
            this.context = context;
            this.uri = uri;
        }

        Bitmap frame(long timeMs, int edge, boolean paused, boolean mayStream, BooleanSupplier active) {
            if (mode == EngineOptions.SOFTWARE || software != null) return softwareFrame(timeMs, edge);
            if (paused) {
                Bitmap still = retrieve(timeMs, edge, true, active);
                if (still != null) {
                    frame = still;
                    return still;
                }
            }
            if (!active.getAsBoolean()) return null;
            if (!streamAttempted && mayStream) {
                streamAttempted = true;
                try {
                    stream = new StreamDecoder(context, uri);
                } catch (IOException | RuntimeException ignored) {
                    // Try Android's thumbnail retriever for unsupported codecs or devices.
                }
            }
            if (!active.getAsBoolean()) return null;
            if (stream != null) {
                long now = SystemClock.elapsedRealtime();
                if (firstAttempt == 0) firstAttempt = now;
                try {
                    Bitmap next = stream.frame(timeMs, edge);
                    if (next != null) {
                        frame = next;
                        return frame;
                    }
                    if (now - firstAttempt < 350L) return frame;
                } catch (RuntimeException error) {
                    // A decoder without accessible output images can still use the retriever.
                }
                stream.close();
                stream = null;
            }
            Bitmap thumbnail = retrieve(timeMs, edge, false, active);
            if (thumbnail == null && (unavailable || frame == null) && active.getAsBoolean())
                thumbnail = softwareFrame(timeMs, edge);
            if (thumbnail != null) frame = thumbnail;
            return frame;
        }

        private Bitmap retrieve(long timeMs, int edge, boolean paused, BooleanSupplier active) {
            if (unavailable || !active.getAsBoolean()) {
                return null;
            }
            if (fallback == null) {
                try {
                    fallback = new MediaMetadataRetriever();
                    fallback.setDataSource(context, uri);
                    if (!active.getAsBoolean()) return null;
                    String value = fallback.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    durationMs = value == null ? 0 : Long.parseLong(value);
                } catch (RuntimeException error) {
                    unavailable = true;
                    closeRetriever(fallback);
                    fallback = null;
                    return null;
                }
            }
            long pts = durationMs > 0 ? Math.floorMod(timeMs, durationMs) * 1_000L : 0;
            if (lastEdge == edge && fallbackBitmap != null && pts == fallbackPositionUs) {
                return fallbackBitmap;
            }
            long now = SystemClock.elapsedRealtime();
            if (!paused && frame != null && lastEdge == edge && now - lastFallback < 120) {
                return null;
            }
            lastFallback = now;
            try {
                Bitmap next = null;
                if (Build.VERSION.SDK_INT >= 27) {
                    try {
                        next = fallback.getScaledFrameAtTime(pts, MediaMetadataRetriever.OPTION_CLOSEST, edge, edge);
                    } catch (RuntimeException ignored) {
                        // Some device extractors only implement key-frame extraction for a container.
                    }
                }
                if (next == null && (paused || Build.VERSION.SDK_INT < 27) && active.getAsBoolean()) {
                    next = VideoPreview.limitBitmap(
                            fallback.getFrameAtTime(pts, MediaMetadataRetriever.OPTION_CLOSEST_SYNC), edge);
                }
                if (next != null) {
                    fallbackPositionUs = pts;
                    lastEdge = edge;
                    fallbackBitmap = next;
                }
                return next;
            } catch (RuntimeException ignored) { }
            return null;
        }

        @Override public void close() {
            if (stream != null) stream.close();
            if (software != null) software.close();
            closeRetriever(fallback);
        }
    }

    private static void closeRetriever(MediaMetadataRetriever retriever) {
        if (retriever != null) {
            try {
                retriever.release();
            } catch (Exception ignored) { }
        }
    }

    /** Keeps the hardware decoder's compressed input and output state across thumbnail batches. */
    private static final class StreamDecoder implements AutoCloseable {
        private static final long DECODE_BUDGET_NS = 10_000_000L;
        private final MediaExtractor extractor = new MediaExtractor();
        private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        private MediaCodec codec;
        private long durationUs;
        private long requestedUs = -1;
        private long outputUs = -1;
        private boolean inputEnded;
        private boolean outputEnded;
        private int rotation;
        private boolean fullRange;
        private boolean bt709;
        private Bitmap current;

        StreamDecoder(Context context, Uri uri) throws IOException {
            try {
                extractor.setDataSource(context, uri, null);
                MediaFormat format = null;
                String mime = null;
                for (int index = 0; index < extractor.getTrackCount(); index++) {
                    MediaFormat candidate = extractor.getTrackFormat(index);
                    String type = candidate.getString(MediaFormat.KEY_MIME);
                    if (type != null && type.startsWith("video/")) {
                        format = candidate;
                        mime = type;
                        extractor.selectTrack(index);
                        break;
                    }
                }
                if (format == null) throw new IOException("No video track");
                durationUs = format.containsKey(MediaFormat.KEY_DURATION) ? format.getLong(MediaFormat.KEY_DURATION) : 0;
                rotation = number(format, MediaFormat.KEY_ROTATION, 0);
                updateColor(format);
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
                codec = MediaCodec.createDecoderByType(mime);
                codec.configure(format, null, null, 0);
                codec.start();
            } catch (IOException | RuntimeException error) {
                close();
                throw error;
            }
        }

        Bitmap frame(long timeMs, int edge) {
            long target = timeMs * 1_000L;
            if (durationUs > 0) target = Math.floorMod(target, durationUs);
            if (requestedUs < 0 && target > 0) {
                extractor.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            } else if (requestedUs >= 0 && (target < requestedUs || target - requestedUs > 1_500_000L)) {
                codec.flush();
                extractor.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                inputEnded = outputEnded = false;
                outputUs = -1;
            }
            requestedUs = target;
            if (outputEnded || (outputUs >= target && current != null)) return current;
            long deadline = SystemClock.elapsedRealtimeNanos() + DECODE_BUDGET_NS;
            do {
                feedInput();
                int index = codec.dequeueOutputBuffer(info, 750);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    updateColor(codec.getOutputFormat());
                } else if (index >= 0) {
                    try {
                        outputEnded = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        if (info.size > 0) {
                            outputUs = info.presentationTimeUs;
                            if (current == null || outputUs >= target - 20_000L || outputEnded) {
                                try (Image image = codec.getOutputImage(index)) {
                                    if (image == null || image.getFormat() != ImageFormat.YUV_420_888) {
                                        throw new IllegalStateException("Decoder does not expose 8-bit YUV samples");
                                    }
                                    current = bitmap(image, edge, rotation, bt709, fullRange);
                                }
                            }
                        }
                    } finally {
                        codec.releaseOutputBuffer(index, false);
                    }
                    if (outputEnded || outputUs >= target) break;
                }
            } while (SystemClock.elapsedRealtimeNanos() < deadline);
            return current;
        }

        private void feedInput() {
            if (inputEnded) return;
            for (int queued = 0; queued < 3; queued++) {
                int input = codec.dequeueInputBuffer(0);
                if (input < 0) return;
                ByteBuffer buffer = codec.getInputBuffer(input);
                if (buffer == null) throw new IllegalStateException("No decoder input buffer");
                int size = extractor.readSampleData(buffer, 0);
                if (size < 0) {
                    codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    inputEnded = true;
                    return;
                }
                codec.queueInputBuffer(input, 0, size, extractor.getSampleTime(), 0);
                extractor.advance();
            }
        }

        private void updateColor(MediaFormat format) {
            int width = number(format, MediaFormat.KEY_WIDTH, 0);
            bt709 = number(format, MediaFormat.KEY_COLOR_STANDARD, width >= 1280 ? 1 : 2)
                    == MediaFormat.COLOR_STANDARD_BT709;
            fullRange = number(format, MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                    == MediaFormat.COLOR_RANGE_FULL;
        }

        private static int number(MediaFormat format, String key, int fallback) {
            return format.containsKey(key) ? format.getInteger(key) : fallback;
        }

        @Override public void close() {
            if (codec != null) {
                try { codec.stop(); } catch (RuntimeException ignored) { }
                try { codec.release(); } catch (RuntimeException ignored) { }
            }
            extractor.release();
        }
    }

    private static Bitmap bitmap(Image image, int edge, int rotation, boolean bt709, boolean fullRange) {
        Rect crop = image.getCropRect();
        int inputWidth = crop.width();
        int inputHeight = crop.height();
        int angle = Math.floorMod(rotation, 360);
        boolean rotated = angle == 90 || angle == 270;
        int orientedWidth = rotated ? inputHeight : inputWidth;
        int orientedHeight = rotated ? inputWidth : inputHeight;
        float scale = Math.min(1f, edge / (float) Math.max(orientedWidth, orientedHeight));
        int width = Math.max(1, Math.round(orientedWidth * scale));
        int height = Math.max(1, Math.round(orientedHeight * scale));
        Image.Plane[] planes = image.getPlanes();
        Plane yPlane = new Plane(planes[0]);
        Plane uPlane = new Plane(planes[1]);
        Plane vPlane = new Plane(planes[2]);
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int py = (2 * y + 1) * orientedHeight / (2 * height);
            for (int x = 0; x < width; x++) {
                int px = (2 * x + 1) * orientedWidth / (2 * width);
                int sx = crop.left + (angle == 90 ? py : angle == 180 ? inputWidth - 1 - px
                        : angle == 270 ? inputWidth - 1 - py : px);
                int sy = crop.top + (angle == 90 ? inputHeight - 1 - px : angle == 180 ? inputHeight - 1 - py
                        : angle == 270 ? px : py);
                int luma = yPlane.read(sx, sy);
                int cb = uPlane.read(sx / 2, sy / 2) - 128;
                int cr = vPlane.read(sx / 2, sy / 2) - 128;
                int lum = fullRange ? luma * 256 : Math.max(0, luma - 16) * 298;
                int r = lum + cr * (fullRange ? (bt709 ? 403 : 359) : (bt709 ? 459 : 409));
                int g = lum - cb * (fullRange ? (bt709 ? 48 : 88) : (bt709 ? 55 : 100))
                        - cr * (fullRange ? (bt709 ? 120 : 183) : (bt709 ? 136 : 208));
                int b = lum + cb * (fullRange ? (bt709 ? 475 : 454) : (bt709 ? 541 : 516));
                pixels[y * width + x] = 0xff000000 | (channel(r) << 16) | (channel(g) << 8) | channel(b);
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }

    private static int channel(int value) {
        return Math.max(0, Math.min(255, (value + 128) >> 8));
    }

    private static final class Plane {
        private final ByteBuffer bytes;
        private final int offset;
        private final int rowStride;
        private final int pixelStride;

        Plane(Image.Plane plane) {
            bytes = plane.getBuffer();
            offset = bytes.position();
            rowStride = plane.getRowStride();
            pixelStride = plane.getPixelStride();
        }

        int read(int x, int y) {
            return bytes.get(offset + y * rowStride + x * pixelStride) & 255;
        }
    }
}
