package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Software evaluation of TOP nodes that can have multiple inputs or generate textures. */
final class TopRaster {
    private static final int FILTER = Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG;
    private static final int MAX_WORK_EDGE = 480;
    private static final int HISTORY_PIXELS = 3_000_000;
    private static final int CLAMP = 0;
    private static final int REPEAT = 1;
    private static final int TRANSPARENT = 2;
    private static final int MIRROR = 3;
    private static final float INV_BYTE = 1f / 255f;

    private TopRaster() { }

    static Bitmap apply(TopProgram.Session session, TopProgram.Operation op, Bitmap[] sources,
                        int width, int height, long ms) throws IOException {
        GraphDocument.Step step = op.step;
        Bitmap primary = first(sources);
        if (primary != null && step.type != GraphDocument.Type.RESOLUTION && step.type != GraphDocument.Type.FIT
                && step.type != GraphDocument.Type.TOP_LAYOUT && step.type != GraphDocument.Type.TOP_CUBE_MAP
                && step.type != GraphDocument.Type.TOP_PROJECTION) {
            width = primary.getWidth();
            height = primary.getHeight();
        }
        switch (step.type) {
            case OUTPUT: case SCREEN_OUT: case NULL: case SELECT:
            case TOP_MOVIE_FILE_OUT: case TOP_VIDEO_STREAM_OUT:
                return primary;
            case COMPOSITE:
                return composite(sources, step);
            case SWITCH:
                return switchInput(sources, step);
            case CACHE:
                return cache(session, op, sources, width, height, ms);
            case FEEDBACK:
                return feedback(session, op, sources, width, height, ms);
            case TIME_MACHINE:
                return timeMachine(session, op, sources, width, height, ms);
            case DISPLACE:
                return displace(sources, step, width, height);
            case NOISE:
                return noise(step, width, height, ms);
            case RAMP:
                return ramp(step, width, height);
            case CONSTANT:
                return constant(step, width, height);
            case CIRCLE: case RECTANGLE:
                return shape(step, width, height);
            case CHECKERBOARD:
                return TopPatternNodes.checkerboard(step, width, height);
            case GRID:
                return TopPatternNodes.grid(step, width, height);
            case TEXT:
                return text(op, width, height);
            case CROP:
                return crop(primary, step, width, height);
            case FIT:
                return fitOperation(primary, step, width, height);
            case FLIP:
                return flip(primary, step, width, height);
            case RESOLUTION:
                return resolution(primary, step, width, height);
            case TILE:
                return tile(primary, step, width, height);
            case CORNER_PIN:
                return cornerPin(primary, step, width, height);
            case LENS_DISTORT:
                return lensDistort(primary, step, width, height);
            case KALEIDOSCOPE:
                return TopPatternNodes.kaleidoscope(primary, step);
            case SHARPEN:
                return TopPatternNodes.sharpen(primary, step);
            case BLOOM:
                return bloom(primary, step, width, height);
            case LUMA_BLUR:
                return lumaBlur(sources, step, width, height);
            case CHANNEL_SHUFFLE:
                return TopColorNodes.shuffle(primary, input(sources, 1), step, width, height);
            case POSTERIZE:
                return TopColorNodes.posterize(primary, step);
            case ALPHA_LEVELS:
                return TopColorNodes.alphaLevels(primary, step);
            case MONOCHROME:
                return monochrome(primary, step, width, height);
            case RGB_KEY:
                return rgbKey(primary, step, width, height);
            case MATTE:
                return matte(sources, step, width, height);
            case LOOKUP:
                return lookup(sources, step, width, height);
            case OPTICAL_FLOW:
                return opticalFlow(session, op, sources, width, height, ms);
            case SLOPE:
                return slope(primary, step, width, height);
            case TOP_ADD: case TOP_DIFFERENCE: case TOP_MULTIPLY: case TOP_OVER: case TOP_SCREEN:
            case TOP_SUBTRACT: case TOP_LAYER_MIX: case TOP_LAYOUT: case TOP_REMAP:
                return TopSpatialOperators.apply(step, sources, width, height);
            case TOP_REGION: case TOP_BALANCE: case TOP_CLEANUP: case TOP_HUE_RANGE:
            case TOP_MOTION_BLUR: case TOP_CARD: case TOP_MATTE_BARS: case TOP_CAMERA_MOVE: case TOP_IMPACT:
                return TopEdit.apply(primary, step, ms);
            case TOP_ANALYZE: case TOP_ANTI_ALIAS: case TOP_CONVOLVE: case TOP_EMBOSS:
            case TOP_NORMAL_MAP: case TOP_SSAO:
                return TopFilterOperators.apply(step, sources, width, height);
            case TOP_CHANNEL_MIX: case TOP_FUNCTION: case TOP_HSV_TO_RGB: case TOP_RGB_TO_HSV:
            case TOP_LIMIT: case TOP_LUMA_LEVEL: case TOP_MATH: case TOP_REORDER: case TOP_TONE_MAP:
                return TopColorOperators.apply(step, sources, width, height);
            case TOP_PROJECTION: case TOP_CUBE_MAP:
                return TopProjectionOperators.apply(step, sources, width, height);
            case TOP_SPECTRUM:
                return TopSignalTexture.spectrum(primary, step);
            case GLSL: case TOP_GLSL_MULTI:
                float value = bounded(step.value(0), -1e6f, 1e6f);
                float time = step.value(2) >= .5f ? (ms / 1000f) * bounded(step.value(1), -1e6f, 1e6f) : 0f;
                return session.shade(sources, op.text, width, height, value, time);
            case PLUGIN:
                return session.shadePlugin(sources, op.text, step, width, height, ms / 1000f);
            case BLOB_TRACK:
                return TopEffects.renderBlobTrack(primary, step, width, height,
                        session.blobTracker(historyKey(op, width, height)), ms * 1000L);
            case TRANSFORM:
                return TransformTop.render(primary, step);
            case CHROMA_KEY: case BLUR: case LEVEL:
            case HSV_ADJUST: case INVERT: case EDGE_DETECT: case PIXELATE: case MIRROR: case THRESHOLD:
                return TopEffects.renderStep(primary, step, width, height);
            default:
                throw new IOException(String.format(AppLanguage.locale(), tr("Unsupported node %s",
                        "Не поддерживается нода %s"), step.type.title()));
        }
    }

    private static Bitmap composite(Bitmap[] sources, GraphDocument.Step step) {
        if (step.value(6) >= .5f) {
            return input(sources, whole(step.value(7), 0, sources.length - 1));
        }
        int fixedPort = whole(step.value(5), 0, sources.length - 1);
        Bitmap fixed = input(sources, fixedPort);
        if (fixed == null) {
            for (int port = 0; port < sources.length; port++) {
                if (sources[port] == null) continue;
                fixed = sources[port];
                fixedPort = port;
                break;
            }
        }
        if (fixed == null) return null;
        int width = fixed.getWidth();
        int height = fixed.getHeight();
        int mode = whole(step.value(0), 0, 20);
        float opacity = clamp(step.value(1));
        boolean swap = step.value(4) >= .5f;
        boolean legacy = step.value(12) >= .5f && mode <= 13;
        Bitmap output = null;
        int[] colors = null;
        int[] row = null;
        CompositePixels.Table table = null;
        int rows = Math.max(1, Math.min(height, 65536 / width));
        for (int port = 0; port < sources.length; port++) {
            Bitmap source = sources[port];
            if (source == null) continue;
            Bitmap layer = port == fixedPort ? source : compositeLayer(source, step, width, height);
            if (output == null) {
                output = layer;
                continue;
            }
            if (colors == null) {
                colors = pixels(output);
                row = new int[width * rows];
                if (colors.length >= 256*1024 && !legacy && (mode != 0 || opacity != 1)
                        && mode != 14 && opacity > 0) table = new CompositePixels.Table(opacity,mode);
            }
            for (int y = 0; y < height; y += rows) {
                int count = Math.min(rows, height - y);
                layer.getPixels(row, 0, width, 0, y, width, count);
                int offset = y * width;
                for (int x = 0; x < count * width; x++) {
                    int first = colors[offset + x], second = row[x];
                    int a = swap ? second : first, b = swap ? first : second;
                    colors[offset + x] = legacy ? over(b, a, opacity, mode)
                            : table != null && (a & b) >>> 24 == 255 ? table.opaque(a,b)
                            : CompositePixels.apply(a, b, opacity, mode);
                }
            }
        }
        return colors == null ? output : bitmap(colors, width, height);
    }

    private static Bitmap compositeLayer(Bitmap source, GraphDocument.Step step, int width, int height) {
        float scaleX = width / (float) source.getWidth();
        float scaleY = height / (float) source.getHeight();
        switch (whole(step.value(2), 0, 5)) {
            case 0 -> scaleX = scaleY = Math.min(scaleX, scaleY);
            case 1 -> scaleX = scaleY = Math.max(scaleX, scaleY);
            case 3 -> scaleY = scaleX;
            case 4 -> scaleX = scaleY;
            case 5 -> scaleX = scaleY = 1f;
            default -> { }
        }
        float layerWidth = source.getWidth() * scaleX;
        float layerHeight = source.getHeight() * scaleY;
        float left = justify(width - layerWidth, whole(step.value(13), 0, 2));
        float top = justify(height - layerHeight, whole(step.value(14), 0, 2));
        float scale = bounded(step.value(10), -16f, 16f);
        float angle = step.value(11) % 360f;
        float dx = bounded(step.value(8), -16f, 16f) * width;
        float dy = bounded(step.value(9), -16f, 16f) * height;
        if (layerWidth == width && layerHeight == height && scale == 1f && angle == 0f && dx == 0f && dy == 0f) {
            return source;
        }
        Bitmap result = TopProgram.blank(width, height);
        Canvas canvas = new Canvas(result);
        float cx = left + layerWidth * .5f;
        float cy = top + layerHeight * .5f;
        canvas.translate(dx, dy);
        canvas.rotate(angle, cx, cy);
        canvas.scale(scale, scale, cx, cy);
        canvas.drawBitmap(source, null, new RectF(left, top, left + layerWidth, top + layerHeight),
                new Paint(step.value(3) >= .5f ? FILTER : 0));
        return result;
    }

    private static float justify(float space, int alignment) {
        return alignment == 1 ? 0f : alignment == 2 ? space : space * .5f;
    }

    static int over(int base, int top, float opacity, int mode) {
        float alpha = alpha(top) * INV_BYTE * opacity;
        if (alpha == 0f) {
            return base;
        }
        float backdrop = alpha(base) * INV_BYTE;
        float remaining = backdrop * (1f - alpha);
        float resultAlpha = alpha + remaining;
        return color(unit(resultAlpha),
                blendChannel(red(base), red(top), alpha, backdrop, remaining, resultAlpha, mode),
                blendChannel(green(base), green(top), alpha, backdrop, remaining, resultAlpha, mode),
                blendChannel(blue(base), blue(top), alpha, backdrop, remaining, resultAlpha, mode));
    }

    private static int blendChannel(int base, int top, float opacity, float backAlpha,
                                    float remaining, float resultAlpha, int mode) {
        int mixed;
        switch (mode) {
            case 1: mixed = Math.min(255, base + top); break;
            case 2: mixed = (base * top + 127) / 255; break;
            case 3: mixed = 255 - ((255 - base) * (255 - top) + 127) / 255; break;
            case 4: mixed = Math.abs(base - top); break;
            case 5: mixed = Math.max(0, base - top); break;
            case 6: mixed = Math.min(base, top); break;
            case 7: mixed = Math.max(base, top); break;
            case 8: mixed = overlay(base, top); break;
            case 9: mixed = overlay(top, base); break;
            case 10: mixed = softLight(base, top); break;
            case 11: mixed = base == 0 ? 0 : top == 255 ? 255 : Math.min(255, base * 255 / (255 - top)); break;
            case 12: mixed = base == 255 ? 255 : top == 0 ? 0 : 255 - Math.min(255, (255 - base) * 255 / top); break;
            case 13: mixed = base + top - Math.round(2f * base * top / 255f); break;
            default: mixed = top; break;
        }
        float tintedTop = lerp(top, mixed, backAlpha);
        return Math.round((tintedTop * opacity + base * remaining) / resultAlpha);
    }

    private static int overlay(int backdrop, int source) {
        return backdrop < 128 ? (2 * backdrop * source + 127) / 255
                : 255 - (2 * (255 - backdrop) * (255 - source) + 127) / 255;
    }

    private static int softLight(int backdrop, int source) {
        float base = backdrop * INV_BYTE;
        float top = source * INV_BYTE;
        if (top <= .5f) return unit(base - (1f - 2f * top) * base * (1f - base));
        float curve = base <= .25f ? ((16f * base - 12f) * base + 4f) * base : (float) Math.sqrt(base);
        return unit(base + (2f * top - 1f) * (curve - base));
    }

    private static Bitmap switchInput(Bitmap[] sources, GraphDocument.Step step) {
        float slot = TopProgram.switchIndex(step, sources.length);
        if (step.value(1) < .5f) {
            return input(sources, TopProgram.switchPort(step, Math.round(slot), sources.length));
        }
        int before = (int) slot;
        Bitmap first = input(sources, TopProgram.switchPort(step, before, sources.length));
        float fraction = slot - before;
        if (fraction == 0f) {
            return first;
        }
        Bitmap second = input(sources, TopProgram.switchPort(step, before + 1, sources.length));
        Bitmap sizeSource = first == null ? second : first;
        if (sizeSource == null) {
            return null;
        }
        int width = sizeSource.getWidth();
        int height = sizeSource.getHeight();
        int[] lower = pixels(fit(first, width, height));
        int[] upper = pixels(fit(second, width, height));
        for (int i = 0; i < lower.length; i++) {
            lower[i] = mix(lower[i], upper[i], fraction);
        }
        return bitmap(lower, width, height);
    }

    private static Bitmap shape(GraphDocument.Step step, int width, int height) {
        boolean circle = step.type == GraphDocument.Type.CIRCLE;
        Bitmap result = TopProgram.blank(width, height);
        float x = bounded(step.value(0), -32f, 32f) * width;
        float y = bounded(step.value(1), -32f, 32f) * height;
        float shortest = Math.min(width, height);
        int units = whole(step.value(circle ? 14 : 12), 0, 2);
        float sx = circle ? (units == 2 ? 1f : units == 1 ? width : shortest)
                : (units == 1 ? 1f : units == 2 ? shortest : width) / 2f;
        float sy = circle ? (units == 2 ? 1f : units == 1 ? height : shortest)
                : (units == 1 ? 1f : units == 2 ? shortest : height) / 2f;
        float rx = bounded(step.value(2) * sx, 0f, 32f * width);
        float ry = bounded(step.value(3) * sy, 0f, 32f * height);
        if (rx == 0f || ry == 0f) {
            return result;
        }
        float stroke = bounded(step.value(circle ? 4 : 10), 0f, 4f) * shortest;
        float corner = Math.min(Math.min(rx, ry), bounded(step.value(4), 0f, 4f) * shortest);
        Paint paint = new Paint(step.value(circle ? 13 : 11) >= .5f ? Paint.ANTI_ALIAS_FLAG : 0);
        paint.setColor(parameterColor(step, 6));
        if (stroke > 0f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
        }
        Canvas canvas = new Canvas(result);
        canvas.rotate(step.value(5) % 360f, x, y);
        RectF box = new RectF(x - rx, y - ry, x + rx, y + ry);
        if (circle) {
            int corners = whole(step.value(10), 0, 256);
            float start = step.value(11) % 360f;
            float sweep = bounded(step.value(12), -360f, 360f);
            if (corners >= 3) {
                canvas.drawPath(polygon(x, y, rx, ry, corners, start), paint);
            } else if (Math.abs(sweep) < 360f) {
                canvas.drawArc(box, sweep < 0f ? start + sweep : start, Math.abs(sweep), stroke == 0f, paint);
            } else {
                canvas.drawOval(box, paint);
            }
        } else {
            canvas.drawRoundRect(box, corner, corner, paint);
        }
        return result;
    }

    private static Path polygon(float x, float y, float rx, float ry, int sides, float start) {
        Path path = new Path();
        double angle = Math.toRadians(start);
        double spacing = Math.PI * 2d / sides;
        for (int i = 0; i < sides; i++) {
            float px = x + (float) Math.cos(angle + i * spacing) * rx;
            float py = y + (float) Math.sin(angle + i * spacing) * ry;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        return path;
    }

    private static Bitmap constant(GraphDocument.Step step, int width, int height) {
        int units = whole(step.value(4), 0, 2);
        float divisor = units == 2 ? 65535f : units == 1 ? 255f : 1f;
        float a = clamp(step.value(3) / divisor);
        float rgb = step.value(5) >= .5f ? a / divisor : 1f / divisor;
        Bitmap solid = TopProgram.blank(width, height);
        solid.eraseColor(color(unit(a), unit(step.value(0) * rgb), unit(step.value(1) * rgb),
                unit(step.value(2) * rgb)));
        return solid;
    }

    private static Bitmap text(TopProgram.Operation op, int width, int height) {
        GraphDocument.Step step = op.step;
        Bitmap result = TopProgram.blank(width, height);
        if (op.text == null || op.text.isEmpty()) {
            return result;
        }
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        String[] families = {"sans-serif", "serif", "monospace"};
        paint.setTypeface(Typeface.create(families[whole(step.value(5), 0, 2)], whole(step.value(6), 0, 3)));
        paint.setTextAlign(Paint.Align.values()[whole(step.value(3), 0, 2)]);
        paint.setTextSize(bounded(step.value(2), .001f, 8f) * height);
        paint.setColor(parameterColor(step, 7));
        float x = bounded(step.value(0), -32f, 32f) * width;
        float y = bounded(step.value(1), -32f, 32f) * height;
        float lineHeight = (paint.descent() - paint.ascent()) * bounded(step.value(4), .05f, 16f);
        int vertical = whole(step.value(11), 0, 2);
        float maxWidth = step.value(13) >= .5f ? Math.max(1f, clamp(step.value(12)) * width) : Float.POSITIVE_INFINITY;
        List<String> lines = textLines(op.text, paint, maxWidth);
        if (vertical == 1) y -= paint.ascent();
        else if (vertical == 2) y -= paint.descent() + (lines.size() - 1) * lineHeight;
        else y -= (paint.ascent() + paint.descent() + (lines.size() - 1) * lineHeight) / 2f;
        Canvas canvas = new Canvas(result);
        for (String line : lines) {
            if (y + paint.ascent() > height) {
                break;
            }
            if (y + paint.descent() >= 0f && !line.isEmpty()) {
                canvas.drawText(line, x, y, paint);
            }
            y += lineHeight;
        }
        return result;
    }

    private static List<String> textLines(String text, Paint paint, float width) {
        String[] paragraphs = text.replace("\r\n", "\n").split("\n", -1);
        if (!Float.isFinite(width)) return Arrays.asList(paragraphs);
        List<String> lines = new ArrayList<>();
        for (String line : paragraphs) {
            if (line.isEmpty()) {
                lines.add(line);
                continue;
            }
            int offset = 0;
            while (offset < line.length()) {
                int size = paint.breakText(line, offset, line.length(), true, width, null);
                int end = offset + Math.max(Character.charCount(line.codePointAt(offset)), size);
                if (end < line.length() && !Character.isWhitespace(line.charAt(end))) {
                    int word = end;
                    while (word > offset && !Character.isWhitespace(line.charAt(word - 1))) word--;
                    if (word > offset) end = word;
                }
                lines.add(line.substring(offset, end));
                offset = end;
                while (offset < line.length() && Character.isWhitespace(line.charAt(offset))) offset++;
            }
        }
        return lines;
    }

    private static Bitmap ramp(GraphDocument.Step step, int width, int height) {
        float angle = (float) Math.toRadians(step.value(1) % 360f);
        float dx = (float) Math.cos(angle);
        float dy = (float) Math.sin(angle);
        float projection = 1f / (Math.abs(dx) + Math.abs(dy));
        float repeat = bounded(step.value(2), -1000f, 1000f);
        float phase = bounded(step.value(3), -1000f, 1000f);
        float centerX = bounded(step.value(5), -16f, 16f);
        float centerY = bounded(step.value(6), -16f, 16f);
        int form = whole(step.value(0), 0, 3);
        int edge = whole(step.value(4), 0, 2);
        int start = color(unit(step.value(13)), unit(step.value(7)), unit(step.value(8)), unit(step.value(9)));
        int end = color(unit(step.value(14)), unit(step.value(10)), unit(step.value(11)), unit(step.value(12)));
        int interpolation = whole(step.value(15), 0, 2);
        int[] output = new int[width * height];
        for (int y = 0; y < height; y++) {
            float relativeY = (y + .5f) / height - centerY;
            for (int x = 0; x < width; x++) {
                float relativeX = (x + .5f) / width - centerX;
                float distance;
                switch (form) {
                    case 1: distance = 2f * (float) Math.sqrt(relativeX * relativeX + relativeY * relativeY); break;
                    case 2: distance = wrap((float) (Math.atan2(relativeY, relativeX) - angle) / (float) (2 * Math.PI)); break;
                    case 3: distance = 2f * (Math.abs(relativeX) + Math.abs(relativeY)); break;
                    default: distance = .5f + (relativeX * dx + relativeY * dy) * projection; break;
                }
                float fraction = distance * repeat + phase;
                fraction = edge == 1 ? wrap(fraction) : edge == 2 ? mirrorCoordinate(fraction) : clamp(fraction);
                if (interpolation == 1) fraction = smooth(fraction);
                if (interpolation == 2) fraction = fraction < .5f ? 0f : 1f;
                output[y * width + x] = mix(start, end, fraction);
            }
        }
        return bitmap(output, width, height);
    }

    private static Bitmap noise(GraphDocument.Step step, int width, int height, long ms) {
        float scale = bounded(step.value(0), .001f, 1024f);
        int seed = Math.round(step.value(1));
        float time = (float) (((ms / 1000d) * bounded(step.value(2), -1e4f, 1e4f)) % 1_000_000d);
        int octaves = whole(step.value(3), 1, 8);
        float brightness = bounded(step.value(4), 0f, 4096f);
        boolean rgb = step.value(5) >= .5f;
        float contrast = bounded(step.value(6), -4096f, 4096f);
        float offsetX = bounded(step.value(7), -1e4f, 1e4f);
        float offsetY = bounded(step.value(8), -1e4f, 1e4f);
        int algorithm = whole(step.value(9), 0, 3);
        float harmonicGain = bounded(step.value(10), 0f, 4f);
        float exponent = bounded(step.value(11), .001f, 1000f);
        boolean aspectCorrect = step.value(12) >= .5f;
        float scaleX = scale * (aspectCorrect ? Math.max(1f, width / (float) height) : 1f);
        float scaleY = scale * (aspectCorrect ? Math.max(1f, height / (float) width) : 1f);
        // Keep older project appearance in Auto, including the historical noise grid.
        // Precision renders the same full-size grid even on a device without Vulkan.
        int[] dimensions = EngineOptions.effective().mode == EngineOptions.PRECISION
                ? new int[]{width, height} : reducedDimensions(width, height, MAX_WORK_EDGE);
        int workWidth = dimensions[0];
        int workHeight = dimensions[1];
        int[] output = new int[workWidth * workHeight];
        if (exponent == 1f && NativeRaster.filter(NativeRaster.NOISE, output, output,
                workWidth, workHeight, null, scaleX, scaleY, time, seed, octaves, brightness, contrast,
                offsetX, offsetY, harmonicGain, algorithm, rgb ? 1 : 0))
            return scale(bitmap(output, workWidth, workHeight), width, height, true);
        for (int y = 0; y < workHeight; y++) {
            float v = algorithm == 2 ? y + offsetY : (y + .5f) * scaleY / workHeight + offsetY;
            for (int x = 0; x < workWidth; x++) {
                float u = algorithm == 2 ? x + offsetX : (x + .5f) * scaleX / workWidth + offsetX;
                int red = noiseChannel(u, v, time, seed, octaves, brightness, contrast, algorithm, harmonicGain, exponent);
                int green = rgb ? noiseChannel(u, v, time, seed + 15731, octaves, brightness, contrast,
                        algorithm, harmonicGain, exponent) : red;
                int blue = rgb ? noiseChannel(u, v, time, seed + 789221, octaves, brightness, contrast,
                        algorithm, harmonicGain, exponent) : red;
                output[y * workWidth + x] = color(255, red, green, blue);
            }
        }
        return scale(bitmap(output, workWidth, workHeight), width, height, true);
    }

    private static int noiseChannel(float x, float y, float time, int seed,
                                    int octaves, float brightness, float contrast, int algorithm,
                                    float harmonicGain, float exponent) {
        float sum = 0f;
        float total = 0f;
        float amplitude = 1f;
        for (int octave = 0; octave < octaves; octave++) {
            int octaveSeed = seed + 1013 * octave;
            float sample;
            switch (algorithm) {
                case 1: sample = gradientNoise(x, y, time, octaveSeed); break;
                case 2: sample = random((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(time * 30f), octaveSeed); break;
                case 3: sample = random((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(time), octaveSeed); break;
                default: sample = valueNoise(x, y, time, octaveSeed); break;
            }
            sum += sample * amplitude;
            total += amplitude;
            amplitude *= harmonicGain;
            if (amplitude == 0f) break;
            x *= 2f;
            y *= 2f;
            time *= 2f;
        }
        float value = sum / total;
        if (exponent != 1f) value = (float) Math.pow(clamp(value), exponent);
        return unit(((value - .5f) * contrast + .5f) * brightness);
    }

    private static float valueNoise(float x, float y, float z, int seed) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        int iz = (int) Math.floor(z);
        float tx = smooth(x - ix);
        float ty = smooth(y - iy);
        float tz = smooth(z - iz);
        float low = lerp(lerp(random(ix, iy, iz, seed), random(ix + 1, iy, iz, seed), tx),
                lerp(random(ix, iy + 1, iz, seed), random(ix + 1, iy + 1, iz, seed), tx), ty);
        float high = lerp(lerp(random(ix, iy, iz + 1, seed), random(ix + 1, iy, iz + 1, seed), tx),
                lerp(random(ix, iy + 1, iz + 1, seed), random(ix + 1, iy + 1, iz + 1, seed), tx), ty);
        return lerp(low, high, tz);
    }

    private static float random(int x, int y, int z, int seed) {
        return (noiseHash(x, y, z, seed) & 0x00FFFFFF) / 16777215f;
    }

    private static int noiseHash(int x, int y, int z, int seed) {
        int hash = seed ^ (x * 374761393) ^ (y * 668265263) ^ (z * 1442695041);
        hash = (hash ^ (hash >>> 13)) * 1274126177;
        return hash ^ (hash >>> 16);
    }

    private static float gradientNoise(float x, float y, float z, int seed) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        int iz = (int) Math.floor(z);
        float dx = x - ix;
        float dy = y - iy;
        float dz = z - iz;
        float fx = perlinFade(dx);
        float fy = perlinFade(dy);
        float fz = perlinFade(dz);
        float a = lerp(lerp(gradient(ix, iy, iz, dx, dy, dz, seed),
                        gradient(ix + 1, iy, iz, dx - 1, dy, dz, seed), fx),
                lerp(gradient(ix, iy + 1, iz, dx, dy - 1, dz, seed),
                        gradient(ix + 1, iy + 1, iz, dx - 1, dy - 1, dz, seed), fx), fy);
        float b = lerp(lerp(gradient(ix, iy, iz + 1, dx, dy, dz - 1, seed),
                        gradient(ix + 1, iy, iz + 1, dx - 1, dy, dz - 1, seed), fx),
                lerp(gradient(ix, iy + 1, iz + 1, dx, dy - 1, dz - 1, seed),
                        gradient(ix + 1, iy + 1, iz + 1, dx - 1, dy - 1, dz - 1, seed), fx), fy);
        return clamp(.5f + lerp(a, b, fz) * .5f);
    }

    private static float perlinFade(float v) { return v * v * v * (v * (v * 6f - 15f) + 10f); }

    private static float gradient(int x, int y, int z, float dx, float dy, float dz, int seed) {
        int choice = noiseHash(x, y, z, seed) & 15;
        float u = choice < 8 ? dx : dy;
        float v = choice < 4 ? dy : choice == 12 || choice == 14 ? dx : dz;
        return ((choice & 1) == 0 ? u : -u) + ((choice & 2) == 0 ? v : -v);
    }

    private static Bitmap displace(Bitmap[] sources, GraphDocument.Step step, int width, int height) {
        Bitmap source = first(sources);
        Bitmap map = input(sources, 1);
        if (source == null || map == null) {
            return source;
        }
        int[] scene = pixels(source);
        int[] field = pixels(scale(map, width, height, true));
        int[] output = new int[scene.length];
        float sx = bounded(step.value(0), -1024f, 1024f);
        float sy = bounded(step.value(1), -1024f, 1024f);
        int mode = whole(step.value(2), 0, 3);
        int edge = whole(step.value(3), CLAMP, MIRROR);
        float midpointX = bounded(step.value(4), -1024f, 1024f);
        float midpointY = bounded(step.value(5), -1024f, 1024f);
        if (step.value(6) >= .5f) {
            float shortest = Math.min(width, height);
            sx *= shortest / width;
            sy *= shortest / height;
        }
        float offsetX = bounded(step.value(7), -1024f, 1024f);
        float offsetY = bounded(step.value(8), -1024f, 1024f);
        int channelX = mode == 3 ? whole(step.value(9), 0, 4) : mode == 1 ? 0 : 1;
        int channelY = mode == 3 ? whole(step.value(10), 0, 4) : mode == 1 ? 0 : mode == 2 ? 3 : 2;
        if (step.valueCount() > 11 ? step.value(11) >= .5f : mode >= 2) {
            sy = -sy;
            offsetY = -offsetY;
        }
        if (NativeRaster.filter(NativeRaster.DISPLACE, scene, output, width, height, field,
                sx, sy, midpointX, midpointY, offsetX, offsetY, channelX, channelY, edge))
            return bitmap(output, width, height);
        for (int y = 0; y < height; y++) {
            float v = (y + .5f) / height;
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int motion = field[i];
                float coverage = alpha(motion) * INV_BYTE;
                float h = channel(motion, channelX) - midpointX;
                float k = channel(motion, channelY) - midpointY;
                if (Math.abs(h) <= .5f * INV_BYTE + 1e-6f) h = 0f;
                if (Math.abs(k) <= .5f * INV_BYTE + 1e-6f) k = 0f;
                output[i] = sample(scene, width, height, (x + .5f) / width + offsetX + h * sx * coverage,
                        v + offsetY + k * sy * coverage, edge);
            }
        }
        return bitmap(output, width, height);
    }

    private static Bitmap crop(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        int left = Math.round(bounded(step.value(0), -16f, 1f) * width);
        int top = Math.round(bounded(step.value(1), -16f, 1f) * height);
        int right = width - Math.round(bounded(step.value(2), -16f, 1f) * width);
        int bottom = height - Math.round(bounded(step.value(3), -16f, 1f) * height);
        boolean keepCanvas = step.value(4) >= .5f;
        if (right <= left || bottom <= top) {
            return TopProgram.blank(keepCanvas ? width : 1, keepCanvas ? height : 1);
        }
        if (!keepCanvas && left >= 0 && top >= 0 && right <= width && bottom <= height) {
            return Bitmap.createBitmap(source, left, top, right - left, bottom - top);
        }
        if (keepCanvas) {
            Bitmap result = TopProgram.blank(width, height);
            Canvas canvas = new Canvas(result);
            canvas.clipRect(left, top, right, bottom);
            canvas.drawBitmap(source, null, new RectF(0, 0, width, height), null);
            return result;
        }
        int cropWidth = right - left;
        int cropHeight = bottom - top;
        double allowed = Math.max((double) width * height,
                Math.min(8_294_400d, 2d * width * height));
        double factor = Math.min(1d, Math.min(8192d / Math.max(cropWidth, cropHeight),
                Math.sqrt(allowed / ((double) cropWidth * cropHeight))));
        int outWidth = Math.max(1, (int) Math.floor(cropWidth * factor));
        int outHeight = Math.max(1, (int) Math.floor(cropHeight * factor));
        int mode = whole(step.value(5), CLAMP, MIRROR);
        int[] data = pixels(source);
        int[] output = new int[outWidth * outHeight];
        for (int y = 0; y < outHeight; y++) {
            float v = (top + (y + .5f) * cropHeight / outHeight) / height;
            for (int x = 0; x < outWidth; x++) {
                float u = (left + (x + .5f) * cropWidth / outWidth) / width;
                output[y * outWidth + x] = sample(data, width, height, u, v, mode);
            }
        }
        return bitmap(output, outWidth, outHeight);
    }

    private static Bitmap fitOperation(Bitmap source, GraphDocument.Step step, int width, int height) {
        int[] frame = requestedDimensions(width, height, step.value(4), step.value(5));
        int mode = whole(step.value(0), 0, 5);
        float scale = bounded(step.value(3), 0f, 64f);
        float x = frame[0] * bounded(step.value(1), -128f, 128f);
        float y = frame[1] * bounded(step.value(2), -128f, 128f);
        Bitmap output = TopProgram.blank(frame[0], frame[1]);
        output.eraseColor(parameterColor(step, 8));
        if (source == null || scale == 0f) return output;
        float sx = frame[0] / (float) source.getWidth();
        float sy = frame[1] / (float) source.getHeight();
        float common;
        switch (mode) {
            case 1: common = Math.max(sx, sy); break;
            case 3: common = 1f; break;
            case 4: common = sx; break;
            case 5: common = sy; break;
            default: common = Math.min(sx, sy); break;
        }
        float drawWidth = source.getWidth() * scale * (mode == 2 ? sx : common);
        float drawHeight = source.getHeight() * scale * (mode == 2 ? sy : common);
        float left = (frame[0] - drawWidth) * whole(step.value(6), 0, 2) / 2f + x;
        float top = (frame[1] - drawHeight) * whole(step.value(7), 0, 2) / 2f + y;
        RectF destination = new RectF(left, top, left + drawWidth, top + drawHeight);
        new Canvas(output).drawBitmap(source, null, destination, new Paint(FILTER));
        return output;
    }

    private static Bitmap flip(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        int flop = whole(step.value(2), 0, 2);
        boolean swapAxes = flop != 0;
        boolean horizontal = step.value(0) >= .5f;
        boolean vertical = step.value(1) >= .5f;
        if (flop == 2) {
            horizontal = !horizontal;
            vertical = !vertical;
        }
        if (!swapAxes && !horizontal && !vertical) {
            return source;
        }
        int outWidth = swapAxes ? height : width;
        int outHeight = swapAxes ? width : height;
        int[] data = pixels(source);
        int[] output = new int[data.length];
        for (int y = 0; y < outHeight; y++) {
            int vy = vertical ? outHeight - 1 - y : y;
            for (int x = 0; x < outWidth; x++) {
                int vx = horizontal ? outWidth - 1 - x : x;
                output[y * outWidth + x] = data[swapAxes ? vx * width + vy : vy * width + vx];
            }
        }
        return bitmap(output, outWidth, outHeight);
    }

    private static Bitmap resolution(Bitmap source, GraphDocument.Step step, int width, int height) {
        int[] frame = requestedDimensions(width, height, step.value(0), step.value(1));
        int mode = whole(step.value(3), 0, 2);
        boolean linear = step.value(2) >= .5f;
        if (source != null && step.value(4) >= .5f) {
            int sw = source.getWidth();
            int sh = source.getHeight();
            float fx = frame[0] / (float) sw;
            float fy = frame[1] / (float) sh;
            float common = mode == 1 ? Math.max(fx, fy) : Math.min(fx, fy);
            int fw = Math.max(1, Math.min(sw, Math.round(sw * (mode == 2 ? fx : common))));
            int fh = Math.max(1, Math.min(sh, Math.round(sh * (mode == 2 ? fy : common))));
            source = areaResize(source, fw, fh);
        }
        return TopProgram.canvasFit(source, frame[0], frame[1], mode, 1f, 0f, 0f, linear);
    }

    private static Bitmap areaResize(Bitmap source, int width, int height) {
        int sw = source.getWidth();
        int sh = source.getHeight();
        if (sw == width && sh == height) return source;
        int[] input = pixels(source);
        int[] output = new int[width * height];
        double sx = sw / (double) width;
        double sy = sh / (double) height;
        for (int y = 0; y < height; y++) {
            double top = y * sy;
            double bottom = (y + 1) * sy;
            for (int x = 0; x < width; x++) {
                double left = x * sx;
                double right = (x + 1) * sx;
                double sumA = 0d;
                double sumR = 0d;
                double sumG = 0d;
                double sumB = 0d;
                for (int yy = (int) top; yy < Math.min(sh, (int) Math.ceil(bottom)); yy++) {
                    double wy = Math.min(yy + 1d, bottom) - Math.max(yy, top);
                    for (int xx = (int) left; xx < Math.min(sw, (int) Math.ceil(right)); xx++) {
                        double weight = wy * (Math.min(xx + 1d, right) - Math.max(xx, left));
                        int pixel = input[yy * sw + xx];
                        double coverage = alpha(pixel) * weight;
                        sumA += coverage;
                        sumR += red(pixel) * coverage;
                        sumG += green(pixel) * coverage;
                        sumB += blue(pixel) * coverage;
                    }
                }
                if (sumA > 0) output[y * width + x] = color((int) Math.round(sumA / (sx * sy)),
                        (int) Math.round(sumR / sumA), (int) Math.round(sumG / sumA), (int) Math.round(sumB / sumA));
            }
        }
        return bitmap(output, width, height);
    }

    private static Bitmap tile(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        int[] data = pixels(source);
        int[] output = new int[data.length];
        float timesX = bounded(step.value(0), -1024f, 1024f);
        float timesY = bounded(step.value(1), -1024f, 1024f);
        float offsetX = bounded(step.value(2), -1e4f, 1e4f);
        float offsetY = bounded(step.value(3), -1e4f, 1e4f);
        float left = bounded(step.value(5), -16f, 16f);
        float right = timesX - bounded(step.value(6), -16f, 16f);
        float top = bounded(step.value(7), -16f, 16f);
        float bottom = timesY - bounded(step.value(8), -16f, 16f);
        int[] modes = {REPEAT, MIRROR, CLAMP, TRANSPARENT};
        int mode = modes[whole(step.value(4), 0, modes.length - 1)];
        if (NativeRaster.filter(NativeRaster.TILE, data, output, width, height, null,
                left, right, top, bottom, offsetX, offsetY, mode))
            return bitmap(output, width, height);
        for (int y = 0; y < height; y++) {
            float v = lerp(top, bottom, (y + .5f) / height) + offsetY;
            for (int x = 0; x < width; x++) {
                float u = lerp(left, right, (x + .5f) / width) + offsetX;
                output[y * width + x] = sample(data, width, height, u, v, mode);
            }
        }
        return bitmap(output, width, height);
    }

    private static Bitmap cornerPin(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        float[] original = {0f, 0f, width, 0f, width, height, 0f, height};
        float[] corners = new float[8];
        for (int i = 0; i < corners.length; i++) {
            corners[i] = bounded(step.value(i), -32f, 32f) * (i % 2 == 0 ? width : height);
        }
        if (Arrays.equals(corners, original)) return source;
        boolean extract = step.value(9) >= .5f;
        Matrix scale = new Matrix();
        Bitmap result = TopProgram.blank(width, height);
        if (scale.setPolyToPoly(extract ? corners : original, 0, extract ? original : corners, 0, 4)) {
            Paint paint = new Paint(step.value(8) >= .5f ? FILTER : 0);
            new Canvas(result).drawBitmap(source, scale, paint);
        }
        return result;
    }

    private static Bitmap lensDistort(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        float k1 = bounded(step.value(0), -1024f, 1024f);
        float k2 = bounded(step.value(1), -1024f, 1024f);
        float centerX = bounded(step.value(2), -32f, 32f);
        float centerY = bounded(step.value(3), -32f, 32f);
        float scale = bounded(step.value(4), .0001f, 1024f);
        int[] modes = {TRANSPARENT, CLAMP, REPEAT};
        int mode = modes[whole(step.value(5), 0, modes.length - 1)];
        float k3 = bounded(step.value(6), -1024f, 1024f);
        float p1 = bounded(step.value(7), -1024f, 1024f);
        float p2 = bounded(step.value(8), -1024f, 1024f);
        boolean inverse = step.value(9) >= .5f;
        if (scale == 1f && k1 == 0f && k2 == 0f && k3 == 0f && p1 == 0f && p2 == 0f) return source;
        int[] data = pixels(source);
        int[] output = new int[data.length];
        if (NativeRaster.filter(NativeRaster.LENS, data, output, width, height, null,
                k1, k2, centerX, centerY, scale, mode, k3, p1, p2, inverse ? 1 : 0))
            return bitmap(output, width, height);
        for (int y = 0; y < height; y++) {
            float v = 2f * ((y + .5f) / height - centerY) / scale;
            for (int x = 0; x < width; x++) {
                float u = 2f * ((x + .5f) / width - centerX) / scale;
                float sx = u;
                float sy = v;
                if (inverse) {
                    // Approximate inversion of the radial and tangential lens coefficients.
                    for (int iteration = 0; iteration < 6; iteration++) {
                        float xx = sx * sx;
                        float yy = sy * sy;
                        float xy = sx * sy;
                        float r = xx + yy;
                        float factor = 1f + r * (k1 + r * (k2 + r * k3));
                        if (Math.abs(factor) < .0001f) break;
                        float nextX = (u - 2f * p1 * xy - p2 * (r + 2f * xx)) / factor;
                        float nextY = (v - p1 * (r + 2f * yy) - 2f * p2 * xy) / factor;
                        if (!Float.isFinite(nextX) || !Float.isFinite(nextY)) break;
                        sx = lerp(sx, bounded(nextX, -64f, 64f), .7f);
                        sy = lerp(sy, bounded(nextY, -64f, 64f), .7f);
                    }
                } else {
                    float xx = u * u;
                    float yy = v * v;
                    float xy = u * v;
                    float r = xx + yy;
                    float factor = 1f + r * (k1 + r * (k2 + r * k3));
                    sx = u * factor + 2f * p1 * xy + p2 * (r + 2f * xx);
                    sy = v * factor + p1 * (r + 2f * yy) + 2f * p2 * xy;
                }
                output[y * width + x] = sample(data, width, height,
                        centerX + sx / 2f, centerY + sy / 2f, mode);
            }
        }
        return bitmap(output, width, height);
    }

    private static int[] requestedDimensions(int width, int height, float requestedWidth, float requestedHeight) {
        double w = bounded(requestedWidth, 1f, Integer.MAX_VALUE);
        double h = bounded(requestedHeight, 1f, Integer.MAX_VALUE);
        double scale = Math.min(1d, Math.min(width / w, height / h));
        return new int[]{Math.max(1, (int) Math.round(w * scale)), Math.max(1, (int) Math.round(h * scale))};
    }

    private static Bitmap bloom(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        int mode = whole(step.value(4), 0, 5);
        if (mode == 3) return source;
        float intensity = bounded(step.value(3), 0f, 4096f);
        float preBlack = clamp(step.value(5));
        float preGamma = bounded(step.value(6), .001f, 4096f);
        float preGain = bounded(step.value(7), 0f, 4096f);
        int[] dimensions = mode == 4 ? new int[]{width, height} : reducedDimensions(width, height, MAX_WORK_EDGE);
        int workWidth = dimensions[0];
        int workHeight = dimensions[1];
        int[] bright = pixels(scale(source, workWidth, workHeight, true));
        if (preBlack != 0f || preGamma != 1f || preGain != 1f) {
            int[] transfer = new int[256];
            for (int i = 0; i < transfer.length; i++) {
                float level = indexFraction(i * INV_BYTE, preBlack, 1f);
                transfer[i] = unit((float) Math.pow(level, 1f / preGamma) * preGain);
            }
            for (int i = 0; i < bright.length; i++) {
                int pixel = bright[i];
                bright[i] = color(alpha(pixel), transfer[red(pixel)], transfer[green(pixel)], transfer[blue(pixel)]);
            }
        }
        if (mode == 4) return bitmap(bright, width, height);
        float threshold = bounded(step.value(0), -1e6f, 1e6f);
        float spread = bounded(step.value(1), 0f, 1e6f);
        if (!NativeRaster.filter(NativeRaster.GLOW_THRESHOLD, bright, bright, workWidth, workHeight,
                null, threshold, spread)) {
            for (int i = 0; i < bright.length; i++) {
                int pixel = bright[i];
                float weight = softThreshold(luminance(pixel), threshold, spread);
                bright[i] = withAlpha(pixel, Math.round(alpha(pixel) * weight));
            }
        }
        float radius = bounded(step.value(2), 0f, 1280f);
        float minSize = clamp(step.value(8));
        float maxSize = Math.max(minSize, clamp(step.value(9)));
        float curve = clamp(step.value(10));
        float fill = bounded(step.value(11), 0f, 8f);
        float inputGain = bounded(step.value(12), 0f, 4096f);
        if (radius > 0f) {
            bright = bloomLevels(bright, workWidth, workHeight, radius * minSize,
                    Math.min(1280f, radius * maxSize * (1f + fill)));
        }
        Bitmap glowing = scale(bitmap(bright, workWidth, workHeight), width, height, true);
        int[] glow = pixels(glowing);
        int[] result = mode == 2 || mode == 5 ? glow : pixels(source);
        if (NativeRaster.filter(NativeRaster.BLOOM, result, result, width, height,
                result == glow ? null : glow, mode, intensity, curve, inputGain))
            return bitmap(result, width, height);
        ImpactRows.ranges(result.length, result.length, (first, end) -> {
            for (int i = first; i < end; i++) {
                int pixel = glow[i];
                float bloomAlpha = alpha(pixel) * INV_BYTE;
                float amount = clamp(lerp(bloomAlpha, smooth(bloomAlpha), curve) * intensity);
                int emit = withAlpha(pixel, unit(amount));
                if (mode == 5) {
                    result[i] = color(255, Math.round(red(pixel) * amount), Math.round(green(pixel) * amount),
                            Math.round(blue(pixel) * amount));
                } else if (mode == 2) {
                    result[i] = emit;
                } else {
                    int base = result[i];
                    if (inputGain != 1f) base = color(alpha(base), unit(red(base) * INV_BYTE * inputGain),
                            unit(green(base) * INV_BYTE * inputGain), unit(blue(base) * INV_BYTE * inputGain));
                    result[i] = over(base, emit, 1f, mode == 0 ? 1 : 3);
                }
            }
        });
        return bitmap(result, width, height);
    }

    private static int[] bloomLevels(int[] bright, int width, int height, float minRadius, float maxRadius) {
        int[] scratch = new int[bright.length];
        if (maxRadius <= minRadius + .5f) {
            TopEffects.blur(bright, scratch, width, height, maxRadius);
            return bright;
        }
        int[] result = bright.clone();
        TopEffects.blur(result, scratch, width, height, minRadius);
        int[] layer = bright.clone();
        TopEffects.blur(layer, scratch, width, height, (minRadius + maxRadius) / 2f);
        if (!NativeRaster.filter(NativeRaster.GLOW_MIX, result, result, width, height, layer, .5f))
            for (int i = 0; i < result.length; i++) result[i] = mix(result[i], layer[i], .5f);
        TopEffects.blur(bright, scratch, width, height, maxRadius);
        if (!NativeRaster.filter(NativeRaster.GLOW_MIX, result, result, width, height, bright, 1f / 3f))
            for (int i = 0; i < result.length; i++) result[i] = mix(result[i], bright[i], 1f / 3f);
        return result;
    }

    private static Bitmap lumaBlur(Bitmap[] sources, GraphDocument.Step step, int width, int height) {
        Bitmap source = first(sources);
        if (source == null) {
            return null;
        }
        float minRadius = bounded(step.value(0), 0f, 1280f) / 1280f;
        float maxRadius = bounded(step.value(1), 0f, 1280f) / 1280f;
        if (minRadius == 0f && maxRadius == 0f) {
            return source;
        }
        float gamma = bounded(step.value(2), .001f, 1e4f);
        boolean invert = step.value(3) >= .5f;
        int mapChannel = whole(step.value(4), 0, 6);
        float black = bounded(step.value(5), -1e6f, 1e6f);
        float white = bounded(step.value(6), -1e6f, 1e6f);
        int[] dimensions = reducedDimensions(width, height, MAX_WORK_EDGE);
        int w = dimensions[0];
        int h = dimensions[1];
        int[] image = pixels(scale(source, w, h, true));
        Bitmap map = input(sources, 1);
        int[] mask = map == null ? image : pixels(scale(map, w, h, true));
        SummedColors sums = new SummedColors(image, w, h);
        int[] result = new int[w * h];
        float extent = Math.max(w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                float weight = maskChannel(mask[i], mapChannel);
                if (mapChannel != 4 && mapChannel != 6) weight *= alpha(mask[i]) * INV_BYTE;
                weight = indexFraction(weight, black, white);
                weight = (float) Math.pow(invert ? 1f - weight : weight, gamma);
                int radius = Math.round(lerp(minRadius, maxRadius, weight) * extent);
                result[i] = radius == 0 ? image[i] : sums.average(Math.max(0, x - radius),
                        Math.max(0, y - radius), Math.min(w, x + radius + 1), Math.min(h, y + radius + 1));
            }
        }
        return scale(bitmap(result, w, h), width, height, true);
    }

    private static final class SummedColors {
        private final int stride;
        private final int[] alpha;
        private final int[] red;
        private final int[] green;
        private final int[] blue;

        SummedColors(int[] colors, int width, int height) {
            stride = width + 1;
            int count = stride * (height + 1);
            alpha = new int[count];
            red = new int[count];
            green = new int[count];
            blue = new int[count];
            for (int y = 0; y < height; y++) {
                int aSum = 0;
                int rSum = 0;
                int gSum = 0;
                int bSum = 0;
                for (int x = 0; x < width; x++) {
                    int pixel = colors[y * width + x];
                    int a = alpha(pixel);
                    aSum += a;
                    rSum += (red(pixel) * a + 127) / 255;
                    gSum += (green(pixel) * a + 127) / 255;
                    bSum += (blue(pixel) * a + 127) / 255;
                    int i = (y + 1) * stride + x + 1;
                    alpha[i] = alpha[i - stride] + aSum;
                    red[i] = red[i - stride] + rSum;
                    green[i] = green[i - stride] + gSum;
                    blue[i] = blue[i - stride] + bSum;
                }
            }
        }

        int average(int left, int top, int right, int bottom) {
            int tl = top * stride + left;
            int tr = top * stride + right;
            int bl = bottom * stride + left;
            int br = bottom * stride + right;
            int a = sum(alpha, tl, tr, bl, br);
            if (a == 0) {
                return 0;
            }
            float inverse = 255f / a;
            int count = (right - left) * (bottom - top);
            return color((a + count / 2) / count, Math.round(sum(red, tl, tr, bl, br) * inverse),
                    Math.round(sum(green, tl, tr, bl, br) * inverse),
                    Math.round(sum(blue, tl, tr, bl, br) * inverse));
        }

        private static int sum(int[] values, int tl, int tr, int bl, int br) {
            return values[br] - values[tr] - values[bl] + values[tl];
        }
    }

    private static Bitmap monochrome(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        int channel = whole(step.value(0), 0, 7);
        float amount = clamp(step.value(1));
        float weightR = bounded(step.value(2), -1e4f, 1e4f);
        float weightG = bounded(step.value(3), -1e4f, 1e4f);
        float weightB = bounded(step.value(4), -1e4f, 1e4f);
        float tintR = bounded(step.value(5), 0f, 1e4f);
        float tintG = bounded(step.value(6), 0f, 1e4f);
        float tintB = bounded(step.value(7), 0f, 1e4f);
        int alphaMode = whole(step.value(8), 0, 7);
        int[] data = pixels(source);
        for (int i = 0; i < data.length; i++) {
            int pixel = data[i];
            float value = channel == 6 ? (red(pixel) * weightR + green(pixel) * weightG + blue(pixel) * weightB) * INV_BYTE
                    : maskChannel(pixel, channel == 7 ? 6 : channel);
            int tinted = color(alpha(pixel), unit(value * tintR), unit(value * tintG), unit(value * tintB));
            int rgb = mix(pixel, tinted, amount);
            data[i] = alphaMode == 0 ? rgb : withAlpha(rgb,
                    unit(lerp(alpha(pixel) * INV_BYTE, maskChannel(pixel, alphaMode - 1), amount)));
        }
        return bitmap(data, width, height);
    }

    private static Bitmap rgbKey(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        float keyR = bounded(step.value(0), -1e6f, 1e6f);
        float keyG = bounded(step.value(1), -1e6f, 1e6f);
        float keyB = bounded(step.value(2), -1e6f, 1e6f);
        float tolerance = bounded(step.value(3), -1e6f, 1e6f);
        float softness = bounded(step.value(4), 0f, 1e6f);
        float despill = clamp(step.value(5));
        boolean ranges = step.value(7) >= .5f;
        KeyRange redRange = ranges ? new KeyRange(step, 8) : null;
        KeyRange greenRange = ranges ? new KeyRange(step, 12) : null;
        KeyRange blueRange = ranges ? new KeyRange(step, 16) : null;
        if (ranges) {
            keyR = redRange.center();
            keyG = greenRange.center();
            keyB = blueRange.center();
        }
        int keyChannel = keyR >= keyG && keyR >= keyB ? 0 : keyG >= keyB ? 1 : 2;
        int mode = whole(step.value(6), 0, 2);
        boolean invertAlpha = step.valueCount() > 20 && step.value(20) >= .5f;
        boolean replaceAlpha = step.valueCount() > 21 && step.value(21) >= .5f;
        int[] data = pixels(source);
        for (int i = 0; i < data.length; i++) {
            int pixel = data[i];
            int r = red(pixel);
            int g = green(pixel);
            int b = blue(pixel);
            float keep;
            if (ranges) {
                keep = 1f - redRange.weight(r * INV_BYTE) * greenRange.weight(g * INV_BYTE)
                        * blueRange.weight(b * INV_BYTE);
            } else {
                float dr = r * INV_BYTE - keyR;
                float dg = g * INV_BYTE - keyG;
                float db = b * INV_BYTE - keyB;
                float distance = (float) Math.sqrt((dr * dr + dg * dg + db * db) / 3f);
                keep = softThreshold(distance, tolerance, softness);
            }
            float key = invertAlpha ? 1f - keep : keep;
            int a = Math.round((replaceAlpha ? 255 : alpha(pixel)) * key);
            if (mode != 0) {
                int mask = mode == 1 ? a : 255 - a;
                data[i] = color(255, mask, mask, mask);
                continue;
            }
            float excess = despill * (1f - keep);
            switch (keyChannel) {
                case 0: r -= Math.round(Math.max(0, r - Math.max(g, b)) * excess); break;
                case 1: g -= Math.round(Math.max(0, g - Math.max(r, b)) * excess); break;
                default: b -= Math.round(Math.max(0, b - Math.max(r, g)) * excess); break;
            }
            data[i] = color(a, r, g, b);
        }
        return bitmap(data, width, height);
    }

    private static final class KeyRange {
        final float low;
        final float high;
        final float fadeLow;
        final float fadeHigh;

        KeyRange(GraphDocument.Step step, int index) {
            float first = bounded(step.value(index), -1e6f, 1e6f);
            float second = bounded(step.value(index + 1), -1e6f, 1e6f);
            low = Math.min(first, second);
            high = Math.max(first, second);
            fadeLow = bounded(step.value(index + 2), 0f, 1e6f);
            fadeHigh = bounded(step.value(index + 3), 0f, 1e6f);
        }

        float center() { return (low + high) * .5f; }

        float weight(float value) {
            if (value < low) return 1f - softThreshold(low - value, 0f, fadeLow);
            if (value > high) return 1f - softThreshold(value - high, 0f, fadeHigh);
            return 1f;
        }
    }

    private static Bitmap matte(Bitmap[] sources, GraphDocument.Step step, int width, int height) {
        Bitmap foreground = first(sources);
        Bitmap background = input(sources, 1);
        Bitmap mask = input(sources, 2);
        if (mask == null) {
            // Older projects use two inputs: an image and its mask.
            mask = background;
            background = null;
        } else if (step.value(6) >= .5f) {
            Bitmap swap = foreground;
            foreground = background;
            background = swap;
        }
        if (foreground == null) return background;
        if (mask == null) return foreground;
        int[] data = pixels(scale(foreground, width, height, true));
        int[] back = background == null ? null : pixels(scale(background, width, height, true));
        int[] masks = pixels(scale(mask, width, height, true));
        int channel = whole(step.value(0), 0, 8);
        int mode = whole(step.value(1), 0, 3);
        boolean invert = step.value(2) >= .5f;
        float strength = clamp(step.value(3));
        float low = bounded(step.value(4), -1e6f, 1e6f);
        float high = bounded(step.value(5), -1e6f, 1e6f);
        for (int i = 0; i < data.length; i++) {
            float before = alpha(data[i]) * INV_BYTE;
            float raw = maskChannel(masks[i], channel);
            if (channel != 4 && channel != 6 && channel != 8) raw *= alpha(masks[i]) * INV_BYTE;
            float m = indexFraction(raw, low, high);
            m = invert ? 1f - m : m;
            float after;
            switch (mode) {
                case 1: after = m; break;
                case 2: after = Math.min(before, m); break;
                case 3: after = Math.max(before, m); break;
                default: after = before * m; break;
            }
            int masked = withAlpha(data[i], unit(lerp(before, after, strength)));
            data[i] = back == null ? masked : over(back[i], masked, 1f, 0);
        }
        return bitmap(data, width, height);
    }

    private static Bitmap lookup(Bitmap[] sources, GraphDocument.Step step, int width, int height) {
        Bitmap source = first(sources);
        Bitmap lut = input(sources, 1);
        if (source == null || lut == null) {
            return source;
        }
        int[] data = pixels(source);
        int[] table = pixels(lut);
        int lutWidth = lut.getWidth();
        int lutHeight = lut.getHeight();
        int channel = whole(step.value(0), 0, 7);
        float row = clamp(step.value(1));
        float offset = bounded(step.value(2), -1e6f, 1e6f);
        float slope = bounded(step.value(3), -1e6f, 1e6f);
        float blend = clamp(step.value(4));
        boolean uvLine = step.value(5) >= .5f;
        float startX = uvLine ? clamp(step.value(6)) : 0f;
        float startY = uvLine ? clamp(step.value(7)) : row;
        float endX = uvLine ? clamp(step.value(8)) : 1f;
        float endY = uvLine ? clamp(step.value(9)) : row;
        float low = uvLine ? bounded(step.value(10), -1e6f, 1e6f) : 0f;
        float high = uvLine ? bounded(step.value(11), -1e6f, 1e6f) : 1f;
        LookupLine line = new LookupLine(table, lutWidth, lutHeight, startX, startY, endX, endY, low, high, offset, slope);
        // Individual bytes have only 256 possible coordinates. Luma and the
        // four-channel mean keep their fractional domain in the reference loop.
        int[] palette = null;
        if (channel >= 1 && channel <= 6 && data.length >= 256 &&
                EngineOptions.effective().mode != EngineOptions.COMPATIBLE) {
            palette = new int[256];
            for (int i = 0; i < 256; i++) palette[i] = line.at(i * INV_BYTE);
            if (NativeRaster.filter(NativeRaster.LOOKUP, data, data, width, height, palette,
                    channel, blend, uvLine ? 1 : 0)) return bitmap(data, width, height);
        }
        for (int i = 0; i < data.length; i++) {
            int pixel = data[i];
            int mapped;
            if (channel == 5 || channel == 6) {
                int r = palette != null ? palette[red(pixel)] : line.at(red(pixel) * INV_BYTE);
                int g = palette != null ? palette[green(pixel)] : line.at(green(pixel) * INV_BYTE);
                int b = palette != null ? palette[blue(pixel)] : line.at(blue(pixel) * INV_BYTE);
                int a = channel == 6 ? alpha(palette != null ? palette[alpha(pixel)] : line.at(alpha(pixel) * INV_BYTE))
                        : Math.min(alpha(r), Math.min(alpha(g), alpha(b)));
                mapped = color(a, red(r), green(g), blue(b));
            } else {
                mapped = palette == null ? line.at(maskChannel(pixel, channel == 7 ? 6 : channel))
                        : palette[(pixel >>> (channel == 4 ? 24 : (3 - channel) * 8)) & 255];
            }
            int coverage = channel >= 6 || uvLine ? alpha(mapped) : (alpha(pixel) * alpha(mapped) + 127) / 255;
            data[i] = mix(pixel, withAlpha(mapped, coverage), blend);
        }
        return bitmap(data, width, height);
    }

    private static final class LookupLine {
        final int[] table;
        final int width;
        final int height;
        final float startX;
        final float startY;
        final float endX;
        final float endY;
        final float low;
        final float high;
        final float offset;
        final float slope;

        LookupLine(int[] table, int width, int height, float startX, float startY, float endX, float endY,
                   float low, float high, float offset, float slope) {
            this.table = table;
            this.width = width;
            this.height = height;
            this.startX = startX;
            this.startY = startY;
            this.endX = endX;
            this.endY = endY;
            this.low = low;
            this.high = high;
            this.offset = offset;
            this.slope = slope;
        }

        int at(float value) {
            float fraction = indexFraction(value * slope + offset, low, high);
            return sample(table, width, height, lerp(startX, endX, fraction), lerp(startY, endY, fraction), CLAMP);
        }
    }

    private static Bitmap slope(Bitmap source, GraphDocument.Step step, int width, int height) {
        if (source == null) {
            return null;
        }
        int[] image = pixels(source);
        int[] result = new int[image.length];
        int distance = whole(step.value(0), 1, Math.max(width, height));
        float gain = bounded(step.value(1), -1e6f, 1e6f);
        int channel = whole(step.value(2), 0, 4);
        int mode = whole(step.value(3), 0, 2);
        float zero = bounded(step.value(4), -16f, 16f);
        int edge = whole(step.value(5), CLAMP, MIRROR);
        int verticalChannel = whole(step.value(6), 0, 7) - 1;
        if (verticalChannel < 0) verticalChannel = channel;
        boolean yUp = step.value(7) >= .5f;
        int method = whole(step.value(8), 0, 2);
        int previous = method == 2 ? 0 : distance;
        int following = method == 1 ? 0 : distance;
        for (int y = 0; y < height; y++) {
            int line = y * width;
            for (int x = 0; x < width; x++) {
                int left = slopePixel(image, width, height, x - previous, y, edge);
                int right = slopePixel(image, width, height, x + following, y, edge);
                int up = slopePixel(image, width, height, x, y - previous, edge);
                int down = slopePixel(image, width, height, x, y + following, edge);
                float dx = (maskChannel(right, channel) - maskChannel(left, channel)) * gain;
                float dy = (maskChannel(down, verticalChannel) - maskChannel(up, verticalChannel)) * gain;
                if (yUp) dy = -dy;
                int a = alpha(image[line + x]);
                float magnitude = (float) Math.sqrt(dx * dx + dy * dy);
                if (mode == 1) {
                    int mono = unit(magnitude);
                    result[line + x] = color(a, mono, mono, mono);
                } else if (mode == 2) {
                    float normal = 1f / (float) Math.sqrt(1 + magnitude * magnitude);
                    result[line + x] = color(a, unit(.5f - dx * normal / 2f),
                            unit(.5f - dy * normal / 2f), unit(.5f + normal / 2f));
                } else {
                    result[line + x] = color(a, unit(zero + dx / 2f), unit(zero + dy / 2f), 0);
                }
            }
        }
        return bitmap(result, width, height);
    }

    private static int slopePixel(int[] pixels, int width, int height, int x, int y, int edge) {
        if (x >= 0 && x < width && y >= 0 && y < height) return pixels[y * width + x];
        if (edge == TRANSPARENT) return 0;
        if (edge == REPEAT) return pixels[Math.floorMod(y, height) * width + Math.floorMod(x, width)];
        if (edge == MIRROR) return pixels[mirrorIndex(y, height) * width + mirrorIndex(x, width)];
        return pixels[Math.max(0, Math.min(height - 1, y)) * width + Math.max(0, Math.min(width - 1, x))];
    }

    private static int mirrorIndex(int coordinate, int size) {
        int period = size * 2;
        int phase = Math.floorMod(coordinate, period);
        return phase < size ? phase : period - 1 - phase;
    }

    private static Bitmap first(Bitmap[] sources) {
        return input(sources, 0);
    }

    private static Bitmap input(Bitmap[] sources, int index) {
        return index < sources.length ? sources[index] : null;
    }

    private static Bitmap fit(Bitmap source, int width, int height) {
        return fit(source, width, height, 0, true);
    }

    private static Bitmap fit(Bitmap source, int width, int height, int mode, boolean filter) {
        if (source != null && source.getWidth() == width && source.getHeight() == height) {
            return source;
        }
        return TopProgram.canvasFit(source, width, height, mode, 1f, 0f, 0f, filter);
    }

    private static Bitmap scale(Bitmap image, int width, int height, boolean filter) {
        return image.getWidth() == width && image.getHeight() == height ? image
                : Bitmap.createScaledBitmap(image, width, height, filter);
    }

    private static int[] reducedDimensions(int width, int height, int edge) {
        float scale = Math.min(1f, edge / (float) Math.max(width, height));
        return new int[]{Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale))};
    }

    static int[] pixels(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] result = new int[width * height];
        bitmap.getPixels(result, 0, width, 0, 0, width, height);
        return result;
    }

    static Bitmap bitmap(int[] values, int width, int height) {
        return Bitmap.createBitmap(values, width, height, Bitmap.Config.ARGB_8888);
    }

    private static int sample(int[] colors, int width, int height, float x, float y, int mode) {
        return sample(colors, width, height, x, y, mode, true);
    }

    static int sample(int[] colors, int width, int height, float x, float y, int mode, boolean linear) {
        if (mode == TRANSPARENT && (x < 0f || x > 1f || y < 0f || y > 1f)) {
            return 0;
        }
        if (mode == REPEAT || mode == MIRROR) {
            x = mode == REPEAT ? wrap(x) : mirrorCoordinate(x);
            y = mode == REPEAT ? wrap(y) : mirrorCoordinate(y);
        } else {
            x = clamp(x);
            y = clamp(y);
        }
        if (!linear) {
            return colors[Math.min((int) (y * height), height - 1) * width + Math.min((int) (x * width), width - 1)];
        }
        float u = x * width - .5f;
        float v = y * height - .5f;
        int left = (int) Math.floor(u);
        int top = (int) Math.floor(v);
        float fx = u - left;
        float fy = v - top;
        int x0 = textureIndex(left, width, mode);
        int x1 = textureIndex(left + 1, width, mode);
        int y0 = textureIndex(top, height, mode) * width;
        int y1 = textureIndex(top + 1, height, mode) * width;
        return mix(mix(colors[y0 + x0], colors[y0 + x1], fx),
                mix(colors[y1 + x0], colors[y1 + x1], fx), fy);
    }

    private static int textureIndex(int i, int size, int mode) {
        if (mode == REPEAT) {
            if (i < 0) return size - 1;
            if (i >= size) return 0;
        }
        return Math.max(0, Math.min(size - 1, i));
    }

    private static float clamp(float value) {
        return bounded(value, 0f, 1f);
    }

    private static float bounded(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int whole(float value, int min, int max) {
        return Math.max(min, Math.min(max, Math.round(value)));
    }

    private static float wrap(float value) {
        return (float) (value - Math.floor(value));
    }

    private static float mirrorCoordinate(float value) {
        float phase = wrap(value / 2f) * 2f;
        return phase > 1f ? 2f - phase : phase;
    }

    private static float lerp(float first, float second, float fraction) {
        return first + (second - first) * fraction;
    }

    private static float smooth(float value) {
        return value * value * (3f - 2f * value);
    }

    private static float softThreshold(float value, float low, float width) {
        float span = (low + width) - low;
        return span <= 0f ? (value > low ? 1f : 0f) : smooth(clamp((value - low) / span));
    }

    private static float indexFraction(float value, float low, float high) {
        return low == high ? (value >= high ? 1f : 0f) : clamp((value - low) / (high - low));
    }

    private static int unit(float value) {
        return Math.round(clamp(value) * 255f);
    }

    private static int color(int alpha, int red, int green, int blue) {
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    static int parameterColor(GraphDocument.Step step, int start) {
        return color(unit(step.value(start + 3)), unit(step.value(start)), unit(step.value(start + 1)),
                unit(step.value(start + 2)));
    }

    private static int alpha(int color) { return color >>> 24; }
    private static int red(int color) { return (color >>> 16) & 255; }
    private static int green(int color) { return (color >>> 8) & 255; }
    private static int blue(int color) { return color & 255; }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static float luminance(int color) {
        return (.2126f * red(color) + .7152f * green(color) + .0722f * blue(color)) * INV_BYTE;
    }

    private static float channel(int color, int channel) {
        switch (channel) {
            case 1: return red(color) * INV_BYTE;
            case 2: return green(color) * INV_BYTE;
            case 3: return blue(color) * INV_BYTE;
            case 4: return alpha(color) * INV_BYTE;
            default: return luminance(color);
        }
    }

    private static float maskChannel(int value, int channel) {
        switch (channel) {
            case 5: return (red(value) + green(value) + blue(value)) / 765f;
            case 6: return (red(value) + green(value) + blue(value) + alpha(value)) / 1020f;
            case 7: return Math.max(red(value), Math.max(green(value), blue(value))) * INV_BYTE;
            case 8: return Math.max(Math.max(red(value), green(value)), Math.max(blue(value), alpha(value))) * INV_BYTE;
            default: return channel(value, channel);
        }
    }

    static int mix(int first, int second, float fraction) {
        if (fraction <= 0f || first == second) return first;
        if (fraction >= 1f) return second;
        if (((first & second) >>> 24) == 255)
            return ImpactRaster.opaqueMix(first, second, fraction);
        int a1 = alpha(first);
        int a2 = alpha(second);
        int resultAlpha = Math.round(lerp(a1, a2, fraction));
        if (resultAlpha == 0) return 0;
        if (a1 != a2) {
            fraction = a2 * fraction / lerp(a1, a2, fraction);
        }
        return color(resultAlpha, Math.round(lerp(red(first), red(second), fraction)),
                Math.round(lerp(green(first), green(second), fraction)),
                Math.round(lerp(blue(first), blue(second), fraction)));
    }

    private static Bitmap cache(TopProgram.Session session, TopProgram.Operation op, Bitmap[] sources,
                                int width, int height, long ms) {
        GraphDocument.Step step = op.step;
        Bitmap input = fit(first(sources), width, height);
        if (step.value(5) >= .5f) {
            session.clearHistory(op.id);
            return input;
        }
        int count = whole(step.value(0), 1, 120);
        int[] dimensions = historyDimensions(width, height, count);
        String key = historyKey(op, width, height) + ":" + count;
        List<Bitmap> frames = session.history(op.id, key, ms);
        int stride = whole(step.value(3), 1, 120);
        boolean captured = (frames.isEmpty() || step.value(2) < .5f) && session.sampleHistory(key, ms, stride);
        if (captured) session.remember(key, frames, scale(input, dimensions[0], dimensions[1], true), count);
        if (frames.isEmpty()) return input;
        float age = Math.min(frames.size() - 1, Math.abs(step.value(1)));
        boolean interpolate = step.value(4) >= .5f;
        int firstAge = interpolate ? (int) age : Math.round(age);
        Bitmap newest = captured && firstAge == 0 ? input
                : scale(frames.get(ageIndex(frames, firstAge)), width, height, true);
        float fraction = age - firstAge;
        if (!interpolate || fraction == 0f) return newest;
        Bitmap older = scale(frames.get(ageIndex(frames, firstAge + 1)), width, height, true);
        int[] output = pixels(newest);
        int[] delayed = pixels(older);
        for (int i = 0; i < output.length; i++) output[i] = mix(output[i], delayed[i], fraction);
        return bitmap(output, width, height);
    }

    private static Bitmap feedback(TopProgram.Session session, TopProgram.Operation op, Bitmap[] sources,
                                   int width, int height, long ms) {
        String key = historyKey(op, width, height);
        List<Bitmap> frames = session.history(op.id, key, ms);
        Bitmap primary = first(sources);
        Bitmap seed = input(sources, 1);
        boolean startWithSeed = op.step.value(5) >= .5f || frames.isEmpty();
        Bitmap input = fit(primary, width, height);
        Bitmap output = input;
        float decay = clamp(op.step.value(0));
        if (startWithSeed && primary == null && seed != null) {
            output = fit(seed, width, height);
        } else if (decay > 0f) {
            Bitmap previous = startWithSeed ? seed : frames.get(frames.size() - 1);
            Bitmap prior = previous == null ? null : fit(previous, width, height);
            if (prior != null) {
                Matrix matrix = feedbackTransform(op.step, width, height);
                Bitmap shifted = prior;
                if (!matrix.isIdentity()) {
                    shifted = TopProgram.blank(width, height);
                    new Canvas(shifted).drawBitmap(prior, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
                }
                int[] fresh = pixels(input);
                int[] trail = pixels(shifted);
                for (int i = 0; i < fresh.length; i++) {
                    fresh[i] = mix(fresh[i], trail[i], decay);
                }
                output = bitmap(fresh, width, height);
            }
        }
        int[] dimensions = historyDimensions(width, height, 1);
        session.remember(key, frames, scale(output, dimensions[0], dimensions[1], true), 1);
        return output;
    }

    static Bitmap feedbackPrevious(Bitmap previous, GraphDocument.Step step) {
        int width = previous.getWidth();
        int height = previous.getHeight();
        int alpha = unit(step.value(0));
        if (alpha == 0) return TopProgram.blank(width, height);
        Matrix matrix = feedbackTransform(step, width, height);
        if (alpha == 255 && matrix.isIdentity()) return previous;
        Bitmap output = TopProgram.blank(width, height);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        paint.setAlpha(alpha);
        new Canvas(output).drawBitmap(previous, matrix, paint);
        return output;
    }

    private static Matrix feedbackTransform(GraphDocument.Step step, int width, int height) {
        Matrix matrix = new Matrix();
        float scale = bounded(step.value(1), -16f, 16f);
        matrix.postScale(scale, scale, width * .5f, height * .5f);
        matrix.postRotate(step.value(2) % 360f, width * .5f, height * .5f);
        matrix.postTranslate(bounded(step.value(3), -16f, 16f) * width,
                bounded(step.value(4), -16f, 16f) * height);
        return matrix;
    }

    private static Bitmap timeMachine(TopProgram.Session session, TopProgram.Operation op, Bitmap[] sources,
                                      int width, int height, long ms) {
        int count = whole(op.step.value(0), 1, 120);
        int[] dimensions = historyDimensions(width, height, count);
        int workWidth = dimensions[0];
        int workHeight = dimensions[1];
        String key = historyKey(op, width, height) + ":" + count;
        List<Bitmap> frames = session.history(op.id, key, ms);
        Bitmap input = fit(first(sources), width, height);
        session.remember(key, frames, scale(input, workWidth, workHeight, true), count);
        int delay = whole(op.step.value(1), 0, 119);
        if (frames.size() <= 1 || delay == 0) {
            return input;
        }
        Bitmap map = input(sources, 1);
        if (map == null) {
            return scale(frames.get(ageIndex(frames, delay)), width, height, true);
        }
        int available = Math.min(delay, frames.size() - 1);
        int[] ages = pixels(fit(map, workWidth, workHeight));
        int[] output = new int[workWidth * workHeight];
        int[][] rows = new int[available + 1][];
        int[] loadedRow = new int[rows.length];
        Arrays.fill(loadedRow, -1);
        boolean inverted = op.step.value(2) >= .5f;
        for (int y = 0; y < workHeight; y++) {
            int offset = y * workWidth;
            for (int x = 0; x < workWidth; x++) {
                int tone = ages[offset + x];
                float amount = luminance(tone) * (tone >>> 24) / 255f;
                int age = Math.min(available, Math.round((inverted ? 1f - amount : amount) * delay));
                if (loadedRow[age] != y) {
                    if (rows[age] == null) rows[age] = new int[workWidth];
                    Bitmap frame = frames.get(ageIndex(frames, age));
                    frame.getPixels(rows[age], 0, workWidth, 0, y, workWidth, 1);
                    loadedRow[age] = y;
                }
                output[offset + x] = rows[age][x];
            }
        }
        return scale(bitmap(output, workWidth, workHeight), width, height, true);
    }

    private static int[] historyDimensions(int width, int height, int frames) {
        double scale = Math.min(1d, Math.sqrt(HISTORY_PIXELS / ((double) width * height * frames)));
        return new int[]{Math.max(1, (int) Math.round(width * scale)),
                Math.max(1, (int) Math.round(height * scale))};
    }

    private static String historyKey(TopProgram.Operation op, int width, int height) {
        return op.id + ":" + width + ":" + height + ":" + op.inputs.hashCode();
    }

    private static int ageIndex(List<Bitmap> frames, int age) {
        return Math.max(0, frames.size() - 1 - age);
    }

    private static Bitmap opticalFlow(TopProgram.Session session, TopProgram.Operation op, Bitmap[] sources,
                                      int width, int height, long ms) {
        GraphDocument.Step step = op.step;
        float scale = Math.min(1f, 144f / Math.max(width, height));
        int sampleWidth = Math.max(1, Math.round(width * scale));
        int sampleHeight = Math.max(1, Math.round(height * scale));
        boolean manual = step.value(9) >= .5f;
        long time = manual ? Math.round(step.value(10) * 1000d) : ms;
        String key = historyKey(op, width, height) + (manual ? ":manual" : ":timeline");
        long beforeTime = session.historyTime(key);
        List<Bitmap> frames = session.history(op.id, key, time);
        Bitmap sample = fit(first(sources), sampleWidth, sampleHeight);
        Bitmap previous = frames.isEmpty() ? null : frames.get(0);
        if (beforeTime != time || previous == null) session.remember(key, frames, sample, 1);
        int mode = whole(step.value(4), 0, 2);
        int grid = 1 << Math.max(0, whole(step.value(5), 0, 3) - 1);
        int outWidth = Math.max(1, (width + grid - 1) / grid);
        int outHeight = Math.max(1, (height + grid - 1) / grid);
        int neutral = mode == 0 ? color(255, 128, 128, 0) : Color.BLACK;
        if (previous == null || previous == sample || time == beforeTime) {
            Bitmap result = TopProgram.blank(outWidth, outHeight);
            result.eraseColor(neutral);
            return result;
        }
        int[] before = flowLuma(pixels(previous));
        int[] after = flowLuma(pixels(sample));
        int[] output = new int[sampleWidth * sampleHeight];
        int block = whole(step.value(1), 3, 32);
        int radius = whole(step.value(0), 1, 24);
        float sensitivity = clamp(step.value(2));
        float gain = bounded(step.value(3), 0f, 32f);
        float gainY = gain * bounded(step.value(8), 0f, 32f);
        boolean velocity = manual || step.value(11) >= .5f;
        float divisor = velocity ? (float) Math.max(.001d, (time - (double) beforeTime) / 1000d) * sampleWidth
                : radius;
        int quality = whole(step.value(6), 0, 2);
        boolean costOutput = mode == 0 && step.value(7) >= .5f;
        FlowMatch best = new FlowMatch();
        float[] hue = new float[]{0f, 1f, 0f};
        int stride = Math.max(1, block / (quality == 0 ? 3 : quality == 2 ? 6 : 4));
        int searchStep = quality == 0 ? Math.max(2, (2 * radius + 7) / 8)
                : quality == 2 ? (radius <= 12 ? 1 : (2 * radius + 15) / 16)
                : radius <= 8 ? 1 : (2 * radius + 9) / 10;
        for (int y = 0; y < sampleHeight; y += block) {
            int bottom = Math.min(sampleHeight, y + block);
            for (int x = 0; x < sampleWidth; x += block) {
                int right = Math.min(sampleWidth, x + block);
                int samples = ((right - x + stride - 1) / stride) * ((bottom - y + stride - 1) / stride);
                int stationary = flowError(before, after, sampleWidth, x, y, right, bottom,
                        0, 0, stride, Integer.MAX_VALUE);
                int pixel = neutral;
                int error = stationary;
                if (stationary > sensitivity * 255f * samples && (gain > 0f || costOutput)) {
                    best.reset(stationary);
                    int minX = Math.max(-radius, -x);
                    int maxX = Math.min(radius, sampleWidth - right);
                    int minY = Math.max(-radius, -y);
                    int maxY = Math.min(radius, sampleHeight - bottom);
                    for (int dy = minY; dy <= maxY; dy += searchStep) {
                        for (int dx = minX; dx <= maxX; dx += searchStep) {
                            best.test(before, after, sampleWidth, x, y, right, bottom, dx, dy, stride);
                        }
                    }
                    if (searchStep > 1) {
                        int coarseX = best.dx;
                        int coarseY = best.dy;
                        int refine = searchStep - 1;
                        for (int dy = Math.max(minY, coarseY - refine); dy <= Math.min(maxY, coarseY + refine); dy++) {
                            for (int dx = Math.max(minX, coarseX - refine); dx <= Math.min(maxX, coarseX + refine); dx++) {
                                best.test(before, after, sampleWidth, x, y, right, bottom, dx, dy, stride);
                            }
                        }
                    }
                    error = best.error;
                    if (stationary - best.error > Math.max(.002f, sensitivity * .35f) * 255f * samples) {
                        float horizontal = -best.dx * gain / divisor;
                        float vertical = (velocity ? best.dy : -best.dy) * gainY / divisor;
                        pixel = flowColor(horizontal, vertical, mode, hue);
                    }
                }
                if (costOutput) pixel = (pixel & 0xFFFFFF00) | Math.round(error / (float) samples);
                for (int row = y; row < bottom; row++) {
                    Arrays.fill(output, row * sampleWidth + x, row * sampleWidth + right, pixel);
                }
            }
        }
        Bitmap vectors = bitmap(output, sampleWidth, sampleHeight);
        return scale(vectors, outWidth, outHeight, false);
    }

    private static int[] flowLuma(int[] image) {
        for (int i = 0; i < image.length; i++) {
            int pixel = image[i];
            image[i] = Math.round(luminance(pixel) * (pixel >>> 24));
        }
        return image;
    }

    private static int flowError(int[] before, int[] after, int width, int left, int top,
                                 int right, int bottom, int dx, int dy, int stride, int stop) {
        int shift = dy * width + dx;
        int difference = 0;
        for (int y = top; y < bottom; y += stride) {
            int from = y * width + left;
            int to = y * width + right;
            for (int position = from; position < to; position += stride) {
                difference += Math.abs(after[position] - before[position + shift]);
            }
            if (difference > stop) {
                break;
            }
        }
        return difference;
    }

    private static int flowColor(float x, float y, int mode, float[] hue) {
        float magnitude = clamp((float) Math.hypot(x, y));
        if (mode == 0) {
            return color(255, unit(.5f + x * .5f), unit(.5f + y * .5f), 0);
        }
        if (mode == 1) {
            int level = unit(magnitude);
            return color(255, level, level, level);
        }
        hue[0] = ((float) Math.toDegrees(Math.atan2(y, x)) + 360f) % 360f;
        hue[2] = magnitude;
        return Color.HSVToColor(hue);
    }

    private static final class FlowMatch {
        int dx;
        int dy;
        int error;

        void reset(int stationary) {
            dx = 0;
            dy = 0;
            error = stationary;
        }

        void test(int[] before, int[] after, int width, int x, int y, int right, int bottom,
                  int candidateX, int candidateY, int stride) {
            int distance = flowError(before, after, width, x, y, right, bottom,
                    candidateX, candidateY, stride, error);
            int candidateLength = candidateX * candidateX + candidateY * candidateY;
            if (distance < error || (distance == error && candidateLength < dx * dx + dy * dy)) {
                error = distance;
                dx = candidateX;
                dy = candidateY;
            }
        }
    }
}
