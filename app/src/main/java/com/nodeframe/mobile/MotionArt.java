package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;

import org.json.JSONObject;

import java.util.*;

/**
 * Vector renderer used by the template shelf, graph input, preview and exporter. All coordinates
 * are derived from the requested output size and the clip clock.
 */
abstract class MotionArt {
    private static final float TAU = (float) (Math.PI * 2);
    private static final String[] FACES = {
        "sans-serif-black",
        "sans-serif",
        "serif",
        "monospace",
        "sans-serif-condensed",
        "sans-serif-light"
    };
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    final Path path = new Path();
    final Canvas cv;
    final int clock, keyFrame;
    final float[] bands;
    final JSONObject art;
    final String id, text, sub;
    final float w, h, unit, size, progress, time, phase, stroke, spacing, shadow, amount;
    final int ink, accent, font;
    final String ease;
    final float linear;

    static Bitmap render(JSONObject art, int clock, int fps, int width, int height, float[] bands) {
        return render(art, clock, clock, fps, width, height, bands);
    }

    static Bitmap render(
            JSONObject art,
            int clock,
            int keyFrame,
            int fps,
            int width,
            int height,
            float[] bands) {
        Bitmap out = TimelineRenderer.blank(width, height);
        drawOn(new Canvas(out), art, clock, keyFrame, fps, width, height, bands);
        return out;
    }

    static void tile(Canvas canvas, JSONObject art, int clock, int fps, int width, int height) {
        drawOn(canvas, art, clock, clock, fps, width, height, null);
    }

    static void drawOn(
            Canvas canvas,
            JSONObject art,
            int sourceFrame,
            int clock,
            int fps,
            int width,
            int height,
            float[] bands) {
        JSONObject repeat = art.optJSONObject("repeater");
        if (repeat == null) {
            new MotionStudio(canvas, art, sourceFrame, clock, fps, width, height, bands).draw();
            return;
        }
        // Repeat vectors in the same canvas. Delay offsets only the local artwork clock.
        int n = Math.round(control(repeat, "copies", 8, 2, 24, clock, bands));
        int columns = Math.round(control(repeat, "columns", 4, 1, n, clock, bands));
        int rows = (n + columns - 1) / columns;
        int lag = Math.max(0, Math.min(600, repeat.optInt("lag")));
        float radius =
                control(repeat, "spread", .33f, 0, 3, clock, bands) * Math.min(width, height);
        float zoom = control(repeat, "zoom", .34f, .001f, 4, clock, bands);
        float endScale = control(repeat, "endScale", 1, 0, 4, clock, bands);
        float spin = control(repeat, "spin", 0, -3600, 3600, clock, bands);
        float turns = control(repeat, "turns", 1.5f, -8, 8, clock, bands);
        float angle = control(repeat, "angle", 0, -36000, 36000, clock, bands) / 360;
        String layout = repeat.optString("layout", "Ring");
        for (int i = 0; i < n; i++) {
            int t = sourceFrame - lag * i;
            if (t < 0) break;
            float u = i / (n - 1f), x, y;
            if (layout.equals("Row") || layout.equals("Grid")) {
                float dx, dy;
                if (layout.equals("Row")) {
                    dx = (2 * u - 1) * radius;
                    dy = 0;
                } else {
                    int row = i / columns;
                    int widthInRow = Math.min(n - row * columns, columns);
                    float gap = radius * 2 / (Math.max(columns, rows) - 1);
                    dx = (i % columns - (widthInRow - 1) * .5f) * gap;
                    dy = (row - (rows - 1) * .5f) * gap;
                }
                x = dx * cos(angle) - dy * sin(angle);
                y = dx * sin(angle) + dy * cos(angle);
            } else {
                boolean spiral = layout.equals("Spiral");
                float a = angle - .25f + (spiral ? u * turns : i / (float) n),
                        d = spiral ? radius * u : radius;
                x = cos(a) * d;
                y = sin(a) * d;
            }
            float factor = zoom * (1 + (endScale - 1) * u);
            if (factor <= 0) continue;
            canvas.save();
            canvas.translate(width * .5f + x, height * .5f + y);
            canvas.rotate(i * spin);
            canvas.scale(factor, factor);
            canvas.translate(-width * .5f, -height * .5f);
            new MotionStudio(canvas, art, t, clock - lag * i, fps, width, height, bands).draw();
            canvas.restore();
        }
    }

    MotionArt(
            Canvas canvas,
            JSONObject data,
            int frame,
            int at,
            int fps,
            int width,
            int height,
            float[] audio) {
        cv = canvas;
        art = data;
        clock = frame;
        keyFrame = at;
        bands = audio;
        w = width;
        h = height;
        unit = Math.min(w, h);
        id = art.optString("style");
        text = DataTable.caption(art.optJSONObject("table"),clock,art.optString("text"));
        sub = art.optString("sub");
        ink = art.optInt("color", MotionClip.LIGHT);
        accent = art.optInt("accent", MotionClip.MINT);
        font = Math.max(0, Math.min(5, art.optInt("font")));
        size = v("size", .2f, .005f, 3) * unit;
        stroke = v("stroke", 0, 0, .4f);
        shadow = v("shadow", 0, 0, .25f);
        spacing = v("spacing", 0, -.12f, 1);
        amount = v("amount", 1, 0, 3);
        ease = art.optString("ease", "Smooth");
        int start = Math.max(0, art.optInt("delay"));
        time = Math.max(0, frame - start) / (float) Math.max(1, fps);
        phase = time * v("speed", 1, -30, 30) + v("phase", 0, -100, 100);
        int n = Math.max(0, art.optInt("intro", fps));
        float t = n < 2 ? 1 : Math.max(0, frame - start) / (float) (n - 1);
        if (n >= 2 && art.optInt("repeat") == 1)
            t = Math.max(0, frame - start) % n / (float) (n - 1);
        if (n >= 2 && art.optInt("repeat") == 2) t = 1 - Math.abs(1 - t % 2);
        linear = clamp(v("progress", clamp(t), 0, 1));
        progress = ease(ease, linear);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    final float v(String k, float d, float low, float high) {
        return control(art, k, d, low, high, keyFrame, bands);
    }

    private static float control(
            JSONObject owner, String k, float d, float low, float high, int clock, float[] bands) {
        float x = value(owner, k, d, clock, bands);
        return Float.isFinite(x) ? Math.max(low, Math.min(high, x)) : d;
    }

    static int alpha(int c, float a) {
        return (c & 0xffffff) | (Math.round((c >>> 24) * clamp(a)) << 24);
    }

    static float sin(float phase) {
        return (float) Math.sin(TAU * phase);
    }

    static float cos(float phase) {
        return (float) Math.cos(TAU * phase);
    }

    static float fract(float x) {
        return x - (float) Math.floor(x);
    }

    final void brush(int col, float thickness) {
        p.setColor(col);
        p.setStyle(thickness > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
        if (thickness > 0) p.setStrokeWidth(Math.max(.45f, thickness));
    }

    final void dot(float x, float y, float r, int c, float line) {
        if (r <= 0) return;
        brush(c, line);
        cv.drawCircle(x, y, r, p);
    }

    final void line(float x, float y, float u, float z, int c, float thickness) {
        if (thickness <= 0) return;
        brush(c, thickness);
        cv.drawLine(x, y, u, z, p);
    }

    final void box(float x, float y, float width, float height, float r, int c, float thickness) {
        if (width <= 0 || height <= 0) return;
        brush(c, thickness);
        cv.drawRoundRect(x, y, x + width, y + height, r, r, p);
    }

    final void arc(float r, float angle, float span, float thick, int color) {
        if (r <= 0 || span <= 0 || thick <= 0) return;
        brush(color, thick);
        cv.drawArc(-r, -r, r, r, angle, span, false, p);
    }

    final void face(int style, float pixels) {
        p.setTypeface(
                Typeface.create(
                        FACES[style],
                        art.optBoolean("italic") ? Typeface.ITALIC : Typeface.NORMAL));
        p.setTextSize(Math.max(.25f, pixels));
    }

    final void label(
            String s,
            float x,
            float y,
            float pixels,
            float width,
            int color,
            Paint.Align align,
            int style) {
        if (s.isEmpty() || pixels <= 0 || width <= 0) return;
        face(style, pixels);
        float measured = p.measureText(s);
        if (measured > width) p.setTextSize(pixels * width / measured);
        p.setTextAlign(align);
        brush(color, 0);
        cv.drawText(s, x, y - (p.ascent() + p.descent()) * .5f, p);
    }

    abstract void studio(int group);

    final void draw() {
        if (clock < art.optInt("delay")) return;
        cv.save();
        cv.translate(w * .5f, h * .5f);
        int group = MotionClip.group(art);
        switch (group) {
            case 0, MotionClip.TYPE -> type();
            case 1 -> shape();
            case 2 -> pattern();
            case 3 -> info();
            default -> studio(group);
        }
        cv.restore();
    }

    private LetterField field;

    private void type() {
        String[] lines = text.split("\\n", -1);
        int rows = Math.min(5, lines.length);
        field = art.optBoolean("letterField") ? new LetterField(this, lines, rows) : null;
        float distance = v("leading", 1.14f, .5f, 3);
        float px = Math.min(size, h * .93f / (1 + (rows - 1) * distance));
        float tracking = spacing + (id.equals("tracking") ? (1 - progress) * .48f * amount : 0);
        int total = 0;
        face(font, px);
        float widest = 0;
        for (int i = 0; i < rows; i++) {
            int n = field == null ? lines[i].codePointCount(0, lines[i].length()) : field.units[i].length;
            total += n;
            widest = Math.max(widest, field == null
                    ? p.measureText(lines[i]) + Math.max(0, n - 1) * tracking * px
                    : field.lineWidth(p, i, tracking * px));
        }
        if (widest > w * .91f) px *= w * .91f / widest;
        face(font, px);
        p.setTextAlign(Paint.Align.LEFT);
        float baseline = -(p.ascent() + p.descent()) * .5f;
        int align = art.optInt("align", 1);
        float stagger = v("stagger", .64f, 0, .96f);
        int index = 0, shown = Math.round(clamp(progress) * total);
        for (int l = 0; l < rows; l++) {
            String row = lines[l];
            int len = field == null ? row.codePointCount(0, row.length()) : field.units[l].length;
            float width = field == null ? p.measureText(row) + Math.max(0, len - 1) * tracking * px
                    : field.lineWidth(p, l, tracking * px);
            float x = align == 0 ? -w * .45f : align == 2 ? w * .45f - width : -width * .5f;
            float y = (l - (rows - 1) * .5f) * px * distance;
            float word = 0;
            if (field != null) {
                field.begin(l, index);
                index += len;
            }
            if (id.equals("wipe")) {
                float end = x + width * clamp(progress);
                cv.save();
                cv.clipRect(x - px * .08f, y - px, end, y + px);
                glyph(row, x, y + baseline, px, ink, tracking);
                cv.restore();
                if (linear < 1)
                    box(end - px * .05f, y - px * .45f, px * .1f, px * .91f, px * .02f, accent, 0);
                continue;
            }
            if (id.equals("outline")) {
                brush(accent, Math.max(.7f, px * Math.max(.003f, stroke)));
                run(row, x, y + baseline, px, tracking);
                cv.save();
                cv.clipRect(
                        x - px * .08f,
                        y + (.6f - 1.2f * clamp(progress)) * px,
                        x + width + .1f * px,
                        y + .7f * px);
                brush(ink, 0);
                run(row, x, y + baseline, px, tracking);
                cv.restore();
                continue;
            }
            if (id.equals("tracking")) {
                glyph(row, x, y + baseline, px, alpha(ink, progress * 3), tracking);
                continue;
            }
            if (id.equals("ticker")) {
                if (!row.isEmpty()) {
                    float step = Math.max(px, width + px * .97f);
                    float left = -w * .5f - step * fract(phase * .34f);
                    for (int i = 0; i < 80 && left < w * .5f; i++, left += step) {
                        glyph(row, left, y + baseline, px, alpha(ink, progress), tracking);
                        dot(left + width + px * .46f, y, px * .091f, alpha(accent, progress), 0);
                    }
                }
                continue;
            }
            if (id.equals("karaoke")) {
                glyph(row, x, y + baseline, px, alpha(ink, .55f), tracking);
                float next = clamp(clamp(progress) * rows - l);
                cv.save();
                cv.clipRect(x - px * .08f, y - px, x + width * next + px * .05f, y + px);
                glyph(row, x, y + baseline, px, accent, tracking);
                cv.restore();
                if (next > 0 && next < 1)
                    dot(x + width * next, y + px * .58f, px * .04f, accent, 0);
                continue;
            }
            float cursor = x;
            if (field != null) {
                field.whole = false;
                index = field.start;
            }
            for (int j = 0; j < row.length(); ) {
                String ch = field == null ? row.substring(j, row.offsetByCodePoints(j, 1))
                        : field.units[l][index - field.start];
                int end = j + ch.length();
                boolean space = Character.isWhitespace(row.codePointAt(j));
                if (j == 0 || Character.isWhitespace(row.codePointBefore(j))) word = index;
                float position = id.equals("words") ? word : index;
                float start = stagger * position / Math.max(1, total - 1);
                float t = clamp((linear - start) / (1 - stagger));
                float a = ease(ease, t);
                float advance = p.measureText(ch);
                float cy = y, scale = 1, turn = 0, dx = 0, xScale = 1;
                int fill = ink;
                switch (id) {
                    case "scramble" -> {
                        if (a < .97f) {
                            String symbols = "1A2B3C4D5E6F7X8Y9Z0@#*";
                            int k =
                                    (int)
                                                    (random(index * 471 + (int) (phase * 16))
                                                            * symbols.length())
                                            % symbols.length();
                            ch = symbols.substring(k, k + 1);
                            fill = accent;
                            a = .75f;
                        }
                    }
                    case "fliptype" -> {
                        xScale = cos(.5f * (1 - a));
                        turn = amount * 18 * (a - 1);
                        fill = TopRaster.mix(accent, ink, a);
                    }
                    case "splittext" -> {
                        boolean even = rows == 1 ? index % 2 == 0 : l % 2 == 0;
                        dx = (even ? -1 : 1) * w * amount * (1 - a) * .53f;
                        fill = even ? ink : accent;
                    }
                    case "fan" -> {
                        float u = j / (float) Math.max(1, row.length() - 1) - .5f;
                        turn = u * (1 - a) * 175 * amount;
                        cy -= (1 - a) * px * (1 - Math.abs(u));
                        dx = -width * u * (1 - a);
                        fill = TopRaster.mix(accent, ink, a);
                    }
                    case "drop" -> {
                        cy -= amount * px * (1 - a) * 1.6f;
                        scale = 1 + .22f * sin(t * 2) * (1 - t);
                        fill = TopRaster.mix(accent, ink, a);
                    }
                    case "arcText" -> {
                        float u = j / (float) Math.max(1, row.length() - 1) - .5f;
                        float bend = v("bend", .72f, -1, 1) * amount;
                        cy += width * (u * u - .115f) * bend;
                        turn = (float) Math.toDegrees(Math.atan(2 * u * bend));
                        cy += px * (1 - a);
                        fill = TopRaster.mix(ink, accent, .5f + .5f * sin(phase * .7f + u * .88f));
                    }
                    case "type" -> {
                        a = index < shown ? 1 : 0;
                        if (a == 1) cursor = x + advance + tracking * px;
                    }
                    case "wave" ->
                            cy +=
                                    px
                                            * amount
                                            * (.22f * sin(index * .092f - phase) + .33f * (1 - a));
                    case "cascade" -> cy += px * amount * (1 - a) * .84f;
                    case "words" -> {
                        scale = .5f + .5f * a + .25f * sin(t * .5f) * amount;
                        cy += (1 - a) * px * .23f;
                    }
                    case "echo" -> {
                        float delta = (.055f + .038f * sin(phase + index * .064f)) * amount * px;
                        brush(alpha(accent, a), 0);
                        cv.drawText(ch, x - delta, cy + baseline + delta, p);
                        brush(alpha(0xff32e7ff, a), 0);
                        cv.drawText(ch, x + delta, cy + baseline - delta, p);
                    }
                }
                if (!space && a > 0) {
                    cv.save();
                    cv.translate(x + advance * .5f + dx, cy);
                    if (field != null) fill = field.apply(cv, index, px, fill);
                    if (turn != 0) cv.rotate(turn);
                    cv.scale(scale * xScale, scale);
                    glyph(ch, -advance * .5f, baseline, px, alpha(fill, a), 0);
                    cv.restore();
                }
                index++;
                j = end;
                x += advance + tracking * px;
            }
            if (id.equals("type")
                    && shown >= index - len
                    && (shown < index || l == rows - 1)
                    && (linear < 1 || fract(phase * 1.7f) < .54f))
                box(cursor + px * .04f, y - .43f * px, px * .057f, px * .86f, 0, accent, 0);
        }
    }

    private void run(String row, float x, float y, float px, float tracking) {
        if (field != null && field.whole) {
            field.draw(cv, p, x, y, px, tracking);
            return;
        }
        if (tracking == 0) {
            cv.drawText(row, x, y, p);
            return;
        }
        for (int i = 0; i < row.length(); ) {
            int end = row.offsetByCodePoints(i, 1);
            String ch = row.substring(i, end);
            cv.drawText(ch, x, y, p);
            x += p.measureText(ch) + tracking * px;
            i = end;
        }
    }

    private void glyph(String row, float x, float y, float px, int color, float tracking) {
        if (shadow > 0) {
            brush(alpha(0xff050617, .58f * (color >>> 24) / 255f), 0);
            run(row, x + shadow * px, y + shadow * px, px, tracking);
        }
        if (stroke > 0) {
            brush(alpha(accent, (color >>> 24) / 255f), stroke * px * 2);
            run(row, x, y, px, tracking);
        }
        brush(color, 0);
        run(row, x, y, px, tracking);
    }

    private void shape() {
        float r = .5f * size, sw = size * stroke;
        float t = clamp(progress);
        if (t <= 0) return;
        if (!id.equals("ring") && !id.equals("underline") && !id.equals("arrow"))
            cv.scale(progress, progress);
        float width = v("width", 1, .05f, 4);
        float trim = v("trim", 1, 0, 1);
        switch (id) {
            case "disc" -> {
                cv.scale(width, 1);
                dot(0, 0, r, ink, sw);
            }
            case "box" ->
                    box(-r * width, -r, r * 2 * width, 2 * r, r * v("round", .33f, 0, 1), ink, sw);
            case "star", "polygon" -> {
                int n = Math.round(v("points", 5, 3, 36));
                boolean star = id.equals("star");
                if (star) n *= 2;
                float inset = v("inset", .46f, .04f, 1);
                path.reset();
                for (int i = 0; i < n; i++) {
                    float a = i / (float) n - .25f;
                    float d = star && i % 2 != 0 ? r * inset : r;
                    float x = cos(a) * d * width, y = sin(a) * d;
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                brush(ink, sw);
                cv.drawPath(path, p);
            }
            case "ring" -> {
                float sweep = 360 * t * trim;
                float angle = -90 + 360 * v("offset", 0, -2, 2);
                arc(r, angle, sweep, Math.max(1, sw), ink);
                if (art.optBoolean("tip", true))
                    dot(
                            r * cos((angle + sweep) / 360),
                            r * sin((angle + sweep) / 360),
                            Math.max(sw * .74f, r * .06f),
                            accent,
                            0);
            }
            case "arrow" -> {
                float x = r * width * (2 * trim * t - 1);
                float head = r * .53f * v("head", 1, .1f, 2) * clamp(t * 3);
                float thickness = Math.max(.6f, sw);
                line(-r * width, 0, x, 0, ink, thickness);
                line(x - head, -head * .79f, x, 0, ink, thickness);
                line(x - head, head * .79f, x, 0, ink, thickness);
            }
            case "underline" -> {
                path.reset();
                int n = Math.max(2, Math.round(96 * t * trim));
                for (int i = 0; i <= n; i++) {
                    float u = t * trim * i / n;
                    float x = (u - .5f) * size * width * 1.6f;
                    float y =
                            amount
                                    * size
                                    * (.17f * (u - .5f) * (u - .5f)
                                            - .048f * sin(u * .8f)
                                            + .008f * sin(u * 3));
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                brush(ink, Math.max(.5f, sw));
                cv.drawPath(path, p);
            }
            case "cross" -> {
                dot(0, 0, r * .045f, accent, 0);
                dot(0, 0, .725f * r, ink, r * .023f);
                for (int i = 0; i < 4; i++) {
                    line(.44f * r, 0, r, 0, ink, .044f * r);
                    arc(.97f * r, 30, 30, .036f * r, accent);
                    cv.rotate(90);
                }
            }
        }
    }

    static float random(int i) {
        int x = i * 747796405 + 0x9e3779b9;
        x ^= x >>> 15;
        x *= 0x85ebca6b;
        x ^= x >>> 13;
        return (x & 65535) / 65536f;
    }

    private void pattern() {
        int n = Math.round(v("count", 12, 2, 96));
        float r = size * .5f;
        float scale = v("weight", 1, .08f, 5);
        float q = phase * .28f;
        float t = clamp(progress);
        float radius = v("spread", 1, .03f, 3);
        if (id.equals("dots")) n = Math.min(32, n);
        if (id.equals("ribbon")) n = Math.min(32, n);
        if (t == 0) return;
        cv.scale(progress, progress);
        for (int i = 0; i < n; i++) {
            float u = i / (n - 1f), a = i / (float) n;
            int color = TopRaster.mix(ink, accent, u);
            switch (id) {
                case "burst" -> {
                    float d = q * .3f + a;
                    float min = r * radius * (.54f + .13f * amount * sin(a * 3 + phase));
                    float end = r * radius * (i % 2 == 0 ? 1.18f : .86f);
                    line(
                            cos(d) * min,
                            sin(d) * min,
                            cos(d) * end,
                            sin(d) * end,
                            color,
                            scale * r * .083f);
                }
                case "orbit" -> {
                    if (i == 0) dot(0, 0, r * radius, alpha(ink, .3f), r * .012f);
                    float d = q + a;
                    dot(
                            r * radius * cos(d),
                            r * radius * sin(d),
                            r * scale * (.04f + .16f * u * u),
                            color,
                            0);
                }
                case "dots" -> {
                    int rows = Math.max(3, Math.round(n * .56f));
                    for (int j = 0; j < rows; j++) {
                        float b = j / (rows - 1f);
                        float k = .5f + .5f * sin(u * 1.12f + b * .49f - phase * .79f);
                        dot(
                                (u - .5f) * size * radius * 1.68f,
                                (b - .5f) * size * radius + amount * .07f * r * sin(q + u + b),
                                r * scale * (.16f + .96f * k) / n,
                                TopRaster.mix(ink, accent, k),
                                0);
                    }
                }
                case "bars" -> {
                    float x = (u - .5f) * size * 1.68f * radius;
                    float m =
                            bands == null
                                    ? 0
                                    : clamp(bands[Math.min(2, (int) (u * 3))] * amount * 1.5f);
                    float h =
                            r
                                    * (.06f
                                            + (.28f
                                                            + .24f * sin(u * 2 + phase)
                                                            + .19f * cos(phase * 1.7f - u * 3))
                                                    * (.52f + .48f * sin(u * .5f))
                                                    * .75f
                                                    * amount
                                            + m
                                                    * (.36f
                                                            + .45f
                                                                    * Math.abs(
                                                                            sin(
                                                                                    phase * 1.4f
                                                                                            + u
                                                                                                    * 5))));
                    h = Math.max(.04f * r, h);
                    line(x, -h, x, h, color, scale * size / n);
                }
                case "ripple" -> {
                    float f = fract(q * 1.6f - a);
                    dot(
                            0,
                            0,
                            r * radius * f,
                            alpha(TopRaster.mix(ink, accent, f), 1 - f),
                            scale * r * .055f * (1 - .65f * f));
                }
                case "spark" -> {
                    float x = (random(3 * i) - .5f) * size * 1.68f * radius,
                            y = (random(3 * i + 1) - .5f) * size * radius;
                    float f = random(3 * i + 2);
                    float d = r * (.03f + .16f * f) * scale * (.54f + .46f * cos(phase + f));
                    path.reset();
                    for (int k = 0; k < 8; k++) {
                        float angle = k * .125f + q * .17f * f;
                        float length = k % 2 == 0 ? d : d * .22f;
                        float dx = x + length * cos(angle), dy = y + length * sin(angle);
                        if (k == 0) path.moveTo(dx, dy);
                        else path.lineTo(dx, dy);
                    }
                    path.close();
                    brush(color, 0);
                    cv.drawPath(path, p);
                }
                case "spiral" -> {
                    float d = q + u * (2.25f + amount * .35f * sin(q));
                    dot(
                            r * radius * u * cos(d),
                            r * radius * u * sin(d),
                            scale * r * (.018f + .04f * u),
                            color,
                            0);
                }
                case "ribbon" -> {
                    path.reset();
                    for (int j = 0; j <= 84; j++) {
                        float z = j / 84f;
                        float x = (z - .5f) * size * radius * 1.72f;
                        float y =
                                (u - .5f) * r * .52f
                                        + amount
                                                * r
                                                * sin(phase * .47f + z * 1.33f - u * .3f)
                                                * .64f
                                                * sin(z * .5f);
                        if (j == 0) path.moveTo(x, y);
                        else path.lineTo(x, y);
                    }
                    brush(color, scale * r * .019f);
                    cv.drawPath(path, p);
                }
            }
        }
    }

    private void info() {
        float t = clamp(progress);
        float width = Math.min(w * .92f, size * 10);
        float from = v("from", 0, -999999, 999999), to = v("to", 100, -999999, 999999);
        int num = Math.round(from + (to - from) * t);
        switch (id) {
            case "lower" -> {
                float x = -width * .5f;
                box(
                        x,
                        -size * 1.27f,
                        width * t,
                        size * 2.54f,
                        .18f * size,
                        alpha(art.optInt("third", 0xff0a1020), .9f),
                        0);
                box(x, -size * 1.27f, size * .15f, size * 2.54f * t, size * .05f, accent, 0);
                cv.save();
                cv.clipRect(x, -size * 1.27f, x + width * t, size * 1.27f);
                label(
                        text,
                        x + size * .46f,
                        size * .28f,
                        size,
                        width - size * .94f,
                        ink,
                        Paint.Align.LEFT,
                        font);
                label(
                        sub,
                        x + size * .48f,
                        -size * .61f,
                        size * .41f,
                        width - size * .94f,
                        accent,
                        Paint.Align.LEFT,
                        3);
                cv.restore();
            }
            case "tag" -> {
                face(font, size);
                float d = Math.min(w * .91f, p.measureText(text) + size * 2.24f);
                cv.scale(Math.max(.001f, progress), Math.max(.001f, progress));
                box(-d * .5f, -size * .88f, d, size * 1.76f, size * .88f, accent, 0);
                dot(-d * .5f + size * .76f, 0, size * .17f, alpha(ink, .7f + .3f * sin(phase)), 0);
                label(text, size * .25f, 0, size, d - size * 1.65f, ink, Paint.Align.CENTER, font);
            }
            case "counter" -> {
                label(
                        Integer.toString(num) + text,
                        0,
                        -.05f * size,
                        size,
                        w * .9f,
                        ink,
                        Paint.Align.CENTER,
                        font);
                box(-width * .36f, .59f * size, width * .72f * t, .028f * size, 0, accent, 0);
            }
            case "meter" -> {
                float l = -width * .5f;
                box(l, 0, width, size * .4f, size * .2f, alpha(ink, .24f), 0);
                box(l, 0, width * t, size * .4f, size * .2f, accent, 0);
                label(
                        text,
                        l,
                        -size * .82f,
                        size * .72f,
                        width * .68f,
                        ink,
                        Paint.Align.LEFT,
                        font);
                label(
                        num + "%",
                        -l,
                        -size * .82f,
                        size * .72f,
                        width * .26f,
                        accent,
                        Paint.Align.RIGHT,
                        3);
            }
            case "dial" -> {
                float r = size * 1.62f;
                dot(0, 0, r, alpha(ink, .17f), size * .17f);
                arc(r, -90, t * 360, size * .17f, accent);
                label(num + text, 0, 0, size * .82f, r * 1.65f, ink, Paint.Align.CENTER, font);
            }
            case "timer" -> {
                int seconds = Math.max(0, Math.round(from) - (int) time);
                String stamp = String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
                label(stamp, 0, 0, size * .81f, w * .9f, ink, Paint.Align.CENTER, font);
                float span = Math.min(size * 2.27f, w * .8f);
                box(
                        -span * .5f,
                        size * .55f,
                        span * clamp(1 - time / Math.max(1, from)),
                        size * .028f,
                        0,
                        accent,
                        0);
            }
            case "callout" -> {
                float x = width * .21f, z = -size * 1.52f, thick = size * .068f;
                dot(-x, size * 1.32f, size * .22f, accent, 0);
                dot(-x, size * 1.32f, size * (.36f + .055f * sin(phase)), accent, .05f * size);
                float k = clamp(t * 2), m = clamp(t * 2 - 1);
                line(
                        -x,
                        1.32f * size,
                        -x + k * x,
                        1.32f * size + k * (z - 1.32f * size),
                        accent,
                        thick);
                line(0, z, width * .45f * m, z, accent, thick);
                label(
                        text,
                        0,
                        z - size * .78f,
                        size,
                        width * .48f,
                        alpha(ink, m),
                        Paint.Align.LEFT,
                        font);
            }
            case "chapter" -> {
                float l = -width * .43f;
                label(
                        sub,
                        l,
                        -size * .74f,
                        size * .38f,
                        width * .76f,
                        alpha(accent, t),
                        Paint.Align.LEFT,
                        3);
                label(
                        text,
                        l,
                        size * (.47f + 1 - t),
                        size,
                        width * .88f,
                        alpha(ink, t),
                        Paint.Align.LEFT,
                        font);
                box(l, 1.34f * size, width * .36f * t, .048f * size, 0, accent, 0);
            }
        }
    }
}
