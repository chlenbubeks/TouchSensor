package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Matrix;

import androidx.media3.common.Effect;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.MatrixTransformation;
import androidx.media3.effect.RgbMatrix;

import org.json.*;

import java.io.IOException;
import java.util.*;

/** Prove the edit can remain on a floating-point GPU path before touching the encoder. */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class WideSource {
    final String uri;
    final int first, count;
    final JSONObject clip;
    final List<GraphDocument.Step> steps;

    WideSource(String uri, int first, int count, JSONObject clip, List<GraphDocument.Step> steps) {
        this.uri = uri;
        this.first = first;
        this.count = count;
        this.clip = clip;
        this.steps = steps;
    }

    private static IOException unsupported(String name) {
        return new IOException(
                tr("Unavailable in the HDR pipeline · ", "Недоступно при обработке HDR · ") + name);
    }

    private static void supported(GraphDocument.Step stage, String label) throws IOException {
        switch (stage.type) {
            case TRANSFORM:
                if (stage.value(8) < .5f
                        || stage.value(10) >= .5f
                        || stage.value(11) >= .5f
                        || stage.value(12) != 0
                        || stage.value(13) >= .5f
                        || stage.value(17) > 0) throw unsupported(label);
                break;
            case BLUR:
            case LEVEL:
            case PIXELATE:
            case MIRROR:
            case INVERT:
            case CHROMA_KEY:
            case HSV_ADJUST:
            case THRESHOLD:
            case EDGE_DETECT:
                break;
            default:
                throw unsupported(label);
        }
    }

    private static WideSource graph(DeliveryPlan p) throws IOException {
        List<GraphDocument.Step> steps = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (GraphDocument.Node n = p.graph.find(p.target);
                n != null && visited.add(n.id);
                n = p.graph.find(n.inputId)) {
            if (!n.bindings().isEmpty() || n.hasCommon())
                throw unsupported(
                        n.name()
                                + tr(
                                        " · bindings or common parameters",
                                        " · привязки или общие параметры"));
            switch (n.type) {
                case VIDEO:
                    if (n.hasEditedParameters())
                        throw unsupported(
                                n.name()
                                        + tr(
                                                " · restore normal playback",
                                                " · сбрось параметры воспроизведения"));
                    if (n.uri == null || !n.uri.startsWith("content://"))
                        throw unsupported(n.name());
                    Collections.reverse(steps);
                    return new WideSource(n.uri, 0, p.frames, null, steps);
                case NULL:
                case OUTPUT:
                case TOP_MOVIE_FILE_OUT:
                    continue;
                default:
                    GraphDocument.Step stage = new GraphDocument.Step(n);
                    supported(stage, n.name());
                    steps.add(stage);
            }
        }
        throw unsupported("Movie File In");
    }

    private static boolean object(JSONObject o, String name) {
        return o.optJSONObject(name) != null && o.optJSONObject(name).length() > 0;
    }

    private static void add(Context app, JSONObject effect, List<GraphDocument.Step> steps)
            throws IOException {
        if (effect == null || effect.optBoolean("off")) return;
        String name = effect.optString("name", "Nodes");
        if (effect.optBoolean("fitMedia")
                || object(effect, "curves")
                || object(effect, "bands")
                || object(effect, "xyRoutes")
                || f(effect, "mix", 1) != 1) throw unsupported(name);
        try (TimelineGraph graph = new TimelineGraph(app, effect)) {
            int from = steps.size();
            if (!graph.appendSteps(steps, 0, null, false)) throw unsupported(name);
            for (int i = from; i < steps.size(); i++) supported(steps.get(i), name);
        }
    }

    static List<WideSource> clips(Context app, DeliveryPlan p) throws IOException {
        if (p.graph != null) return Collections.singletonList(graph(p));
        List<JSONObject> visible = p.cut.ordered();
        visible.removeIf(c -> track(c) < 0 || !p.cut.enabled(track(c)));
        visible.sort(Comparator.comparingInt(Timeline::start));
        List<WideSource> result = new ArrayList<>();
        int clock = 0;
        for (JSONObject c : visible) {
            String title = c.optString("name");
            if (start(c) != clock)
                throw unsupported(
                        tr("Video gaps or overlapping layers", "Пробелы или наложение видеослоёв"));
            if (!"video".equals(c.optString("kind"))
                    || !c.optString("uri").startsWith("content://")) throw unsupported(title);
            if (c.has("transition")) throw unsupported(title + tr(" · transition", " · переход"));
            if (c.optBoolean("reverse") || c.optInt("freeze", -1) >= 0 || c.has(Retime.FIELD))
                throw unsupported(title + tr(" · retiming", " · скорость"));
            if (object(c, "colorGrade"))
                throw unsupported(title + tr(" · color grade", " · цветокоррекция"));
            JSONArray masks = c.optJSONArray("masks");
            if (masks != null && masks.length() > 0
                    || LayerMotion.extra(c)
                    || MotionLayers.enabled(c))
                throw unsupported(title + tr(" · layer composite", " · композиция слоёв"));
            if(!c.optBoolean("fit"))for(String axis:new String[]{"cropX","cropY"})
                if(of(c,"bands",axis)||of(c,"curves",axis)||of(c,"xyRoutes",axis))
                    throw unsupported(title+tr(" · animated crop (use SDR)"," · анимация кадрирования (выбери SDR)"));
            if (f(c, "trail", 0) != 0
                    || of(c, "bands", "trail")
                    || of(c, "curves", "trail")
                    || of(c, "xyRoutes", "trail"))
                throw unsupported(title + tr(" · motion trails", " · шлейф"));
            List<GraphDocument.Step> steps = new ArrayList<>();
            add(app, c.optJSONObject("nodes"), steps);
            JSONArray fx = c.optJSONArray("fx");
            for (int i = 0; i < fx.length(); i++) add(app, fx.optJSONObject(i), steps);
            result.add(new WideSource(c.optString("uri"), c.optInt("in"), len(c), c, steps));
            clock = end(c);
        }
        if (result.isEmpty() || clock != p.frames)
            throw unsupported(
                    tr("Fill the whole timeline with video", "Заполни весь таймлайн видео"));
        return result;
    }

    private static boolean of(JSONObject c, String what, String key) {
        return c.optJSONObject(what) != null && c.optJSONObject(what).has(key);
    }

    // Global media timestamps apply after trim and assembly. The transform is
    // evaluated using the same project clock and audio controls as the monitor.
    static final class Motion {
        final DeliveryPlan plan;
        final TimelineAudio audio;
        final List<WideSource> items;
        int prev = -1, index;
        MotionRig.Pose pose;

        Motion(DeliveryPlan p, TimelineAudio audio, List<WideSource> items) {
            plan = p;
            this.audio = audio;
            this.items = items;
        }

        MotionRig.Pose sample(long us) {
            int frame =
                    (int)
                            Math.min(
                                    plan.frames - 1,
                                    Math.max(0, (us * plan.project.frameRate + 500000) / 1000000));
            if (frame == prev) return pose;
            while (index > 0 && start(items.get(index).clip) > frame) index--;
            while (index < items.size() - 1 && end(items.get(index).clip) <= frame) index++;
            JSONObject c = items.get(index).clip;
            pose =
                    MotionRig.at(
                            c,
                            local(c, frame),
                            plan.project.frameRate,
                            plan.project.width,
                            plan.project.height,
                            audio.bands(plan.cut, frame));
            prev = frame;
            return pose;
        }

        List<Effect> effects() {
            int w = plan.project.width, h = plan.project.height;
            MatrixTransformation geometry =
                    us -> {
                        MotionRig.Pose p = sample(us);
                        Matrix m = new Matrix();
                        m.setScale(w * .5f, -h * .5f);
                        m.postTranslate((.5f - p.ax) * w, (.5f - p.ay) * h);
                        m.postScale(p.sx, p.sy);
                        m.postRotate(p.angle);
                        m.postTranslate((p.ax + p.x) * w, (p.ay + p.y) * h);
                        m.postScale(2f / w, -2f / h);
                        m.postTranslate(-1, 1);
                        return m;
                    };
            RgbMatrix opacity =
                    (us, hdr) -> {
                        float a = sample(us).opacity;
                        return new float[] {a, 0, 0, 0, 0, a, 0, 0, 0, 0, a, 0, 0, 0, 0, 1};
                    };
            return Arrays.asList(geometry, opacity);
        }
    }
}
