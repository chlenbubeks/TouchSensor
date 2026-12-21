package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONObject;

import java.util.Arrays;

/** Stable project keys are separate from translated picker labels. */
final class MotionEase {
    private MotionEase() {}

    static final String[] KEYS = {
        "Smooth",
        "Ease",
        "Out",
        "Linear",
        "Elastic",
        "Bounce",
        "SineIn",
        "SineOut",
        "SineInOut",
        "CubicIn",
        "CubicOut",
        "CubicInOut",
        "ExpoIn",
        "ExpoOut",
        "ExpoInOut",
        "CircIn",
        "CircOut",
        "CircInOut",
        "BackIn",
        "BackOut",
        "BackInOut",
        "Steps4",
        "Steps8",
        "Smooth5",
        "Hold",
        "Bezier"
    };
    static final String[] EN = {
        "Smooth",
        "Ease in",
        "Ease out",
        "Linear",
        "Elastic",
        "Bounce",
        "Sine in",
        "Sine out",
        "Sine in/out",
        "Cubic in",
        "Cubic out",
        "Cubic in/out",
        "Expo in",
        "Expo out",
        "Expo in/out",
        "Circle in",
        "Circle out",
        "Circle in/out",
        "Back in",
        "Back out",
        "Back in/out",
        "4 steps",
        "8 steps",
        "Smoother",
        "Hold",
        "Bézier"
    };
    static final String[] RU = {
        "Плавно",
        "Ускорение",
        "Замедление",
        "Линейно",
        "Пружина",
        "Отскок",
        "Синус · вход",
        "Синус · выход",
        "Синус · оба",
        "Куб · вход",
        "Куб · выход",
        "Куб · оба",
        "Эксп. · вход",
        "Эксп. · выход",
        "Эксп. · оба",
        "Дуга · вход",
        "Дуга · выход",
        "Дуга · оба",
        "Замах",
        "Перелёт",
        "Замах и перелёт",
        "4 ступени",
        "8 ступеней",
        "Мягкая S",
        "Удержание",
        "Безье"
    };

    static String label(String key) {
        int i = Arrays.asList(KEYS).indexOf(key);
        return i < 0 ? key : (AppLanguage.isRussian() ? RU : EN)[i];
    }

    static String[] labels(boolean keys) {
        return Arrays.copyOf(
                AppLanguage.isRussian() ? RU : EN, keys ? KEYS.length : KEYS.length - 2);
    }

    private static double back(double t, double c) {
        return t * t * ((1 + c) * t - c);
    }

    private static double root(double x) {
        return Math.sqrt(Math.max(0, 1 - x * x));
    }

    static float extra(String key, float x) {
        if (x == 0 || x == 1) return x;
        double a = x, b = 1 - a;
        return (float)
                switch (key) {
                    case "SineIn" -> 1 - Math.cos(a * Math.PI * .5);
                    case "SineOut" -> Math.sin(a * Math.PI * .5);
                    case "SineInOut" -> .5 - .5 * Math.cos(a * Math.PI);
                    case "CubicIn" -> a * a * a;
                    case "CubicOut" -> 1 - b * b * b;
                    case "CubicInOut" -> a < .5 ? 4 * a * a * a : 1 - 4 * b * b * b;
                    case "ExpoIn" -> (Math.pow(2, 10 * a) - 1) / 1023;
                    case "ExpoOut" -> 1 - (Math.pow(2, 10 * b) - 1) / 1023;
                    case "ExpoInOut" ->
                            a < .5
                                    ? (Math.pow(2, 20 * a) - 1) / 2046
                                    : 1 - (Math.pow(2, 20 * b) - 1) / 2046;
                    case "CircIn" -> 1 - root(a);
                    case "CircOut" -> root(b);
                    case "CircInOut" -> a < .5 ? .5 - .5 * root(2 * a) : .5 + .5 * root(2 * b);
                    case "BackIn" -> back(a, 1.70158);
                    case "BackOut" -> 1 - back(b, 1.70158);
                    case "BackInOut" ->
                            a < .5 ? .5 * back(2 * a, 2.59491) : 1 - .5 * back(2 * b, 2.59491);
                    case "Steps4" -> Math.floor(a * 4) / 4;
                    case "Steps8" -> Math.floor(a * 8) / 8;
                    case "Smooth5" -> a * a * a * (10 + a * (6 * a - 15));
                    default -> a;
                };
    }

    /** Fraction of the distance from a key to its neighbor. Old files use fixed thirds. */
    static float weight(JSONObject key, String handle) {
        float w = f(key, handle.equals("in") ? "inTime" : "outTime", 1 / 3f);
        return Float.isFinite(w) ? clamp(w) : 1 / 3f;
    }

    /** Solve the horizontal component first. With both controls in [0,1], x(t) is monotone. */
    static float parameter(float x, JSONObject start, JSONObject end) {
        if (!start.has("outTime") && !end.has("inTime") || x <= 0 || x >= 1) return x;
        float first = weight(start, "out"), second = 1 - weight(end, "in");
        float l = 0, r = 1;
        for (int i = 0; i < 20; i++) {
            float u = (l + r) * .5f, s = 1 - u;
            float xx = u * (3 * s * s * first + u * (3 * s * second + u));
            if (xx == x) return u;
            if (xx < x) l = u;
            else r = u;
        }
        return (l + r) * .5f;
    }
}
