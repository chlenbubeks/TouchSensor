package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Matrix;
import android.opengl.GLES20;

import androidx.annotation.OptIn;
import androidx.media3.common.Effect;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;
import androidx.media3.effect.MatrixTransformation;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** GPU effects shared by video preview and MP4 rendering. */
@OptIn(markerClass = UnstableApi.class)
public final class TopGlEffects {
    private static final float LOGICAL_WIDTH = 1280f;
    private static final float LOGICAL_HEIGHT = 720f;
    private static final float[] QUAD = {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f};
    private static final String TEXTURE_VERTEX =
            "#version 100\n"
                    + "attribute vec2 aPosition;\n"
                    + "varying highp vec2 vUv;\n"
                    + "void main() {\n"
                    + "  gl_Position = vec4(aPosition, 0.0, 1.0);\n"
                    + "  vUv = (aPosition + 1.0) * 0.5;\n"
                    + "}\n";
    private static final String LUMA =
            "float luma(vec3 color) { return dot(color, vec3(0.2126, 0.7152, 0.0722)); }\n";
    private static final String SIGNAL = LUMA + """
            float signal(vec4 color, int channel) {
              if (channel == 1) return color.r;
              if (channel == 2) return color.g;
              if (channel == 3) return color.b;
              if (channel == 4) return color.a;
              if (channel == 5) return (color.r + color.g + color.b) / 3.0;
              return luma(color.rgb);
            }
            """;
    private static final String HUE = """
            float rgbHue(vec3 rgb, float high, float span) {
              if (span <= 0.0) return 0.0;
              float sector;
              if (high == rgb.r) sector = (rgb.g - rgb.b) / span;
              else if (high == rgb.g) sector = (rgb.b - rgb.r) / span + 2.0;
              else sector = (rgb.r - rgb.g) / span + 4.0;
              return fract(sector / 6.0);
            }
            float falloff(float distance, float softness) {
              if (softness <= 0.0) return distance > 0.0 ? 1.0 : 0.0;
              return smoothstep(0.0, softness, distance);
            }
            """;
    private static final String EXTEND = """
            vec2 extendUv(vec2 p, int mode) {
              if (mode == 1) return fract(p);
              if (mode == 2) return 1.0 - abs(2.0 * fract(p * 0.5) - 1.0);
              return clamp(p, 0.0, 1.0);
            }
            bool outsideUv(vec2 p) {
              return any(lessThan(p, vec2(0.0))) || any(greaterThan(p, vec2(1.0)));
            }
            """;
    private static final String MIX_ALPHA = """
            vec4 mixAlpha(vec4 a, vec4 b, float amount) {
              float aa = a.a * (1.0 - amount);
              float ba = b.a * amount;
              float alpha = aa + ba;
              return vec4((a.rgb * aa + b.rgb * ba) / max(alpha, 0.000001), alpha);
            }
            """;
    private static final String COPY_SHADER = fragment("", "gl_FragColor = source;");
    private static final String FLATTEN_SHADER = fragment("",
            "gl_FragColor = vec4(source.rgb * source.a, 1.0);");
    private static final String CHROMA_SHADER = fragment(
            "uniform vec4 uValues; uniform float uSoftness; uniform ivec2 uMode;\n"
                    + "uniform vec4 uHueSat; uniform vec2 uValueRange;\n" + HUE + """
                    float bandDistance(float value, vec2 bounds) {
                      return max(0.0, max(min(bounds.x, bounds.y) - value,
                                          value - max(bounds.x, bounds.y)));
                    }
                    """,
            """
            float keep;
            if (uMode.x == 1) {
              vec3 rgb = source.rgb;
              float high = max(rgb.r, max(rgb.g, rgb.b));
              float span = high - min(rgb.r, min(rgb.g, rgb.b));
              float hue = fract(rgbHue(rgb, high, span) - uHueSat.x);
              float distance = hue <= uHueSat.y ? 0.0 : min(hue - uHueSat.y, 1.0 - hue);
              float saturation = high == 0.0 ? 0.0 : span / high;
              keep = 1.0 - (1.0 - falloff(distance, uSoftness))
                  * (1.0 - falloff(bandDistance(saturation, uHueSat.zw), uSoftness))
                  * (1.0 - falloff(bandDistance(high, uValueRange), uSoftness));
            } else {
              float distanceToKey = distance(source.rgb, uValues.rgb) * 0.57735027;
              keep = falloff(distanceToKey - uValues.a, uSoftness);
            }
            float alpha = source.a * keep;
            gl_FragColor = uMode.y == 1 ? vec4(vec3(alpha), 1.0) : vec4(source.rgb, alpha);
            """);
    private static final String BLUR_SHADER = fragment(
            "uniform vec2 uRadius; uniform vec2 uPixel; uniform int uKernel; uniform int uExtend;\n" + EXTEND,
            """
            vec4 sum = vec4(0.0);
            float total = 0.0;
            vec2 pixelRadius = uRadius / uPixel;
            float radius = max(1.0, floor(max(pixelRadius.x, pixelRadius.y) + 0.5));
            vec2 direction = uRadius.x > 0.0 ? vec2(uPixel.x, 0.0) : vec2(0.0, uPixel.y);
            bool exactBox = uKernel == 0 && radius <= 4.0;
            for (int i = -4; i <= 4; ++i) {
              float d = float(i) * 0.25;
              if (exactBox && abs(float(i)) > radius) continue;
              float weight = uKernel == 1 ? exp(-2.0 * d * d)
                  : uKernel == 2 ? 1.0 - abs(float(i)) / 5.0 : 1.0;
              float offset = exactBox ? float(i) : sign(d) * floor(abs(d) * radius + 0.5);
              vec2 p = uv + offset * direction;
              vec4 tap = uExtend == 3 && outsideUv(p) ? vec4(0.0)
                  : texture2D(uTexture, extendUv(p, uExtend));
              sum += vec4(tap.rgb * tap.a, tap.a) * weight;
              total += weight;
            }
            gl_FragColor = vec4(sum.rgb / max(sum.a, 0.00001), sum.a / total);
            """);
    private static final String LEVEL_SHADER = fragment(
            "uniform vec4 uValues; uniform vec4 uRange; uniform int uInvert;\n",
            """
            vec3 rgb = uInvert == 1 ? 1.0 - source.rgb : source.rgb;
            vec3 level = clamp((rgb - 0.5) * uValues.y + 0.5 + uValues.x, 0.0, 1.0);
            vec3 leveled = pow(level, vec3(1.0 / uValues.z));
            vec3 mapped = uRange.x == uRange.y ? step(vec3(uRange.y), leveled)
                : (leveled - uRange.x) / (uRange.y - uRange.x);
            vec3 result = mix(vec3(uRange.z), vec3(uRange.w), clamp(mapped, 0.0, 1.0));
            gl_FragColor = vec4(result, clamp(source.a * uValues.w, 0.0, 1.0));
            """);
    private static final String HSV_SHADER = fragment("uniform vec3 uValues; uniform vec3 uRange;\n" + HUE,
            """
            vec3 rgb = source.rgb;
            float high = max(rgb.r, max(rgb.g, rgb.b));
            float span = high - min(rgb.r, min(rgb.g, rgb.b));
            float hue = rgbHue(rgb, high, span);
            float distance = abs(fract(hue - uRange.x + 0.5) - 0.5);
            float amount = 1.0 - falloff(distance - uRange.y, uRange.z);
            hue = fract(hue + uValues.x);
            float saturation = clamp(span / max(high, 0.00001) * uValues.y, 0.0, 1.0);
            float value = clamp(high * uValues.z, 0.0, 1.0);
            vec3 hueColor = clamp(abs(fract(hue + vec3(0.0, 0.6666667, 0.3333333))
                * 6.0 - 3.0) - 1.0, 0.0, 1.0);
            vec3 adjusted = value * mix(vec3(1.0), hueColor, saturation);
            gl_FragColor = vec4(mix(rgb, adjusted, amount), source.a);
            """);
    private static final String INVERT_SHADER = fragment("uniform float uStrength; uniform vec4 uChannels;\n",
            "gl_FragColor = clamp(mix(source, 1.0 - source, uStrength * uChannels), 0.0, 1.0);");
    private static final String EDGE_SHADER = fragment(
            "uniform float uStrength; uniform vec2 uPixel; uniform float uDistance;\n"
                    + "uniform int uSignal; uniform int uOverlay; uniform vec3 uColor;\n" + SIGNAL
                    + """
                    float sampleSignal(vec2 uv) {
                      vec4 pixel = texture2D(uTexture, uv);
                      return signal(pixel, uSignal) * (uSignal == 4 ? 1.0 : pixel.a);
                    }
                    """,
            """
            vec2 offset = uPixel * uDistance;
            float tl = sampleSignal(uv + offset * vec2(-1.0,  1.0));
            float tc = sampleSignal(uv + offset * vec2( 0.0,  1.0));
            float tr = sampleSignal(uv + offset * vec2( 1.0,  1.0));
            float cl = sampleSignal(uv + offset * vec2(-1.0,  0.0));
            float cr = sampleSignal(uv + offset * vec2( 1.0,  0.0));
            float bl = sampleSignal(uv + offset * vec2(-1.0, -1.0));
            float bc = sampleSignal(uv + offset * vec2( 0.0, -1.0));
            float br = sampleSignal(uv + offset * vec2( 1.0, -1.0));
            vec2 gradient = vec2((tr + 2.0 * cr + br) - (tl + 2.0 * cl + bl),
                (tl + 2.0 * tc + tr) - (bl + 2.0 * bc + br));
            float edge = clamp(length(gradient) * uStrength, 0.0, 1.0);
            vec3 result = uOverlay == 1 ? mix(source.rgb, uColor, edge) : uColor * edge;
            gl_FragColor = vec4(result, source.a);
            """);
    private static final String PIXELATE_SHADER = fragment(
            "uniform vec2 uBlock; uniform vec2 uPixel; uniform float uWet;\n" + MIX_ALPHA,
            """
            vec2 resolution = floor(1.0 / uPixel + 0.5);
            vec2 cell = max(vec2(1.0), floor(uBlock * resolution + 0.5));
            vec2 fromTop = floor(vec2(uv.x, 1.0 - uv.y) * resolution);
            vec2 samplePoint = min(resolution - 1.0,
                floor(fromTop / cell) * cell + floor(cell / 2.0)) + 0.5;
            vec2 target = samplePoint / resolution;
            gl_FragColor = mixAlpha(source, texture2D(uTexture, vec2(target.x, 1.0 - target.y)), uWet);
            """);
    private static final String MIRROR_SHADER = fragment(
            "uniform vec2 uAxes; uniform vec2 uPivot; uniform vec2 uRotation;\n"
                    + "uniform vec2 uPixel; uniform int uExtend; uniform int uAdvanced;\n"
                    + EXTEND + MIX_ALPHA + """
                    vec4 mirrorSample(vec2 p) {
                      return texture2D(uTexture, vec2(p.x, 1.0 - p.y));
                    }
                    """,
            """
            vec2 fromTop = vec2(uv.x, 1.0 - uv.y);
            vec2 p = (fromTop - uPivot) / uPixel;
            float sine = uRotation.x;
            float cosine = uRotation.y;
            vec2 r = vec2(cosine * p.x + sine * p.y, -sine * p.x + cosine * p.y)
                * (1.0 - 2.0 * uAxes);
            vec2 mapped = vec2(cosine * r.x - sine * r.y, sine * r.x + cosine * r.y) * uPixel + uPivot;
            if (uExtend == 3 && outsideUv(mapped)) {
              gl_FragColor = vec4(0.0);
            } else {
              vec2 target = extendUv(mapped, uExtend);
              if (uAdvanced == 0) {
                gl_FragColor = mirrorSample(target);
              } else {
                vec2 pixel = target / uPixel - 0.5;
                vec2 corner = (floor(pixel) + 0.5) * uPixel;
                vec2 weight = fract(pixel);
                vec4 top = mixAlpha(mirrorSample(corner), mirrorSample(corner + vec2(uPixel.x, 0.0)), weight.x);
                vec4 bottom = mixAlpha(mirrorSample(corner + vec2(0.0, uPixel.y)), mirrorSample(corner + uPixel), weight.x);
                gl_FragColor = mixAlpha(top, bottom, weight.y);
              }
            }
            """);
    private static final String THRESHOLD_SHADER = fragment(
            "uniform float uCutoff; uniform ivec3 uMode;\n" + SIGNAL,
            """
            float value = signal(source, uMode.x);
            bool keep;
            if (uMode.y == 1) keep = value < uCutoff;
            else if (uMode.y == 2) keep = value > uCutoff;
            else if (uMode.y == 3) keep = value <= uCutoff;
            else keep = value >= uCutoff;
            float matte = keep ? 1.0 : 0.0;
            gl_FragColor = uMode.z == 1 ? vec4(source.rgb, source.a * matte)
                : vec4(vec3(matte), source.a);
            """);

    private TopGlEffects() {}

    public static List<Effect> build(GraphDocument.RenderPlan plan) {
        return build(plan, 0, 0);
    }

    /** Renders the composition directly at an explicit frame size if supplied. */
    public static List<Effect> build(GraphDocument.RenderPlan plan, int outputWidth, int outputHeight) {
        return build(plan, outputWidth, outputHeight, false);
    }

    static List<Effect> buildPreview(GraphDocument.RenderPlan plan, int outputWidth, int outputHeight) {
        return build(plan, outputWidth, outputHeight, true);
    }

    private static List<Effect> build(GraphDocument.RenderPlan plan, int outputWidth, int outputHeight,
                                      boolean contain) {
        return buildSteps(plan.steps(),outputWidth,outputHeight,contain);
    }

    static List<Effect> buildSteps(List<GraphDocument.Step> steps, int outputWidth, int outputHeight,
                                   boolean contain) {
        return buildSteps(steps,outputWidth,outputHeight,contain,.5f,.5f);
    }

    static List<Effect> buildSteps(List<GraphDocument.Step> steps,int outputWidth,int outputHeight,
                                   boolean contain,float cropX,float cropY) {
        boolean autoSize = outputWidth == 0 && outputHeight == 0;
        if (!autoSize && (outputWidth <= 0 || outputHeight <= 0)) {
            throw new IllegalArgumentException("TOP render stage must have a positive size");
        }
        List<Effect> effects = new ArrayList<>();
        effects.add(new FitToStage(outputWidth, outputHeight, contain,cropX,cropY));
        boolean previousTransform = false;
        for (GraphDocument.Step step : steps) {
            int effectCount = effects.size();
            switch (step.type) {
                case TRANSFORM:
                    if (previousTransform) effects.add(new PixelEffect(COPY_SHADER, p -> {}));
                    effects.add(new StageTransform(step));
                    break;
                case BLOB_TRACK:
                    TopEffects.BlobStyle style = TopEffects.BlobStyle.from(step);
                    if (style.hasOutline()) {
                        effects.add((GlEffect) (context, useHdr) -> makeBlobProgram(useHdr, style));
                    }
                    break;
                case BLUR:
                    float radius = step.safeValue(0);
                    float vertical = TopEffects.parameter(step, 1, -1f);
                    if (vertical < 0f) vertical = radius;
                    int kernel = TopEffects.choice(step, 2, 2, 0);
                    int extend = TopEffects.choice(step, 3, 3, 0);
                    if (radius > 0f) effects.add(blurPass(radius / LOGICAL_WIDTH, 0f, kernel, extend));
                    if (vertical > 0f) effects.add(blurPass(0f,
                            Math.min(vertical, 1280f) / LOGICAL_HEIGHT, kernel, extend));
                    break;
                case CHROMA_KEY:
                    effects.add(new PixelEffect(CHROMA_SHADER, p -> {
                        p.setFloatsUniform("uValues", values(step, 4));
                        p.setFloatUniform("uSoftness", step.safeValue(4));
                        p.setIntsUniform("uMode", new int[]{TopEffects.choice(step, 5, 1, 0),
                            TopEffects.choice(step, 12, 1, 0)});
                        float start = unit(TopEffects.parameter(step, 6, 80f) / 360f);
                        float end = unit(TopEffects.parameter(step, 7, 160f) / 360f);
                        p.setFloatsUniform("uHueSat", new float[]{start,
                            end - start + (end < start ? 1f : 0f),
                            unit(TopEffects.parameter(step, 8, .3f)), unit(TopEffects.parameter(step, 9, 1f))});
                        p.setFloatsUniform("uValueRange", range(step, 10));
                    }));
                    break;
                case LEVEL:
                    effects.add(new PixelEffect(LEVEL_SHADER, p -> {
                        p.setFloatsUniform("uValues", values(step, 4));
                        float[] input = range(step, 4), output = range(step, 6);
                        p.setFloatsUniform("uRange", new float[]{input[0], input[1], output[0], output[1]});
                        p.setIntUniform("uInvert", TopEffects.choice(step, 8, 1, 0));
                    }));
                    break;
                case HSV_ADJUST:
                    effects.add(new PixelEffect(HSV_SHADER, p -> {
                        p.setFloatsUniform("uValues", new float[]{step.safeValue(0) / 360f,
                            step.safeValue(1), step.safeValue(2)});
                        p.setFloatsUniform("uRange", new float[]{TopEffects.parameter(step, 3, 120f) % 360f / 360f,
                            unit(TopEffects.parameter(step, 4, 360f) / 360f) * .5f,
                            unit(TopEffects.parameter(step, 5, 0f) / 360f)});
                    }));
                    break;
                case INVERT:
                    effects.add(new PixelEffect(INVERT_SHADER, p -> {
                        p.setFloatUniform("uStrength", step.safeValue(0));
                        p.setFloatsUniform("uChannels", new float[]{TopEffects.choice(step, 1, 1, 1),
                            TopEffects.choice(step, 2, 1, 1), TopEffects.choice(step, 3, 1, 1),
                            TopEffects.choice(step, 4, 1, 0)});
                    }));
                    break;
                case EDGE_DETECT:
                    effects.add(new PixelEffect(EDGE_SHADER, p -> {
                        p.setFloatUniform("uStrength", step.safeValue(0));
                        p.setFloatUniform("uDistance", TopEffects.edgeStep(step));
                        p.setIntUniform("uSignal", TopEffects.choice(step, 1, 4, 0));
                        p.setIntUniform("uOverlay", TopEffects.choice(step, 3, 1, 0));
                        p.setFloatsUniform("uColor", new float[]{unit(TopEffects.parameter(step, 4, 1f)),
                            unit(TopEffects.parameter(step, 5, 1f)), unit(TopEffects.parameter(step, 6, 1f))});
                    }, true));
                    break;
                case PIXELATE:
                    effects.add(new PixelEffect(PIXELATE_SHADER, p -> {
                        float block = step.safeValue(0), blockY = TopEffects.parameter(step, 1, -1f);
                        if (blockY < 0f) blockY = block;
                        p.setFloatsUniform("uBlock", new float[]{block / LOGICAL_WIDTH,
                            Math.max(1f, Math.min(2560f, blockY)) / LOGICAL_HEIGHT});
                        p.setFloatUniform("uWet", unit(TopEffects.parameter(step, 2, 1f)));
                    }, true));
                    break;
                case MIRROR:
                    effects.add(new PixelEffect(MIRROR_SHADER, p -> {
                        p.setFloatsUniform("uAxes", values(step, 2));
                        float pivotX = TopEffects.limitPivot(TopEffects.parameter(step, 2, .5f));
                        float pivotY = TopEffects.limitPivot(TopEffects.parameter(step, 3, .5f));
                        p.setFloatsUniform("uPivot", new float[]{pivotX, pivotY});
                        double angle = Math.toRadians(TopEffects.parameter(step, 4, 0f) % 360f);
                        p.setFloatsUniform("uRotation", new float[]{(float) Math.sin(angle), (float) Math.cos(angle)});
                        p.setIntUniform("uExtend", TopEffects.choice(step, 5, 3, 0));
                        p.setIntUniform("uAdvanced", angle == 0d && pivotX == .5f && pivotY == .5f ? 0 : 1);
                    }, true));
                    break;
                case THRESHOLD:
                    effects.add(new PixelEffect(THRESHOLD_SHADER, p -> {
                        p.setFloatUniform("uCutoff", step.safeValue(0));
                        p.setIntsUniform("uMode", new int[]{TopEffects.choice(step, 1, 5, 0),
                            TopEffects.choice(step, 2, 3, 0), TopEffects.choice(step, 3, 1, 0)});
                    }));
                    break;
                default:
                    throw new IllegalArgumentException("Unexpected render step: " + step.type);
            }
            if (effects.size() != effectCount) previousTransform = step.type == GraphDocument.Type.TRANSFORM;
        }
        // Android's playback surface and the H.264 MP4 track are opaque.
        effects.add(new PixelEffect(FLATTEN_SHADER, p -> {}));
        return Collections.unmodifiableList(effects);
    }

    private static GlEffect blurPass(float x, float y, int kernel, int extend) {
        return new PixelEffect(BLUR_SHADER, p -> {
            p.setFloatsUniform("uRadius", new float[]{x, y});
            p.setIntUniform("uKernel", kernel);
            p.setIntUniform("uExtend", extend);
        }, true);
    }

    private static float unit(float value) { return Math.max(0f, Math.min(1f, value)); }

    private static float[] range(GraphDocument.Step step, int index) {
        return new float[]{unit(TopEffects.parameter(step, index, 0f)),
            unit(TopEffects.parameter(step, index + 1, 1f))};
    }

    private static float[] values(GraphDocument.Step step, int count) {
        float[] result = new float[count];
        for (int i = 0; i < count; i++) {
            result[i] = step.safeValue(i);
        }
        return result;
    }

    private static String fragment(String declarations, String body) {
        return "#version 100\n"
                + "precision highp float;\n"
                + "uniform highp sampler2D uTexture;\n"
                + "varying highp vec2 vUv;\n"
                + declarations
                + "void main() {\n"
                + "  vec2 uv = vUv;\n"
                + "  vec4 source = texture2D(uTexture, uv);\n"
                + body
                + "\n}\n";
    }

    private static GlProgram textureProgram(String source) throws GlUtil.GlException {
        GlProgram program = new GlProgram(TEXTURE_VERTEX, source);
        program.setBufferAttribute("aPosition", QUAD, 2);
        return program;
    }

    private static void drawTexture(GlProgram program, int textureId) throws GlUtil.GlException {
        program.use();
        program.setSamplerTexIdUniform("uTexture", textureId, 0);
        program.bindAttributesAndUniforms();
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GlUtil.checkGlError();
    }

    private static final class FitToStage implements MatrixTransformation {
        private final Matrix matrix = new Matrix();
        private final int outputWidth;
        private final int outputHeight;
        private final boolean contain;

        private final float cropX,cropY;

        FitToStage(int outputWidth, int outputHeight, boolean contain,float cropX,float cropY) {
            this.cropX=cropX;
            this.cropY=cropY;
            this.outputWidth = outputWidth;
            this.outputHeight = outputHeight;
            this.contain = contain;
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            Size size = outputWidth > 0 ? new Size(outputWidth, outputHeight)
                    : VideoExporter.GraphFrame.outputSize(inputWidth, inputHeight);
            int w=size.getWidth(),h=size.getHeight();
            CutFraming box=CutFraming.place(inputWidth,inputHeight,w,h,contain,cropX,cropY);
            matrix.setScale(box.width()/w,box.height()/h);
            matrix.postTranslate(box.glX(w),box.glY(h));
            return size;
        }

        @Override
        public Matrix getMatrix(long presentationTimeUs) {
            return matrix;
        }
    }

    private static final class StageTransform implements MatrixTransformation {
        private final GraphDocument.Step step;
        private final Matrix matrix = new Matrix();

        StageTransform(GraphDocument.Step step) {
            this.step = step;
        }

        @Override
        public Size configure(int width, int height) {
            matrix.setScale(width / 2f, -height / 2f);
            matrix.postTranslate(width / 2f, height / 2f);
            matrix.postConcat(step.matrix(width, height));
            matrix.postScale(2f / width, -2f / height);
            matrix.postTranslate(-1f, 1f);
            return new Size(width, height);
        }

        @Override
        public Matrix getMatrix(long presentationTimeUs) {
            return matrix;
        }
    }

    private interface UniformSetup {
        void apply(GlProgram program);
    }

    private static final class PixelEffect implements GlEffect {
        private final String fragmentShader;
        private final UniformSetup uniformSetup;
        private final boolean usesPixelSize;

        PixelEffect(String fragmentShader, UniformSetup uniformSetup) {
            this(fragmentShader, uniformSetup, false);
        }

        PixelEffect(String fragmentShader, UniformSetup uniformSetup, boolean usesPixelSize) {
            this.fragmentShader = fragmentShader;
            this.uniformSetup = uniformSetup;
            this.usesPixelSize = usesPixelSize;
        }

        @Override
        public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr)
                throws VideoFrameProcessingException {
            try {
                GlProgram program = textureProgram(fragmentShader);
                uniformSetup.apply(program);
                return new PixelProgram(useHdr, program, usesPixelSize);
            } catch (GlUtil.GlException error) {
                throw VideoFrameProcessingException.from(error);
            }
        }
    }

    private static class PixelProgram extends BaseGlShaderProgram {
        protected final GlProgram program;
        private final boolean usesPixelSize;
        protected int width;
        protected int height;

        PixelProgram(boolean useHdr, GlProgram program, boolean usesPixelSize) {
            super(useHdr, 1);
            this.program = program;
            this.usesPixelSize = usesPixelSize;
        }

        @Override
        public Size configure(int width, int height) {
            this.width = width;
            this.height = height;
            if (usesPixelSize) {
                program.setFloatsUniform("uPixel", new float[]{1f / width, 1f / height});
            }
            return new Size(width, height);
        }

        @Override
        public void drawFrame(int inputTextureId, long presentationTimeUs)
                throws VideoFrameProcessingException {
            try {
                long submit=RenderTrace.tick();
                drawTexture(program, inputTextureId);
                RenderTrace.metric("GL.shaderSubmit",submit,-1);
            } catch (GlUtil.GlException error) {
                throw VideoFrameProcessingException.from(error, presentationTimeUs);
            }
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            try {
                program.delete();
            } catch (GlUtil.GlException error) {
                throw VideoFrameProcessingException.from(error);
            } finally {
                super.release();
            }
        }
    }

    private static GlShaderProgram makeBlobProgram(boolean useHdr, TopEffects.BlobStyle style)
            throws VideoFrameProcessingException {
        try {
            return new BlobProgram(useHdr, style);
        } catch (GlUtil.GlException error) {
            throw VideoFrameProcessingException.from(error);
        }
    }

    private static final class BlobProgram extends PixelProgram {
        private static final int MAX_BLOBS = 128;
        private static final int FLOATS_PER_BOX = 7 * 6 * 2;
        private static final String BOX_FRAGMENT = fragment("uniform vec4 uOutlineColor;\n", """
                float remainingAlpha = source.a * (1.0 - uOutlineColor.a);
                float outAlpha = uOutlineColor.a + remainingAlpha;
                vec3 outColor = (uOutlineColor.rgb * uOutlineColor.a + source.rgb * remainingAlpha)
                    / max(outAlpha, 0.00001);
                gl_FragColor = vec4(outColor, outAlpha);
                """);

        private final TopEffects.BlobStyle style;
        private final TopEffects.BlobTracker tracker = new TopEffects.BlobTracker();
        private final GlProgram boxesProgram;
        private final int boxPosition;
        private final int[] originalFramebuffer = new int[1];
        private final FloatBuffer vertices;
        private int sampleWidth;
        private int sampleHeight;
        private int textureId;
        private int framebufferId;
        private ByteBuffer rgba;
        private int[] argb;
        private int vertexCount;

        BlobProgram(boolean useHdr, TopEffects.BlobStyle style) throws GlUtil.GlException {
            super(useHdr, textureProgram(COPY_SHADER), false);
            this.style = style;
            int boxLimit = Math.min(MAX_BLOBS, style.maximumCount);
            vertices = ByteBuffer.allocateDirect(boxLimit * FLOATS_PER_BOX * Float.BYTES)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            boxesProgram = new GlProgram(TEXTURE_VERTEX, BOX_FRAGMENT);
            boxPosition = boxesProgram.getAttributeArrayLocationAndEnable("aPosition");
            boxesProgram.use();
            GLES20.glUniform4f(boxesProgram.getUniformLocation("uOutlineColor"),
                    style.red, style.green, style.blue, style.opacity);
            GLES20.glUniform1i(boxesProgram.getUniformLocation("uTexture"), 0);
        }

        @Override
        public Size configure(int width, int height) {
            tracker.clear();
            vertexCount = 0;
            return super.configure(width, height);
        }

        @Override
        public void drawFrame(int sourceTexture, long presentationTimeUs)
                throws VideoFrameProcessingException {
            try {
                long submit=RenderTrace.tick();
                if (tracker.shouldUpdate(style, presentationTimeUs)) {
                    updateBoxes(sourceTexture, presentationTimeUs);
                }
                drawTexture(program, sourceTexture);
                drawBoxes(sourceTexture);
                RenderTrace.metric("GL.blobTrack",submit,-1);
            } catch (GlUtil.GlException error) {
                throw VideoFrameProcessingException.from(error, presentationTimeUs);
            }
        }

        private void updateBoxes(int sourceTexture, long presentationTimeUs) throws GlUtil.GlException {
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, originalFramebuffer, 0);
            try {
                prepareSample();
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebufferId);
                GLES20.glViewport(0, 0, sampleWidth, sampleHeight);
                drawTexture(program, sourceTexture);
                rgba.clear();
                GLES20.glReadPixels(0, 0, sampleWidth, sampleHeight,
                        GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba);
                GlUtil.checkGlError();
            } finally {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, originalFramebuffer[0]);
                GLES20.glViewport(0, 0, width, height);
            }
            for (int y = 0; y < sampleHeight; y++) {
                int topDown = y * sampleWidth;
                int bottomUp = (sampleHeight - y - 1) * sampleWidth;
                for (int x = 0; x < sampleWidth; x++) {
                    int color = rgba.getInt((bottomUp + x) * 4);
                    argb[topDown + x] = (color >>> 8) | ((color & 0xff) << 24);
                }
            }

            tracker.update(argb, sampleWidth, sampleHeight, style, presentationTimeUs);
            vertices.clear();
            TopEffects.drawBlobGeometry(tracker.boxes(), style, width, height, this::rectangle);
            vertexCount = vertices.position() / 2;
            vertices.flip();
        }

        private void prepareSample() throws GlUtil.GlException {
            int targetWidth = TopEffects.blobSampleDimension(width, height);
            int targetHeight = TopEffects.blobSampleDimension(height, width);
            if (framebufferId != 0 && targetWidth == sampleWidth && targetHeight == sampleHeight) {
                return;
            }
            releaseSample();
            textureId = GlUtil.createTexture(targetWidth, targetHeight, false);
            framebufferId = GlUtil.createFboForTexture(textureId);
            rgba = ByteBuffer.allocateDirect(targetWidth * targetHeight * 4);
            argb = new int[targetWidth * targetHeight];
            sampleWidth = targetWidth;
            sampleHeight = targetHeight;
        }

        private void releaseSample() throws GlUtil.GlException {
            if (framebufferId != 0) {
                GlUtil.deleteFbo(framebufferId);
                framebufferId = 0;
            }
            if (textureId != 0) {
                GlUtil.deleteTexture(textureId);
                textureId = 0;
            }
        }

        private void rectangle(float left, float top, float right, float bottom) {
            if (left >= right || top >= bottom) return;
            float x1 = left * 2f - 1f;
            float x2 = right * 2f - 1f;
            float y1 = 1f - top * 2f;
            float y2 = 1f - bottom * 2f;
            vertices.put(x1).put(y1).put(x1).put(y2).put(x2).put(y1);
            vertices.put(x2).put(y1).put(x1).put(y2).put(x2).put(y2);
        }

        private void drawBoxes(int sourceTexture) throws GlUtil.GlException {
            if (vertexCount == 0) {
                return;
            }
            boxesProgram.use();
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sourceTexture);
            GLES20.glEnableVertexAttribArray(boxPosition);
            GLES20.glVertexAttribPointer(boxPosition, 2, GLES20.GL_FLOAT, false, 0, vertices);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount);
            GlUtil.checkGlError();
        }

        @Override
        public void flush() {
            tracker.clear();
            vertexCount = 0;
            super.flush();
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            try {
                releaseSample();
                boxesProgram.delete();
            } catch (GlUtil.GlException error) {
                throw VideoFrameProcessingException.from(error);
            } finally {
                super.release();
            }
        }
    }

}
