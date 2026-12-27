package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;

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
            steps.add(op.step.withValues(sample(op.id, op.step, time, bands)));
        return true;
    }

    private float[] sample(String id, GraphDocument.Step step, int time, float[] bands) {
        float[] v = new float[step.valueCount()];
        for (int i = 0; i < v.length; i++)
            v[i] = value(effect, id + "." + i, step.value(i), time, bands);
        return v;
    }

    Bitmap render(Bitmap a, Bitmap b, float progress, int time, int fps, float[] bands, String node)
            throws IOException {
        values.clear();
        for (GraphDocument.Node n : doc.nodes()) {
            if (n.type == MATH_CONSTANT && n.name().equals("Progress")) {
                float[] v = new float[n.parameters().size()];
                v[0] = progress;
                values.put(n.id, v);
            } else if (!n.parameters().isEmpty() || n.type == TRANSFORM) {
                float[] v = sample(n.id, new GraphDocument.Step(n), time, bands);
                if (v.length > 0) values.put(n.id, v);
            }
        }
        TopProgram plan = node == null ? program : TopProgram.compile(doc, node);
        if (plan == null) return a;
        Bitmap out = session.renderClip(plan, a, b, values, time, fps);
        return out == null ? a : out;
    }

    @Override
    public void close() {
        session.close();
    }
}
