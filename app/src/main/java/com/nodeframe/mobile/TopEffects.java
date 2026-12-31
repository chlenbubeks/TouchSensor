package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Bitmap renderer for previews and still images. Video uses the matching GPU effects. */
public final class TopEffects {
    private static final int STAGE_WIDTH = 1280;
    private static final int STAGE_HEIGHT = 720;
    private static final int BLOB_SAMPLE_EDGE = 192;
    private static final int MAX_BLOBS = 128;
    private static final float INVERSE_SQRT_3 = .577350269f;
    private static final Comparator<Blob> BLOB_SIZE = Comparator.comparingInt(blob -> blob.pixels);
    private static final Comparator<Blob> BLOB_ORDER = BLOB_SIZE.reversed()
            .thenComparingDouble(blob -> blob.top).thenComparingDouble(blob -> blob.left);

    private TopEffects() {
    }

    public static Bitmap render(Bitmap source, GraphDocument.RenderPlan plan, int width, int height) {
        return renderSteps(source, plan.steps(), width, height, null, 0);
    }

    static Bitmap renderStep(Bitmap source, GraphDocument.Step step, int width, int height) {
        return renderSteps(source, Collections.singletonList(step), width, height, null, 0);
    }

    static Bitmap renderGroup(Bitmap source, List<GraphDocument.Step> steps) {
        if (source == null) return null;
        return renderSteps(source, steps, source.getWidth(), source.getHeight(), null, 0, true);
    }

    static Bitmap renderVideoFrame(Bitmap source, GraphDocument.RenderPlan plan, int width, int height,
                                   Map<Integer, BlobTracker> trackers, long timeUs) {
        return renderSteps(source, plan.steps(), width, height, trackers, timeUs);
    }

    private static Bitmap renderSteps(Bitmap source, List<GraphDocument.Step> steps, int width, int height,
                                      Map<Integer, BlobTracker> trackers, long timeUs) {
        return renderSteps(source, steps, width, height, trackers, timeUs, false);
    }

    private static Bitmap renderSteps(Bitmap source, List<GraphDocument.Step> steps, int width, int height,
                                      Map<Integer, BlobTracker> trackers, long timeUs, boolean preserveAlphaRounding) {
        if (source == null) {
            return null;
        }
        Bitmap stage = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (!steps.isEmpty() && steps.get(0).type == GraphDocument.Type.TRANSFORM) {
            paint.setFilterBitmap(transformLinear(steps.get(0)));
        }
        centerFit(source, stage, paint);
        Bitmap alternate = null;
        int[] pixels = null;
        int[] scratch = null;
        boolean pixelsChanged = false;
        for (int index = 0; index < steps.size(); index++) {
            GraphDocument.Step step = steps.get(index);
            long stepAt=RenderTrace.tick();
            switch (step.type) {
                case TRANSFORM:
                    Matrix matrix = step.matrix(width, height);
                    if (matrix.isIdentity()) {
                        break;
                    }
                    if (pixelsChanged) {
                        writePixels(stage, pixels);
                        pixelsChanged = false;
                    }
                    if (alternate == null) {
                        alternate = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    } else {
                        alternate.eraseColor(0);
                    }
                    paint.setFilterBitmap(transformLinear(step));
                    new Canvas(alternate).drawBitmap(stage, matrix, paint);
                    Bitmap previous = stage;
                    stage = alternate;
                    alternate = previous;
                    break;
                case BLOB_TRACK:
                    if (pixelsChanged) {
                        writePixels(stage, pixels);
                        pixelsChanged = false;
                    }
                    BlobTracker tracker = trackers == null ? new BlobTracker()
                            : trackers.computeIfAbsent(index, ignored -> new BlobTracker());
                    drawBlobs(stage, BlobStyle.from(step), tracker, timeUs);
                    break;
                default:
                    if (pixels == null) {
                        pixels = new int[width * height];
                    }
                    if (!pixelsChanged) {
                        stage.getPixels(pixels, 0, width, 0, 0, width, height);
                    }
                    if (step.type == GraphDocument.Type.BLUR || step.type == GraphDocument.Type.EDGE_DETECT) {
                        if (scratch == null) {
                            scratch = new int[pixels.length];
                        }
                    }
                    apply(pixels, scratch, width, height, step);
                    pixelsChanged = true;
                    // A standalone TOP stores premultiplied RGBA between steps. Keep Android's
                    // rounding for translucent pixels while reusing the very same backing store.
                    if (preserveAlphaRounding && index + 1 < steps.size() && !opaque(pixels)) {
                        writePixels(stage, pixels);
                        pixelsChanged = false;
                    }
                    break;
            }
            if(stepAt!=0) RenderTrace.span("step."+step.type.name(),stepAt);
            if(stepAt!=0 && !preserveAlphaRounding)RenderTrace.operator(step.type.name());
        }
        if (pixelsChanged) {
            writePixels(stage, pixels);
        }
        if (alternate != null) {
            alternate.recycle();
        }
        return stage;
    }

    private static boolean transformLinear(GraphDocument.Step step) {
        return step.valueCount() < 9 || step.safeValue(8) >= .5f;
    }

    private static void centerFit(Bitmap source, Bitmap target, Paint paint) {
        Bitmap readable = source;
        if (Build.VERSION.SDK_INT >= 26 && source.getConfig() == Bitmap.Config.HARDWARE) {
            readable = source.copy(Bitmap.Config.ARGB_8888, false);
            if (readable == null) throw new IllegalArgumentException(tr("Could not copy the texture", "Не удалось скопировать текстуру"));
        }
        float width = target.getWidth();
        float height = target.getHeight();
        float scale = Math.min(width / readable.getWidth(), height / readable.getHeight());
        float halfWidth = readable.getWidth() * scale / 2f;
        float halfHeight = readable.getHeight() * scale / 2f;
        RectF bounds = new RectF(width / 2f - halfWidth, height / 2f - halfHeight,
                width / 2f + halfWidth, height / 2f + halfHeight);
        try {
            new Canvas(target).drawBitmap(readable, null, bounds, paint);
        } finally {
            if (readable != source) readable.recycle();
        }
    }

    private static void writePixels(Bitmap stage, int[] pixels) {
        stage.setPixels(pixels, 0, stage.getWidth(), 0, 0, stage.getWidth(), stage.getHeight());
    }

    private static boolean opaque(int[] pixels) {
        for (int color : pixels) if ((color >>> 24) != 255) return false;
        return true;
    }

    static void apply(int[] pixels, int[] scratch, int width, int height, GraphDocument.Step step) {
        switch (step.type) {
            case CHROMA_KEY: chromaKey(pixels, step); break;
            case BLUR:
                float verticalRadius = parameter(step, 1, -1f);
                blur(pixels, scratch, width, height, step.safeValue(0),
                        verticalRadius < 0f ? step.safeValue(0) : Math.min(1280f, verticalRadius),
                        choice(step, 2, 2, 0), choice(step, 3, 3, 0));
                break;
            case LEVEL: level(pixels, step); break;
            case HSV_ADJUST: adjustHsv(pixels, width, height, step); break;
            case INVERT: invert(pixels, step); break;
            case EDGE_DETECT: edgeDetect(pixels, scratch, width, height, step); break;
            case PIXELATE: pixelate(pixels, width, height, step); break;
            case MIRROR: mirror(pixels, scratch, width, height, step); break;
            case THRESHOLD: threshold(pixels, step); break;
            default: throw new AssertionError(step.type);
        }
    }

    static float parameter(GraphDocument.Step step, int index, float fallback) {
        return index < step.valueCount() ? step.safeValue(index) : fallback;
    }

    static int choice(GraphDocument.Step step, int index, int max, int fallback) {
        return Math.max(0, Math.min(max, Math.round(parameter(step, index, fallback))));
    }

    private static void chromaKey(int[] pixels, GraphDocument.Step step) {
        float red = step.safeValue(0), green = step.safeValue(1), blue = step.safeValue(2);
        float tolerance = step.safeValue(3), softness = step.safeValue(4);
        float hueMin = clamp(parameter(step, 6, 80f) / 360f);
        float hueMax = clamp(parameter(step, 7, 160f) / 360f);
        float hueSpan = hueMax - hueMin + (hueMax < hueMin ? 1f : 0f);
        float saturationMin = clamp(parameter(step, 8, .3f));
        float saturationMax = clamp(parameter(step, 9, 1f));
        float valueMin = clamp(parameter(step, 10, .2f));
        float valueMax = clamp(parameter(step, 11, 1f));
        boolean hsv = choice(step, 5, 1, 0) == 1;
        boolean matte = choice(step, 12, 1, 0) == 1;
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            float r = ((color >>> 16) & 255) / 255f;
            float g = ((color >>> 8) & 255) / 255f;
            float b = (color & 255) / 255f;
            float visible;
            if (hsv) {
                float high = Math.max(r, Math.max(g, b));
                float span = high - Math.min(r, Math.min(g, b));
                float fromStart = wrapUnit(hue(r, g, b, high, span) - hueMin);
                float hueDistance = fromStart <= hueSpan ? 0f : Math.min(fromStart - hueSpan, 1f - fromStart);
                float s = high == 0f ? 0f : span / high;
                visible = 1f - (1f - falloff(hueDistance, softness))
                        * (1f - falloff(bandDistance(s, saturationMin, saturationMax), softness))
                        * (1f - falloff(bandDistance(high, valueMin, valueMax), softness));
            } else {
                r -= red;
                g -= green;
                b -= blue;
                float distance = (float) Math.sqrt(r * r + g * g + b * b) * INVERSE_SQRT_3;
                visible = falloff(distance - tolerance, softness);
            }
            int alpha = Math.round((color >>> 24) * visible);
            pixels[i] = matte ? argb(255, alpha, alpha, alpha) : (alpha << 24) | (color & 0x00ffffff);
        }
    }

    private static float falloff(float distance, float softness) {
        if (softness <= 0f) return distance <= 0f ? 0f : 1f;
        float t = clamp(distance / softness);
        return t * t * (3f - 2f * t);
    }

    private static float bandDistance(float value, float first, float second) {
        return Math.max(0f, Math.max(Math.min(first, second) - value, value - Math.max(first, second)));
    }

    private static float hue(float red, float green, float blue, float high, float range) {
        if (range == 0f) return 0f;
        float sector = high == red ? (green - blue) / range
                : high == green ? 2f + (blue - red) / range : 4f + (red - green) / range;
        return wrapUnit(sector / 6f);
    }

    private static float wrapUnit(float value) {
        return (float) (value - Math.floor(value));
    }

    static void blur(int[] pixels, int[] scratch, int width, int height, float radius) {
        blur(pixels, scratch, width, height, radius, radius, 0, 0);
    }

    private static void blur(int[] pixels, int[] scratch, int width, int height, float x, float y,
                             int kernel, int extend) {
        if (x <= 0f && y <= 0f) return;
        float rx = x * width / STAGE_WIDTH;
        float ry = y * height / STAGE_HEIGHT;
        if (rx <= 0f) System.arraycopy(pixels, 0, scratch, 0, pixels.length);
        else axisBlur(pixels, scratch, height, width, width, 1, rx, kernel, extend);
        if (ry <= 0f) System.arraycopy(scratch, 0, pixels, 0, pixels.length);
        else axisBlur(scratch, pixels, width, height, 1, width, ry, kernel, extend);
    }

    private static void axisBlur(int[] input, int[] output, int lines, int length,
                                 int lineStep, int pixelStep, float radius, int kernel, int extend) {
        int pixelRadius = Math.max(1, Math.round(radius));
        // Preserve the exact clamped box kernel. Other extend modes keep their own edge logic.
        if (kernel == 0 && extend == 0 && length > 1 && lines > 1 && pixelRadius <= 32768
                && NativeRaster.canFilter(input.length)
                && NativeRaster.filter(NativeRaster.BOX, input, output,
                        pixelStep == 1 ? length : lines, pixelStep == 1 ? lines : length,
                        null, pixelStep == 1 ? 0 : 1, pixelRadius)) return;
        if (kernel == 0 && pixelRadius <= 4) {
            blurPass(input, output, lines, length, lineStep, pixelStep, pixelRadius, extend);
            return;
        }
        float[] weights = new float[9];
        int[] offsets = new int[9];
        float total = 0f;
        for (int tap = -4; tap <= 4; tap++) {
            float distance = tap * .25f;
            float weight = kernel == 1 ? (float) Math.exp(-2f * distance * distance)
                    : kernel == 2 ? 1f - Math.abs(tap) / 5f : 1f;
            weights[tap + 4] = weight;
            offsets[tap + 4] = Integer.signum(tap) * Math.round(Math.abs(distance) * pixelRadius);
            total += weight;
        }
        if (kernel == 0 && extend != 3 && length <= 16384 && opaque(input)) {
            opaqueBox(input, output, lines, length, lineStep, pixelStep, offsets, extend);
            return;
        }
        if (EngineOptions.effective().mode != EngineOptions.COMPATIBLE && input.length >= 65536
                && NativeRaster.apply(input, output, lines, length, pixelStep != 1 || lineStep == 1 && length > 1,
                        offsets, weights, total, extend)) return;
        for (int line = 0; line < lines; line++) {
            int base = line * lineStep;
            for (int position = 0; position < length; position++) {
                float alpha = 0, red = 0, green = 0, blue = 0;
                for (int tap = 0; tap < offsets.length; tap++) {
                    int index = edgeIndex(position + offsets[tap], length, extend);
                    if (index < 0) continue;
                    int sample = input[base + index * pixelStep];
                    float a = (sample >>> 24) * weights[tap];
                    alpha += a;
                    red += ((sample >>> 16) & 255) * a;
                    green += ((sample >>> 8) & 255) * a;
                    blue += (sample & 255) * a;
                }
                output[base + position * pixelStep] = alpha == 0f ? 0
                        : argb(Math.round(alpha / total), Math.round(red / alpha),
                        Math.round(green / alpha), Math.round(blue / alpha));
            }
        }
    }

    // Same nine rounded sample offsets as the weighted pass. All weights are 1 and
    // alpha is 255, so nearest rounding is exact with integer division by nine.
    private static void opaqueBox(int[] input, int[] output, int lines, int length, int lineStep,
                                  int pixelStep, int[] offsets, int extend) {
        boolean vertical = pixelStep != 1;
        int width = vertical ? lines : length;
        int height = vertical ? length : lines;
        int[] indices = new int[length * 9];
        for (int p = 0; p < length; p++) {
            for (int t = 0; t < 9; t++) {
                indices[p * 9 + t] = edgeIndex(p + offsets[t], length, extend) * pixelStep;
            }
        }
        for (int y = 0, dst = 0; y < height; y++) {
            int base = vertical ? 0 : y * lineStep;
            int index = vertical ? y * 9 : 0;
            for (int x = 0; x < width; x++, dst++) {
                // R and B have eight guard bits between them, more than enough for 9 samples.
                int rb = 0, g = 0;
                for (int t = 0; t < 9; t++) {
                    int color = input[base + indices[index + t]];
                    rb += color & 0x00ff00ff;
                    g += (color >>> 8) & 255;
                }
                output[dst] = 0xff000000 | ((((rb >>> 16) + 4) / 9) << 16)
                        | (((g + 4) / 9) << 8) | (((rb & 0xffff) + 4) / 9);
                if (vertical) base += lineStep;
                else index += 9;
            }
        }
    }

    private static int edgeIndex(int index, int size, int extend) {
        switch (extend) {
            case 1: return Math.floorMod(index, size);
            case 2:
                int period = Math.floorMod(index, size * 2);
                return period < size ? period : size * 2 - 1 - period;
            case 3: return index < 0 || index >= size ? -1 : index;
            default: return Math.max(0, Math.min(size - 1, index));
        }
    }

    private static void blurPass(int[] input, int[] output, int lines, int length,
                                 int lineStep, int pixelStep, int radius, int extend) {
        int span = radius * 2 + 1;
        for (int line = 0; line < lines; line++) {
            int base = line * lineStep;
            int alpha = 0;
            long red = 0;
            long green = 0;
            long blue = 0;
            for (int i = -radius; i <= radius; i++) {
                int color = pixelOrTransparent(input, base, pixelStep, edgeIndex(i, length, extend));
                int a = color >>> 24;
                alpha += a;
                red += ((color >>> 16) & 255) * a;
                green += ((color >>> 8) & 255) * a;
                blue += (color & 255) * a;
            }
            for (int position = 0; position < length; position++) {
                output[base + position * pixelStep] = alpha == 0 ? 0 : argb(
                        (alpha + span / 2) / span, (int) ((red + alpha / 2) / alpha),
                        (int) ((green + alpha / 2) / alpha), (int) ((blue + alpha / 2) / alpha));
                int removed = pixelOrTransparent(input, base, pixelStep,
                        edgeIndex(position - radius, length, extend));
                int added = pixelOrTransparent(input, base, pixelStep,
                        edgeIndex(position + radius + 1, length, extend));
                int removedAlpha = removed >>> 24;
                int addedAlpha = added >>> 24;
                alpha += addedAlpha - removedAlpha;
                red += ((added >>> 16) & 255) * addedAlpha - ((removed >>> 16) & 255) * removedAlpha;
                green += ((added >>> 8) & 255) * addedAlpha - ((removed >>> 8) & 255) * removedAlpha;
                blue += (added & 255) * addedAlpha - (removed & 255) * removedAlpha;
            }
        }
    }

    private static int pixelOrTransparent(int[] image, int base, int stride, int index) {
        return index < 0 ? 0 : image[base + index * stride];
    }

    private static void level(int[] pixels, GraphDocument.Step step) {
        float brightness = step.safeValue(0), contrast = step.safeValue(1);
        float gamma = step.safeValue(2), opacity = step.safeValue(3);
        float inputBlack = clamp(parameter(step, 4, 0f));
        float inputWhite = clamp(parameter(step, 5, 1f));
        float outputBlack = clamp(parameter(step, 6, 0f));
        float outputWhite = clamp(parameter(step, 7, 1f));
        boolean invert = choice(step, 8, 1, 0) == 1;
        if (brightness == 0f && contrast == 1f && gamma == 1f && opacity == 1f && !invert
                && inputBlack == 0f && inputWhite == 1f && outputBlack == 0f && outputWhite == 1f) return;
        int[] curve = new int[256];
        for (int i = 0; i < curve.length; i++) {
            float input = (invert ? 255 - i : i) / 255f;
            float adjusted = (input - .5f) * contrast + .5f + brightness;
            float leveled = (float) Math.pow(clamp(adjusted), 1f / gamma);
            float mapped = inputBlack == inputWhite ? (leveled >= inputWhite ? 1f : 0f)
                    : (leveled - inputBlack) / (inputWhite - inputBlack);
            curve[i] = channel(outputBlack + clamp(mapped) * (outputWhite - outputBlack));
        }
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            pixels[i] = argb(Math.min(255, Math.round((color >>> 24) * opacity)),
                    curve[(color >>> 16) & 255], curve[(color >>> 8) & 255], curve[color & 255]);
        }
    }

    private static void adjustHsv(int[] pixels, int width, int height, GraphDocument.Step step) {
        float shift = step.safeValue(0), saturation = step.safeValue(1), value = step.safeValue(2);
        if (shift == 0f && saturation == 1f && value == 1f) return;
        float center = wrapUnit(parameter(step, 3, 120f) / 360f);
        float halfWidth = clamp(parameter(step, 4, 360f) / 360f) * .5f;
        float softness = clamp(parameter(step, 5, 0f) / 360f);
        if (NativeRaster.filter(NativeRaster.HSV, pixels, pixels, width, height, null,
                shift, saturation, value, center, halfWidth, softness)) return;
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            int alpha = color >>> 24;
            if (alpha == 0) continue;
            float r = ((color >>> 16) & 255) / 255f;
            float g = ((color >>> 8) & 255) / 255f;
            float b = (color & 255) / 255f;
            float maximum = Math.max(r, Math.max(g, b));
            float range = maximum - Math.min(r, Math.min(g, b));
            float hue = hue(r, g, b, maximum, range);
            float distance = Math.abs(wrapUnit(hue - center + .5f) - .5f);
            float amount = 1f - falloff(distance - halfWidth, softness);
            if (amount == 0f) continue;
            float sector = wrapUnit(hue + shift / 360f) * 6f;
            float bright = clamp(maximum * value);
            float chroma = maximum == 0f ? 0f : bright * clamp(range / maximum * saturation);
            float m = bright - chroma;
            int changed = argb(alpha, channel(m + hueChannel(sector, chroma)),
                    channel(m + hueChannel((sector + 4f) % 6f, chroma)),
                    channel(m + hueChannel((sector + 2f) % 6f, chroma)));
            pixels[i] = blendPixel(color, changed, amount);
        }
    }

    private static float hueChannel(float sector, float chroma) {
        return chroma * clamp(Math.abs(sector - 3f) - 1f);
    }

    private static void invert(int[] pixels, GraphDocument.Step step) {
        float strength = step.safeValue(0);
        boolean red = choice(step, 1, 1, 1) == 1, green = choice(step, 2, 1, 1) == 1;
        boolean blue = choice(step, 3, 1, 1) == 1, alpha = choice(step, 4, 1, 0) == 1;
        if (strength == 0f) return;
        if (strength == 1f) {
            int mask = (red ? 0xff0000 : 0) | (green ? 0xff00 : 0) | (blue ? 255 : 0)
                    | (alpha ? 0xff000000 : 0);
            for (int i = 0; i < pixels.length; i++) pixels[i] ^= mask;
            return;
        }
        int[] curve = new int[256];
        for (int i = 0; i < curve.length; i++) {
            curve[i] = Math.max(0, Math.min(255, Math.round(i + (255 - 2 * i) * strength)));
        }
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            int a = color >>> 24, r = (color >>> 16) & 255, g = (color >>> 8) & 255, b = color & 255;
            pixels[i] = argb(alpha ? curve[a] : a, red ? curve[r] : r,
                    green ? curve[g] : g, blue ? curve[b] : b);
        }
    }

    static int edgeStep(GraphDocument.Step step) {
        return Math.max(1, Math.min(128, Math.round(parameter(step, 2, 1f))));
    }

    private static void edgeDetect(int[] pixels, int[] scratch, int width, int height, GraphDocument.Step step) {
        float strength = step.safeValue(0);
        int sampleChannel = choice(step, 1, 4, 0);
        int distance = edgeStep(step);
        boolean overlay = choice(step, 3, 1, 0) == 1;
        float red = clamp(parameter(step, 4, 1f)), green = clamp(parameter(step, 5, 1f));
        float blue = clamp(parameter(step, 6, 1f));
        if (!overlay && NativeRaster.filter(NativeRaster.EDGE, pixels, scratch, width, height, null,
                strength, sampleChannel, distance, red, green, blue)) {
            System.arraycopy(scratch, 0, pixels, 0, pixels.length);
            return;
        }
        for (int y = 0; y < height; y++) {
            int above = Math.max(0, y - distance) * width;
            int row = y * width;
            int below = Math.min(height - 1, y + distance) * width;
            for (int x = 0; x < width; x++) {
                int left = Math.max(0, x - distance);
                int right = Math.min(width - 1, x + distance);
                float nw = edgeSignal(pixels[above + left], sampleChannel);
                float ne = edgeSignal(pixels[above + right], sampleChannel);
                float sw = edgeSignal(pixels[below + left], sampleChannel);
                float se = edgeSignal(pixels[below + right], sampleChannel);
                float dx = ne + 2f * edgeSignal(pixels[row + right], sampleChannel) + se
                        - nw - 2f * edgeSignal(pixels[row + left], sampleChannel) - sw;
                float dy = sw + 2f * edgeSignal(pixels[below + x], sampleChannel) + se
                        - nw - 2f * edgeSignal(pixels[above + x], sampleChannel) - ne;
                float edge = clamp((float) Math.sqrt(dx * dx + dy * dy) * strength);
                int source = pixels[row + x];
                int a = source >>> 24;
                scratch[row + x] = overlay
                        ? blendPixel(source, argb(a, channel(red), channel(green), channel(blue)), edge)
                        : argb(a, channel(red * edge), channel(green * edge), channel(blue * edge));
            }
        }
        System.arraycopy(scratch, 0, pixels, 0, pixels.length);
    }

    private static float edgeSignal(int color, int channel) {
        return selectedChannel(color, channel) * (channel == 4 ? 1f : (color >>> 24) / 255f);
    }

    private static void pixelate(int[] pixels, int width, int height, GraphDocument.Step step) {
        float sizeX = step.safeValue(0), vertical = parameter(step, 1, -1f);
        float sizeY = vertical < 0f ? sizeX : Math.max(1f, Math.min(2560f, vertical));
        float wet = clamp(parameter(step, 2, 1f));
        if (wet == 0f) return;
        int cellWidth = Math.max(1, Math.round(sizeX * width / STAGE_WIDTH));
        int cellHeight = Math.max(1, Math.round(sizeY * height / STAGE_HEIGHT));
        for (int top = 0; top < height; top += cellHeight) {
            int bottom = Math.min(height, top + cellHeight);
            int sampleY = Math.min(bottom - 1, top + cellHeight / 2);
            for (int left = 0; left < width; left += cellWidth) {
                int right = Math.min(width, left + cellWidth);
                int sampleX = Math.min(right - 1, left + cellWidth / 2);
                int color = pixels[sampleY * width + sampleX];
                for (int y = top; y < bottom; y++) {
                    int start = y * width + left, end = y * width + right;
                    if (wet == 1f) Arrays.fill(pixels, start, end, color);
                    else for (int i = start; i < end; i++) pixels[i] = blendPixel(pixels[i], color, wet);
                }
            }
        }
    }

    private static void mirror(int[] pixels, int[] scratch, int width, int height, GraphDocument.Step step) {
        boolean horizontal = step.safeValue(0) >= .5f, vertical = step.safeValue(1) >= .5f;
        if (!horizontal && !vertical) return;
        float pivotX = limitPivot(parameter(step, 2, .5f));
        float pivotY = limitPivot(parameter(step, 3, .5f));
        float angle = parameter(step, 4, 0f) % 360f;
        if (pivotX == .5f && pivotY == .5f && angle == 0f) {
            flipPixels(pixels, width, height, horizontal, vertical);
            return;
        }
        if (scratch == null) scratch = new int[pixels.length];
        int extend = choice(step, 5, 3, 0);
        float sine = (float) Math.sin(Math.toRadians(angle));
        float cosine = (float) Math.cos(Math.toRadians(angle));
        for (int y = 0; y < height; y++) {
            float dy = y + .5f - pivotY * height;
            for (int x = 0; x < width; x++) {
                float dx = x + .5f - pivotX * width;
                float rx = (cosine * dx + sine * dy) * (horizontal ? -1f : 1f);
                float ry = (-sine * dx + cosine * dy) * (vertical ? -1f : 1f);
                float u = (cosine * rx - sine * ry) / width + pivotX;
                float v = (sine * rx + cosine * ry) / height + pivotY;
                scratch[y * width + x] = sampleMirror(pixels, width, height, u, v, extend);
            }
        }
        System.arraycopy(scratch, 0, pixels, 0, pixels.length);
    }

    static float limitPivot(float value) {
        return Math.max(-32f, Math.min(32f, value));
    }

    private static int sampleMirror(int[] pixels, int width, int height, float u, float v, int extend) {
        if (extend == 3 && (u < 0f || u > 1f || v < 0f || v > 1f)) return 0;
        if (extend == 1) {
            u = wrapUnit(u);
            v = wrapUnit(v);
        } else if (extend == 2) {
            u = 1f - Math.abs(2f * wrapUnit(u * .5f) - 1f);
            v = 1f - Math.abs(2f * wrapUnit(v * .5f) - 1f);
        }
        float x = clamp(u) * width - .5f, y = clamp(v) * height - .5f;
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        int x0 = edgeIndex(left, width, 0), x1 = edgeIndex(left + 1, width, 0);
        int y0 = edgeIndex(top, height, 0) * width, y1 = edgeIndex(top + 1, height, 0) * width;
        return blendPixel(blendPixel(pixels[y0 + x0], pixels[y0 + x1], x - left),
                blendPixel(pixels[y1 + x0], pixels[y1 + x1], x - left), y - top);
    }

    private static void flipPixels(int[] pixels, int width, int height, boolean horizontal, boolean vertical) {
        if (horizontal) {
            for (int y = 0; y < height; y++) {
                int row = y * width;
                for (int x = 0; x < width / 2; x++) exchange(pixels, row + x, row + width - 1 - x);
            }
        }
        if (vertical) {
            for (int y = 0; y < height / 2; y++) {
                int top = y * width, bottom = (height - 1 - y) * width;
                for (int x = 0; x < width; x++) exchange(pixels, top + x, bottom + x);
            }
        }
    }

    private static void exchange(int[] pixels, int first, int second) {
        int color = pixels[first];
        pixels[first] = pixels[second];
        pixels[second] = color;
    }

    private static void threshold(int[] pixels, GraphDocument.Step step) {
        float cutoff = step.safeValue(0);
        int channel = choice(step, 1, 5, 0), comparator = choice(step, 2, 3, 0);
        boolean useAlpha = choice(step, 3, 1, 0) == 1;
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            float value = selectedChannel(color, channel);
            boolean selected;
            switch (comparator) {
                case 1: selected = value < cutoff; break;
                case 2: selected = value > cutoff; break;
                case 3: selected = value <= cutoff; break;
                default: selected = value >= cutoff; break;
            }
            int grey = selected ? 255 : 0, alpha = color >>> 24;
            pixels[i] = useAlpha ? (selected ? color : color & 0xffffff) : argb(alpha, grey, grey, grey);
        }
    }

    private static float selectedChannel(int color, int index) {
        switch (index) {
            case 1: return ((color >>> 16) & 255) / 255f;
            case 2: return ((color >>> 8) & 255) / 255f;
            case 3: return (color & 255) / 255f;
            case 4: return (color >>> 24) / 255f;
            case 5: return (((color >>> 16) & 255) + ((color >>> 8) & 255) + (color & 255)) / 765f;
            default: return luminance(color);
        }
    }

    private static int blendPixel(int first, int second, float amount) {
        if (amount <= 0f || first == second) return first;
        if (amount >= 1f) return second;
        float a = (first >>> 24) * (1f - amount), b = (second >>> 24) * amount;
        float alpha = a + b;
        if (alpha == 0f) return 0;
        int result = Math.round(alpha) << 24;
        for (int shift = 0; shift < 24; shift += 8) {
            float color = ((first >>> shift) & 255) * a + ((second >>> shift) & 255) * b;
            result |= Math.round(color / alpha) << shift;
        }
        return result;
    }

    static Bitmap renderBlobTrack(Bitmap source, GraphDocument.Step step, int width, int height,
                                  BlobTracker tracker, long timeUs) {
        if (source == null) {
            return null;
        }
        Bitmap stage = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        centerFit(source, stage, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        drawBlobs(stage, BlobStyle.from(step), tracker, timeUs);
        return stage;
    }

    private static void drawBlobs(Bitmap stage, BlobStyle style, BlobTracker tracker, long timeUs) {
        if (!style.hasOutline()) {
            return;
        }
        int width = stage.getWidth();
        int height = stage.getHeight();
        if (tracker.shouldUpdate(style, timeUs)) {
            int sampleWidth = blobSampleDimension(width, height);
            int sampleHeight = blobSampleDimension(height, width);
            Bitmap sample = Bitmap.createScaledBitmap(stage, sampleWidth, sampleHeight, true);
            int[] pixels = new int[sampleWidth * sampleHeight];
            sample.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight);
            if (sample != stage) {
                sample.recycle();
            }
            tracker.update(pixels, sampleWidth, sampleHeight, style, timeUs);
        }
        Canvas canvas = new Canvas(stage);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(argb(channel(style.opacity), channel(style.red), channel(style.green), channel(style.blue)));
        drawBlobGeometry(tracker.boxes(), style, width, height, (left, top, right, bottom) ->
                canvas.drawRect(left * width, top * height, right * width, bottom * height, paint));
    }

    static int blobSampleDimension(int dimension, int otherDimension) {
        float scale = Math.min(1f, BLOB_SAMPLE_EDGE / (float) Math.max(dimension, otherDimension));
        return Math.max(1, Math.round(dimension * scale));
    }

    interface BlobRectangle {
        void draw(float left, float top, float right, float bottom);
    }

    static void drawBlobGeometry(List<Blob> boxes, BlobStyle style, int width, int height,
                                 BlobRectangle draw) {
        float outlineX = Math.max(1.25f / width, style.thicknessPx / STAGE_WIDTH);
        float outlineY = Math.max(1.25f / height, style.thicknessPx / STAGE_HEIGHT);
        for (Blob box : boxes) {
            float dx = Math.min(outlineX, (box.right - box.left) / 2f);
            float dy = Math.min(outlineY, (box.bottom - box.top) / 2f);
            if (style.visualization != 1) {
                draw.draw(box.left, box.top, box.right, box.top + dy);
                draw.draw(box.left, box.bottom - dy, box.right, box.bottom);
                draw.draw(box.left, box.top + dy, box.left + dx, box.bottom - dy);
                draw.draw(box.right - dx, box.top + dy, box.right, box.bottom - dy);
            }
            if (style.visualization != 0) {
                float x = (box.left + box.right) / 2f, y = (box.top + box.bottom) / 2f;
                float marginX = style.visualization == 2 ? dx : 0f;
                float marginY = style.visualization == 2 ? dy : 0f;
                float armX = Math.min((box.right - box.left) / 2f - marginX, dx * 2.5f);
                float armY = Math.min((box.bottom - box.top) / 2f - marginY, dy * 2.5f);
                float halfX = Math.min(dx / 2f, armX), halfY = Math.min(dy / 2f, armY);
                draw.draw(x - armX, y - halfY, x + armX, y + halfY);
                draw.draw(x - halfX, y - armY, x + halfX, y - halfY);
                draw.draw(x - halfX, y + halfY, x + halfX, y + armY);
            }
        }
    }

    public static final class BlobStyle {
        private final GraphDocument.Step step;
        public final float threshold;
        public final float minimumArea;
        public final float thicknessPx;
        public final float mergeGapPx;
        public final float matchDistancePx;
        public final float red;
        public final float green;
        public final float blue;
        public final float paddingPx;
        public final float smoothing;
        public final int monoSource;
        public final float maximumArea;
        public final boolean deleteNearby;
        public final int maximumCount;
        public final long intervalUs;
        public final float opacity;
        public final boolean dark;
        private final int visualization;

        private BlobStyle(GraphDocument.Step step) {
            this.step = step;
            threshold = step.safeValue(0);
            minimumArea = step.safeValue(1);
            thicknessPx = step.safeValue(2);
            mergeGapPx = step.safeValue(3);
            matchDistancePx = step.safeValue(4);
            red = step.safeValue(5);
            green = step.safeValue(6);
            blue = step.safeValue(7);
            paddingPx = step.safeValue(8);
            smoothing = step.safeValue(9);
            monoSource = Math.max(0, Math.min(6, Math.round(step.safeValue(10))));
            maximumArea = clamp(step.safeValue(11));
            deleteNearby = step.safeValue(12) >= .5f;
            maximumCount = Math.max(0, Math.min(MAX_BLOBS, Math.round(step.safeValue(13))));
            intervalUs = Math.round(Math.max(0f, Math.min(60_000f, step.safeValue(14))) * 1000d);
            opacity = clamp(step.safeValue(15));
            dark = choice(step, 16, 1, 0) == 1;
            visualization = choice(step, 17, 2, 0);
        }

        public static BlobStyle from(GraphDocument.Step step) {
            return new BlobStyle(step);
        }

        boolean hasOutline() {
            return thicknessPx > 0f && opacity > 0f && maximumCount > 0;
        }
    }

    /** Own a tracker per node and rendering session so different outputs never share time. */
    static final class BlobTracker {
        private List<Blob> tracked = Collections.emptyList();
        private List<Blob> padded = Collections.emptyList();
        private GraphDocument.Step previousStep;
        private long lastUpdate = Long.MIN_VALUE;

        boolean shouldUpdate(BlobStyle style, long timeUs) {
            return resetRequired(style, timeUs) || lastUpdate == Long.MIN_VALUE
                    || timeUs - lastUpdate >= style.intervalUs;
        }

        List<Blob> boxes() {
            return padded;
        }

        void clear() {
            tracked = Collections.emptyList();
            padded = Collections.emptyList();
            previousStep = null;
            lastUpdate = Long.MIN_VALUE;
        }

        void update(int[] pixels, int width, int height, BlobStyle style, long timeUs) {
            if (resetRequired(style, timeUs)) {
                clear();
            }
            List<Blob> detected = findBlobs(pixels, width, height, style.threshold,
                    style.minimumArea, style.maximumArea, style.monoSource, style.dark);
            List<Blob> candidates = style.deleteNearby ? suppressNearby(detected, style.mergeGapPx)
                    : mergeAndPadBlobs(detected, style.mergeGapPx, 0f);
            boolean[] used = new boolean[tracked.size()];
            int expectedCount = Math.min(style.maximumCount, candidates.size());
            List<Blob> current = new ArrayList<>(expectedCount);
            List<Blob> outlines = new ArrayList<>(expectedCount);
            for (Blob blob : candidates) {
                if (current.size() == style.maximumCount) {
                    break;
                }
                if (blob.pixels / (float) (width * height) > style.maximumArea) {
                    continue;
                }
                int match = nearestTrack(blob, used, style.matchDistancePx);
                if (match >= 0) {
                    used[match] = true;
                    Blob old = tracked.get(match);
                    float weight = style.smoothing;
                    float keep = 1f - weight;
                    blob = new Blob(old.left * keep + blob.left * weight,
                            old.top * keep + blob.top * weight,
                            old.right * keep + blob.right * weight,
                            old.bottom * keep + blob.bottom * weight, blob.pixels);
                }
                current.add(blob);
                outlines.add(padBlob(blob, style.paddingPx));
            }
            tracked = current;
            padded = outlines;
            previousStep = style.step;
            lastUpdate = timeUs;
        }

        private boolean resetRequired(BlobStyle style, long timeUs) {
            return !style.step.equals(previousStep) || timeUs < lastUpdate;
        }

        private int nearestTrack(Blob box, boolean[] used, float maxDistance) {
            int match = -1;
            float bestDistance = maxDistance * maxDistance;
            for (int i = 0; i < tracked.size(); i++) {
                if (used[i]) {
                    continue;
                }
                Blob old = tracked.get(i);
                float dx = (box.left + box.right - old.left - old.right) * STAGE_WIDTH / 2f;
                float dy = (box.top + box.bottom - old.top - old.bottom) * STAGE_HEIGHT / 2f;
                float distance = dx * dx + dy * dy;
                if (distance < bestDistance) {
                    match = i;
                    bestDistance = distance;
                }
            }
            return match;
        }
    }

    public static final class Blob {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        private final int pixels;

        public Blob(float left, float top, float right, float bottom) {
            this(left, top, right, bottom, 0);
        }

        private Blob(float left, float top, float right, float bottom, int pixels) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.pixels = pixels;
        }
    }

    /** Finds bright, four-connected regions. Coordinates have a top-left origin. */
    public static List<Blob> findBlobs(int[] argb, int width, int height, float threshold, float minimumArea) {
        return findBlobs(argb, width, height, threshold, minimumArea, 1f, 0, false);
    }

    private static List<Blob> findBlobs(int[] argb, int width, int height, float threshold,
                                        float minimumArea, float maximumArea, int monoSource, boolean dark) {
        int area = Math.multiplyExact(width, height);
        if (width <= 0 || height <= 0 || argb.length < area) {
            throw new IllegalArgumentException(tr("Invalid blob image dimensions", "Некорректные размеры изображения для Blob Track"));
        }
        if ((dark ? threshold < 0f : threshold > 1f) || minimumArea > maximumArea) {
            return Collections.emptyList();
        }
        int minPixels = Math.max(1, (int) Math.ceil(minimumArea * area));
        int maxPixels = (int) Math.floor(maximumArea * area);
        boolean[] matches = new boolean[area];
        for (int i = 0; i < area; i++) {
            int pixel = argb[i];
            float value = blobSignal(pixel, monoSource);
            matches[i] = (pixel >>> 24) > 0 && (dark ? value <= threshold : value >= threshold);
        }
        int[] queue = new int[area];
        PriorityQueue<Blob> largest = new PriorityQueue<>(MAX_BLOBS, BLOB_SIZE);
        for (int i = 0; i < area; i++) {
            if (!matches[i]) {
                continue;
            }
            int left = width;
            int right = 0;
            int top = height;
            int bottom = 0;
            int tail = enqueue(matches, queue, 0, i);
            for (int head = 0; head < tail; head++) {
                int current = queue[head];
                int x = current % width;
                int y = current / width;
                left = Math.min(left, x);
                right = Math.max(right, x + 1);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y + 1);
                if (x > 0) {
                    tail = enqueue(matches, queue, tail, current - 1);
                }
                if (x + 1 < width) {
                    tail = enqueue(matches, queue, tail, current + 1);
                }
                if (y > 0) {
                    tail = enqueue(matches, queue, tail, current - width);
                }
                if (y + 1 < height) {
                    tail = enqueue(matches, queue, tail, current + width);
                }
            }
            if (tail < minPixels || tail > maxPixels) {
                continue;
            }
            if (largest.size() == MAX_BLOBS) {
                if (tail <= largest.peek().pixels) {
                    continue;
                }
                largest.remove();
            }
            largest.add(new Blob(left / (float) width, top / (float) height,
                    right / (float) width, bottom / (float) height, tail));
        }
        List<Blob> result = new ArrayList<>(largest);
        result.sort(BLOB_ORDER);
        return result;
    }

    /** Merges nearby boxes before padding them, using distance in the 1280 by 720 frame space. */
    public static List<Blob> mergeAndPadBlobs(List<Blob> blobs, float mergeGapPx, float paddingPx) {
        List<Blob> merged = blobs;
        if (mergeGapPx > 0f && blobs.size() > 1) {
            int count = blobs.size();
            int[] parents = new int[count];
            for (int i = 0; i < count; i++) {
                parents[i] = i;
            }
            float maxGapSquared = mergeGapPx * mergeGapPx;
            for (int i = 0; i < count; i++) {
                Blob first = blobs.get(i);
                for (int j = i + 1; j < count; j++) {
                    Blob second = blobs.get(j);
                    if (withinGap(first, second, maxGapSquared)) {
                        parents[componentOf(parents, j)] = componentOf(parents, i);
                    }
                }
            }
            Blob[] groups = new Blob[count];
            for (int i = 0; i < count; i++) {
                int group = componentOf(parents, i);
                Blob box = blobs.get(i);
                Blob previous = groups[group];
                groups[group] = previous == null ? box : new Blob(
                        Math.min(previous.left, box.left), Math.min(previous.top, box.top),
                        Math.max(previous.right, box.right), Math.max(previous.bottom, box.bottom),
                        previous.pixels + box.pixels);
            }
            merged = new ArrayList<>();
            for (Blob box : groups) {
                if (box != null) {
                    merged.add(box);
                }
            }
            merged.sort(BLOB_ORDER);
        }
        if (paddingPx <= 0f || merged.isEmpty()) {
            return merged;
        }
        List<Blob> padded = new ArrayList<>(merged.size());
        for (Blob box : merged) {
            padded.add(padBlob(box, paddingPx));
        }
        return padded;
    }

    private static List<Blob> suppressNearby(List<Blob> largestFirst, float gapPx) {
        if (largestFirst.size() < 2) {
            return largestFirst;
        }
        List<Blob> retained = new ArrayList<>();
        float maxGapSquared = gapPx * gapPx;
        for (Blob candidate : largestFirst) {
            boolean nearby = false;
            for (Blob existing : retained) {
                if (withinGap(candidate, existing, maxGapSquared)) {
                    nearby = true;
                    break;
                }
            }
            if (!nearby) {
                retained.add(candidate);
            }
        }
        return retained;
    }

    private static boolean withinGap(Blob first, Blob second, float maxGapSquared) {
        float dx = Math.max(0f, Math.max(first.left - second.right, second.left - first.right)) * STAGE_WIDTH;
        float dy = Math.max(0f, Math.max(first.top - second.bottom, second.top - first.bottom)) * STAGE_HEIGHT;
        return dx * dx + dy * dy <= maxGapSquared;
    }

    public static Blob padBlob(Blob box, float paddingPx) {
        if (paddingPx <= 0f) {
            return box;
        }
        float dx = paddingPx / STAGE_WIDTH;
        float dy = paddingPx / STAGE_HEIGHT;
        return new Blob(clamp(box.left - dx), clamp(box.top - dy),
                clamp(box.right + dx), clamp(box.bottom + dy), box.pixels);
    }

    private static int componentOf(int[] parents, int index) {
        while (parents[index] != index) {
            parents[index] = parents[parents[index]];
            index = parents[index];
        }
        return index;
    }

    private static int enqueue(boolean[] bright, int[] queue, int tail, int index) {
        if (bright[index]) {
            bright[index] = false;
            queue[tail++] = index;
        }
        return tail;
    }

    private static float blobSignal(int color, int monoSource) {
        float alpha = (color >>> 24) / 255f;
        switch (monoSource) {
            case 1: return ((color >>> 16) & 255) / 255f * alpha;
            case 2: return ((color >>> 8) & 255) / 255f * alpha;
            case 3: return (color & 255) / 255f * alpha;
            case 4: return alpha;
            case 5:
                int max = Math.max((color >>> 16) & 255, Math.max((color >>> 8) & 255, color & 255));
                return max / 255f * alpha;
            case 6:
                int total = ((color >>> 16) & 255) + ((color >>> 8) & 255) + (color & 255);
                return (total / 255f * alpha + alpha) / 4f;
            default: return visibleLuminance(color);
        }
    }

    private static float visibleLuminance(int color) {
        return luminance(color) * (color >>> 24) / 255f;
    }

    private static float luminance(int color) {
        return (.2126f * ((color >>> 16) & 255) + .7152f * ((color >>> 8) & 255)
                + .0722f * (color & 255)) / 255f;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static int channel(float value) {
        return Math.round(clamp(value) * 255f);
    }

    private static int argb(int alpha, int red, int green, int blue) {
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }
}
