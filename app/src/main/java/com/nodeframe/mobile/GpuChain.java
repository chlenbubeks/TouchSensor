package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.os.Build;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static com.nodeframe.mobile.TopEffects.choice;
import static com.nodeframe.mobile.TopEffects.parameter;

/** Plan only runs of single-use TOPs. Spatial changes, bypass, fan-out and
 * historical dependencies remain explicit boundaries in TopProgram. */
final class GpuChain {
    static final int STRIDE = 17;
    private static volatile boolean enabled;
    private static volatile boolean attempted;
    private static volatile int disabledModes;
    private static synchronized boolean load() {
        if (!attempted) {
            attempted = true;
            try {
                System.loadLibrary("tsengine");
                enabled = true;
            } catch (LinkageError unavailable) { EngineOptions.gpu = "CPU"; }
        }
        return enabled;
    }
    private static native String dispatch(Bitmap input, Bitmap second, Bitmap result, float[] params, int[] lut, boolean exact);
    private static native void trimNative();
    static void trim() {
        if (enabled) trimNative();
    }
    static boolean available(boolean exact) {
        return (!attempted || enabled) && (disabledModes & (exact ? 1 : 2)) == 0;
    }
    static synchronized void disable(boolean exact) {
        disabledModes |= exact ? 1 : 2;
        EngineOptions.gpu = "CPU";
    }

    static boolean accepts(TopProgram.Operation op, boolean exact) {
        if (op == null || op.common[0] >= .5f) return false;
        if (op.inputs.isEmpty()) return !exact && switch (op.step.type) {
            case NOISE, RAMP, CONSTANT -> true;
            default -> false;
        };
        if (op.inputs.size() > 1) {
            if ((exact && op.step.type == GraphDocument.Type.LOOKUP)
                    || op.inputs.get(0) == null || op.inputs.get(1) == null) return false;
            for (int i = 2; i < op.inputs.size(); i++) if (op.inputs.get(i) != null) return false;
            return switch (op.step.type) {
                case COMPOSITE, LOOKUP, TOP_OVER, TOP_ADD, TOP_MULTIPLY, TOP_SCREEN,
                        TOP_DIFFERENCE, TOP_SUBTRACT -> true;
                default -> false;
            };
        }
        return switch (op.step.type) {
            case BLUR, INVERT, LEVEL, PIXELATE, FLIP, POSTERIZE -> true;
            case ALPHA_LEVELS, TRANSFORM, EDGE_DETECT, MONOCHROME, THRESHOLD, HSV_ADJUST, CHROMA_KEY -> !exact;
            default -> false;
        };
    }

    // No frame pointers or uniforms are retained between evaluations.
    static List<TopProgram.Operation> plan(TopProgram.Operation end, ExportGraphPlan graph, boolean exact) {
        List<TopProgram.Operation> result = new ArrayList<>();
        boolean hasUploadedJoin = false;
        for (TopProgram.Operation op = end; accepts(op, exact) && result.size() < 24; op = op.inputs.get(0)) {
            if (op != end && (!graph.canFuse(op) || op.frameInvariant != end.frameInvariant)) break;
            // One uploaded branch slot. Once read, procedural branches can
            // reuse the same space. Traverse backwards to preserve this order.
            if (op.inputs.size() > 1) {
                if (hasUploadedJoin) break;
                TopProgram.Operation other = op.inputs.get(1);
                hasUploadedJoin = exact || !other.inputs.isEmpty() || !accepts(other, false) || !graph.canFuse(other);
            }
            result.add(op);
            if (op.inputs.isEmpty()) break;
        }
        Collections.reverse(result);
        return result;
    }

    private float[] passes = new float[STRIDE * 4];
    private int[] lookup = new int[0];
    private int count;
    private Bitmap secondary;
    private boolean joined;
    private final boolean exact;

    GpuChain(boolean exact) { this.exact = exact; }
    private void pass(int type, float... v) {
        if (count * STRIDE == passes.length) passes = Arrays.copyOf(passes, passes.length * 2);
        passes[count * STRIDE] = type;
        System.arraycopy(v, 0, passes, count * STRIDE + 1, v.length);
        count++;
    }
    private static float unit(float x) { return bounded(x, 0f, 1f); }
    private static float bounded(float x, float low, float high) {
        return Math.max(low, Math.min(high, x));
    }

    boolean source(GraphDocument.Step s, int w, int h, long ms) {
        if (exact || count != 0) return false;
        switch (s.type) {
            case CONSTANT: {
                int units = choice(s,4,2,0);
                float divisor = units == 2 ? 65535f : units == 1 ? 255f : 1f;
                float alpha = unit(s.value(3) / divisor);
                float factor = (s.value(5) >= .5f ? alpha : 1f) / divisor;
                pass(16,unit(s.value(0)*factor),unit(s.value(1)*factor),unit(s.value(2)*factor),alpha);
                return true;
            }
            case RAMP:
                pass(17,unit(s.value(7)),unit(s.value(8)),unit(s.value(9)),unit(s.value(13)),
                        unit(s.value(10)),unit(s.value(11)),unit(s.value(12)),unit(s.value(14)),
                        choice(s,0,3,0),(float)Math.toRadians(s.value(1)%360f),
                        bounded(s.value(2),-1000,1000),bounded(s.value(3),-1000,1000),
                        choice(s,4,2,0),bounded(s.value(5),-16,16),bounded(s.value(6),-16,16),
                        choice(s,15,2,0));
                return true;
            case NOISE: {
                float scale = bounded(s.value(0),.001f,1024);
                boolean aspect = s.value(12) >= .5f;
                int seed = Math.round(s.value(1));
                float time = (float)((ms/1000d * bounded(s.value(2),-1e4f,1e4f)) % 1_000_000d);
                pass(18,scale*(aspect ? Math.max(1f,w/(float)h) : 1f),
                        scale*(aspect ? Math.max(1f,h/(float)w) : 1f),
                        bounded(s.value(7),-1e4f,1e4f),bounded(s.value(8),-1e4f,1e4f),
                        seed & 65535,seed >>> 16,time,Math.max(1,choice(s,3,8,3)),
                        bounded(s.value(4),0,4096),bounded(s.value(6),-4096,4096),
                        bounded(s.value(11),.001f,1000),bounded(s.value(10),0,4),
                        choice(s,9,3,0),s.value(5));
                return true;
            }
            default: return false;
        }
    }

    /** Merge a same-size secondary texture. A procedural secondary is generated
     * in scratch in FP16, so neither input needs an intermediate Bitmap. */
    boolean join(GraphDocument.Step step, GraphDocument.Step generator, Bitmap image, int w, int h, long ms) {
        if (exact && (generator != null || step.type == GraphDocument.Type.LOOKUP)
                || (joined && generator == null)) return false;
        if (generator != null) {
            GpuChain source = new GpuChain(false);
            if (!source.source(generator, w, h, ms)) return false;
            source.passes[0] += 5; // 21..23: store generated pixels in the secondary slot
            if (count * STRIDE == passes.length) passes = Arrays.copyOf(passes, passes.length * 2);
            System.arraycopy(source.passes, 0, passes, count++ * STRIDE, STRIDE);
        } else {
            if (!readable(image) || image.getWidth() != w || image.getHeight() != h) return false;
            secondary = image;
        }
        if (step.type == GraphDocument.Type.LOOKUP) {
            boolean line = step.value(5) >= .5f;
            float row = unit(step.value(1));
            pass(20, choice(step,0,7,0),unit(step.value(4)),bounded(step.value(2),-1e6f,1e6f),
                    bounded(step.value(3),-1e6f,1e6f),line?unit(step.value(6)):0,line?unit(step.value(7)):row,
                    line?unit(step.value(8)):1,line?unit(step.value(9)):row,
                    line?bounded(step.value(10),-1e6f,1e6f):0,line?bounded(step.value(11),-1e6f,1e6f):1,
                    line?1:0);
        } else if (step.type == GraphDocument.Type.COMPOSITE) {
            if (step.value(6) >= .5f || step.value(12) >= .5f || step.value(8) != 0
                    || step.value(9) != 0 || step.value(10) != 1 || step.value(11) % 360f != 0) return false;
            if (!mix(choice(step,0,20,0),unit(step.value(1)),step.value(4) >= .5f,false)) return false;
        } else {
            int mode = switch (step.type) {
                case TOP_OVER -> 0;
                case TOP_ADD -> 1;
                case TOP_MULTIPLY -> 2;
                case TOP_SCREEN -> 3;
                case TOP_DIFFERENCE -> 4;
                case TOP_SUBTRACT -> 5;
                default -> -1;
            };
            if (mode < 0) return false;
            if (!mix(mode,unit(step.safeValue(0)),false,true)) return false;
        }
        joined = true;
        return true;
    }

    private record BlendKey(int mode, float amount, boolean separate) { }
    // 64 KiB per table. Reusing a table across frames avoids re-evaluating
    // the entire blend formula for each channel of each pixel.
    private static final java.util.LinkedHashMap<BlendKey,int[]> blends =
            new java.util.LinkedHashMap<>(8,.75f,true);

    private static int[] blendTable(BlendKey key) {
        synchronized (blends) {
            int[] reused = blends.get(key);
            if (reused != null) return reused;
        }
        int[] packed = new int[16384];
        for (int fg=0;fg<256;fg++) {
            for (int bg=0;bg<256;bg++) {
                int color = CompositePixels.apply(0xff000000 | fg,0xff000000 | bg,
                        key.amount,key.mode,key.separate);
                int at = (fg << 8) | bg;
                packed[at >>> 2] |= (color & 255) << ((at & 3) * 8);
            }
        }
        synchronized (blends) {
            blends.put(key,packed);
            if (blends.size()>6) blends.remove(blends.keySet().iterator().next());
        }
        return packed;
    }
    private boolean mix(int mode, float amount, boolean swap, boolean separate) {
        if (exact) {
            // Coverage must remain opaque to keep the 8-bit chain exact.
            if ((CompositePixels.apply(-1,-1,amount,mode,separate) >>> 24) != 255) return false;
            int[] table = blendTable(new BlendKey(mode, amount, separate));
            int start = lookup.length;
            lookup = Arrays.copyOf(lookup,start+table.length);
            System.arraycopy(table,0,lookup,start,table.length);
            pass(19,start,0,swap ? 1 : 0);
        } else pass(19,mode,amount,swap ? 1 : 0,separate ? 1 : 0);
        return true;
    }

    // Generate channel LUTs using the Java reference math. This keeps even
    // half-way rounding, inverted input ranges and out-of-slider values exact.
    private boolean lut(GraphDocument.Step step) {
        int start = lookup.length;
        int[] rgb = new int[256];
        for (int i = 0; i < 256; i++) rgb[i] = 0xff000000 | i * 0x010101;
        if (step.type == GraphDocument.Type.POSTERIZE) {
            if (step.safeValue(1) >= .5f) return false;
            int intervals = Math.max(2, Math.min(256, Math.round(step.safeValue(0)))) - 1;
            float amount = unit(step.safeValue(2));
            for (int i = 0; i < 256; i++) {
                int level = Math.round(i * intervals / 255f);
                int quantized = Math.round(level * 255f / intervals);
                int next = i + Math.round((quantized - i) * amount);
                rgb[i] = 0xff000000 | next * 0x010101;
            }
        } else TopEffects.apply(rgb, null, 256, 1, step);
        if ((rgb[255] >>> 24) != 255) return false;

        for (int i = 0; i < 256; i++) {
            int c = rgb[i];
            rgb[i] = (c & 0xff00ff00) | (c & 255) << 16 | (c >>> 16 & 255);
        }
        if (count > 0 && passes[(count - 1) * STRIDE] == 2) {
            // Composition is exact because each table already includes the
            // reference rounding. Map R/G/B independently, in memory order.
            for (int i = start - 256; i < start; i++) {
                int prev = lookup[i];
                lookup[i] = 0xff000000 | (rgb[prev & 255] & 255)
                        | (rgb[prev >>> 8 & 255] & 0xff00)
                        | (rgb[prev >>> 16 & 255] & 0xff0000);
            }
            return true;
        }
        lookup = Arrays.copyOf(lookup, start + 256);
        System.arraycopy(rgb, 0, lookup, start, 256);
        pass(2, start);
        return true;
    }
    boolean append(GraphDocument.Step s, int w, int h) {
        float x = s.safeValue(0);
        switch (s.type) {
            case INVERT:
                if (exact) return lut(s);
                pass(6, x * choice(s,1,1,1), x * choice(s,2,1,1),
                        x * choice(s,3,1,1), x * choice(s,4,1,0));
                break;
            case LEVEL:
                if (exact) return lut(s);
                pass(7, x, s.safeValue(1), s.safeValue(2), s.safeValue(3),
                        unit(parameter(s,4,0)), unit(parameter(s,5,1)),
                        unit(parameter(s,6,0)), unit(parameter(s,7,1)), choice(s,8,1,0));
                break;
            case ALPHA_LEVELS:
                if (exact || Math.abs(x)>65536 || Math.abs(s.safeValue(1))>65536) return false;
                pass(9,x,s.safeValue(1),s.safeValue(2),s.safeValue(3));
                break;
            case POSTERIZE:
                if (exact) return lut(s);
                pass(8, Math.max(2, Math.min(256, Math.round(x))) - 1, s.safeValue(1), unit(s.safeValue(2)));
                break;
            case BLUR: {
                float y = parameter(s,1,-1);
                y = y < 0 ? x : Math.min(1280f, y);
                int kernel = choice(s,2,2,0), extend = choice(s,3,3,0);
                if (exact && (kernel != 0 || extend == 3)) return false;
                if (x>0) pass(3,Math.max(1,Math.round(x*w/1280f)),kernel,extend,0);
                if (y>0) pass(3,Math.max(1,Math.round(y*h/720f)),kernel,extend,1);
                break;
            }
            case PIXELATE: {
                float y = parameter(s,1,-1), amount = unit(parameter(s,2,1));
                if (exact && amount != 1f) return false;
                y = y < 0 ? x : Math.max(1f, Math.min(2560f, y));
                pass(4,Math.max(1,Math.round(x*w/1280f)),Math.max(1,Math.round(y*h/720f)),amount);
                break;
            }
            case TRANSFORM: {
                if (exact) return false;
                android.graphics.Matrix inverse = new android.graphics.Matrix();
                if (!s.matrix(w,h).invert(inverse)) return false;
                float[] m = new float[9];
                inverse.getValues(m);
                for (float f : m) if (!Float.isFinite(f) || Math.abs(f) > 65536f) return false;
                // Evaluate the same inverse affine map as the Canvas path at pixel centers.
                pass(10, m[0],m[1],m[2],s.value(8), m[3],m[4],m[5],choice(s,13,3,0),
                        unit(s.value(14)),unit(s.value(15)),unit(s.value(16)),unit(s.value(17)));
                break;
            }
            case EDGE_DETECT:
                if (exact) return false;
                pass(11, x,choice(s,1,4,0),TopEffects.edgeStep(s),choice(s,3,1,0),
                        unit(parameter(s,4,1)),unit(parameter(s,5,1)),unit(parameter(s,6,1)));
                break;
            case MONOCHROME:
                if (exact) return false;
                pass(12, choice(s,0,7,0),unit(s.value(1)),choice(s,8,7,0),0,
                        weight(s,2),weight(s,3),weight(s,4),0,
                        Math.max(0,weight(s,5)),Math.max(0,weight(s,6)),Math.max(0,weight(s,7)));
                break;
            case THRESHOLD:
                if (exact) return false;
                pass(13, x,choice(s,1,5,0),choice(s,2,3,0),choice(s,3,1,0));
                break;
            case HSV_ADJUST:
                if (exact) return false;
                pass(14, x/360f,s.safeValue(1),s.safeValue(2),0,
                        parameter(s,3,120)%360f/360f,unit(parameter(s,4,360)/360f)*.5f,
                        unit(parameter(s,5,0)/360f));
                break;
            case CHROMA_KEY: {
                if (exact) return false;
                float start = unit(parameter(s,6,80)/360f), end = unit(parameter(s,7,160)/360f);
                pass(15, x,s.safeValue(1),s.safeValue(2),s.safeValue(3),
                        s.safeValue(4),choice(s,5,1,0)+2*choice(s,12,1,0),start,end-start+(end<start?1:0),
                        unit(parameter(s,8,.3f)),unit(parameter(s,9,1)),
                        unit(parameter(s,10,.2f)),unit(parameter(s,11,1)));
                break;
            }
            case FLIP:
                if (choice(s,2,2,0) != 0) return false;
                pass(5,x,s.safeValue(1));
                break;
            default: return false;
        }
        return true;
    }
    private static float weight(GraphDocument.Step s, int i) {
        return Math.max(-10000f, Math.min(10000f, s.value(i)));
    }
    float[] commands() { return Arrays.copyOf(passes, count * STRIDE); }
    int[] tables() { return lookup; }

    Bitmap run(Bitmap src) { return run(src, true); }

    Bitmap generate(int width, int height) {
        if (exact || count == 0 || passes[0] < 16 || passes[0] > 18) return null;
        return submit(null,width,height,true);
    }

    private static boolean readable(Bitmap src) {
        return src != null && !src.isRecycled() && src.getConfig() == Bitmap.Config.ARGB_8888
                && (!src.hasAlpha() || src.isPremultiplied())
                && (Build.VERSION.SDK_INT < 26 || src.getColorSpace() != null && src.getColorSpace().isSrgb());
    }
    Bitmap run(Bitmap src, boolean countStats) {
        if (count == 0 || passes[0] >= 16 && passes[0] <= 18 || !readable(src)) return null;
        return submit(src,src.getWidth(),src.getHeight(),countStats);
    }

    private Bitmap submit(Bitmap src, int w, int h, boolean countStats) {
        long pixels = (long) w * h;
        if (w < 1 || h < 1 || w > 8192 || h > 8192 || pixels > 8388608
                || pixels * (exact ? (joined ? 12 : 8) : joined ? 24 : 20) > Runtime.getRuntime().maxMemory() / 2
                || !available(exact) || !load()) return null;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        String name;
        try { name = dispatch(src, secondary, out, commands(), lookup, exact); }
        catch (LinkageError unsupported) { name = ""; }
        if (name == null || name.isEmpty()) {
            if (name != null) disable(exact);
            out.recycle();
            return null;
        }
        // The strict path checks every input alpha byte and permits only
        // opaque-preserving passes. The encoder can skip its black matte copy.
        if (exact) out.setHasAlpha(false);
        EngineOptions.gpu = name;
        if (countStats) EngineOptions.gpuPasses.addAndGet(count);
        return out;
    }
}
