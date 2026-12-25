package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;

import org.json.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Embedded UTF-8 data. Rows, columns and time are zero based. Playback never reopens the source.
 */
final class DataTable {
    static final String EXAMPLE =
            "Revenue,City,Units\n24,Tokyo,15\n45,Oslo,28\n76,Seoul,43\n62,London,31\n91,Paris,50\n";
    static final int BYTES = 1024 * 1024, CELLS = 100000, COLUMNS = 128;
    private static final LinkedHashMap<String, DataTable> cache =
            new LinkedHashMap<>(8, .75f, true);
    final String[] headers;
    final String[][] rows;

    private DataTable(List<List<String>> values) {
        if (values.size() < 2) throw bad();
        int n = values.get(0).size();
        if (n < 1 || n > COLUMNS || (long) n * values.size() > CELLS) throw bad();
        headers = new String[n];
        for (int i = 0; i < n; i++) {
            String name = values.get(0).get(i).trim();
            headers[i] = i + " · " + (name.isEmpty() ? tr("Column", "Столбец") : name);
        }
        rows = new String[values.size() - 1][n];
        for (int i = 1; i < values.size(); i++) {
            List<String> line = values.get(i);
            if (line.size() > n) throw bad();
            for (int j = 0; j < n; j++) {
                String value = j < line.size() ? line.get(j) : "";
                if (value.length() > 8192) throw bad();
                rows[i - 1][j] = value;
            }
        }
    }

    static IllegalArgumentException bad() {
        return new IllegalArgumentException(
                tr(
                        "Use UTF-8 CSV with a header or a JSON row array. Max 1 MB, 128 columns,"
                            + " 100,000 cells.",
                        "Нужен CSV с заголовком в UTF-8 или JSON с массивом строк. До 1 МБ, 128"
                            + " столбцов и 100 000 ячеек."));
    }

    static String load(Context context, Uri uri) throws IOException {
        if (!"content".equals(uri.getScheme())) throw bad();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw bad();
            byte[] block = new byte[8192];
            int n;
            while ((n = in.read(block)) != -1) {
                if (bytes.size() + n > BYTES) throw bad();
                bytes.write(block, 0, n);
            }
        }
        String text =
                StandardCharsets.UTF_8
                        .newDecoder()
                        .decode(java.nio.ByteBuffer.wrap(bytes.toByteArray()))
                        .toString();
        if (text.trim().isEmpty()) throw bad();
        of(text);
        return text;
    }

    static DataTable of(String raw) {
        String key = raw == null || raw.isEmpty() ? EXAMPLE : raw;
        synchronized (cache) {
            DataTable data = cache.get(key);
            if (data != null) return data;
        }
        if (key.length() > BYTES) throw bad();
        String text = key.startsWith("\ufeff") ? key.substring(1) : key;
        String clean = text.trim();
        DataTable table =
                new DataTable(
                        clean.startsWith("[") || clean.startsWith("{") ? json(clean) : csv(text));
        synchronized (cache) {
            cache.put(key, table);
            while (cache.size() > 4) cache.remove(cache.keySet().iterator().next());
        }
        return table;
    }

    private static List<List<String>> json(String s) {
        try {
            int depth = 0;
            boolean quotes = false;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (quotes && c == '\\') {
                    i++;
                    continue;
                }
                if (c == '"') quotes = !quotes;
                if (!quotes) {
                    if (c == '[' || c == '{') depth++;
                    if (c == ']' || c == '}') depth--;
                    if (depth > 12) throw bad();
                }
            }
            JSONArray rows;
            if (s.startsWith("{")) {
                JSONObject root = new JSONObject(s);
                rows = root.optJSONArray("rows");
                if (rows == null) rows = root.optJSONArray("data");
            } else rows = new JSONArray(s);
            if (rows == null || rows.length() == 0 || rows.length() > CELLS) throw bad();
            ArrayList<List<String>> out = new ArrayList<>();
            if (rows.optJSONObject(0) != null) {
                LinkedHashSet<String> names = new LinkedHashSet<>();
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject o = rows.optJSONObject(i);
                    if (o == null) throw bad();
                    for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                        names.add(it.next());
                        if (names.size() > COLUMNS) throw bad();
                    }
                }
                if (names.size() * (long) (rows.length() + 1) > CELLS) throw bad();
                out.add(new ArrayList<>(names));
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject o = rows.optJSONObject(i);
                    ArrayList<String> row = new ArrayList<>();
                    for (String name : names) row.add(cell(o.opt(name)));
                    out.add(row);
                }
            } else
                for (int i = 0; i < rows.length(); i++) {
                    JSONArray line = rows.optJSONArray(i);
                    if (line == null || line.length() > COLUMNS) throw bad();
                    ArrayList<String> row = new ArrayList<>();
                    for (int j = 0; j < line.length(); j++) row.add(cell(line.opt(j)));
                    out.add(row);
                }
            return out;
        } catch (JSONException e) {
            throw bad();
        }
    }

    private static String cell(Object o) {
        if (o == null || o == JSONObject.NULL) return "";
        if (o instanceof JSONArray || o instanceof JSONObject) throw bad();
        return String.valueOf(o);
    }

    private static List<List<String>> csv(String s) {
        char delim = ',';
        boolean quoted = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') quoted = !quoted;
            if (!quoted && (c == '\r' || c == '\n')) break;
            if (!quoted && (c == ',' || c == ';' || c == '\t')) {
                delim = c;
                break;
            }
        }
        ArrayList<List<String>> out = new ArrayList<>();
        ArrayList<String> line = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean close = false;
        quoted = false;
        int n = 0;
        for (int i = 0; i <= s.length(); i++) {
            char c = i == s.length() ? '\n' : s.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                        close = true;
                    }
                } else cell.append(c);
            } else if (c == delim || c == '\n' || c == '\r') {
                if (line.size() >= COLUMNS || ++n > CELLS + 1) throw bad();
                if (c == delim || cell.length() > 0 || !line.isEmpty() || close)
                    line.add(cell.toString());
                close = false;
                cell.setLength(0);
                if (c != delim) {
                    if (!line.isEmpty()) out.add(line);
                    line = new ArrayList<>();
                    if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') i++;
                }
            } else if (close) {
                if (!Character.isWhitespace(c)) throw bad();
            } else if (c == '"' && cell.length() == 0) quoted = true;
            else cell.append(c);
        }
        if (quoted) throw bad();
        return out;
    }

    int column(float col) {
        return Math.max(0, Math.min(headers.length - 1, Math.round(col)));
    }

    float position(double frame, float period, float offset, boolean cycle, boolean interpolate) {
        double p = frame / Math.max(1, period) + offset;
        if (!Double.isFinite(p)) return 0;
        p =
                cycle
                        ? p - rows.length * Math.floor(p / rows.length)
                        : Math.max(0, Math.min(rows.length - 1, p));
        return (float) Math.min(rows.length - 1e-4, interpolate ? p : Math.floor(p));
    }

    String text(int row, int col) {
        return rows[Math.max(0, Math.min(rows.length - 1, row))][column(col)];
    }

    float number(int row, int col) {
        if (col >= headers.length || col < 0) return 0;
        try {
            float x = Float.parseFloat(text(row, col).trim().replace(',', '.'));
            return Float.isFinite(x) ? x : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    float sample(float position, int col, boolean cycle) {
        int a = (int) position;
        int next = cycle ? (a + 1) % rows.length : a + 1;
        float fraction = position - a;
        return (1 - fraction) * number(a, col) + fraction * number(next, col);
    }

    float[] signal(GraphDocument.Step step, double frame, float[] input) {
        int col = column(step.value(0));
        boolean cycle = step.value(3) >= .5f;
        float p =
                position(
                        input == null ? frame : input[0],
                        input == null ? step.value(1) : 1,
                        step.value(2),
                        cycle,
                        step.value(4) >= .5f);
        float[] out = new float[6];
        for (int k = 0; k < 6; k++) {
            float v = sample(p, col + k, cycle) * step.value(5) + step.value(6);
            out[k] = Float.isFinite(v) ? v : 0;
        }
        return out;
    }

    Bitmap render(
            GraphDocument.Step step,
            double frame,
            GraphDocument.Step source,
            float[] index,
            int w,
            int h) {
        GraphDocument.Step control = source == null ? step : source;
        int col = column(step.value(0) < 0 ? control.value(0) : step.value(0));
        boolean cycle = control.value(3) >= .5f;
        float cursor =
                position(
                        index == null ? frame : index[0],
                        index == null ? control.value(1) : 1,
                        control.value(2),
                        cycle,
                        control.value(4) >= .5f);
        int mode = Math.round(step.value(5)),
                size = Math.max(2, Math.min(512, Math.round(step.value(6))));
        Bitmap out = TimelineRenderer.blank(w, h);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int rgba = 0;
        for (int i = 0; i < 4; i++)
            rgba |= Math.round(clamp(step.value(i + 8)) * 255) << (i == 3 ? 24 : 16 - i * 8);
        p.setColor(rgba);
        float cx = Math.max(-4, Math.min(5, step.value(13))) * w;
        float cy = Math.max(-4, Math.min(5, step.value(14))) * h;
        float width = Math.max(.001f, Math.min(8, step.value(15))) * w;
        float height = Math.max(.001f, Math.min(8, step.value(16))) * h;
        if (mode <= 1) {
            String title =
                    mode == 0
                            ? text((int) cursor, col)
                            : String.format(
                                    Locale.ROOT,
                                    "%."
                                            + Math.max(0, Math.min(6, Math.round(step.value(12))))
                                            + "f",
                                    sample(cursor, col, cycle));
            p.setTextAlign(
                    switch (Math.round(step.value(17))) {
                        case 0 -> Paint.Align.LEFT;
                        case 2 -> Paint.Align.RIGHT;
                        default -> Paint.Align.CENTER;
                    });
            if (step.value(24) >= .5f) p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            String[] lines = title.split("\\r?\\n", 12);
            float scale = Math.max(.005f, Math.min(.9f / lines.length, step.value(7))) * height;
            p.setTextSize(scale);
            float max = 1;
            for (String line : lines) max = Math.max(max, p.measureText(line));
            if (max > width * .94f) scale *= width * .94f / max;
            p.setTextSize(scale);
            for (int j = 0; j < lines.length; j++)
                cv.drawText(
                        lines[j],
                        cx,
                        cy
                                - (p.ascent() + p.descent()) * .5f
                                + (j - (lines.length - 1) * .5f) * scale,
                        p);
        } else {
            boolean reveal = step.value(25) >= .5f;
            int first = Math.max(0, (int) cursor - size + 1);
            int count = (int) cursor - first + 1;
            boolean growing = reveal && count < size;
            if (growing && cursor % 1 > 0 && mode == 3) count++;
            float[] values = new float[count], xs = new float[count], ys = new float[count];
            float lo = 0, hi = 0;
            float spacing = .87f * width / (reveal ? size : count);
            float left = cx - .435f * width;
            for (int i = 0; i < count; i++) {
                float row = growing ? Math.min(first + i, cursor) : cursor - (count - i - 1);
                values[i] = sample(row, col, cycle);
                lo = Math.min(lo, values[i]);
                hi = Math.max(hi, values[i]);
                xs[i] = left + spacing * ((growing ? row - first : i) + .5f);
            }
            if (step.value(18) >= .5f) {
                lo = Math.min(step.value(19), step.value(20));
                hi = Math.max(step.value(19), step.value(20));
            }
            if (lo == hi) {
                lo = Math.min(0, lo);
                hi = Math.max(1, hi);
            }
            double range = Math.max(1.e-10, (double) hi - lo);
            float bottom = cy + .4f * height;
            float zero = bottom - .8f * height * clamp((float) (-lo / range));
            for (int i = 0; i < count; i++)
                ys[i] = bottom - .8f * height * clamp((float) (((double) values[i] - lo) / range));
            if (mode == 2) {
                for (int i = 0; i < count; i++)
                    cv.drawRoundRect(
                            xs[i] - spacing * .4f,
                            Math.min(zero, ys[i]),
                            xs[i] + spacing * .4f,
                            Math.max(zero, ys[i]),
                            2,
                            2,
                            p);
            } else {
                float stroke = Math.max(1, height * Math.min(.15f, step.value(21)));
                int points = Math.round(step.value(22));
                if (count > 1) {
                    Path path = new Path();
                    path.moveTo(xs[0], ys[0]);
                    for (int i = 1; i < count; i++) path.lineTo(xs[i], ys[i]);
                    p.setStrokeWidth(stroke);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    p.setStyle(Paint.Style.STROKE);
                    cv.drawPath(path, p);
                    p.setStyle(Paint.Style.FILL);
                    if (step.value(23) > 0) {
                        path.lineTo(xs[count - 1], zero);
                        path.lineTo(xs[0], zero);
                        path.close();
                        p.setAlpha(Math.round((rgba >>> 24) * clamp(step.value(23))));
                        cv.drawPath(path, p);
                        p.setColor(rgba);
                    }
                }
                for (int i = 0; i < count; i++)
                    if (points == 1 || points == 2 && i == count - 1)
                        cv.drawCircle(
                                xs[i],
                                ys[i],
                                Math.max(height * .013f, stroke * (points == 2 ? 1.72f : 1.15f)),
                                p);
            }
        }
        return out;
    }

    static float cursor(JSONObject spec, int clock) {
        DataTable t = of(spec.optString("raw"));
        return t.position(
                clock,
                f(spec, "step", 1),
                f(spec, "offset", 0),
                spec.optBoolean("loop"),
                spec.optBoolean("interpolate"));
    }

    static String caption(JSONObject spec, int clock, String fallback) {
        if (spec == null) return fallback;
        return of(spec.optString("raw")).text((int) cursor(spec, clock), spec.optInt("column"));
    }

    static float[] chart(JSONObject spec, int clock) {
        DataTable t = of(spec.optString("raw"));
        float p = cursor(spec, clock);
        int n = Math.max(2, Math.min(24, spec.optInt("count", 8)));
        float[] values = new float[n];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            float at = p - (n - i - 1);
            if (at >= 0)
                values[i] =
                        Math.max(
                                0,
                                Math.min(
                                        1e8f,
                                        t.sample(
                                                at,
                                                spec.optInt("column"),
                                                spec.optBoolean("loop"))));
            any |= values[i] > 0;
        }
        if (!any) return new float[0];
        return values;
    }
}
