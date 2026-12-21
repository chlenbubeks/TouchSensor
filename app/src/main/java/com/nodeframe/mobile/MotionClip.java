package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;

/** Portable motion graphics. Stable string IDs are part of the project format. */
final class MotionClip {
    private MotionClip() {}

    record Template(
            String id,
            String english,
            String russian,
            String sample,
            String detail,
            int ink,
            int accent) {
        String label() {
            return tr(english, russian);
        }
    }

    static final int LIGHT = 0xfff6f7ed,
            INK = 0xff131928,
            MINT = 0xff6cf2c1,
            LIME = 0xffd5fc59,
            LILAC = 0xffbda1ff,
            ORANGE = 0xffff8047,
            CYAN = 0xff74ddff,
            PINK = 0xffff79b3;
    static final Template[] LIBRARY = {
        new Template("type", "Typewriter", "Печать", "TouchSensor", "", LIGHT, MINT),
        new Template("cascade", "Letter rise", "Взлёт букв", "MOTION", "", LIGHT, ORANGE),
        new Template("words", "Word pop", "По словам", "MAKE IT MOVE", "", LIME, LIGHT),
        new Template("wave", "Text wave", "Волна текста", "Flow state", "", CYAN, LILAC),
        new Template("tracking", "Tracking", "Разрядка", "SPACE", "", LIGHT, CYAN),
        new Template("wipe", "Color wipe", "Шторка", "REVEAL", "", LIGHT, ORANGE),
        new Template("echo", "Color echo", "Цветное эхо", "ECHO", "", LIGHT, PINK),
        new Template("outline", "Outline fill", "Контур букв", "VECTOR", "", LIME, LILAC),
        new Template("disc", "Circle", "Круг", "", "", LIME, INK),
        new Template("box", "Round rectangle", "Скруглённый блок", "", "", LILAC, INK),
        new Template("polygon", "Polygon", "Многоугольник", "", "", CYAN, INK),
        new Template("star", "Star", "Звезда", "", "", ORANGE, INK),
        new Template("ring", "Trim circle", "Прорисовка круга", "", "", MINT, LILAC),
        new Template("arrow", "Draw arrow", "Стрелка", "", "", ORANGE, LIGHT),
        new Template("underline", "Brush line", "Росчерк", "", "", LIME, INK),
        new Template("cross", "Crosshair", "Прицел", "", "", LIGHT, ORANGE),
        new Template("burst", "Radial burst", "Лучевая вспышка", "", "", LIME, LIGHT),
        new Template("orbit", "Orbit", "Орбита", "", "", LILAC, MINT),
        new Template("dots", "Dot field", "Поле точек", "", "", CYAN, LILAC),
        new Template("bars", "Sound bars", "Звуковые столбцы", "", "", MINT, PINK),
        new Template("ripple", "Ripples", "Круги на воде", "", "", CYAN, LILAC),
        new Template("spark", "Sparkles", "Искры", "", "", LIGHT, ORANGE),
        new Template("spiral", "Spiral", "Спираль", "", "", LIME, MINT),
        new Template("ribbon", "Wave lines", "Ленты", "", "", LILAC, PINK),
        new Template(
                "lower", "Lower third", "Нижний титр", "Alex Morgan", "MOTION DESIGN", LIGHT, MINT),
        new Template("tag", "Label", "Плашка", "ON AIR", "", INK, LIME),
        new Template("counter", "Counter", "Счётчик", "%", "", LIGHT, ORANGE),
        new Template("meter", "Progress bar", "Шкала", "LOADING", "", LIGHT, LILAC),
        new Template("dial", "Radial gauge", "Индикатор", "%", "", LIGHT, MINT),
        new Template("timer", "Countdown", "Обратный отсчёт", "", "", LIGHT, ORANGE),
        new Template("callout", "Callout", "Выноска", "Detail", "", LIGHT, CYAN),
        new Template("chapter", "Chapter", "Глава", "New chapter", "01 / START", LIGHT, LIME)
    };

    static int index(String id) {
        for (int i = 0; i < LIBRARY.length; i++) if (LIBRARY[i].id().equals(id)) return i;
        return -1;
    }

    static boolean graphic(JSONObject c) {
        return c != null && "graphic".equals(c.optString("kind"));
    }

    static int group(JSONObject art) {
        return index(art.optString("style")) / 8;
    }

    static JSONObject settings(Template t, int fps) {
        String id = t.id();
        int group = index(id) / 8;
        boolean numbers = id.equals("counter") || id.equals("meter") || id.equals("dial");
        JSONObject a =
                obj(
                        "style",
                        id,
                        "text",
                        t.sample(),
                        "sub",
                        t.detail(),
                        "color",
                        t.ink(),
                        "accent",
                        t.accent(),
                        "size",
                        group == 0 ? .21 : group == 3 ? .115 : .48,
                        "intro",
                        Math.max(1, Math.round(fps * (numbers ? 2.45f : group == 0 ? .94f : .68f))),
                        "ease",
                        numbers || id.equals("type") ? "Linear" : "Smooth",
                        "speed",
                        1,
                        "phase",
                        0);
        switch (id) {
            case "type":
                put(a, "font", 3);
                break;
            case "tracking":
                put(a, "spacing", .13);
                break;
            case "cascade":
                put(a, "ease", "Out");
                break;
            case "outline":
                put(a, "stroke", .025);
                break;
            case "ring":
                put(a, "stroke", .08);
                break;
            case "box":
                put(a, "width", 1.58);
                break;
            case "polygon":
                put(a, "points", 6);
                break;
            case "star":
                put(a, "points", 5);
                break;
            case "arrow":
            case "underline":
                put(a, "stroke", .047);
                break;
            case "burst":
                put(a, "count", 18);
                break;
            case "orbit":
                put(a, "count", 8);
                break;
            case "dots":
                put(a, "count", 15);
                break;
            case "bars":
                put(a, "count", 32);
                break;
            case "ripple":
                put(a, "count", 6);
                break;
            case "spark":
                put(a, "count", 23);
                break;
            case "spiral":
                put(a, "count", 64);
                break;
            case "ribbon":
                put(a, "count", 9);
                break;
            case "lower":
                put(a, "size", .084);
                break;
            case "tag":
                put(a, "size", .075);
                put(a, "spacing", .04);
                break;
            case "counter":
                put(a, "size", .29);
                break;
            case "meter":
                put(a, "size", .068);
                break;
            case "dial":
                put(a, "size", .165);
                break;
            case "timer":
                put(a, "size", .29);
                put(a, "from", 4);
                put(a, "font", 3);
                break;
            case "callout":
                put(a, "size", .075);
                break;
        }
        return a;
    }

    static JSONObject add(Timeline t, Template template, int frame, int length) {
        // Keep the entire graphic above every intersecting clip, even on a sparse timeline.
        int lane = 0;
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject other = t.clips.optJSONObject(i);
            if (start(other) < frame + length && end(other) > frame)
                lane = Math.max(lane, track(other) + 1);
        }
        while (!t.enabled(lane)) lane++;
        if (lane >= t.video()) put(t.data, "videoTracks", lane + 1);
        JSONObject c = t.add("graphic", template.label(), "", lane, frame, length);
        put(c, "art", settings(template, t.fps));
        if (template.id().equals("lower")) {
            float fraction =
                    Math.min(
                            1,
                            t.data.optInt("height") / (float) Math.max(1, t.data.optInt("width")));
            put(c, "x", Math.max(-.16f, .42f * fraction - .45f));
            put(c, "y", .28);
        }
        return c;
    }

    static JSONObject insert(Timeline t, JSONObject source, int frame) {
        JSONObject clone = parse(source.toString());
        validate(clone);
        int n = len(clone);
        if (n < 1 || frame > MAX - n) throw invalid();
        JSONObject c =
                add(t, LIBRARY[index(clone.optJSONObject("art").optString("style"))], frame, n);
        for (Iterator<String> it = clone.keys(); it.hasNext(); ) {
            String key = it.next();
            if (!key.equals("track")
                    && !key.equals("id")
                    && !key.equals("start")
                    && !key.equals("transition")) put(c, key, clone.opt(key));
        }
        if (!clone.has("x")) c.remove("x");
        if (!clone.has("y")) c.remove("y");
        return c;
    }

    static void validate(JSONObject clip) {
        JSONObject g = clip.optJSONObject("art");
        if (g == null
                || index(g.optString("style")) < 0
                || g.optString("text").length() > 1024
                || g.optString("sub").length() > 512) throw invalid();
    }

    static int time(JSONObject c, int frame) {
        return c.optBoolean("reverse") || c.has("freeze")
                ? source(c, frame)
                : local(c, frame) + c.optInt("timeOffset");
    }
}
