package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Immutable, zero-based frame keys. The outgoing interpolation belongs to the left key. */
final class AnimationCurve {
    enum Shape {
        LINEAR("Linear", "Линейно"), SMOOTH("Ease in/out", "Плавно"),
        EASE_IN("Ease in", "Разгон"), EASE_OUT("Ease out", "Замедление"),
        CUBIC("Auto spline", "Автосплайн"), HOLD("Hold", "Ступенька");

        private final String english, russian;
        Shape(String english, String russian) { this.english = english; this.russian = russian; }
        String label() { return tr(english, russian); }
    }

    record Key(int frame, float value, Shape shape) {
        Key {
            if (frame < 0 || frame >= ProjectSettings.MAX_DURATION_FRAMES || !Float.isFinite(value)) {
                throw new IllegalArgumentException(tr("Invalid keyframe", "Некорректный ключевой кадр"));
            }
            if (value == 0) value = 0f;
            Objects.requireNonNull(shape);
        }
    }

    static final AnimationCurve DEFAULT = pulse(61);
    private final Key[] keys;
    private final int hash;
    final float low, high;

    private AnimationCurve(Key... keys) {
        if (keys.length == 0) throw new IllegalArgumentException(tr("Add at least one key", "Нужен хотя бы один ключ"));
        Arrays.sort(keys, Comparator.comparingInt(Key::frame));
        float min = keys[0].value, max = min;
        int previous = -1;
        for (Key key : keys) {
            if (key.frame == previous) throw new IllegalArgumentException(
                    tr("Two keys at frame ", "Два ключа в кадре ") + (key.frame + 1));
            previous = key.frame;
            min = Math.min(min, key.value);
            max = Math.max(max, key.value);
        }
        low = min;
        high = max;
        this.keys = keys;
        hash = Arrays.hashCode(keys);
    }

    static AnimationCurve pulse(int length) {
        if (length <= 1) return single(0, 0, Shape.SMOOTH);
        Key start = new Key(0, 0, Shape.SMOOTH);
        if (length == 2) return new AnimationCurve(start, new Key(1, 1, Shape.SMOOTH));
        return new AnimationCurve(start, new Key(length / 2, 1, Shape.SMOOTH), new Key(length - 1, 0, Shape.SMOOTH));
    }

    static AnimationCurve ordered(java.util.Collection<Key> keys) {
        return new AnimationCurve(keys.toArray(new Key[0]));
    }

    static AnimationCurve single(int frame, float value, Shape shape) {
        return new AnimationCurve(new Key(frame, value, shape));
    }

    int size() { return keys.length; }
    Key key(int index) { return keys[index]; }
    int start() { return keys[0].frame; }
    int end() { return keys[keys.length - 1].frame; }

    /** Index of the last key at or before frame. -1 precedes the first key. */
    int floor(double frame) {
        int lo = 0, hi = keys.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (keys[mid].frame <= frame) lo = mid + 1;
            else hi = mid;
        }
        return lo - 1;
    }

    int indexAt(int frame) {
        int index = floor(frame);
        return index >= 0 && keys[index].frame == frame ? index : -1;
    }

    AnimationCurve put(Key key) {
        int index = indexAt(key.frame);
        Key[] changed = Arrays.copyOf(keys, index < 0 ? size() + 1 : size());
        changed[index < 0 ? size() : index] = key;
        return new AnimationCurve(changed);
    }

    AnimationCurve replace(int index, Key key) {
        if (key.equals(keys[index])) return this;
        Key[] changed = keys.clone();
        changed[index] = key;
        return new AnimationCurve(changed);
    }

    AnimationCurve remove(int index) {
        if (keys.length == 1) return this;
        List<Key> copy = new ArrayList<>(Arrays.asList(keys));
        copy.remove(index);
        return new AnimationCurve(copy.toArray(new Key[0]));
    }

    static double position(GraphDocument.Step step, float[] input, long ms, long frame, double rate) {
        double fps = rate > 0 ? rate : 30;
        if (input == null || input.length == 0) return frame >= 0 ? frame : ms * fps / 1000d;
        double index = input[0];
        return switch (Math.round(step.value(2))) {
            case 1 -> index;
            case 2 -> index * fps;
            default -> step.curve.start() + index * (step.curve.end() - step.curve.start());
        };
    }

    double mapFrame(double frame, int before, int after) {
        int first = start(), last = end();
        if (!Double.isFinite(frame)) return first;
        if (frame < first || frame > last) {
            int mode = frame < first ? before : after;
            if (first == last || (mode != 1 && mode != 2)) return frame < first ? first : last;
            double span = last - first;
            // Cycle includes both endpoint frames. Ping-pong never doubles an endpoint.
            double period = mode == 1 ? span + 1 : 2 * span;
            double offset = (frame - first) % period;
            if (offset < 0) offset += period;
            frame = first + (mode == 1 ? Math.min(offset, span) : Math.min(offset, period - offset));
        }
        return frame;
    }

    float sample(double frame, int before, int after) {
        if (!Double.isFinite(frame) || (frame < start() && before == 3) || (frame > end() && after == 3)) return 0;
        frame = mapFrame(frame, before, after);
        int i = Math.max(0, floor(frame));
        Key a = keys[i];
        if (i == size() - 1 || frame == a.frame || a.shape == Shape.HOLD) return a.value;
        Key b = keys[i + 1];
        double width = b.frame - a.frame;
        double t = (frame - a.frame) / width;
        double delta = (double) b.value - a.value;
        if (a.shape == Shape.CUBIC) {
            double smooth = t * t * (3 - 2 * t);
            double result = a.value + delta * smooth
                    + width * t * (1 - t) * ((1 - t) * tangent(i) - t * tangent(i + 1));
            return (float) Math.max(Math.min(a.value, b.value), Math.min(Math.max(a.value, b.value), result));
        }
        double weight = switch (a.shape) {
            case SMOOTH -> t * t * (3 - 2 * t);
            case EASE_IN -> t * t;
            case EASE_OUT -> t * (2 - t);
            default -> t;
        };
        return (float) (a.value + delta * weight);
    }

    // A harmonic mean of adjacent slopes keeps extrema flat, even at uneven key spacing.
    private double tangent(int i) {
        if (i == 0 || i == size() - 1) return 0;
        Key a = keys[i - 1], b = keys[i], c = keys[i + 1];
        double left = ((double) b.value - a.value) / (b.frame - a.frame);
        double right = ((double) c.value - b.value) / (c.frame - b.frame);
        return left * right <= 0 ? 0 : 2 * left * right / (left + right);
    }

    JSONArray toJson() throws JSONException {
        JSONArray array = new JSONArray();
        for (Key key : keys) {
            array.put(new JSONObject().put("frame", key.frame).put("value", Float.valueOf(key.value))
                    .put("interpolation", key.shape.name()));
        }
        return array;
    }

    static AnimationCurve parse(Object raw) {
        if (!(raw instanceof JSONArray array)) {
            throw new IllegalArgumentException(tr("Expected a keyframe array", "Ожидается массив ключевых кадров"));
        }
        Key[] result = new Key[array.length()];
        for (int i = 0; i < result.length; i++) {
            JSONObject record = array.optJSONObject(i);
            String at = "keys[" + i + "]";
            if (record == null || !(record.opt("frame") instanceof Number f)
                    || f.doubleValue() != f.intValue() || f.intValue() < 0 || f.intValue() >= ProjectSettings.MAX_DURATION_FRAMES) {
                throw new IllegalArgumentException(at + tr(".frame must be a nonnegative frame index", ".frame должен быть целым индексом кадра от нуля"));
            }
            if (!(record.opt("value") instanceof Number v) || !Float.isFinite(v.floatValue())) {
                throw new IllegalArgumentException(at + tr(".value must be a finite number", ".value должен быть конечным числом"));
            }
            Shape shape;
            try {
                shape = Shape.valueOf(record.has("interpolation") ? record.optString("interpolation") : "SMOOTH");
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(at + tr(".interpolation is unknown", ".interpolation не поддерживается"));
            }
            result[i] = new Key(f.intValue(), v.floatValue(), shape);
        }
        return new AnimationCurve(result);
    }

    @Override public boolean equals(Object other) {
        return this == other || other instanceof AnimationCurve curve && Arrays.equals(keys, curve.keys);
    }

    @Override public int hashCode() { return hash; }
}
