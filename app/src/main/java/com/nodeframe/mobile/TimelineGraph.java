package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.*;

/** Regular TouchSensor graphs. The two IMAGE ports are bound to the actual timeline pictures. */
final class TimelineGraph implements AutoCloseable {
    static final GraphDocument.Type[] LIBRARY = {
        LEVEL,
        BLUR,
        BLOOM,
        MONOCHROME,
        EDGE_DETECT,
        PIXELATE,
        POSTERIZE,
        INVERT,
        LENS_DISTORT,
        HSV_ADJUST,
        SHARPEN,
        TOP_EMBOSS,
        TOP_TONE_MAP,
        TILE,
        FLIP,
        CHROMA_KEY
    };
    static final GraphDocument.Type[] EXTRA = {
        TRANSFORM,
        COMPOSITE,
        NULL,
        CONSTANT,
        NOISE,
        RAMP,
        CIRCLE,
        RECTANGLE,
        TEXT,
        DISPLACE,
        MATTE,
        RGB_KEY,
        LOOKUP,
        TOP_OVER,
        TOP_SCREEN,
        TOP_DIFFERENCE,
        TOP_ADD,
        TOP_MULTIPLY,
        MIRROR,
        THRESHOLD,
        KALEIDOSCOPE,
        CHANNEL_SHUFFLE,
        TOP_CHANNEL_MIX,
        TOP_LIMIT,
        TOP_FUNCTION,
        TOP_LUMA_LEVEL,
        TOP_CONVOLVE,
        TOP_NORMAL_MAP,
        TOP_SSAO,
        SLOPE,
        LUMA_BLUR,
        GRID,
        TOP_ANTI_ALIAS,
        ALPHA_LEVELS,
        TOP_REORDER,
        TOP_MATH,
        CORNER_PIN,
        TOP_SUBTRACT,
        TOP_PROJECTION,
        TOP_REGION,
        TOP_BALANCE,
        TOP_CLEANUP,
        TOP_HUE_RANGE,
        TOP_MOTION_BLUR,
        TOP_CARD,
        TOP_MATTE_BARS,
        TOP_CAMERA_MOVE,
        TOP_IMPACT,
        TOP_TABLE,
        MATH_PYTHON,
        MATH_TABLE,
        MATH_TIMELINE
    };

    /** A Data View creates a new picture. Preserve the current clip underneath it. */
    static GraphDocument.Node tableOverlay(GraphDocument g,GraphDocument.Node source){
        List<GraphDocument.Node> before = new ArrayList<>(g.nodes());
        GraphDocument.Node view=g.add(TOP_TABLE,source.x+235,source.y-174);
        GraphDocument.Node blend=g.add(COMPOSITE,source.x+235,source.y);
        if(!g.connect(view.id,blend.id,0)||!g.connect(source.id,blend.id,1))throw invalid();
        for(GraphDocument.Node target:before){
            if(target==source)continue;
            for(int i=0;i<target.inputCount();i++){
                if(source.id.equals(target.input(i)))g.connect(blend.id,target.id,i);
            }
            if(target.x>=blend.x-30)target.x+=235;
        }
        return view;
    }

    static int cost(GraphDocument.Type type) {
        return switch (type) {
            case TOP_REGION, TOP_MOTION_BLUR, TOP_CLEANUP, TOP_CARD -> 4;
            case TOP_CAMERA_MOVE, TOP_HUE_RANGE, TOP_BALANCE, TOP_IMPACT -> 2;
            case BLOOM, DISPLACE, LENS_DISTORT, NOISE, LUMA_BLUR, TOP_SSAO, TOP_PROJECTION -> 4;
            case BLUR,
                            SHARPEN,
                            EDGE_DETECT,
                            TOP_EMBOSS,
                            CHROMA_KEY,
                            COMPOSITE,
                            TILE,
                            KALEIDOSCOPE,
                            TOP_CONVOLVE,
                            TOP_NORMAL_MAP,
                            TOP_ANTI_ALIAS,
                            CORNER_PIN,
                            SLOPE ->
                    2;
            default -> 1;
        };
    }

    static String load(GraphDocument.Type type) {
        return load(cost(type));
    }

    static String load(int cost) {
        return cost >= 4
                ? tr("Heavy", "Тяжёлый")
                : cost >= 2 ? tr("Medium", "Средний") : tr("Light", "Лёгкий");
    }

    static JSONObject make(GraphDocument.Type type, boolean transition) {
        GraphDocument g = new GraphDocument();
        GraphDocument.Node a = g.add(IMAGE, 0, 0);
        a.uri = "clip:A";
        g.renameNode(a.id, "ClipA");
        GraphDocument.Node result = a;
        if (transition) {
            GraphDocument.Node b = g.add(IMAGE, 0, 170);
            b.uri = "clip:B";
            g.renameNode(b.id, "ClipB");
            GraphDocument.Node progress = g.add(MATH_CONSTANT, 260, 255);
            g.renameNode(progress.id, "Progress");
            result = g.add(COMPOSITE, 260, 70);
            g.connect(b.id, result.id, 0);
            g.connect(a.id, result.id, 1);
            if (!g.bindParameter(result.id, 1, progress.id, "chan1")) throw invalid();
        } else if (type != null) {
            result = g.add(type, 245, 0);
            g.connect(a.id, result.id);
            switch (type) {
                case LEVEL:
                    result.setValue(0, .08f);
                    result.setValue(1, 1.28f);
                    break;
                case HSV_ADJUST:
                    result.setValue(0, 55);
                    break;
                case LENS_DISTORT:
                    result.setValue(0, -.44f);
                    break;
                case PIXELATE:
                    result.setValue(0, 52);
                    break;
                case FLIP:
                    result.setValue(0, 1);
                    break;
                case BLOOM:
                    result.setValue(0, .46f);
                    result.setValue(2, 14);
                    break;
                default:
                    break;
            }
        }
        GraphDocument.Node out = g.add(OUTPUT, 525, transition ? 70 : 0);
        g.connect(result.id, out.id);
        g.setOutput(out.id);
        g.setPreview(out.id);
        return obj(
                "name",
                transition ? "A → B" : type == null ? "Nodes" : type.name(),
                "graph",
                parse(g.toJson()));
    }

    final GraphDocument doc;
    final TopProgram.Session session;
    final TopProgram program;
    final JSONObject effect;
    final Map<String, float[]> values = new HashMap<>();
    private final Map<String, Parameters> parameters = new HashMap<>();
    private final List<TopProgram.Operation> linear;

    TimelineGraph(Context ctx, JSONObject effect) {
        this.effect = effect;
        doc = GraphDocument.fromJson(effect.optString("graph"));
        for (GraphDocument.Node n : doc.nodes()) {
            if (n.type != IMAGE
                    && n.type != MATH_CONSTANT
                    && n.type != OUTPUT
                    && !Arrays.asList(LIBRARY).contains(n.type)
                    && !Arrays.asList(EXTRA).contains(n.type)) throw invalid();
            if (!n.parameters().isEmpty() || n.type == TRANSFORM) {
                Parameters params = new Parameters(effect, n);
                if (params.values.length > 0) {
                    parameters.put(n.id, params);
                    values.put(n.id, params.values);
                }
            }
        }
        program = TopProgram.compile(doc, doc.outputId());
        if (program == null)
            throw new IllegalArgumentException(
                    tr("Connect the output node", "Подключи выходную ноду"));
        session = new TopProgram.Session(ctx);
        linear = linearPasses(program.root);
    }

    // Only one-input, full-frame graphs may span effect cards. A branch,
    // expression, matte, resize or feedback history needs its regular session.
    private static List<TopProgram.Operation> linearPasses(TopProgram.Operation node) {
        List<TopProgram.Operation> reversed = new ArrayList<>();
        while (node != null) {
            if (!node.bindings.isEmpty() || node.common[0] >= .5f || node.common[1] > 0
                    || node.common[2] > 0 || node.common[5] != 1) break;
            if (node.step.type == IMAGE) {
                if (!"clip:A".equals(node.uri)) break;
                Collections.reverse(reversed);
                return reversed;
            }
            if (node.inputs.size() != 1) break;
            if (node.step.type != OUTPUT && node.step.type != NULL) {
                if (reversed.size() >= 24 || !GpuChain.accepts(node, false)) break;
                reversed.add(node);
            }
            node = node.inputs.get(0);
        }
        return Collections.emptyList();
    }

    boolean appendSteps(List<GraphDocument.Step> steps, int time, float[] bands, boolean exact) {
        if (linear.isEmpty() || steps.size() + linear.size() > 24) return false;
        for (TopProgram.Operation op : linear) if (!GpuChain.accepts(op, exact)) return false;
        for (TopProgram.Operation op : linear)
            steps.add(op.step.withValues(parameters.get(op.id).sample(effect, time, bands, 0)));
        return true;
    }

    /*
     * A renderer works on an immutable project snapshot and a single worker thread. Resolve node
     * names, parameter names and clock indexes once. Both GPU chains and normal graph rendering
     * consume a copy of the sampled values (Step.withValues clones the array).
     */
    private static final class Parameters {
        final GraphDocument.Step step;
        final String[] names;
        final float[] values;
        final JSONArray[] ordered;
        final boolean progress;

        Parameters(JSONObject spec, GraphDocument.Node node) {
            step = new GraphDocument.Step(node);
            progress = node.type == MATH_CONSTANT && node.name().equals("Progress");
            int count = step.valueCount();
            values = new float[count];
            names = new String[count];
            ordered = new JSONArray[count];
            JSONObject curves = spec.optJSONObject("curves");
            for (int i = 0; i < count; i++) {
                names[i] = node.id + "." + i;
                if (curves == null) continue;
                JSONArray keys = curves.optJSONArray(names[i]);
                if (keys != null && keys.length() > 2 && sorted(keys)) ordered[i] = keys;
            }
        }

        private static boolean sorted(JSONArray keys) {
            int previous = 0;
            for (int i = 0; i < keys.length(); i++) {
                JSONObject key = keys.optJSONObject(i);
                if (key == null) return false;
                int at = key.optInt("frame");
                if (i != 0 && at <= previous) return false;
                previous = at;
            }
            return true;
        }

        private float read(JSONObject spec, int i, int time, float[] bands) {
            JSONArray keys = ordered[i];
            if (keys == null || spec.has("xyRoutes") || spec.has("bands")
                    || spec.optJSONObject("curves") == null
                    || spec.optJSONObject("curves").optJSONArray(names[i]) != keys) {
                return value(spec, names[i], step.value(i), time, bands);
            }
            // Same float time comparison and easing as Timeline.curve, even for long clips.
            // Unsorted, duplicate or externally driven keys use the regular evaluator above.
            float frame = time;
            int lo = 0, hi = keys.length();
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (keys.optJSONObject(mid).optInt("frame") <= frame) lo = mid + 1;
                else hi = mid;
            }
            return between(lo == 0 ? null : keys.optJSONObject(lo - 1),
                    lo == keys.length() ? null : keys.optJSONObject(lo), frame,
                    f(spec, names[i], step.value(i)));
        }

        float[] sample(JSONObject spec, int time, float[] bands, int from) {
            for (int i = from; i < values.length; i++) values[i] = read(spec, i, time, bands);
            return values;
        }
    }

    /**
     * An Impact card can have thousands of keys but needs no texture session between frames.
     * Verify the compiled ports, not the editor's cutNode hint. A customized graph, additional
     * processing, expression or non-default output must use the full evaluator.
     */
    static final class Impact {
        private final Parameters slots;

        private Impact(Parameters slots) {
            this.slots = slots;
        }

        String traceName() {
            int i=Math.max(0,Math.min(CutStyle.ALL.length-1,Math.round(slots.values[0])));
            return "Impact."+CutStyle.ALL[i].en;
        }

        Bitmap render(JSONObject spec, Bitmap input, int time, int fps, float[] bands) {
            float[] values = slots.values;
            values[2] = slots.read(spec, 2, time, bands);
            if (values[2] <= 0) return input;
            values[1] = slots.read(spec, 1, time, bands);
            if (values[1] <= 0) return input;
            values[0] = slots.read(spec, 0, time, bands);
            slots.sample(spec, time, bands, 3);
            return TopEdit.apply(input, slots.step.withValues(values), time * 1000L / fps);
        }
    }

    Impact directImpact() {
        Parameters found = null;
        for (TopProgram.Operation op = program.root; op != null; op = op.inputs.get(0)) {
            if (!op.bindings.isEmpty() || op.common[0] >= .5f || op.common[1] > 0
                    || op.common[2] > 0 || op.common[5] != 1) return null;
            if (op.step.type == IMAGE) {
                return found != null && "clip:A".equals(op.uri) ? new Impact(found) : null;
            }
            if (op.inputs.size() != 1) return null;
            if (op.step.type == OUTPUT || op.step.type == NULL) continue;
            if (op.step.type != TOP_IMPACT || found != null) return null;
            found = parameters.get(op.id);
            if (found == null) return null;
        }
        return null;
    }

    void updateValues(float progress,int time,float[] bands) {
        for (Parameters p : parameters.values()) {
            if (p.progress) p.values[0] = progress;
            else p.sample(effect, time, bands, 0);
        }
    }

    Bitmap render(Bitmap a, Bitmap b, float progress, int time, int fps, float[] bands, String node)
            throws IOException {
        updateValues(progress,time,bands);
        TopProgram plan = node == null ? program : TopProgram.compile(doc, node);
        if (plan == null) return a;
        Bitmap out = session.renderClip(plan, a, b, values, time, fps, bands);
        return out == null ? a : out;
    }

    @Override
    public void close() {
        session.close();
    }
}
