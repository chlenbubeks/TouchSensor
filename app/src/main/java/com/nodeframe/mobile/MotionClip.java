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
        new Template("chapter", "Chapter", "Глава", "New chapter", "01 / START", LIGHT, LIME),
        new Template("scramble", "Decoder", "Дешифратор", "DECODE", "", MINT, LIGHT),
        new Template("fliptype", "Flip type", "Переворот букв", "ROTATE", "", LIME, CYAN),
        new Template(
                "splittext", "Split lines", "Встречные строки", "MAKE\nWAVES", "", LIGHT, ORANGE),
        new Template("fan", "Letter fan", "Веер букв", "FAN OUT", "", LILAC, MINT),
        new Template("drop", "Rubber type", "Упругие буквы", "BOUNCE", "", ORANGE, LIGHT),
        new Template("arcText", "Arc text", "Текст по дуге", "STARDUST", "", LIGHT, LILAC),
        new Template("ticker", "Marquee", "Бегущая строка", "ON REPEAT", "", LIME, LIGHT),
        new Template("karaoke", "Karaoke", "Караоке", "SING IT", "", LIGHT, PINK),
        new Template("snow", "Snow drift", "Снег", "", "", LIGHT, CYAN),
        new Template("rain", "Rain", "Дождь", "", "", CYAN, LILAC),
        new Template("confetti", "Confetti", "Конфетти", "", "", LIME, PINK),
        new Template("firefly", "Fireflies", "Светлячки", "", "", LIME, MINT),
        new Template("ember", "Embers", "Угли", "", "", ORANGE, 0xffffe596),
        new Template("fountain", "Fountain", "Фонтан", "", "", CYAN, LILAC),
        new Template("firework", "Fireworks", "Фейерверк", "", "", PINK, ORANGE),
        new Template("warp", "Star flight", "Полёт сквозь звёзды", "", "", LIGHT, CYAN),
        new Template("aurora", "Aurora", "Северное сияние", "", "", 0xff151235, MINT),
        new Template("gridFloor", "Horizon grid", "Сетка до горизонта", "", "", 0xff171134, LILAC),
        new Template("checkers", "Checkerboard", "Шахматная доска", "", "", 0xff393284, LILAC),
        new Template("rays", "Sunburst", "Солнечные лучи", "", "", 0xfff75f46, 0xffffae4d),
        new Template("liquid", "Liquid waves", "Жидкие волны", "", "", 0xff201956, CYAN),
        new Template("sunset", "Retro sunset", "Закат", "", "", 0xff200f3a, 0xffff8751),
        new Template("halftone", "Halftone", "Полутон", "", "", 0xff10244a, 0xff67e8de),
        new Template("gradient", "Moving gradient", "Живой градиент", "", "", 0xff37236d, PINK),
        new Template("heart", "Heart", "Сердце", "", "", PINK, LIGHT),
        new Template("gear", "Cogwheel", "Шестерёнка", "", "", CYAN, LIME),
        new Template("petal", "Rosette", "Розетка", "", "", LILAC, ORANGE),
        new Template("moon", "Crescent", "Полумесяц", "", "", LIGHT, LILAC),
        new Template("bolt", "Lightning", "Молния", "", "", LIME, ORANGE),
        new Template("pin", "Map pin", "Метка карты", "", "", ORANGE, LIGHT),
        new Template("infinity", "Infinity", "Бесконечность", "", "", MINT, CYAN),
        new Template("blob", "Organic shape", "Живая форма", "", "", PINK, LILAC),
        new Template("radar", "Radar", "Радар", "", "", MINT, LIME),
        new Template("clockFace", "Analog clock", "Часы", "", "", LIGHT, ORANGE),
        new Template("focus", "Focus frame", "Видоискатель", "", "", LIGHT, PINK),
        new Template("compass", "Compass", "Компас", "", "", LILAC, ORANGE),
        new Template("loader", "Orbit loader", "Загрузка", "", "", MINT, CYAN),
        new Template("reticle", "Target lock", "Захват цели", "", "", CYAN, PINK),
        new Template("scan", "Scan field", "Сканер", "", "", MINT, LIGHT),
        new Template("horizon", "Artificial horizon", "Авиагоризонт", "", "", LIGHT, ORANGE),
        new Template("spectrumRing", "Spectrum ring", "Спектральное кольцо", "", "", CYAN, PINK),
        new Template("waveScope", "Waveform", "Звуковая волна", "", "", LIME, MINT),
        new Template("mirrorEq", "Mirror EQ", "Зеркальный EQ", "", "", PINK, LILAC),
        new Template("vu", "VU meter", "Стрелочный VU", "", "", LIGHT, ORANGE),
        new Template("audioTide", "Audio strands", "Струны", "", "", CYAN, LILAC),
        new Template("bandRings", "Three bands", "Три частоты", "", "", PINK, CYAN),
        new Template("led", "LED matrix", "Диодная матрица", "", "", MINT, ORANGE),
        new Template("speaker", "Speaker", "Динамик", "", "", LILAC, LIME),
        new Template("ink", "Pen", "Перо", "", "", LIGHT, LIME),
        new Template("dash", "Dashes", "Пунктир", "", "", ORANGE, LIGHT),
        new Template("pearls", "Beaded line", "Бусины", "", "", LILAC, CYAN),
        new Template("neon", "Neon stroke", "Неоновая линия", "", "", CYAN, LIGHT),
        new Template("brush", "Taper", "Кисть", "", "", PINK, ORANGE),
        new Template("route", "Road map", "Маршрут", "", "", MINT, LIGHT),
        new Template("stitches", "Stitches", "Стежки", "", "", LIME, MINT),
        new Template("pulseLine", "Light runner", "Бегущий огонь", "", "", LILAC, LIGHT),
        new Template("columns", "Column chart", "Столбцы", "", "", LILAC, CYAN),
        new Template("linePlot", "Line chart", "Линейный график", "", "", CYAN, LIME),
        new Template("donut", "Doughnut", "Кольцевая диаграмма", "", "", PINK, LIME),
        new Template("area", "Area chart", "Площадь", "", "", MINT, CYAN),
        new Template("pie", "Pie chart", "Круговая диаграмма", "", "", ORANGE, LILAC),
        new Template("bubbles", "Bubble chart", "Пузыри", "", "", PINK, CYAN),
        new Template("web", "Radar chart", "Лепестковая диаграмма", "", "", LIME, MINT),
        new Template("ranking", "Rank bars", "Рейтинг", "", "", CYAN, LILAC),
        new Template(
                "banner",
                "Breaking news",
                "Заставка новостей",
                "THE NEXT WAVE",
                "LIVE",
                LIGHT,
                ORANGE),
        new Template("message", "Message", "Сообщение", "Hey, what's next?", "10:24", INK, MINT),
        new Template(
                "location", "Location", "Геотитр", "TOKYO", "35°41′ N   139°41′ E", LIGHT, ORANGE),
        new Template("terminal", "Terminal", "Терминал", "render --start", "TERMINAL", MINT, CYAN),
        new Template(
                "badge", "Stamp", "Печать на бумаге", "ORIGINAL", "DESIGN STUDIO", LIME, LIGHT),
        new Template("credit", "Credits", "Титры автора", "Alex Kim", "DIRECTED BY", LIGHT, LILAC),
        new Template("subtitle", "Caption", "Субтитры", "Make every frame count", "", LIGHT, LIME),
        new Template("ticket", "Event ticket", "Билет", "STUDIO 04", "ADMIT ONE", INK, LILAC),
        new Template("cube3", "Wire cube", "Каркас куба", "", "", CYAN, LILAC),
        new Template("globe3", "Point globe", "Сфера точек", "", "", MINT, CYAN),
        new Template("torus3", "Torus", "Тор", "", "", LILAC, PINK),
        new Template("terrain3", "Terrain", "Ландшафт", "", "", MINT, LILAC),
        new Template("helix3", "Double helix", "Двойная спираль", "", "", PINK, CYAN),
        new Template("tunnel3", "Tunnel", "Тоннель", "", "", LILAC, MINT),
        new Template("crystal3", "Crystal", "Кристалл", "", "", CYAN, LILAC),
        new Template("galaxy3", "Galaxy", "Галактика", "", "", LILAC, LIGHT)
    };

    static final int TYPE = 4,
            PARTICLES = 5,
            BACKDROPS = 6,
            SYMBOLS = 7,
            HUD = 8,
            SOUND = 9,
            INK_PATH = 10,
            CHARTS = 11,
            CAPTIONS = 12,
            SPACE = 13;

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
        if (group >= TYPE) {
            put(
                    a,
                    "size",
                    switch (group) {
                        case TYPE -> .19;
                        case CAPTIONS -> .093;
                        case PARTICLES, BACKDROPS, INK_PATH -> 1;
                        default -> .58;
                    });
            if (group == PARTICLES
                    || group == BACKDROPS
                    || group == SOUND
                    || group == SPACE
                    || group == HUD) put(a, "intro", Math.round(fps * .44f));
            if (group == INK_PATH || group == CHARTS || group == TYPE)
                put(a, "intro", Math.round(fps * 1.35f));
            if (group == PARTICLES)
                put(a, "count", id.equals("firework") ? 60 : id.equals("firefly") ? 35 : 88);
            if (group == INK_PATH) put(a, "stroke", .016);
            if (group == CHARTS) put(a, "series", "40 76 54 88 43 63");
            if (group == SOUND) put(a, "count", 32);
            if (group == BACKDROPS || group == CAPTIONS)
                put(
                        a,
                        "third",
                        switch (id) {
                            case "aurora", "gradient", "halftone" -> 0xff7763ff;
                            case "gridFloor", "liquid", "sunset" -> 0xffed548b;
                            default -> t.ink() == INK ? LIGHT : INK;
                        });
            if (id.equals("scramble")) put(a, "font", 3);
            if (id.equals("drop")) put(a, "ease", "Bounce");
            if (id.equals("karaoke")) {
                put(a, "intro", Math.round(fps * 2.35f));
                put(a, "ease", "Linear");
            }
            if (id.equals("arcText")) put(a, "size", .131);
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
        JSONObject clone = MotionCollection.graphicForProject(source, t.fps);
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
        if (group(g) == CHARTS) MotionStudio.values(g.optString("series", "40 76 54 88 43 63"));
        if (group(g) == INK_PATH) MotionStroke.validate(g);
    }

    static int time(JSONObject c, int frame) {
        return c.optBoolean("reverse") || c.has("freeze")
                ? source(c, frame)
                : local(c, frame) + c.optInt("timeOffset");
    }
}
