package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.TreeMap;

/** Relative velocity shapes. Fit the area under the curve to the existing source boundaries. */
enum CutVelocity {
    FLAT("Linear", "Ровно", 1, 1),
    DROP("Drop", "Дроп", 2.8f, 1.8f, .32f, .22f, .25f, .55f, .95f),
    BUILD("Rush", "Разгон", .92f, .52f, .28f, .27f, .45f, 2.35f, 2.8f),
    U("Speed ramp", "Рампа", 2.8f, .8f, .34f, .17f, .34f, .8f, 2.8f),
    KICK("Punch", "Удар", .48f, .32f, .28f, 3.9f, .55f, .24f, .6f),
    DIVE("Slow center", "Замедление", 1.12f, 1.6f, .22f, .08f, .22f, 1.6f, 1.12f),
    TWIN("Double hit", "Двойной", .36f, 2.4f, .55f, .36f, .5f, 2.4f, .36f),
    BRAKE("Brake", "Тормоз", 1, 1, .84f, .18f, .08f, .08f, 3.2f, 1),
    WAVE("Waves", "Волны", .5f, 1.42f, .55f, 2.18f, .4f, 1.7f, .41f, 1.31f, .5f),
    STEP("Stepped", "Ступени", 1.68f, .24f, .56f, 1.9f, .32f, .32f, 1.53f, 1);
    final String en, ru;
    final float[] weights;

    CutVelocity(String en, String ru, float... weights) {
        this.en = en;
        this.ru = ru;
        this.weights = weights;
    }

    String label() {
        return tr(en, ru);
    }

    /**
     * Neither the timeline duration nor the next shot's first source frame should drift. The final
     * hidden boundary key is carried through a split like any other speed key.
     */
    void apply(JSONObject c, float amount) {
        if (!CutOps.media(c) || c.has("freeze") || len(c) < 3)
            throw CutOps.issue(
                    "Select a moving video or audio clip of at least 3 frames",
                    "Выбери видео без стоп-кадра или аудио длиной от 3 кадров");
        int length = len(c), offset = c.optInt("timeOffset");
        if ((long) offset + length > MAX || offset < -MAX) throw invalid();
        Retime old = Retime.of(c);
        boolean reverse = c.optBoolean("reverse");
        double origin = old != null ? old.boundary(c, 0) : c.optInt("in") + (reverse ? length : 0);
        double total = old != null ? Math.abs(old.boundary(c, length) - origin) : length;
        if (!Double.isFinite(total) || !Double.isFinite(origin)) throw invalid();
        double mean = Math.min(16, Math.max(.05, total / length));
        TreeMap<Integer, Double> values = new TreeMap<>();
        for (int i = 0; i < weights.length; i++) {
            int frame = (int) Math.round(i * (double) length / (weights.length - 1));
            if (frame == 0 && i != 0) continue;
            values.put(frame, (double) weights[i]);
        }
        // Smooth has the same integral as a trapezoid. A stepped segment holds the left value.
        double area = 0, previous = 0;
        int from = 0;
        for (var e : values.entrySet()) {
            area +=
                    (e.getKey() - from)
                            * (this == STEP ? previous : (previous + e.getValue()) * .5);
            previous = e.getValue();
            from = e.getKey();
        }
        double scale = mean * length / area, intensity = clamp(amount);
        for (double rate : values.values()) {
            double diff = rate * scale - mean;
            if (diff > 0) intensity = Math.min(intensity, (16 - mean) / diff);
            if (diff < 0) intensity = Math.min(intensity, (.05 - mean) / diff);
        }
        JSONArray keys = new JSONArray();
        for (var e : values.entrySet()) {
            double v = mean + (e.getValue() * scale - mean) * intensity;
            keys.put(
                    obj(
                            "frame",
                            offset + e.getKey(),
                            "value",
                            Retime.safe((float) v),
                            "shape",
                            this == STEP ? "Hold" : "Smooth"));
        }
        JSONObject next =
                obj(
                        "base",
                        origin,
                        "origin",
                        offset,
                        "curves",
                        obj("rate", keys),
                        "cutShape",
                        name(),
                        "cutAmount",
                        clamp(amount));
        Retime.dirty(c);
        put(c, Retime.FIELD, next);
    }
}
