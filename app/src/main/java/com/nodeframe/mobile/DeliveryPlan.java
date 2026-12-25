package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.obj;

import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.*;

/** An export owns a private copy of the scene. It never opens the current editor on resume. */
final class DeliveryPlan {
    enum Mode {
        RECOVERABLE,
        FORMATS,
        PNG,
        HDR10,
        TONE_GL,
        TONE_CODEC
    }

    static final int MAX_SIDE = 8192;
    final Mode mode;
    final EngineOptions engine;
    final String title;
    final ProjectSettings project;
    final ExportSettings options;
    final List<Crop> outputs;
    final Timeline cut;
    final GraphDocument graph;
    final GraphDocument.RenderPlan route;
    final TopProgram program;
    final GraphDocument.AudioRoute sound;
    final String source;
    final String target;
    final long started;
    final boolean warm;
    final int frames, partSize;
    final long total;

    static final class Crop {
        final int width, height;
        // Fraction of the horizontal / vertical overflow retained on the leading side.
        final float x, y, zoom;

        Crop(int w, int h, float x, float y, float zoom) {
            if (w < 2
                    || h < 2
                    || w > MAX_SIDE
                    || h > MAX_SIDE
                    || (w & 1) != 0
                    || (h & 1) != 0
                    || !(x >= 0 && x <= 1 && y >= 0 && y <= 1 && zoom >= 1 && zoom <= 8))
                throw Timeline.invalid();
            width = w;
            height = h;
            this.x = x;
            this.y = y;
            this.zoom = zoom;
        }

        Crop(int w, int h) {
            this(w, h, .5f, .5f, 1);
        }

        Crop(JSONObject json) {
            this(
                    json.optInt("w"),
                    json.optInt("h"),
                    (float) json.optDouble("x", .5),
                    (float) json.optDouble("y", .5),
                    (float) json.optDouble("zoom", 1));
        }

        JSONObject json() {
            return obj("w", width, "h", height, "x", x, "y", y, "zoom", zoom);
        }

        RectF drawIn(int w, int h, float outW, float outH) {
            float scale = Math.max(outW / w, outH / h) * zoom;
            float dx = Math.min(0, outW - w * scale) * x, dy = Math.min(0, outH - h * scale) * y;
            return new RectF(
                    dx, dy, Math.max(outW, dx + w * scale), Math.max(outH, dy + h * scale));
        }

        /** Preserve the point under the pinch focus until a crop edge is reached. */
        Crop scaleAt(int w, int h, float factor, float focusX, float focusY) {
            if (!Float.isFinite(factor) || factor <= 0) return this;
            float next = Math.max(1, Math.min(8, zoom * factor));
            float fill = Math.max(width / (float) w, height / (float) h);
            return new Crop(
                    width,
                    height,
                    anchor(x, w * fill, width, focusX, zoom, next),
                    anchor(y, h * fill, height, focusY, zoom, next),
                    next);
        }

        private static float anchor(
                float start, float length, int dest, float focus, float from, float to) {
            float extra = length * to - dest;
            if (extra < .01f) return start;
            float u =
                    (Timeline.clamp(focus) * dest + start * Math.max(0, length * from - dest))
                            / (length * from);
            return Timeline.clamp((u * length * to - Timeline.clamp(focus) * dest) / extra);
        }

        String dimensions() {
            return width + "×" + height;
        }
    }

    DeliveryPlan(
            Mode mode,
            String name,
            ProjectSettings ps,
            ExportSettings settings,
            List<Crop> choices,
            String snapshot,
            String target,
            long time) {
        this.mode = mode;
        engine = EngineOptions.effective();
        this.title = name;
        this.source = snapshot;
        this.target = target;
        this.started = time;
        graph = target == null ? null : GraphDocument.fromJson(snapshot);
        cut = graph != null ? null : new Timeline(snapshot);
        project = cut == null ? ps : cut.settings();
        if (project.frameRate > 240)
            throw new IllegalArgumentException(tr("Use 1–240 fps", "Выбери от 1 до 240 FPS"));
        if (cut != null && cut.clips.length() == 0)
            throw new IllegalArgumentException(tr("Add media first", "Сначала добавь медиа"));
        route = graph == null ? null : graph.resolve(target);
        program = graph == null ? null : TopProgram.compile(graph, target);
        sound = graph == null ? null : graph.resolveAudioRoute();
        if (program != null && program.liveInput)
            throw new IllegalArgumentException(program.liveExportHint());
        if (graph != null
                && (route == null || !route.available() || program == null || program.screenGrab))
            throw new IllegalArgumentException(
                    tr(
                            "Select an offline output. Freeze live inputs first.",
                            "Выбери выход для офлайн-рендера. Сначала зафиксируй живые"
                                    + " источники."));
        if (mode == Mode.FORMATS) {
            if (choices == null || choices.isEmpty() || choices.size() > 3)
                throw Timeline.invalid();
            outputs = Collections.unmodifiableList(new ArrayList<>(choices));
        } else outputs = Collections.singletonList(new Crop(project.width, project.height));
        frames = (int) project.durationFrames();
        total = (long) frames * outputs.size();
        partSize = Math.min(240, project.frameRate * 4);
        options =
                new ExportSettings(
                        project.width,
                        project.height,
                        project.frameRate,
                        mode == Mode.HDR10 ? ExportSettings.Codec.H265 : settings.codec,
                        settings.bitrateBitsPerSecond,
                        mode != Mode.PNG && settings.includeAudio,
                        settings.stillDurationMs,
                        settings.optimized,
                        settings.suspendNodePreviews,
                        settings.turbo);
        warm = checkpointed() && requiresHistory(snapshot);
    }

    boolean checkpointed() {
        return mode == Mode.RECOVERABLE || mode == Mode.FORMATS;
    }

    boolean wide() {
        return mode == Mode.HDR10 || mode == Mode.TONE_GL || mode == Mode.TONE_CODEC;
    }

    ExportSettings output(int index) {
        Crop c = outputs.get(index);
        return new ExportSettings(
                c.width,
                c.height,
                project.frameRate,
                options.codec,
                options.bitrateBitsPerSecond,
                options.includeAudio,
                options.stillDurationMs,
                options.optimized,
                options.suspendNodePreviews,
                options.turbo);
    }

    String file(int index) {
        Crop c = outputs.get(index);
        String base = ExportFolder.filename(title, false, started);
        String suffix =
                mode == Mode.PNG
                        ? "-RGBA.zip"
                        : mode == Mode.FORMATS
                                ? "-" + (index + 1) + "-" + c.width + "x" + c.height + ".mp4"
                                : mode == Mode.HDR10 ? "-HDR.mp4" : wide() ? "-SDR.mp4" : ".mp4";
        return base.substring(0, base.length() - 4) + suffix;
    }

    static boolean requiresHistory(String snapshot) {
        for (String key :
                new String[] {
                    "FEEDBACK",
                    "CACHE",
                    "TIME_MACHINE",
                    "TEXTURE_3D",
                    "OPTICAL_FLOW",
                    "BLOB_TRACK",
                    "LFO",
                    "AUDIO_COUNT",
                    "AUDIO_BAND",
                    "AUDIO_ANALYZE",
                    "MATH_LAG",
                    "MATH_FILTER",
                    "MATH_SPEED",
                    "MATH_TRIGGER",
                    "MATH_HOLD",
                    "MATH_COUNT",
                    "TOP_PARTICLES"
                }) if (snapshot.contains(key)) return true;
        return false;
    }

    long pts(long frame) {
        return frame * 1_000_000L / project.frameRate;
    }

    int end(int start) {
        return (int) Math.min(frames, (long) start + partSize);
    }

    JSONObject json() {
        JSONArray variants = new JSONArray();
        for (Crop c : outputs) variants.put(c.json());
        try {
            return obj(
                    "schema",
                    1,
                    "kind",
                    mode.name(),
                    "title",
                    title,
                    "engine",
                    obj("mode", engine.mode, "decoder", engine.decoder),
                    "settings",
                    project.toJson(),
                    "codec",
                    options.codec.name(),
                    "rate",
                    options.bitrateBitsPerSecond,
                    "audio",
                    options.includeAudio,
                    "optimized",
                    options.optimized,
                    "suspend",
                    options.suspendNodePreviews,
                    "turbo",
                    options.turbo,
                    "outputs",
                    variants,
                    "source",
                    snapshotObject(),
                    "target",
                    target,
                    "created",
                    started);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private JSONObject snapshotObject() throws JSONException {
        return new JSONObject(source);
    }

    static DeliveryPlan read(JSONObject raw) {
        if (raw.optInt("schema") != 1) throw Timeline.invalid();
        ProjectSettings ps = ProjectSettings.fromJson(raw.optJSONObject("settings"));
        ExportSettings options =
                new ExportSettings(
                        ps.width,
                        ps.height,
                        ps.frameRate,
                        ExportSettings.Codec.valueOf(raw.optString("codec")),
                        raw.optInt("rate"),
                        raw.optBoolean("audio"),
                        5000,
                        raw.optBoolean("optimized"),
                        raw.optBoolean("suspend"),
                        raw.optBoolean("turbo"));
        List<Crop> variants = new ArrayList<>();
        JSONArray outputs = raw.optJSONArray("outputs");
        if (outputs == null || raw.optJSONObject("source") == null) throw Timeline.invalid();
        for (int i = 0; i < outputs.length(); i++) variants.add(new Crop(outputs.optJSONObject(i)));
        // Old manifests did not store a policy. Keep those readable.
        EngineOptions engine = EngineOptions.effective();
        if (raw.has("engine")) {
            JSONObject saved = raw.optJSONObject("engine");
            if (saved == null) throw Timeline.invalid();
            int mode = saved.optInt("mode", -1), decoder = saved.optInt("decoder", -1);
            if (mode < EngineOptions.AUTO
                    || mode > EngineOptions.COMPATIBLE
                    || decoder < EngineOptions.AUTO
                    || decoder > EngineOptions.SOFTWARE) throw Timeline.invalid();
            engine = new EngineOptions(mode, decoder, engine.cache, engine.surfaces);
        }
        try (EngineOptions.Scope ignored = engine.applyToWorker()) {
            return new DeliveryPlan(
                    Mode.valueOf(raw.optString("kind")),
                    raw.optString("title"),
                    ps,
                    options,
                    variants,
                    raw.optJSONObject("source").toString(),
                    raw.isNull("target") ? null : raw.optString("target"),
                    raw.optLong("created"));
        }
    }
}
