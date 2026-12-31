package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Immutable snapshot of the graph reachable from an output. */
final class TopProgram {
    static final class Operation {
        final String id;
        final GraphDocument.Step step;
        final String uri;
        final String text;
        final String feedbackTarget;
        final PythonTake take;
        final List<Operation> inputs;
        final float[] common;
        final Map<Integer, String> bindingSource;
        final Map<Integer, ChannelExpression> bindings;
        final float[] bindingGains;
        final float[] bindingOffsets;
        final Map<String, Operation> channels;
        final boolean frameInvariant;
        private final int hash;

        Operation(GraphDocument.Node node, List<Operation> inputs, Map<String, Operation> channels) {
            id = node.id;
            step = new GraphDocument.Step(node);
            uri = node.uri;
            text = node.text;
            take = node.take;
            feedbackTarget = node.type == GraphDocument.Type.FEEDBACK ? node.referenceId : null;
            this.inputs = Collections.unmodifiableList(inputs);
            common = node.copyCommon();
            Map<Integer,String> expressions=new LinkedHashMap<>(node.bindings());
            if(node.take!=null && common[0]<.5f)expressions.clear();
            if(node.padOverride!=null){expressions.remove(0);expressions.remove(1);}
            bindingSource = Collections.unmodifiableMap(expressions);
            int bindingSlots = bindingSource.isEmpty() ? 0 : step.valueCount();
            bindingGains = new float[bindingSlots];
            bindingOffsets = new float[bindingSlots];
            Map<Integer, ChannelExpression> parsed = new LinkedHashMap<>();
            for (Map.Entry<Integer, String> expression : bindingSource.entrySet()) {
                int index = expression.getKey();
                parsed.put(index, ChannelExpression.parse(expression.getValue()));
                bindingGains[index] = node.bindingGain(index);
                bindingOffsets[index] = node.bindingOffset(index);
            }
            bindings = Collections.unmodifiableMap(parsed);
            this.channels = Collections.unmodifiableMap(channels);
            frameInvariant = hasInvariantOutput();
            hash = Objects.hash(id, step, uri, text, take, feedbackTarget, inputs, bindingSource, channels,
                    Arrays.hashCode(common), Arrays.hashCode(bindingGains), Arrays.hashCode(bindingOffsets));
        }

        private Operation(Operation source, GraphDocument.Step resolved) {
            id = source.id;
            step = resolved;
            uri = source.uri;
            text = source.text;
            take = source.take;
            feedbackTarget = source.feedbackTarget;
            inputs = source.inputs;
            common = source.common;
            bindingSource = source.bindingSource;
            bindings = source.bindings;
            bindingGains = source.bindingGains;
            bindingOffsets = source.bindingOffsets;
            channels = source.channels;
            frameInvariant = source.frameInvariant;
            hash = source.hash;
        }

        private boolean hasInvariantOutput() {
            switch (step.type) {
                case VIDEO:
                    // A fixed media index is independent of the export clock.
                    if (Math.round(step.safeValue(0)) != 2 || !bindings.isEmpty()) return false;
                    break;
                case TOP_CAMERA_MOVE:
                    if (step.value(4) != 0 || bindings.containsKey(4)) return false;
                    break;
                case NOISE:
                    if (step.value(2) != 0f || bindings.containsKey(2)) return false;
                    break;
                case GLSL: case TOP_GLSL_MULTI:
                    if ((step.value(2) >= .5f || bindings.containsKey(2))
                            && (step.value(1) != 0f || bindings.containsKey(1)) && mightReadShaderTime()) {
                        return false;
                    }
                    break;
                case PLUGIN:
                    if (mightReadShaderTime()) return false;
                    break;
                case MATH_RANDOM:
                    if (step.value(1) > 0f || bindings.containsKey(1)) return false;
                    break;
                case MATH_GYRO:
                    if(step.value(0)>=.5f||bindings.containsKey(0))return false;
                    break;
                case SCREEN_IN: case DEVICE_IN: case AUDIO_IN: case AUDIO_FILE:
                case TOP_SCREEN_GRAB: case TOP_VIDEO_STREAM_IN: case TOP_WEB_RENDER:
                case MATH_PYTHON: case MATH_TABLE: case TOP_TABLE: case TOP_MONTAGE: case TOP_PARTICLES: case MATH_BEAT: case MATH_SEQUENCER:
                case LFO: case AUDIO_LFO: case AUDIO_COUNT: case MATH_TIMELINE: case MATH_ANIMATION: case BLOB_TRACK:
                case CACHE: case FEEDBACK: case TIME_MACHINE: case OPTICAL_FLOW: case TEXTURE_3D:
                    return false;
                default:
                    break;
            }
            for (Operation input : inputs) {
                if (input != null && !input.frameInvariant) return false;
            }
            for (Operation channel : channels.values()) {
                if (!channel.frameInvariant) return false;
            }
            return true;
        }

        private boolean mightReadShaderTime() {
            return text != null && (text.contains("uTime") || text.contains("##") || text.indexOf('\\') >= 0);
        }

        @Override public boolean equals(Object object) {
            if (this == object) return true;
            if (!(object instanceof Operation)) return false;
            Operation other = (Operation) object;
            return hash == other.hash && id.equals(other.id) && step.equals(other.step) && Objects.equals(uri, other.uri)
                    && take == other.take && Objects.equals(text, other.text) && Objects.equals(feedbackTarget, other.feedbackTarget)
                    && Arrays.equals(common, other.common) && inputs.equals(other.inputs)
                    && bindingSource.equals(other.bindingSource) && channels.equals(other.channels)
                    && Arrays.equals(bindingGains, other.bindingGains)
                    && Arrays.equals(bindingOffsets, other.bindingOffsets);
        }

        @Override public int hashCode() { return hash; }
    }

    final Operation root;
    final String firstVideo;
    final boolean animated;
    final boolean animatedWithoutScreenInput;
    final boolean liveInput;
    final boolean screenInput;
    final boolean deviceInput;
    final boolean cameraInput;
    final boolean gyroInput;
    final boolean networkInput;
    final boolean screenGrab;
    final Map<String, Operation> feedbackTargets;
    private final Map<String, Bitmap> frozenScreenStills;

    private TopProgram(Operation root, String firstVideo, boolean animatedWithoutScreenInput, boolean screenInput,
                       boolean deviceInput, boolean cameraInput, boolean gyroInput, boolean networkInput, boolean screenGrab,
                       Map<String, Operation> feedbackTargets, Map<String, Bitmap> frozenScreenStills) {
        this.root = root;
        this.firstVideo = firstVideo;
        this.animatedWithoutScreenInput = animatedWithoutScreenInput;
        this.animated = animatedWithoutScreenInput || screenInput;
        this.screenInput = screenInput;
        this.deviceInput = deviceInput;
        this.cameraInput = cameraInput;
        this.gyroInput = gyroInput;
        this.networkInput = networkInput;
        this.screenGrab = screenGrab;
        liveInput = screenInput || deviceInput || networkInput;
        this.feedbackTargets = Collections.unmodifiableMap(feedbackTargets);
        this.frozenScreenStills = frozenScreenStills;
    }

    String liveExportHint() {
        if (screenInput) return tr(
                "This graph uses screen capture. Use output recording to save it.",
                "В графе используется захват экрана. Открой запись предпросмотра.");
        if (networkInput) return tr(
                "This graph uses a live network source. Use output recording to save it.",
                "В графе используется сетевой источник. Открой запись предпросмотра.");
        if (gyroInput) return gyroHint();
        return tr("This graph uses a camera or microphone. Use output recording to save it.",
                "В графе используется камера или микрофон. Открой запись предпросмотра.");
    }

    static String gyroHint() {
        return tr("Gyroscope is live. Choose Freeze angles for export in Gyroscope or record the output.",
                "Гироскоп активен. Нажми «Зафиксировать углы для экспорта» в ноде «Гироскоп» или запиши предпросмотр.");
    }

    /** Media reached through sockets, expressions or a feedback reference. */
    void collectMedia(Map<String,Boolean> result) {
        List<Operation> queue = new ArrayList<>(feedbackTargets.values());
        queue.add(root);
        Map<Operation,Boolean> seen = new IdentityHashMap<>();
        for (int i=0; i<queue.size(); i++){
            Operation op=queue.get(i);
            if(op==null || seen.put(op,Boolean.TRUE)!=null)continue;
            if(op.uri!=null&&op.uri.startsWith("content://"))result.put(op.uri,Boolean.FALSE);
            queue.addAll(op.inputs);
            queue.addAll(op.channels.values());
        }
    }

    static TopProgram compile(GraphDocument document, String rootId) {
        Map<String, Operation> visited = new LinkedHashMap<>();
        Operation root = compile(document, rootId, visited);
        if (root == null) return null;
        Map<String, Operation> feedbackTargets = new LinkedHashMap<>();
        int previousSize;
        do {
            previousSize = visited.size();
            for (Operation operation : new ArrayList<>(visited.values())) {
                if (operation != null && operation.feedbackTarget != null
                        && !feedbackTargets.containsKey(operation.id)) {
                    feedbackTargets.put(operation.id, compile(document, operation.feedbackTarget, visited));
                }
            }
        } while (visited.size() != previousSize);
        boolean dynamic = false;
        boolean screenInput = false;
        boolean deviceInput = false;
        boolean cameraInput = false;
        boolean gyroInput = false;
        boolean networkInput = false;
        boolean screenGrab = false;
        String firstVideo = null;
        for (Operation op : visited.values()) {
            if (op == null) continue;
            switch (op.step.type) {
                case VIDEO:
                    if (firstVideo == null) firstVideo = op.uri;
                    int mode = Math.round(op.step.safeValue(0));
                    dynamic |= !op.bindings.isEmpty() || mode == 0 || mode == 1
                            && op.step.safeValue(1) >= .5f && op.step.safeValue(2) != 0 && op.step.safeValue(5) < .5f;
                    break;
                case TOP_CAMERA_MOVE:
                    dynamic |= op.step.value(4) != 0 || op.bindings.containsKey(4);
                    break;
                case NOISE:
                    dynamic |= op.step.value(2) != 0 || op.bindings.containsKey(2);
                    break;
                case GLSL: case TOP_GLSL_MULTI:
                    dynamic |= (op.step.value(2) >= .5f || op.bindings.containsKey(2))
                            && (op.step.value(1) != 0 || op.bindings.containsKey(1));
                    break;
                case PLUGIN:
                    dynamic |= op.text != null && op.text.contains("uTime");
                    break;
                case CACHE: case FEEDBACK: case TIME_MACHINE: case OPTICAL_FLOW: case TEXTURE_3D:
                    dynamic = true;
                    break;
                case MATH_GYRO:
                    if (op.step.value(0) >= .5f || op.bindings.containsKey(0)) {
                        gyroInput = true;
                        deviceInput = true;
                        dynamic = true;
                    }
                    break;
                case DEVICE_IN:
                    cameraInput = true;
                    deviceInput = true;
                    dynamic = true;
                    break;
                case AUDIO_IN:
                    deviceInput = true;
                    dynamic = true;
                    break;
                case SCREEN_IN:
                    screenInput = true;
                    break;
                case TOP_VIDEO_STREAM_IN: case TOP_WEB_RENDER:
                    networkInput = true;
                    dynamic = true;
                    break;
                case TOP_SCREEN_GRAB:
                    screenGrab = true;
                    break;
                case MATH_RANDOM:
                    dynamic |= op.step.value(1) > 0f || op.bindings.containsKey(1);
                    break;
                case MATH_PYTHON: case MATH_TABLE: case TOP_TABLE: case TOP_MONTAGE: case TOP_PARTICLES: case MATH_BEAT: case MATH_SEQUENCER:
                case AUDIO_FILE: case LFO: case AUDIO_LFO: case AUDIO_COUNT: case MATH_TIMELINE: case MATH_ANIMATION:
                    dynamic = true;
                    break;
                default:
                    break;
            }
        }
        return new TopProgram(root, firstVideo, dynamic, screenInput, deviceInput, cameraInput, gyroInput, networkInput,
                screenGrab, feedbackTargets, null);
    }

    TopProgram withStillsOf(TopProgram original) {
        return new TopProgram(root, firstVideo, animatedWithoutScreenInput, screenInput, deviceInput,
                cameraInput, gyroInput, networkInput, screenGrab, feedbackTargets, original.frozenScreenStills);
    }

    TopProgram freezeScreenGrabs() {
        if (!screenGrab || frozenScreenStills != null) return this;
        Map<String, Bitmap> stills = Collections.unmodifiableMap(ScreenStillFrames.snapshot());
        return new TopProgram(root, firstVideo, animatedWithoutScreenInput, screenInput, deviceInput, cameraInput,
                gyroInput, networkInput, true, feedbackTargets, stills);
    }

    private static boolean isChannelReorder(GraphDocument.Type type) {
        return type == GraphDocument.Type.CHANNEL_SHUFFLE || type == GraphDocument.Type.TOP_REORDER;
    }

    private static Operation compile(GraphDocument graph, String id, Map<String, Operation> visited) {
        if (id == null || visited.containsKey(id)) return visited.get(id);
        GraphDocument.Node node = graph.find(id);
        if (node == null || (node.type.isSource() && node.uri == null)
                || (node.type == GraphDocument.Type.PLUGIN && node.plugin() == null)) return null;
        visited.put(id, null);
        int inputCount = node.take!=null && node.common(0)<.5f ? 0 : node.inputCount();
        List<Operation> inputs = new ArrayList<>(inputCount);
        GraphDocument.Step selector = node.type == GraphDocument.Type.SWITCH
                || node.type == GraphDocument.Type.COMPOSITE ? new GraphDocument.Step(node) : null;
        boolean selectorBypassed = selector != null && node.common(0) >= .5f;
        boolean skipSecondInput = isChannelReorder(node.type)
                && node.bindings().keySet().stream().noneMatch(index -> index < 4)
                && !TopColorNodes.usesSecondInput(new GraphDocument.Step(node));
        int geometryPort = -1;
        if (node.type == GraphDocument.Type.GEO_SWITCH) {
            if (node.common(0) >= .5f) geometryPort = 0;
            else if (node.binding(0) == null) geometryPort = GeoScene.switchPort(new GraphDocument.Step(node));
        }
        for (int i = 0; i < inputCount; i++) {
            if (node.type == GraphDocument.Type.TOP_MONTAGE
                    && (node.common(0) >= .5f ? i != 0 : !node.montage().uses(i))) {
                inputs.add(null);
                continue;
            }
            if ((geometryPort >= 0 && i != geometryPort) || (i == 1 && skipSecondInput)
                    || (selectorBypassed && i != 0)
                    || !selectorBypassed && selector != null && ((node.type == GraphDocument.Type.SWITCH
                    && node.binding(0) == null && node.binding(1) == null && node.binding(2) == null
                    && !usesSwitchInput(selector, i, inputCount))
                    || (node.type == GraphDocument.Type.COMPOSITE && node.binding(6) == null && node.binding(7) == null
                    && !usesCompositeInput(selector, i, inputCount)))) {
                inputs.add(null);
                continue;
            }
            inputs.add(compile(graph, node.input(i), visited));
        }
        if (node.type == GraphDocument.Type.SELECT) {
            inputs.add(compile(graph, node.referenceId, visited));
            if (inputs.get(0) == null) return null;
        } else if (node.hasInput() && node.type.category() == GraphDocument.Category.TOP
                && !node.type.isBuiltInShader()
                && node.type != GraphDocument.Type.PLUGIN
                && node.type != GraphDocument.Type.GEO_RENDER
                && !isChannelReorder(node.type)
                && node.type != GraphDocument.Type.TOP_DEPTH
                && node.type != GraphDocument.Type.TOP_TABLE
                && node.type != GraphDocument.Type.TOP_PARTICLES
                && (node.type != GraphDocument.Type.FEEDBACK || node.referenceId == null)
                && inputs.stream().allMatch(Objects::isNull)) return null;
        Map<String, Operation> channels = new LinkedHashMap<>();
        if (!selectorBypassed && (node.take==null || node.common(0)>=.5f)) {
            for (String expression : node.bindings().values()) {
                for (ChannelExpression.Reference reference : ChannelExpression.parse(expression).references()) {
                    GraphDocument.Node referenced = graph.findByName(reference.node);
                    if (referenced == null || !referenced.type.category().isNumeric()) continue;
                    Operation signal = compile(graph, referenced.id, visited);
                    if (signal != null) channels.put(reference.node, signal);
                }
            }
        }
        Operation result = new Operation(node, inputs, channels);
        visited.put(id, result);
        return result;
    }

    @Override public boolean equals(Object value) {
        if (!(value instanceof TopProgram)) return false;
        TopProgram other = (TopProgram) value;
        return root.equals(other.root) && feedbackTargets.equals(other.feedbackTargets)
                && Objects.equals(frozenScreenStills, other.frozenScreenStills);
    }

    @Override public int hashCode() { return Objects.hash(root, feedbackTargets, frozenScreenStills); }

    static float switchIndex(GraphDocument.Step step, int count) {
        if (count <= 1) return 0f;
        float index = step.safeValue(0);
        int extend = step.valueCount() > 2 ? Math.round(step.safeValue(2)) : 0;
        if (extend == 0) return Math.max(0, Math.min(count - 1, index));
        float period = extend == 1 ? count : (count - 1) * 2f;
        float position = index % period;
        if (position < 0f) position += period;
        return extend == 2 && position > count - 1 ? period - position : position;
    }

    static int switchPort(GraphDocument.Step step, int port, int count) {
        if (count <= 1) return 0;
        return step.valueCount() > 2 && Math.round(step.safeValue(2)) == 1
                ? Math.floorMod(port, count) : Math.max(0, Math.min(count - 1, port));
    }

    private static boolean usesSwitchInput(GraphDocument.Step step, int port, int count) {
        float index = switchIndex(step, count);
        if (step.safeValue(1) < .5f) return port == switchPort(step, Math.round(index), count);
        return port == switchPort(step, (int) index, count)
                || port == switchPort(step, (int) Math.ceil(index), count);
    }

    private static boolean usesCompositeInput(GraphDocument.Step step, int port, int count) {
        return step.valueCount() <= 7 || step.safeValue(6) < .5f
                || port == Math.max(0, Math.min(count - 1, Math.round(step.safeValue(7))));
    }

    interface VideoFrameProvider {
        Bitmap frame(String uri, long timeMs, int width, int height);
    }

    /** A dedicated session for preview, thumbnails, or export. Call on its owning worker. */
    static final class Session implements AutoCloseable {
        private static final long HISTORY_BYTES = 48L * 1024 * 1024;
        private static final long FEEDBACK_BYTES = 24L * 1024 * 1024;
        private final Context context;
        private final EngineOptions options = EngineOptions.effective();
        private final EngineOptions.Frames seekCache = new EngineOptions.Frames();
        private final boolean fillSources;
        private final VideoFrameProvider videoProvider;
        private final BitmapCache<Operation> staticFrames;
        private final BitmapCache<String> retainedVideoFrames;
        private ExportGraphPlan exportPlan;
        private ExportGraphPlan computePlan;
        private final Map<Operation,List<Operation>> computeRuns = new IdentityHashMap<>();
        private boolean gpuFallback;
        private Bitmap gpu(Operation op, int w, int h, long ms, boolean invariant) throws IOException {
            boolean exact = options.mode == EngineOptions.AUTO;
            if (options.mode == EngineOptions.COMPATIBLE || !GpuChain.accepts(op, exact) || gpuFallback
                    || !GpuChain.available(exact) || activeProgram == null) return null;
            if (exact && (long)w*h < 65536) return null;
            if (computePlan == null || computePlan.program != activeProgram) {
                computeRuns.clear();
                computePlan = exportPlan != null && exportPlan.program == activeProgram ? exportPlan
                        : new ExportGraphPlan(activeProgram, activeProgram.feedbackTargets.values());
            }
            List<Operation> run = computeRuns.computeIfAbsent(op, key -> GpuChain.plan(key, computePlan, exact));
            if (exact && run.size() < 2 && op.inputs.size() < 2 && op.step.type != GraphDocument.Type.BLUR) return null;
            Operation first = run.get(0);
            GpuChain chain = new GpuChain(exact);
            boolean generate = first.inputs.isEmpty();
            int requestedW = w, requestedH = h;
            Bitmap bitmap = null;
            if (generate) {
                if (!chain.source(resolveStep(first, ms), w, h, ms)) return null;
            } else {
                Operation input = first.inputs.get(0);
                if (input == null) return null;
                bitmap = evaluate(input, w, h, ms, !invariant);
                if (bitmap == null) return null;
                w = bitmap.getWidth();
                h = bitmap.getHeight();
            }
            for (int i = generate ? 1 : 0; i < run.size(); i++) {
                Operation node = run.get(i);
                GraphDocument.Step step = resolveStep(node, ms);
                if (node.inputs.size() > 1) {
                    if (ExportGraphPlan.backgroundOnly(node) || (step.type == GraphDocument.Type.COMPOSITE
                            && step.value(6) >= .5f)) return null;
                    Operation other = node.inputs.get(1);
                    boolean inline = !exact && w == requestedW && h == requestedH && other.inputs.isEmpty()
                            && GpuChain.accepts(other, false) && computePlan.canFuse(other);
                    GraphDocument.Step generator = inline ? resolveStep(other, ms) : null;
                    Bitmap second = inline ? null : evaluate(other, requestedW, requestedH, ms, !invariant);
                    if (!chain.join(step, generator, second, w, h, ms)) return null;
                } else if (!chain.append(step, w, h)) return null;
            }
            long gpuAt=RenderTrace.tick();
            Bitmap result = generate ? chain.generate(w, h) : chain.run(bitmap);
            if(gpuAt!=0)RenderTrace.span(TraceLabels.batch(result==null?"gpuFallback":"gpu",run),gpuAt);
            if (result == null) gpuFallback = true;
            return result;
        }
        private long movieReadNs;
        private long reusedPictures;

        String exportStats() {
            return " movieReadMs=" + movieReadNs / 1_000_000 + " reusedPictures=" + reusedPictures;
        }
        private final LiveInputs devices;
        private final ValueSignals signals;
        private final Map<Operation, float[]> numeric = new HashMap<>();
        private final Map<Operation, GeoScene> geometry = new LinkedHashMap<>(8, .75f, true);
        private final Map<Operation, GeoScene> staticGeometry;
        // Shots with independent source clocks must not alias the ordinary per-frame cache.
        // Keep two workers' worth of state for the outgoing and incoming shots on this render thread.
        private record ShotKey(String node, int index, Montage.Shot shot, Operation source) {}
        private final Map<ShotKey, Session> shotSessions = new LinkedHashMap<>(4, .75f, true);
        private Session parentSession;
        private String ownerMontage;
        private TopProgram activeProgram;
        private final Map<String, MovieSource> clips = new LinkedHashMap<>(8, .75f, true);
        private final Map<String, MediaTop.MovieState> movieStates = new LinkedHashMap<>(8, .75f, true);
        private final Map<String, Bitmap> videoFrames = new LinkedHashMap<>(8, .75f, true);
        private final BitmapCache<String> stills = new BitmapCache<>(10,
                Math.min(64L << 20, Runtime.getRuntime().maxMemory() / 5));
        private final Map<String, List<Bitmap>> histories = new LinkedHashMap<>(8, .75f, true);
        private final Map<String, String> historyKeys = new LinkedHashMap<>(8, .75f, true);
        private long historySize;
        private final Map<String, Long> lastFrame = new HashMap<>();
        private final Map<String, HistoryClock> historyClocks = new HashMap<>();
        private final Map<Operation, Bitmap> frame = new HashMap<>();
        private final Map<String, TemporalTexture> textures = new HashMap<>();
        private final Map<String, FeedbackFrame> feedback = new LinkedHashMap<>(8, .75f, true);
        private final Map<String, FeedbackCapture> pendingFeedback = new LinkedHashMap<>();
        private final Map<String, Operation> frameFeedbackTargets = new HashMap<>();
        private Map<String, Operation> feedbackTargets = Collections.emptyMap();
        private final Map<String, TopEffects.BlobTracker> blobTrackers = new LinkedHashMap<>();
        private int frameWidth;
        private int frameHeight;
        private long frameTime = Long.MIN_VALUE;
        private long projectFrame = -1, sensorRevision;
        private double projectRate;
        private Bitmap screenFrame;
        private long screenGeneration = Long.MIN_VALUE;
        private long cameraRevision = Long.MIN_VALUE;
        private long networkGeneration = Long.MIN_VALUE;
        private long stillGeneration = Long.MIN_VALUE;
        private Map<String, Bitmap> frozenScreenStills;
        private final TopShader shader = new TopShader();

        private final DeliveryInputs.Versions versions;

        // Opt in only for graph monitors with immutable operations. Clip effects receive fresh
        // image ports and parameter overrides on every render and must not share this cache.
        static Session monitor(Context app, VideoFrameProvider provider) {
            return new Session(app,false,provider,EngineOptions.effective().mode!=EngineOptions.COMPATIBLE);
        }

        Session(Context context) { this(context, false, null, false); }

        Session(Context context, boolean fillSources) { this(context, fillSources, null, false); }

        Session(Context context, VideoFrameProvider provider) { this(context, false, provider, false); }

        Session(Context context, boolean fillSources, VideoFrameProvider provider, boolean cacheStaticOperations) {
            this(context, fillSources, provider, cacheStaticOperations, DeliveryInputs.Versions.UNCHECKED);
        }

        Session(Context context, boolean fillSources, VideoFrameProvider provider,
                boolean cacheStaticOperations, DeliveryInputs.Versions versions) {
            this.versions = versions;
            this.context = context.getApplicationContext();
            this.fillSources = fillSources;
            videoProvider = provider;
            long heap = Runtime.getRuntime().maxMemory();
            // Hold static boundaries, rather than every intermediate in an immutable subgraph.
            long staticBudget = fillSources ? Math.min(48L << 20, heap / 8) : Math.min(16L << 20,heap / 24);
            long movieBudget = fillSources ? Math.min(16L << 20, heap / 16) : Math.min(4L << 20,heap / 64);
            staticFrames = cacheStaticOperations ? new BitmapCache<>(128, staticBudget) : null;
            retainedVideoFrames = cacheStaticOperations ? new BitmapCache<>(4, movieBudget) : null;
            staticGeometry = cacheStaticOperations ? new LinkedHashMap<>(8, .75f, true) : null;
            devices = LiveInputs.shared(this.context);
            signals = new ValueSignals(this.context, devices);
        }

        Bitmap render(TopProgram program, int width, int height, long timeMs) throws IOException {
            return render(program, width, height, timeMs, -1, 0);
        }

        Bitmap render(TopProgram program, int width, int height, long timeMs, long projectFrame, double projectRate)
                throws IOException {
            if (videoProvider instanceof IndexedExportVideo indexed) indexed.beginPicture();
            return render(program, width, height, timeMs, projectFrame, projectRate, fillSources ? 1 : 0);
        }

        private Bitmap render(TopProgram program, int width, int height, long timeMs, long projectFrame,
                              double projectRate, int finalFit) throws IOException {
            if (staticFrames != null && (fillSources || videoProvider instanceof IndexedExportVideo)
                    && (exportPlan == null || exportPlan.program != program)) {
                exportPlan = new ExportGraphPlan(program, program.feedbackTargets.values());
            }
            if (staticFrames != null && (frameWidth != width || frameHeight != height)) {
                staticFrames.clear();
                retainedVideoFrames.clear();
                if (exportPlan != null) exportPlan.clearPicture();
            }
            if (timeMs < frameTime) resetHistory();
            if (program.screenInput || screenGeneration != Long.MIN_VALUE) {
                ScreenFrames.Snapshot screen = ScreenFrames.snapshot();
                if (screenGeneration != Long.MIN_VALUE && (screen.generation != screenGeneration
                        || program.screenInput && screenFrame == null && screen.bitmap != null)) {
                    resetHistory();
                }
                if (program.screenInput) {
                    if (screenFrame != screen.bitmap && frameTime == timeMs) {
                        frame.clear();
                        textures.clear();
                    }
                    screenGeneration = screen.generation;
                    screenFrame = screen.bitmap;
                }
            }
            if (program.cameraInput) {
                long currentCamera = devices.cameraRevision();
                if (cameraRevision != currentCamera && frameTime == timeMs) {
                    frame.clear();
                    textures.clear();
                }
                cameraRevision = currentCamera;
            }
            if (program.frozenScreenStills != frozenScreenStills) {
                frame.clear();
                textures.clear();
                frozenScreenStills = program.frozenScreenStills;
            }
            if (program.screenGrab && frozenScreenStills == null) {
                long generation = ScreenStillFrames.generation();
                if (generation != stillGeneration) {
                    frame.clear();
                    textures.clear();
                    stillGeneration = generation;
                }
            }
            if (program.networkInput) {
                long generation = TopHttpSources.generation();
                if (generation != networkGeneration) {
                    frame.clear();
                    textures.clear();
                    networkGeneration = generation;
                }
            }
            boolean newFrame = frameTime != timeMs || this.projectFrame != projectFrame || this.projectRate != projectRate;
            if(program.deviceInput&&sensorRevision!=PhoneMotion.revision){
                sensorRevision=PhoneMotion.revision;newFrame=true;
            }
            if (frameTime != timeMs) advanceFeedback();
            if (newFrame || frameWidth != width || frameHeight != height || frame.size() > 128) {
                frame.clear();
                numeric.clear();
                geometry.clear();
                videoFrames.clear();
                textures.clear();
                frameFeedbackTargets.clear();
                frameTime = timeMs;
                this.projectFrame = projectFrame;
                this.projectRate = projectRate;
                frameWidth = width;
                frameHeight = height;
            }
            gpuFallback = false;
            activeProgram = program;
            feedbackTargets = program.feedbackTargets;
            for (Map.Entry<String, Operation> entry : feedbackTargets.entrySet()) {
                String id = entry.getKey();
                if (frameFeedbackTargets.containsKey(id)
                        && !Objects.equals(frameFeedbackTargets.get(id), entry.getValue())) {
                    frame.clear();
                    textures.clear();
                }
                frameFeedbackTargets.put(id, entry.getValue());
            }
            Bitmap image;
            Bitmap movieInput = null;
            try {
                if (exportPlan != null && exportPlan.movie != null && videoProvider instanceof IndexedExportVideo) {
                    movieInput = evaluate(exportPlan.movie, width, height, timeMs);
                    Bitmap previous = exportPlan.previous(movieInput);
                    if (previous != null) {
                        reusedPictures++;
                        return previous;
                    }
                }
                image = evaluate(program.root, width, height, timeMs);
                captureFeedback(width, height, timeMs);
            } finally {
                pendingFeedback.clear();
                activeProgram = null;
                feedbackTargets = Collections.emptyMap();
            }
            if (image == null) return blank(width, height);
            if (image.getWidth() != width || image.getHeight() != height) {
                image = canvasFit(image, width, height, finalFit, 1, 0, 0,
                        program.root.common[4] >= .5f);
            }
            if (movieInput != null) exportPlan.remember(movieInput, image);
            return image;
        }

        int duration(TopProgram program) {
            if (program.firstVideo == null) return 0;
            return clip(program.firstVideo).duration;
        }

        private Bitmap evaluate(Operation op, int width, int height, long ms)
                throws IOException {
            return evaluate(op, width, height, ms, true);
        }

        private Bitmap evaluate(Operation op, int width, int height, long ms, boolean cacheOutput)
                throws IOException {
            if (op == null) return null;
            try (RenderTrace.Node sample=RenderTrace.node(op.step.type.name())) {
                return evaluateOperator(op,width,height,ms,cacheOutput,sample);
            }
        }
        private static boolean plainSplitPart(Operation op,GraphDocument.Type type) {
            return op!=null && op.step.type==type && op.common[0]<.5f && op.common[1]<=0
                    && op.common[2]<=0 && op.common[5]==1 && op.bindings.isEmpty();
        }

        private static boolean horizontal(GraphDocument.Step t) {
            return t.value(0)==1 && t.value(1)==1 && t.value(3)==0 && t.value(4)==2
                    && t.value(5)==0 && t.value(6)==0 && t.value(7)==0 && t.value(8)==0;
        }

        // Match by topology and resolved parameters, never by preset name. Edited
        // graphs, other samplers or fractional alpha keep the ordinary graph path.
        private Bitmap splitChannels(Operation end,int width,int height,long ms) throws IOException {
            if(!NativeRaster.canFilter(width*height) || end.common[0]>=.5f || !end.bindings.isEmpty()
                    || end.inputs.size()!=2)return null;
            Operation first=end.inputs.get(0),blue=end.inputs.get(1);
            if(!plainSplitPart(first,GraphDocument.Type.CHANNEL_SHUFFLE) || first.inputs.size()!=2
                    || !plainSplitPart(blue,GraphDocument.Type.TILE) || blue.inputs.size()!=1)return null;
            Operation source=first.inputs.get(0),red=first.inputs.get(1);
            if(!plainSplitPart(red,GraphDocument.Type.TILE) || red.inputs.size()!=1 || source==null
                    || source!=red.inputs.get(0) || source!=blue.inputs.get(0))return null;
            GraphDocument.Step a=resolveStep(first,ms),b=resolveStep(end,ms);
            if(a.value(0)!=4 || a.value(1)!=1 || a.value(2)!=2 || a.value(3)!=3
                    || b.value(0)!=0 || b.value(1)!=1 || b.value(2)!=6 || b.value(3)!=3)return null;
            GraphDocument.Step r=resolveStep(red,ms),s=resolveStep(blue,ms);
            if(!horizontal(r) || !horizontal(s) || Math.abs(r.value(2))>1e4f || Math.abs(s.value(2))>1e4f)return null;
            Bitmap bitmap=evaluate(source,width,height,ms);
            if(bitmap==null || !NativeRaster.canFilter(bitmap.getWidth()*bitmap.getHeight()))return null;
            int[] pixels=TopRaster.pixels(bitmap),out=new int[pixels.length];
            int w=bitmap.getWidth(),h=bitmap.getHeight();
            return NativeRaster.filter(NativeRaster.SPLIT,pixels,out,w,h,null,r.value(2),s.value(2))
                    ?TopRaster.bitmap(out,w,h):null;
        }

        private Bitmap evaluateOperator(Operation op,int width,int height,long ms,boolean cacheOutput,
                                        RenderTrace.Node sample) throws IOException {
            // Numeric cards also deliver live channels to probes outside the image.
            boolean invariant = staticFrames != null && op.frameInvariant && overrides == null
                    && (fillSources || !op.step.type.category().isNumeric());
            if (frame.containsKey(op)) {
                Bitmap cached = frame.get(op);
                if(sample!=null)sample.name="cached."+sample.name;
                if (invariant && cacheOutput) staticFrames.remember(op, cached);
                return cached;
            }
            if (invariant) {
                Bitmap cached = staticFrames.get(op);
                if (cached != null) {
                    if(sample!=null)sample.name="static."+sample.name;
                    frame.put(op, cached);
                    return cached;
                }
            }
            Bitmap result = gpu(op, width, height, ms, invariant);
            if(result==null && op.step.type==GraphDocument.Type.CHANNEL_SHUFFLE) {
                result=splitChannels(op,width,height,ms);
                if(result!=null){
                    if(sample!=null) {
                        sample.name="fused.RGB_SPLIT";
                        RenderTrace.operator(sample.name);
                    }
                    result=applyOutput(op.common,result,Math.max(width,height));
                    frame.put(op,result);
                    if(invariant && cacheOutput)staticFrames.remember(op,result);
                    return result;
                }
            }
            if (result != null) {
                if(sample!=null)sample.name=TraceLabels.batch("GPU",computeRuns.get(op));
                if(sample!=null)RenderTrace.operator(sample.name);
                result = applyOutput(op.common, result, Math.max(width, height));
                frame.put(op, result);
                if (invariant && cacheOutput) staticFrames.remember(op, result);
                return result;
            }
            ExportGraphPlan.PixelGroup group = null;
            Bitmap backdrop = null;
            if (exportPlan != null && op.common[0] < .5f) {
                group = exportPlan.group(op);
                if (ExportGraphPlan.backgroundOnly(op)) {
                    backdrop = evaluate(op.inputs.get(1), width, height, ms, !invariant);
                }
            }
            if (backdrop != null) {
                result = TopSpatialOperators.backdrop(resolveStep(op, ms), backdrop, width, height);
            } else if (group != null) {
                Bitmap input = evaluate(group.source, width, height, ms, !invariant);
                if(sample!=null)sample.name=TraceLabels.batch("fused",group.steps);
                result = TopEffects.renderGroup(input, group.steps);
            } else if (exportPlan != null && op.step.type == GraphDocument.Type.TOP_PROJECTION
                    && op.common[0] < .5f) {
                GraphDocument.Step resolved = resolveStep(op, ms);
                Bitmap input = evaluate(op.inputs.get(0), width, height, ms, !invariant);
                result = TopProjectionOperators.project(resolved, input, width, height, exportPlan.projectionMap(op));
            } else if (op.step.type == GraphDocument.Type.MATH_ANIMATION && op.common[0] < .5f) {
                GraphDocument.Step step = resolveStep(op, ms);
                double cursor = AnimationCurve.position(step, evaluateSignal(op.inputs.get(0), ms),
                        ms, projectFrame, projectRate);
                result = CurvePlot.thumbnail(step, cursor, evaluateSignal(op, ms)[0], width, height);
            } else if ((op.step.type == GraphDocument.Type.MATH_BEAT || op.step.type == GraphDocument.Type.MATH_SEQUENCER)
                    && op.common[0] < .5f) {
                result = RhythmDisplay.render(resolveStep(op, ms), evaluateSignal(op, ms), width, height);
            } else if (op.step.type==GraphDocument.Type.MATH_PYTHON && op.common[0]<.5f) {
                result = ScriptScope.draw(op.id,evaluateSignal(op,ms),width,height,op.take!=null);
            } else if (op.step.type.category().isNumeric()) {
                result = ValueSignals.draw(evaluateSignal(op, ms),
                        op.step.type.hasSpectrumChannels(), width, height);
            } else if (op.step.type.category() == GraphDocument.Category.GEO) {
                result = GeoRenderer.render(evaluateGeometry(op, ms), null, width, height);
            } else if (op.common[0] >= .5f) {
                if (op.feedbackTarget != null) feedback.remove(op.id);
                result = op.inputs.isEmpty() ? null : evaluate(op.inputs.get(0), width, height, ms, !invariant);
            } else if (op.step.type == GraphDocument.Type.TOP_MONTAGE) {
                result = montage(op, resolveStep(op, ms), width, height, ms);
            } else if (op.step.type == GraphDocument.Type.FEEDBACK && op.feedbackTarget != null) {
                result = feedbackFrame(op, width, height, ms);
            } else if (clipA != null && op.step.type == GraphDocument.Type.IMAGE) {
                result = "clip:B".equals(op.uri) ? clipB : clipA;
            } else if (op.step.type == GraphDocument.Type.IMAGE) {
                boolean alpha = resolveStep(op, ms).safeValue(0) >= .5f;
                String key = width + ":" + height + ":" + alpha + ":" + op.uri;
                result = stills.get(key);
                if (result == null) {
                    result = fillSources
                            ? VideoPreview.decodeCoverImage(context, Uri.parse(op.uri), width, height, alpha)
                            : VideoPreview.decodeLocalImage(context, Uri.parse(op.uri), Math.max(32, Math.max(width, height)));
                    if (result == null) throw new IOException(tr("Could not open the image", "Не удалось открыть изображение"));
                    if (alpha) result = MediaTop.bottomHalfAlpha(result);
                    stills.remember(key, result);
                }
            } else if (op.step.type == GraphDocument.Type.VIDEO) {
                GraphDocument.Step resolved = resolveStep(op, ms);
                long before = fillSources ? System.nanoTime() : 0;
                result = movieFrame(op, resolved, ms, width, height);
                if (fillSources) movieReadNs += System.nanoTime() - before;
            } else if (op.step.type == GraphDocument.Type.SCREEN_IN) {
                result = screenFrame != null ? screenFrame
                        : sourcePlaceholder(width, height, tr("No screen capture frame", "Нет кадра экрана"));
            } else if (op.step.type == GraphDocument.Type.TOP_SCREEN_GRAB) {
                result = frozenScreenStills == null ? ScreenStillFrames.frame(op.id)
                        : frozenScreenStills.get(op.id);
                if (result == null) {
                    result = sourcePlaceholder(width, height, tr("No screenshot yet", "Снимка экрана ещё нет"));
                }
            } else if (op.step.type == GraphDocument.Type.TOP_VIDEO_STREAM_IN
                    || op.step.type == GraphDocument.Type.TOP_WEB_RENDER) {
                result = TopHttpSources.frame(context, op.id, op.step.type, width, height);
                if (result == null) {
                    result = sourcePlaceholder(width, height, tr("No network frame yet", "Сетевого кадра ещё нет"));
                }
            } else if (op.step.type == GraphDocument.Type.TOP_TABLE) {
                Operation source=op.inputs.get(0);
                boolean share=source!=null&&source.step.type==GraphDocument.Type.MATH_TABLE;
                Operation row=share?source.inputs.get(0):source;
                double f=projectFrame>=0?projectFrame:ms*(projectRate>0?projectRate:30)/1000.;
                result=DataTable.of(share?source.text:op.text).render(resolveStep(op,ms),f,
                    share?resolveStep(source,ms):null,evaluateSignal(row,ms),width,height);
            } else if (op.step.type == GraphDocument.Type.TOP_PARTICLES) {
                double seconds = projectFrame >= 0 && projectRate > 0 ? projectFrame / projectRate : Math.max(0L, ms) / 1000d;
                result = ParticleField.render(resolveStep(op, ms), evaluateSignal(op.inputs.get(0), ms), seconds,
                        width, height);
            } else if (op.step.type == GraphDocument.Type.TOP_CHOP_TO) {
                Operation source = op.inputs.get(0);
                float[] values = evaluateSignal(source, ms);
                if (values != null && values.length > source.step.type.signalChannelCount()) {
                    // Scalar operators keep zero padding in the signal buffer for numeric evaluation.
                    values = Arrays.copyOf(values, source.step.type.signalChannelCount());
                }
                result = TopSignalTexture.channels(values, resolveStep(op, ms), width, height);
            } else if (op.step.type == GraphDocument.Type.TOP_DEPTH) {
                result = GeoRenderer.renderDepth(evaluateGeometry(op.inputs.get(0), ms),
                        resolveStep(op, ms), width, height);
            } else if (op.step.type == GraphDocument.Type.DEVICE_IN) {
                result = deviceFrame(resolveStep(op, ms), width, height);
            } else if (op.step.type == GraphDocument.Type.GEO_RENDER) {
                result = GeoRenderer.render(evaluateGeometry(op.inputs.get(0), ms), resolveStep(op, ms), width, height);
            } else {
                GraphDocument.Step resolved = resolveStep(op, ms);
                Bitmap[] sources = new Bitmap[op.inputs.size()];
                boolean skipSecondInput = isChannelReorder(op.step.type)
                        && !TopColorNodes.usesSecondInput(resolved);
                boolean haveLayerSize = false;
                for (int i = 0; i < sources.length; i++) {
                    if (op.step.type == GraphDocument.Type.SWITCH && !usesSwitchInput(resolved, i, sources.length)) continue;
                    if (op.step.type == GraphDocument.Type.COMPOSITE && !usesCompositeInput(resolved, i, sources.length)) continue;
                    if (i == 1 && skipSecondInput) continue;
                    if (exportPlan != null && op.step.type == GraphDocument.Type.TOP_LAYER_MIX
                            && haveLayerSize && !op.bindings.containsKey(i) && resolved.safeValue(i) <= 0f) continue;
                    if (exportPlan != null && op.step.type == GraphDocument.Type.TOP_REMAP
                            && i == 1 && !op.bindings.containsKey(0) && resolved.safeValue(0) == 0f) continue;
                    sources[i] = evaluate(op.inputs.get(i), width, height, ms, !invariant);
                    if (sources[i] != null) haveLayerSize = true;
                }
                if (op.step.type == GraphDocument.Type.TEXTURE_3D) {
                    result = texture3d(op, resolved, sources[0], ms);
                } else {
                    TemporalTexture volume = op.step.type == GraphDocument.Type.TIME_MACHINE
                            ? textureOf(op.inputs.get(0)) : null;
                    if (volume != null && resolved.valueCount() > 4) {
                        result = TextureVolume.warpTime(volume.frames, sources[1], resolved.safeValue(3),
                                resolved.safeValue(4), volume.blend, sources[0].getWidth(), sources[0].getHeight());
                    } else {
                        Operation current = resolved == op.step ? op : new Operation(op, resolved);
                        result = TopRaster.apply(this, current, sources, width, height, ms);
                    }
                }
            }
            if(sample!=null && op.common[0]<.5f && (op.step.type.isEffect() || op.step.type==GraphDocument.Type.VIDEO))
                RenderTrace.operator(sample.name);
            result = applyOutput(op.common, result, Math.max(width, height));
            frame.put(op, result);
            if (invariant && cacheOutput) staticFrames.remember(op, result);
            return result;
        }

        private Bitmap montage(Operation op, GraphDocument.Step step, int width, int height, long ms)
                throws IOException {
            // A feedback reference may point back across a clock boundary.
            for (Session s = this; s != null; s = s.parentSession) {
                if (op.id.equals(s.ownerMontage)) return blank(width, height);
            }
            double rate = projectRate > 0 ? projectRate : 30;
            long f = projectFrame >= 0 ? projectFrame : Math.round(ms * rate / 1000d);
            Montage.Sample sample = step.montage.sample(f + Math.round(step.value(5)),
                    Math.round(step.safeValue(0)), Math.round(step.safeValue(1)));
            if (sample == null) return blank(width, height);
            Bitmap a = shotImage(op, step, sample.left(), sample.offset(), width, height, ms, rate);
            if (sample.right() < 0) return a;
            Bitmap b = shotImage(op, step, sample.right(), sample.offsetB(), width, height, ms, rate);
            return MontagePixels.blend(a, b, sample.transition(), sample.mix(), step.safeValue(4));
        }

        private Bitmap shotImage(Operation op, GraphDocument.Step step, int index, int offset,
                                 int width, int height, long ms, double rate) throws IOException {
            Montage.Shot shot = step.montage.shot(index);
            Operation source = op.inputs.get(shot.port());
            if (source == null) return blank(width, height);
            int fit = Math.round(step.safeValue(2));
            if (source.frameInvariant || step.safeValue(3) >= .5f) {
                Bitmap image = evaluate(source, width, height, ms);
                if (image == null) return blank(width, height);
                return image.getWidth() == width && image.getHeight() == height ? image
                        : canvasFit(image, width, height, fit, 1, 0, 0, source.common[4] >= .5f);
            }
            ShotKey key = new ShotKey(op.id, index, shot, source);
            Session local = shotSessions.get(key);
            if (local == null) {
                if (shotSessions.size() >= 2) shotSessions.remove(shotSessions.keySet().iterator().next()).close();
                local = new Session(context, fillSources, videoProvider, false, versions);
                local.parentSession = this;
                local.ownerMontage = op.id;
                shotSessions.put(key, local);
            }
            TopProgram p = activeProgram;
            TopProgram branch = new TopProgram(source, null, true, p.screenInput, p.deviceInput,
                    p.cameraInput, p.gyroInput, p.networkInput, p.screenGrab, feedbackTargets, frozenScreenStills);
            double clock = shot.source(offset);
            return local.render(branch, width, height, (long) (clock * 1000d / rate), (long) clock, rate, fit);
        }

        private Bitmap feedbackFrame(Operation operation, int width, int height, long timeMs)
                throws IOException {
            Operation target = feedbackTargets.get(operation.id);
            GraphDocument.Step step = resolveStep(operation, timeMs);
            if (target == null || step.safeValue(5) >= .5f) {
                feedback.remove(operation.id);
                return feedbackSeed(operation, width, height, timeMs);
            }
            String key = target.id + ':' + width + 'x' + height;
            FeedbackFrame state = feedback.get(operation.id);
            if (state == null || !state.key.equals(key)) {
                state = new FeedbackFrame(key);
                feedback.put(operation.id, state);
            }
            if (state.capturedAt != timeMs || !target.equals(state.capturedTarget)) {
                pendingFeedback.put(operation.id, new FeedbackCapture(state, target));
            }
            return state.previous == null ? feedbackSeed(operation, width, height, timeMs)
                    : TopRaster.feedbackPrevious(state.previous.read(), step);
        }

        private Bitmap feedbackSeed(Operation operation, int width, int height, long timeMs)
                throws IOException {
            Bitmap seed = operation.inputs.size() > 1
                    ? evaluate(operation.inputs.get(1), width, height, timeMs) : null;
            return seed != null || operation.inputs.isEmpty() ? seed
                    : evaluate(operation.inputs.get(0), width, height, timeMs);
        }

        private void advanceFeedback() {
            for (FeedbackFrame state : feedback.values()) {
                if (state.staged != null) {
                    state.previous = state.staged;
                    state.staged = null;
                }
            }
        }

        private void captureFeedback(int width, int height, long timeMs) throws IOException {
            while (!pendingFeedback.isEmpty()) {
                String first = pendingFeedback.keySet().iterator().next();
                FeedbackCapture capture = pendingFeedback.remove(first);
                capture.state.capturedAt = timeMs;
                capture.state.capturedTarget = capture.target;
                Bitmap image = evaluate(capture.target, width, height, timeMs);
                if (image != null) {
                    capture.state.staged = new FeedbackImage(image);
                    trimFeedback();
                }
            }
        }

        private void trimFeedback() {
            long bytes = 0;
            for (FeedbackFrame state : feedback.values()) bytes += state.bytes();
            while ((bytes > FEEDBACK_BYTES || feedback.size() > 128) && feedback.size() > 1) {
                Map.Entry<String, FeedbackFrame> oldest = feedback.entrySet().iterator().next();
                bytes -= oldest.getValue().bytes();
                feedback.remove(oldest.getKey());
            }
        }

        private TemporalTexture textureOf(Operation operation) {
            while (operation != null) {
                if (operation.step.type == GraphDocument.Type.TEXTURE_3D) return textures.get(operation.id);
                GraphDocument.Type type = operation.step.type;
                if (type != GraphDocument.Type.NULL && type != GraphDocument.Type.SELECT
                        && type != GraphDocument.Type.OUTPUT) return null;
                operation = operation.inputs.isEmpty() ? null : operation.inputs.get(0);
            }
            return null;
        }

        private Bitmap texture3d(Operation op, GraphDocument.Step step, Bitmap source, long ms) {
            if (source == null) return null;
            int width = source.getWidth();
            int height = source.getHeight();
            int depth = Math.round(step.safeValue(0));
            int[] size = TextureVolume.sampleSize(width, height, depth);
            String key = "texture3d:" + op.id + ":" + size[0] + "x" + size[1]
                    + ":" + depth + ":" + op.inputs.get(0).hashCode();
            boolean reset = step.valueCount() > 7 && step.safeValue(7) >= .5f;
            if (reset) clearHistory(op.id);
            List<Bitmap> frames = history(op.id, key, ms);
            boolean active = step.valueCount() <= 5 || step.safeValue(5) >= .5f;
            int stride = step.valueCount() > 6 ? Math.max(1, Math.round(step.safeValue(6))) : 1;
            if (!reset && active && sampleHistory(key, ms, stride)) {
                remember(key, frames, TextureVolume.capture(source, size[0], size[1]), depth);
            }
            List<Bitmap> selectedFrames = new ArrayList<>(frames.subList(Math.max(0, frames.size() - depth), frames.size()));
            boolean blend = step.safeValue(2) >= .5f && (step.valueCount() <= 4 || step.safeValue(4) < .5f);
            textures.put(op.id, new TemporalTexture(selectedFrames, blend));
            return TextureVolume.project(selectedFrames, step.safeValue(1), blend,
                    Math.round(step.safeValue(3)), width, height);
        }

        // Timeline supplies already cropped frames and local parameter envelopes to a private session.
        private Bitmap clipA, clipB;
        private int scriptWidth,scriptHeight;
        // Preview quality and card size must not change the animation.
        void scriptCanvas(int w,int h) {scriptWidth=w;scriptHeight=h;}
        private float[] scriptBands;
        float[] sampleSignal(TopProgram program, int at, int fps, int w, int h,
                             Map<String,float[]> values,float[] bands) {
            numeric.clear();
            projectFrame=at;
            projectRate=fps;
            frameWidth=w;
            frameHeight=h;
            overrides=values;
            scriptBands=bands;
            try { return evaluateSignal(program.root, at*1000L/fps); }
            finally { overrides=null; scriptBands=null; }
        }
        private Map<String, float[]> overrides;
        Bitmap renderClip(TopProgram program, Bitmap a, Bitmap b, Map<String,float[]> values, int local, int fps, float[] bands)
                throws IOException {
            frame.clear(); numeric.clear(); geometry.clear();
            clipA = a; clipB = b; overrides = values; scriptBands=bands;
            try {
                return render(program, a.getWidth(), a.getHeight(), local * 1000L / fps, local, fps);
            } finally {
                overrides = null; clipA = clipB = null; scriptBands=null;
                frame.clear(); numeric.clear(); geometry.clear();
            }
        }
        private GraphDocument.Step resolveStep(Operation op, long ms) {
            if (overrides != null && overrides.containsKey(op.id) && op.bindings.isEmpty()) {
                return op.step.withValues(overrides.get(op.id));
            }
            if (op.bindings.isEmpty()) return op.step;
            float[] values = new float[op.step.valueCount()];
            for (int index = 0; index < values.length; index++) values[index] = op.step.value(index);
            if (overrides != null && overrides.containsKey(op.id)) values = overrides.get(op.id).clone();
            for (Map.Entry<Integer, ChannelExpression> binding : op.bindings.entrySet()) {
                int index = binding.getKey();
                float value = binding.getValue().evaluate((name, channel) -> {
                    Operation source = op.channels.get(name);
                    return source == null ? Float.NaN : ValueSignals.channel(evaluateSignal(source, ms), source.step.type, channel);
                });
                float mapped = (float) (value * (double) op.bindingGains[index] + op.bindingOffsets[index]);
                if (Float.isFinite(mapped)) values[index] = mapped;
            }
            return op.step.withValues(values);
        }

        float[] displayedChannels(TopProgram program) {
            if(program==null)return null;
            float[] values=numeric.get(program.root);
            return values==null?null:java.util.Arrays.copyOf(values,program.root.step.type.signalChannelCount());
        }

        int displayedStep(TopProgram program) {
            if (program == null || program.root.step.type != GraphDocument.Type.MATH_SEQUENCER
                    || program.root.common[0] >= .5f) return -1;
            float[] values = numeric.get(program.root);
            return values == null ? -1 : (int) values[1];
        }

        private float[] evaluateSignal(Operation op, long ms) {
            if (op == null) return null;
            float[] cached = numeric.get(op);
            if (cached != null) return cached;
            GraphDocument.Step step = resolveStep(op, ms);
            if(step.type==GraphDocument.Type.AUDIO_BAND&&op.common[0]<.5f){
                Operation source=op.inputs.get(0);
                while(source!=null&&(source.step.type==GraphDocument.Type.AUDIO_ANALYZE||source.step.type==GraphDocument.Type.AUDIO_NULL
                        ||source.step.type==GraphDocument.Type.MATH_NULL))source=source.inputs.get(0);
                float[] v=source==null?new float[6]:signals.band(step,resolveStep(source,ms),source.uri,ms);
                numeric.put(op,v);return v;
            }
            float[] first = op.inputs.isEmpty() ? null : evaluateSignal(op.inputs.get(0), ms);
            float[] second = op.inputs.size() < 2 ? null : evaluateSignal(op.inputs.get(1), ms);
            float[] third = op.inputs.size() < 3 ? null : evaluateSignal(op.inputs.get(2), ms);
            float[] result = op.common[0] >= .5f && first != null ? first
                    : step.type==GraphDocument.Type.MATH_PYTHON
                        ? script(op,step,first,second,third,ms)
                    : step.type==GraphDocument.Type.MATH_TABLE?DataTable.of(op.text).signal(step,
                        projectFrame>=0?projectFrame:ms*(projectRate>0?projectRate:30)/1000.,first)
                    : signals.evaluate(op.id, step, first, second, third, op.uri, ms, projectFrame, projectRate);
            numeric.put(op, result);
            return result;
        }

        private float[] script(Operation op, GraphDocument.Step step, float[] a, float[] b, float[] c, long ms) {
            double fps=projectRate>0?projectRate:30;
            long at=projectFrame>=0 ? projectFrame:Math.round(ms*fps/1000d);
            if (op.take!=null) return op.take.at(at);
            return Python.signal(op,at,fps,scriptWidth>0?scriptWidth:frameWidth,
                    scriptHeight>0?scriptHeight:frameHeight,step,a,b,c,scriptBands);
        }

        private GeoScene evaluateGeometry(Operation op, long ms) throws IOException {
            if (op == null || op.step.type.category() != GraphDocument.Category.GEO) return null;
            Map<Operation, GeoScene> cache = staticGeometry != null && op.frameInvariant ? staticGeometry : geometry;
            if (cache.containsKey(op)) return cache.get(op);
            GeoScene result;
            if (op.common[0] >= .5f) {
                result = op.inputs.isEmpty() ? null : evaluateGeometry(op.inputs.get(0), ms);
            } else {
                GraphDocument.Step step = resolveStep(op, ms);
                GeoScene[] inputs = new GeoScene[op.inputs.size()];
                if (step.type == GraphDocument.Type.GEO_SWITCH) {
                    int selected = GeoScene.switchPort(step);
                    inputs[selected] = evaluateGeometry(op.inputs.get(selected), ms);
                } else {
                    for (int index = 0; index < inputs.length; index++) {
                        inputs[index] = evaluateGeometry(op.inputs.get(index), ms);
                    }
                }
                result = step.type==GraphDocument.Type.GEO_GLB?
                    op.uri==null?GeoScene.EMPTY:GlbModel.load(context, op.uri, false, versions).scene(step):GeoScene.evaluate(step, inputs);
            }
            cache.put(op, result);
            int limit = cache == staticGeometry ? 8 : 24;
            if (cache.size() > limit) cache.remove(cache.keySet().iterator().next());
            return result;
        }

        private Bitmap deviceFrame(GraphDocument.Step step, int width, int height) {
            if (step.safeValue(4) < .5f) return blank(width, height);
            int facing = Math.round(step.value(0));
            Bitmap source = devices.cameraFrame(facing);
            if (source == null) {
                return sourcePlaceholder(width, height, devices.cameraStatus(facing));
            }
            float rotate = step.value(3) % 360;
            if (step.value(2) < .5f && rotate == 0) return source;
            Matrix matrix = new Matrix();
            if (step.value(2) >= .5f) matrix.postScale(-1, 1);
            matrix.postRotate(rotate);
            return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
        }

        private static Bitmap sourcePlaceholder(int width, int height, String message) {
            Bitmap placeholder = blank(width, height);
            Canvas canvas = new Canvas(placeholder);
            canvas.drawColor(0xff161920);
            Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
            text.setColor(0xffe3e8ea);
            text.setTextSize(Math.max(11, Math.min(width / 16f, height * .12f)));
            text.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(message, width / 2f, height / 2f, text);
            return placeholder;
        }

        private Bitmap applyOutput(float[] common, Bitmap bitmap, int maxEdge) {
            if (bitmap == null) return null;
            if (common[1] > 0 || common[2] > 0) {
                int width = common[1] > 0 ? Math.max(1, Math.round(common[1])) : bitmap.getWidth();
                int height = common[2] > 0 ? Math.max(1, Math.round(common[2])) : bitmap.getHeight();
                float limit = Math.min(1, maxEdge / (float) Math.max(width, height));
                int fit = Math.max(0, Math.min(2, Math.round(common[3])));
                bitmap = canvasFit(bitmap, Math.max(1, Math.round(width * limit)), Math.max(1, Math.round(height * limit)),
                        fit, 1, 0, 0, common[4] >= .5f);
            }
            if (common[5] != 1) {
                Bitmap opacity = blank(bitmap.getWidth(), bitmap.getHeight());
                Paint paint = new Paint();
                paint.setAlpha(Math.round(Math.max(0, Math.min(1, common[5])) * 255));
                new Canvas(opacity).drawBitmap(bitmap, 0, 0, paint);
                return opacity;
            }
            return bitmap;
        }

        private MovieSource clip(String uri) {
            MovieSource clip = clips.get(uri);
            if (clip == null) {
                clip = new MovieSource(context, Uri.parse(uri), options.decoder);
                clips.put(uri, clip);
                if (clips.size() > 6) clips.remove(clips.keySet().iterator().next()).close();
            }
            return clip;
        }

        private Bitmap movieFrame(Operation operation, GraphDocument.Step step, long timeMs, int width, int height)
                throws IOException {
            MovieSource clip = clip(operation.uri);
            String stateKey = operation.id + "\u0000" + operation.uri;
            MediaTop.MovieState state = movieStates.computeIfAbsent(stateKey, unused -> new MediaTop.MovieState());
            if (movieStates.size() > 128) movieStates.remove(movieStates.keySet().iterator().next());
            double time = state.position(step, timeMs, clip.duration, clip.frameRate);
            if (time < 0) return blank(width, height);

            Bitmap bitmap = null;
            if (fillSources && (videoProvider == null || videoProvider instanceof IndexedExportVideo)) {
                int edge = clip.coverEdge(width, height, step.safeValue(13) >= .5f);
                if (edge > Math.max(width, height)) width = height = edge;
            }
            boolean interpolate = step.safeValue(12) >= .5f;
            boolean retain = interpolate || (Math.round(step.safeValue(0)) == 1
                    && (step.safeValue(1) < .5f || step.safeValue(2) == 0f || step.safeValue(5) >= .5f));
            if (interpolate) {
                double sample = time * clip.frameRate / 1_000;
                long first = (long) Math.floor(sample);
                double weight = sample - first;
                if (weight > .015 && weight < .985) {
                    long start = clip.clamp(state.clampToTrim(Math.round(first * 1_000d / clip.frameRate)));
                    long end = clip.clamp(state.clampToTrim(Math.round((first + 1) * 1_000d / clip.frameRate)));
                    Bitmap previous = readVideoFrame(operation.uri, start, width, height, retain);
                    Bitmap next = start == end ? previous : readVideoFrame(operation.uri, end, width, height, retain);
                    bitmap = MediaTop.blend(previous, next, weight);
                }
            }
            if (bitmap == null) {
                bitmap = readVideoFrame(operation.uri, clip.clamp(state.clampToTrim(Math.round(time))), width, height, retain);
            }
            if (bitmap == null) throw new IOException(tr("Could not read the video frame", "Не удалось прочитать кадр видео"));
            return step.safeValue(13) >= .5f ? MediaTop.bottomHalfAlpha(bitmap) : bitmap;
        }

        private Bitmap readVideoFrame(String uri, long ms, int width, int height, boolean retain) {
            String key = width + ":" + height + ":" + ms + ":" + uri;
            Bitmap bitmap = videoFrames.get(key);
            if (bitmap != null) return bitmap;
            if (retainedVideoFrames != null) bitmap = retainedVideoFrames.get(key);
            if (bitmap == null && (videoProvider == null || videoProvider instanceof IndexedExportVideo))
                bitmap = seekCache.get(uri, ms * 1000, width, height);
            if (bitmap == null && videoProvider != null && options.decoder != EngineOptions.SOFTWARE)
                bitmap = videoProvider.frame(uri, ms, width, height);
            if (bitmap == null) bitmap = clip(uri).read(ms, width, height);
            if (bitmap != null) {
                if (videoProvider == null || videoProvider instanceof IndexedExportVideo)
                    seekCache.put(uri, ms * 1000, width, height, bitmap);
                videoFrames.put(key, bitmap);
                if (videoFrames.size() > 8) videoFrames.remove(videoFrames.keySet().iterator().next());
                if (retain && retainedVideoFrames != null) retainedVideoFrames.remember(key, bitmap);
            }
            return bitmap;
        }

        long historyTime(String key) {
            return lastFrame.getOrDefault(key, Long.MIN_VALUE);
        }

        List<Bitmap> history(String owner, String key, long timeMs) {
            String oldKey = historyKeys.put(owner, key);
            if (oldKey != null && !oldKey.equals(key)) forgetHistory(oldKey);
            if (historyKeys.size() > 128) {
                String oldest = historyKeys.keySet().iterator().next();
                forgetHistory(historyKeys.remove(oldest));
            }
            Long old = lastFrame.put(key, timeMs);
            List<Bitmap> frames = histories.computeIfAbsent(key, ignored -> new ArrayList<>());
            if (old != null && timeMs < old) {
                for (Bitmap bitmap : frames) historySize -= bitmap.getAllocationByteCount();
                frames.clear();
            }
            return frames;
        }

        boolean sampleHistory(String key, long timeMs, int step) {
            HistoryClock clock = historyClocks.get(key);
            if (clock == null || timeMs < clock.time) {
                historyClocks.put(key, new HistoryClock(timeMs));
                return true;
            }
            if (clock.time == timeMs) return false;
            clock.count++;
            clock.time = timeMs;
            return clock.count % Math.max(1, step) == 0;
        }

        void clearHistory(String owner) {
            String old = historyKeys.remove(owner);
            if (old != null) forgetHistory(old);
        }

        void remember(String key, List<Bitmap> frames, Bitmap bitmap, int count) {
            frames.add(bitmap);
            historySize += bitmap.getAllocationByteCount();
            while (frames.size() > count) historySize -= frames.remove(0).getAllocationByteCount();
            while (historySize > HISTORY_BYTES && !histories.isEmpty()) {
                String first = histories.keySet().iterator().next();
                List<Bitmap> old = histories.get(first);
                if (old.isEmpty()) {
                    histories.remove(first);
                    lastFrame.remove(first);
                    historyClocks.remove(first);
                } else {
                    historySize -= old.remove(0).getAllocationByteCount();
                }
            }
            while (histories.size() > 128) {
                forgetHistory(histories.keySet().iterator().next());
            }
        }

        private void forgetHistory(String key) {
            List<Bitmap> obsolete = histories.remove(key);
            if (obsolete != null) {
                for (Bitmap frame : obsolete) historySize -= frame.getAllocationByteCount();
            }
            lastFrame.remove(key);
            historyClocks.remove(key);
        }

        void resetHistory() {
            for (Session child : shotSessions.values()) child.close();
            shotSessions.clear();
            if (exportPlan != null) exportPlan.clearPicture();
            histories.clear();
            historyKeys.clear();
            lastFrame.clear();
            historyClocks.clear();
            frame.clear();
            numeric.clear();
            geometry.clear();
            videoFrames.clear();
            textures.clear();
            feedback.clear();
            pendingFeedback.clear();
            frameFeedbackTargets.clear();
            blobTrackers.clear();
            movieStates.clear();
            signals.reset();
            historySize = 0;
            frameTime = Long.MIN_VALUE;
            screenFrame = null;
            screenGeneration = Long.MIN_VALUE;
            cameraRevision = Long.MIN_VALUE;
        }

        TopEffects.BlobTracker blobTracker(String key) {
            if (blobTrackers.size() >= 128 && !blobTrackers.containsKey(key)) {
                blobTrackers.remove(blobTrackers.keySet().iterator().next());
            }
            return blobTrackers.computeIfAbsent(key, ignored -> new TopEffects.BlobTracker());
        }

        Bitmap shade(Bitmap[] sources, String code, int width, int height, float value, float time) {
            return shader.render(sources, code, width, height, value, time);
        }

        Bitmap shadePlugin(Bitmap[] sources, String code, GraphDocument.Step step, int width,
                           int height, float time) {
            return shader.renderPlugin(sources, code, width, height, time, step);
        }

        @Override public void close() {
            computeRuns.clear();
            computePlan = null;
            seekCache.clear();
            for (MovieSource clip : clips.values()) clip.close();
            exportPlan = null;
            clips.clear();
            stills.clear();
            if (staticFrames != null) {
                staticFrames.clear();
                retainedVideoFrames.clear();
                staticGeometry.clear();
            }
            resetHistory();
            signals.close();
            shader.close();
        }

        // A decode cache is scoped to a render worker. Entries can point to
        // the same allocation, including pass-through nodes and held pictures.
        static final class BitmapCache<Key> {
            private final int maxEntries;
            private final long limit;
            private final Map<Key, Bitmap> frames = new LinkedHashMap<>(8, .75f, true);
            private final Map<Bitmap, Integer> references = new IdentityHashMap<>();
            private long bytes;

            BitmapCache(int maxEntries, long limit) {
                this.maxEntries = maxEntries;
                this.limit = limit;
            }

            Bitmap get(Key key) { return frames.get(key); }

            void remember(Key key, Bitmap bitmap) {
                if (bitmap == null || frames.get(key) != null) return;
                Integer previous = references.get(bitmap);
                if (previous == null) {
                    int size = bitmap.getAllocationByteCount();
                    if (size > limit) return;
                    bytes += size;
                    references.put(bitmap, 1);
                } else {
                    references.put(bitmap, previous + 1);
                }
                frames.put(key, bitmap);
                while (bytes > limit || frames.size() > maxEntries) {
                    Bitmap oldest = frames.remove(frames.keySet().iterator().next());
                    int count = references.get(oldest);
                    if (count == 1) {
                        references.remove(oldest);
                        bytes -= oldest.getAllocationByteCount();
                    } else {
                        references.put(oldest, count - 1);
                    }
                }
            }

            void clear() {
                frames.clear();
                references.clear();
                bytes = 0;
            }
        }

        private static final class HistoryClock {
            private long time;
            private long count;

            HistoryClock(long time) { this.time = time; }
        }

        private static final class FeedbackFrame {
            private final String key;
            private long capturedAt = Long.MIN_VALUE;
            private Operation capturedTarget;
            private FeedbackImage previous;
            private FeedbackImage staged;

            FeedbackFrame(String key) { this.key = key; }

            long bytes() {
                return (previous == null ? 0L : previous.bitmap.getAllocationByteCount())
                        + (staged == null || previous != null && staged.bitmap == previous.bitmap
                        ? 0L : staged.bitmap.getAllocationByteCount());
            }
        }

        private static final class FeedbackImage {
            private final Bitmap bitmap;
            private final int width;
            private final int height;

            FeedbackImage(Bitmap image) {
                width = image.getWidth();
                height = image.getHeight();
                double scale = Math.min(1d, Math.sqrt(FEEDBACK_BYTES / 8d / ((double) width * height)));
                bitmap = scale >= 1d ? image : Bitmap.createScaledBitmap(image,
                        Math.max(1, (int) (width * scale)), Math.max(1, (int) (height * scale)), true);
            }

            Bitmap read() {
                return Bitmap.createScaledBitmap(bitmap, width, height, true);
            }
        }

        private static final class FeedbackCapture {
            private final FeedbackFrame state;
            private final Operation target;

            FeedbackCapture(FeedbackFrame state, Operation target) {
                this.state = state;
                this.target = target;
            }
        }

        private static final class TemporalTexture {
            private final List<Bitmap> frames;
            private final boolean blend;

            TemporalTexture(List<Bitmap> frames, boolean blend) {
                this.frames = frames;
                this.blend = blend;
            }
        }
    }

    static Bitmap blank(int width, int height) {
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    }

    static Bitmap canvasFit(Bitmap source, int width, int height, int mode, float scale, float dx, float dy,
                            boolean filter) {
        Bitmap result = blank(width, height);
        if (source == null) return result;
        Paint paint = new Paint(filter ? Paint.FILTER_BITMAP_FLAG : 0);
        if (mode == 2) {
            float w = width * scale;
            float h = height * scale;
            RectF dst = new RectF((width - w) / 2 + dx, (height - h) / 2 + dy,
                    (width + w) / 2 + dx, (height + h) / 2 + dy);
            new Canvas(result).drawBitmap(source, null, dst, paint);
        } else {
            float fx = width / (float) source.getWidth();
            float fy = height / (float) source.getHeight();
            float common = scale * (mode == 3 ? 1 : mode == 1 ? Math.max(fx, fy) : Math.min(fx, fy));
            Matrix matrix = new Matrix();
            matrix.setScale(common, common);
            matrix.postTranslate((width - source.getWidth() * common) / 2 + dx,
                    (height - source.getHeight() * common) / 2 + dy);
            new Canvas(result).drawBitmap(source, matrix, paint);
        }
        return result;
    }
}
