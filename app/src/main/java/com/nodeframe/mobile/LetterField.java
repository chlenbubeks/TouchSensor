package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionArt.fract;
import static com.nodeframe.mobile.Timeline.clamp;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Locale;

/** Per-grapheme range controls overlay the selected type preset, including wipes and tickers. */
final class LetterField {
    final String[][] units;
    final float center, radius, lift, width, height, spin, slide, tint, opacity;
    final int accent, count;
    final String falloff;
    int row, start;
    boolean whole;

    LetterField(MotionArt a, String[] lines, int rows) {
        units = new String[rows][];
        int n = 0;
        for (int i = 0; i < rows; i++) {
            units[i] = clusters(lines[i]);
            n += units[i].length;
        }
        count = n;
        radius = a.v("letterRadius", .24f, .001f, 3);
        center =
                a.v("letterCenter", .5f, -2, 3)
                        + (a.art.optBoolean("letterSweep", true)
                                ? (fract(a.phase * .5f) - .5f) * (1 + radius * 2)
                                : 0);
        lift = a.v("letterLift", .5f, -5, 5);
        slide = a.v("letterSlide", 0, -5, 5);
        width = a.v("letterWidth", .18f, -.98f, 5);
        height = a.v("letterHeight", .42f, -.98f, 5);
        spin = a.v("letterAngle", 15, -1440, 1440);
        tint = a.v("letterTint", 0, 0, 1);
        opacity = a.v("letterOpacity", 1, 0, 1);
        accent = a.accent;
        falloff = a.art.optString("letterFalloff", "Smooth");
    }

    // BreakIterator follows the OS Unicode version. Keep modifiers, joiners and flag pairs
    // together even on older phones where they can still have separate boundaries.
    static String[] clusters(String text) {
        BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
        chars.setText(text);
        ArrayList<String> groups = new ArrayList<>();
        int first = chars.first();
        for (int end = chars.next(); end != BreakIterator.DONE; end = chars.next()) {
            if (end < text.length()) {
                int c = text.codePointAt(end), before = text.codePointBefore(end);
                if (c == 0x200d
                        || before == 0x200d
                        || c >= 0x1f3fb && c <= 0x1f3ff
                        || c >= 0xfe00 && c <= 0xfe0f
                        || c >= 0xe0020 && c <= 0xe007f
                        || Character.getType(c) == Character.NON_SPACING_MARK
                        || Character.getType(c) == Character.COMBINING_SPACING_MARK
                        || Character.getType(c) == Character.ENCLOSING_MARK) continue;
                if (c >= 0x1f1e6
                        && c <= 0x1f1ff
                        && before >= 0x1f1e6
                        && before <= 0x1f1ff
                        && text.codePointCount(first, end) == 1) continue;
            }
            groups.add(text.substring(first, end));
            first = end;
        }
        return groups.toArray(new String[0]);
    }

    float lineWidth(Paint pen, int line, float spacing) {
        float w = spacing * Math.max(0, units[line].length - 1);
        for (String ch : units[line]) w += pen.measureText(ch);
        return w;
    }

    void begin(int line, int offset) {
        row = line;
        start = offset;
        whole = true;
    }

    float amount(int index) {
        float position = count <= 1 ? .5f : index / (float) (count - 1);
        float x = clamp(1 - Math.abs(center - position) / radius);
        return switch (falloff) {
            case "Linear" -> x;
            case "Hard" -> x > 0 ? 1 : 0;
            case "Cosine" -> (float) (.5 - .5 * Math.cos(Math.PI * x));
            default -> x * x * (3 - 2 * x);
        };
    }

    int apply(Canvas canvas, int index, float px, int color) {
        float t = amount(index);
        if (t == 0) return color;
        canvas.translate(slide * px * t, -lift * px * t);
        canvas.rotate(spin * t);
        canvas.scale(1 + width * t, 1 + height * t);
        int mixed = TopRaster.mix(color, (accent & 0xffffff) | (color & 0xff000000), tint * t);
        return MotionArt.alpha(mixed, 1 + (opacity - 1) * t);
    }

    // Full lines are drawn in passes by the built-in outline, reveal and ticker styles.
    void draw(Canvas cv, Paint pen, float x, float y, float px, float tracking) {
        int color = pen.getColor();
        float baseline = -(pen.ascent() + pen.descent()) * .5f;
        int i = start;
        for (String ch : units[row]) {
            float advance = pen.measureText(ch);
            cv.save();
            cv.translate(x + advance * .5f, y - baseline);
            pen.setColor(apply(cv, i++, px, color));
            cv.drawText(ch, -advance * .5f, baseline, pen);
            cv.restore();
            x += advance + tracking * px;
        }
        pen.setColor(color);
    }
}
