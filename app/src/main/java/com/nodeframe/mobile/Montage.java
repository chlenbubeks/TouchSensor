package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Objects;

/** An immutable edit decision list. All positions are zero-based project frames. */
final class Montage {
    static final int PORTS = 6, LIMIT = 128;
    static final Montage DEFAULT = single(150);
    enum Transition {
        CUT("Cut", "Склейка"), DISSOLVE("Dissolve", "Наплыв"), BLACK("Dip to black", "Через чёрный"),
        WHITE("Flash", "Вспышка"), WIPE("Wipe right", "Шторка вправо"), UP("Wipe up", "Шторка вверх"),
        PUSH("Push left", "Сдвиг влево"), IRIS("Iris", "Круг");
        private final String en, ru;
        Transition(String en, String ru) { this.en = en; this.ru = ru; }
        String label() { return tr(en, ru); }
    }

    record Shot(int port, int frames, double inFrame, double speed, Transition transition, int overlap) {
        Shot {
            if (port < 0 || port >= PORTS || frames < 1 || !Double.isFinite(inFrame)
                    || inFrame < 0 || inFrame > Integer.MAX_VALUE || !Double.isFinite(speed)
                    || Math.abs(speed) > 1000 || transition == null || overlap < 0) {
                throw invalid();
            }
            if (transition == Transition.CUT) overlap = 0;
        }
        static Shot cut(int port, int frames) { return new Shot(port, frames, 0, 1, Transition.CUT, 0); }
        double source(int offset) { return Math.min(Integer.MAX_VALUE, Math.max(0, inFrame + speed * offset)); }
        Shot withPort(int p) { return new Shot(p, frames, inFrame, speed, transition, overlap); }
        Shot duration(int n) { return new Shot(port, n, inFrame, speed, transition, overlap); }
        Shot effect(Transition t, int length) { return new Shot(port, frames, inFrame, speed, t, length); }
        Shot reverse() {
            double end = inFrame + speed * (frames - 1);
            if (end < 0 || end > Integer.MAX_VALUE) throw invalid();
            return new Shot(port, frames, end, -speed, transition, overlap);
        }
    }

    record Sample(int left, int right, int offset, int offsetB, float mix, Transition transition) {}

    private final Shot[] shots;
    private final int[] starts;
    final int frames;
    private final int hash;
    Montage(Shot... items) {
        if (items.length == 0 || items.length > LIMIT) throw invalid();
        shots = items.clone();
        starts = new int[shots.length];
        long end = 0;
        for (int i = 0; i < shots.length; i++) {
            Shot shot = Objects.requireNonNull(shots[i]);
            if (i > 0) end -= overlap(i - 1);
            starts[i] = (int) end;
            end += shot.frames;
            if (end > Integer.MAX_VALUE) throw invalid();
        }
        frames = (int) end;
        hash = Arrays.hashCode(shots);
    }
    static Montage single(int length) { return new Montage(Shot.cut(0, length)); }
    int size() { return shots.length; }
    Shot shot(int index) { return shots[index]; }
    int start(int index) { return starts[index]; }
    boolean uses(int port) {
        for (Shot shot : shots) if (shot.port == port) return true;
        return false;
    }
    // At most two clips contribute to a frame, even after a trim or reorder.
    int overlap(int i) {
        if (i < 0 || i >= shots.length - 1) return 0;
        return Math.min(shots[i].overlap, Math.min(shots[i].frames / 2, shots[i + 1].frames / 2));
    }
    int indexAt(int frame) {
        int index = Arrays.binarySearch(starts, frame);
        return index >= 0 ? index : Math.max(0, -index - 2);
    }
    /** End mode 0 holds, 1 loops, 2 clears. */
    Sample sample(long frame, int endMode, int curve) {
        if (endMode == 2 && (frame < 0 || frame >= frames)) return null;
        int f = endMode == 1 ? (int) Math.floorMod(frame, (long) frames)
                : (int) Math.max(0L, Math.min(frames - 1L, frame));
        int b = indexAt(f), pos = f - starts[b], n = overlap(b - 1);
        if (pos >= n) return new Sample(b, -1, pos, 0, 0, Transition.CUT);
        float weight = (pos + 1f) / (n + 1f);
        if (curve == 1) weight = weight * weight * (3 - 2 * weight);
        else if (curve == 2) weight *= weight;
        else if (curve == 3) weight = 1 - (1 - weight) * (1 - weight);
        return new Sample(b - 1, b, f - starts[b - 1], pos, weight, shots[b - 1].transition);
    }

    Montage replace(int index, Shot shot) {
        Shot[] next = shots.clone();
        next[index] = shot;
        return new Montage(next);
    }
    Montage insert(int index, Shot shot) {
        Shot[] next = Arrays.copyOf(shots, shots.length + 1);
        System.arraycopy(shots, index, next, index + 1, shots.length - index);
        next[index] = shot;
        return new Montage(next);
    }
    Montage remove(int index) {
        Shot[] next = Arrays.copyOf(shots, shots.length - 1);
        System.arraycopy(shots, index + 1, next, index, next.length - index);
        return new Montage(next);
    }
    Montage move(int index, int to) {
        Shot[] next = shots.clone();
        System.arraycopy(shots, Math.min(index, to) + (to > index ? 1 : 0),
                next, Math.min(index, to) + (to < index ? 1 : 0), Math.abs(to - index));
        next[to] = shots[index];
        return new Montage(next);
    }
    Montage split(int index, int frame) {
        Shot shot = shots[index];
        int at = frame - starts[index];
        if (at < 1 || at >= shot.frames || at / 2 < overlap(index - 1)
                || (shot.frames - at) / 2 < overlap(index)) throw new IllegalArgumentException(
                tr("Choose a frame inside the clip, away from transitions",
                        "Выбери кадр внутри фрагмента подальше от переходов"));
        Shot[] next = Arrays.copyOf(shots, shots.length + 1);
        System.arraycopy(shots, index + 1, next, index + 2, shots.length - index - 1);
        next[index] = shot.duration(at).effect(Transition.CUT, 0);
        next[index + 1] = new Shot(shot.port, shot.frames - at, shot.source(at), shot.speed, shot.transition, shot.overlap);
        return new Montage(next);
    }

    JSONArray toJson() throws JSONException {
        JSONArray result = new JSONArray();
        for (Shot item : shots) result.put(new JSONObject().put("port", item.port).put("frames", item.frames)
                .put("inFrame", item.inFrame).put("speed", item.speed).put("transition", item.transition.name())
                .put("overlap", item.overlap));
        return result;
    }
    static Montage parse(Object raw) {
        if (!(raw instanceof JSONArray items) || items.length() < 1 || items.length() > LIMIT) throw invalid();
        Shot[] shots = new Shot[items.length()];
        for (int i = 0; i < shots.length; i++) {
            JSONObject obj = items.optJSONObject(i);
            if (obj == null) throw invalid();
            try {
                Transition t = Transition.valueOf(obj.has("transition") ? obj.optString("transition") : "CUT");
                shots[i] = new Shot(integer(obj, "port", -1), integer(obj, "frames", 0),
                        number(obj, "inFrame", 0), number(obj, "speed", 1), t, integer(obj, "overlap", 0));
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("clips[" + i + "] · " + invalid().getMessage(), error);
            }
        }
        return new Montage(shots);
    }
    private static double number(JSONObject obj, String key, double fallback) {
        if (!obj.has(key)) return fallback;
        if (!(obj.opt(key) instanceof Number n) || !Double.isFinite(n.doubleValue())) throw invalid();
        return n.doubleValue();
    }
    private static int integer(JSONObject obj, String key, int fallback) {
        double n = number(obj, key, fallback);
        if (n != (int) n) throw invalid();
        return (int) n;
    }
    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException(tr("Check clip values and length (1–128 clips, ports A–F)",
                "Проверь значения и длину монтажа (1–128 фрагментов, входы A–F)"));
    }
    @Override public boolean equals(Object other) { return other instanceof Montage m && Arrays.equals(shots, m.shots); }
    @Override public int hashCode() { return hash; }
}
