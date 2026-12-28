package com.nodeframe.mobile;

import android.graphics.Bitmap;

import com.nodeframe.mobile.TopProgram.Operation;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Per-session rendering decisions. Never shared with the editable graph or another render session. */
final class ExportGraphPlan {
    final TopProgram program;
    final Operation movie;
    private final Map<Operation, Integer> uses = new IdentityHashMap<>();
    private final Map<Operation, PixelGroup> groups = new IdentityHashMap<>();
    private final long pictureLimit = Math.min(32L << 20, Runtime.getRuntime().maxMemory() / 16);
    private WeakReference<Bitmap> lastInput;
    private Bitmap lastPicture;
    private Operation projection;
    private TopProjectionOperators.FisheyeMap fisheye;

    ExportGraphPlan(TopProgram program, Iterable<Operation> feedbackTargets) {
        this.program = program;
        count(program.root);
        for (Operation target : feedbackTargets) count(target);
        movie = singleMovie(program.root);
    }

    private void count(Operation op) {
        if (op == null) return;
        if (uses.merge(op, 1, Integer::sum) != 1) return;
        for (Operation input : op.inputs) count(input);
        for (Operation channel : op.channels.values()) count(channel);
    }

    // Only a linear chain of pure image operations can reuse a finished picture. The movie
    // itself still advances on every timestamp. Never infer duplicates from nominal FPS.
    private static Operation singleMovie(Operation op) {
        while (op != null && op.step.type != GraphDocument.Type.VIDEO) {
            if (op.inputs.size() != 1 || !op.bindings.isEmpty()) return null;
            switch (op.step.type) {
                case OUTPUT: case NULL: case SELECT: case TOP_MOVIE_FILE_OUT: case SCREEN_OUT:
                case TRANSFORM: case CROP: case FIT: case FLIP: case RESOLUTION: case TILE:
                case CORNER_PIN: case LENS_DISTORT: case BLOOM: case MONOCHROME: case RGB_KEY:
                case SLOPE: case KALEIDOSCOPE: case SHARPEN: case POSTERIZE: case ALPHA_LEVELS:
                case TOP_REGION: case TOP_BALANCE: case TOP_CLEANUP: case TOP_HUE_RANGE:
                case TOP_MOTION_BLUR: case TOP_CARD: case TOP_MATTE_BARS: case TOP_IMPACT:
                case TOP_PROJECTION: case TOP_NORMAL_MAP: case TOP_SSAO: case TOP_ANTI_ALIAS:
                case TOP_EMBOSS: case TOP_CONVOLVE: case TOP_ANALYZE: case TOP_SPECTRUM:
                case TOP_CHANNEL_MIX: case TOP_FUNCTION: case TOP_HSV_TO_RGB: case TOP_RGB_TO_HSV:
                case TOP_LIMIT: case TOP_LUMA_LEVEL: case TOP_MATH: case TOP_TONE_MAP:
                    break;
                default:
                    if (!pixelEffect(op)) return null;
            }
            op = op.inputs.get(0);
        }
        return op;
    }

    Bitmap previous(Bitmap input) {
        if (input != null && lastInput != null && lastInput.get() == input) return lastPicture;
        clearPicture();
        return null;
    }

    void remember(Bitmap input, Bitmap picture) {
        if (input == null || picture == null || picture.getAllocationByteCount() > pictureLimit) return;
        lastInput = new WeakReference<>(input);
        lastPicture = picture;
    }

    void clearPicture() {
        lastInput = null;
        lastPicture = null;
    }

    TopProjectionOperators.FisheyeMap projectionMap(Operation op) {
        if (op.frameInvariant || op.bindings.containsKey(2)) return null;
        if (projection == null) {
            projection = op;
            fisheye = new TopProjectionOperators.FisheyeMap();
        }
        return projection == op ? fisheye : null;
    }

    private static boolean pixelEffect(Operation op) {
        return switch (op.step.type) {
            case CHROMA_KEY, BLUR, LEVEL, HSV_ADJUST, INVERT, EDGE_DETECT, PIXELATE, MIRROR, THRESHOLD -> true;
            default -> false;
        };
    }

    private static boolean plain(Operation op) {
        return op.common[0] < .5f && op.common[1] <= 0 && op.common[2] <= 0 && op.common[5] == 1;
    }

    boolean canFuse(Operation op) {
        return plain(op) && uses.getOrDefault(op, 0) == 1;
    }

    static final class PixelGroup {
        final Operation source;
        final List<GraphDocument.Step> steps;

        PixelGroup(Operation source, List<GraphDocument.Step> steps) {
            this.source = source;
            this.steps = steps;
        }
    }

    PixelGroup group(Operation end) {
        if (!pixelEffect(end) || !end.bindings.isEmpty()) return null;
        if (groups.containsKey(end)) return groups.get(end);
        List<GraphDocument.Step> steps = new ArrayList<>();
        steps.add(end.step);
        Operation source = end.inputs.get(0);
        // Keep shared outputs, size/opacity changes and boundaries of cached static branches.
        while (source != null && pixelEffect(source) && plain(source) && source.bindings.isEmpty()
                && source.frameInvariant == end.frameInvariant && uses.get(source) == 1) {
            steps.add(source.step);
            source = source.inputs.get(0);
        }
        Collections.reverse(steps);
        PixelGroup group = steps.size() > 1 ? new PixelGroup(source, steps) : null;
        groups.put(end, group);
        return group;
    }

    // A blend's first input defines its output dimensions even at zero mix. Only elide it
    // if we can prove those dimensions without rendering and the mix is constant.
    static boolean backgroundOnly(Operation op) {
        switch (op.step.type) {
            case TOP_OVER: case TOP_ADD: case TOP_MULTIPLY: case TOP_SCREEN:
            case TOP_DIFFERENCE: case TOP_SUBTRACT:
                if (op.bindings.containsKey(0) || op.step.safeValue(0) > 0 || op.inputs.get(1) == null) return false;
                break;
            default: return false;
        }
        Operation src = op.inputs.get(0);
        while (src != null && plain(src)) {
            switch (src.step.type) {
                case NOISE: case RAMP: case CONSTANT: case CIRCLE: case RECTANGLE:
                    return true;
                case OUTPUT: case NULL: case SELECT:
                    break;
                default:
                    if (!pixelEffect(src)) return false;
            }
            src = src.inputs.get(0);
        }
        return false;
    }
}
