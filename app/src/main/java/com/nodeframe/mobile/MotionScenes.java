package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.MotionClip.*;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Designs are expanded into ordinary Timeline layers. A project does not depend on the continued
 * existence of a template, and every layer can be re-styled or animated separately.
 */
final class MotionScenes {
    private MotionScenes() {}

    record Recipe(String id, String english, String russian, String main, String sub, int palette) {
        String label() {
            return tr(english, russian);
        }
    }

    record Theme(String name, int base, int ink, int primary, int secondary) {}

    static final Theme[] THEMES = {
        new Theme("Voltage", 0xff131322, 0xfffcf8ec, 0xffd6fa55, 0xff9886ff),
        new Theme("Ink", 0xfff5efdf, 0xff222232, 0xff4347ec, 0xffff6d48),
        new Theme("Violet", 0xff462dbc, 0xfffff8dd, 0xffb5fbeb, 0xffff95d6),
        new Theme("Lagoon", 0xff09212b, 0xfff3f8dc, 0xff56efce, 0xff4dabfc),
        new Theme("Sunrise", 0xff29143f, 0xfffff2da, 0xffff995a, 0xffed5085),
        new Theme("Clay", 0xffed6b40, 0xff180f26, 0xffffefae, 0xff793073),
        new Theme("Ice", 0xff162453, 0xffeffdff, 0xff93d8ff, 0xffaa8cf6),
        new Theme("Citrus", 0xffdaf34d, 0xff162425, 0xff3034de, 0xffee6654),
        new Theme("Mono", 0xff101116, 0xffffffff, 0xffd6dbe0, 0xff838ca6),
        new Theme("Petal", 0xffffbfe3, 0xff2b113b, 0xff9440f2, 0xffff5858)
    };
    static final Recipe[] ALL = {
        new Recipe("flow", "Flow title", "Титр волной", "FLOW", "MOTION SERIES", 0),
        new Recipe("offset", "Double type", "Две строки", "BREAK", "THE GRID", 7),
        new Recipe("studio", "Orbit title", "Орбита", "STUDIO", "INDEPENDENT DESIGN", 2),
        new Recipe("gravity", "Gravity", "Гравитация", "GRAVITY", "THE ART OF MOTION", 1),
        new Recipe("neon", "Light signature", "Световая подпись", "NIGHT", "CITY LIGHTS", 3),
        new Recipe("reel", "Rolling credits", "Титры в движении", "THANK YOU", "DESIGN TEAM", 8),
        new Recipe("hills", "Afterglow", "После заката", "AFTERGLOW", "CHAPTER 01", 4),
        new Recipe("north", "Polar skies", "Полярное небо", "NORTH", "66° 33′   N", 6),
        new Recipe("vector", "Signal grid", "Сетка сигнала", "SIGNAL", "TRANSMISSION 01", 2),
        new Recipe("depth", "Deep space", "Дальний космос", "COSMOS", "EXPLORATION", 0),
        new Recipe("prism", "Crystal light", "Призма", "PRISM", "DIGITAL OBJECTS", 6),
        new Recipe("pop", "Pop art", "Поп-арт", "YEAH!", "VOLUME 02", 5),
        new Recipe("host", "Name strap", "Подпись спикера", "Alex Kim", "CREATIVE LEAD", 0),
        new Recipe("record", "Viewfinder", "Камера", "CAM 01", "ON LOCATION", 8),
        new Recipe("signal", "Live event", "Прямой эфир", "OPEN AIR", "NOW PLAYING", 4),
        new Recipe("place", "Travel title", "Путешествие", "KYOTO", "JAPAN  /  01", 3),
        new Recipe("card", "Event pass", "Пропуск", "OPEN DAY", "SAT  /  18.00", 2),
        new Recipe("chat", "Chat scene", "Чат", "Are you ready?", "LET'S GO!", 9),
        new Recipe("pulse", "Audio ident", "Аудиозаставка", "PULSE", "ORIGINAL SOUND", 3),
        new Recipe("waveform", "Track ID", "Визитка трека", "MIDNIGHT", "STEREO  /  01", 0),
        new Recipe("ringdata", "Report", "Отчёт", "REPORT", "QUARTER 01", 1),
        new Recipe("growth", "Growth", "Рост", "GROWTH", "YEAR OVER YEAR", 3),
        new Recipe("count", "Milestone", "Достижение", "GOAL", "COMPLETE", 7),
        new Recipe("monitor", "Control room", "Пульт", "LOCK", "SYSTEM READY", 6)
    };

    static String[] groups() {
        return new String[] {
            tr("Titles", "Титры"),
            tr("Worlds", "Миры"),
            tr("Overlays", "Плашки"),
            tr("Audio & data", "Звук и данные")
        };
    }

    static final class Draft {
        final Recipe recipe;
        String main, sub;
        boolean paper;
        int palette, frames;

        Draft(Recipe recipe, int frames, boolean paper) {
            this.recipe = recipe;
            main = recipe.main;
            sub = recipe.sub;
            palette = recipe.palette;
            this.frames = frames;
            this.paper = paper;
        }

        Timeline build(int w, int h, int fps) {
            if (frames < 1
                    || frames > Timeline.MAX
                    || palette < 0
                    || palette >= THEMES.length
                    || main == null
                    || sub == null
                    || main.length() > 300
                    || sub.length() > 300) throw invalid();
            return new Composer(this, w, h, fps).create();
        }
    }

    private static final class Composer {
        final Timeline project;
        final Draft d;
        final String title, sub;
        final int bg, fg, key, accent, n;
        final boolean tall;
        final float aspect;
        JSONObject lead;

        Composer(Draft draft, int w, int h, int fps) {
            d = draft;
            title = d.main;
            sub = d.sub;
            n = d.frames;
            project = new Timeline(d.recipe.label(), w, h, fps);
            tall = w < h * 1.45f;
            aspect = Math.min(1, w / (float) h);
            Theme palette = THEMES[d.palette];
            bg = palette.base;
            fg = palette.ink;
            key = palette.primary;
            accent = palette.secondary;
        }

        int span(double portion) {
            return (int) Math.round(n * portion);
        }

        JSONObject layer(
                String style,
                double size,
                int color,
                int secondary,
                double x,
                double y,
                double intro,
                Object... details) {
            JSONObject clip = MotionClip.add(project, MotionClip.LIBRARY[index(style)], 0, n);
            JSONObject art = clip.optJSONObject("art");
            put(clip, "x", x);
            put(clip, "y", y);
            put(art, "color", color);
            put(art, "accent", secondary);
            put(art, "size", size);
            put(art, "intro", span(intro));
            for (int i = 0; i < details.length; i += 2)
                put(art, (String) details[i], details[i + 1]);
            if (art.has("text") && !art.optString("text").isEmpty())
                put(clip, "name", art.optString("text").replace('\n', ' '));
            return clip;
        }

        JSONObject headline(
                String style,
                double size,
                int color,
                double x,
                double y,
                double intro,
                Object... details) {
            lead = layer(style, size, color, key, x, y, intro, details);
            put(lead.optJSONObject("art"), "text", title);
            put(lead, "name", title);
            put(lead, "primaryTitle", true);
            return lead;
        }

        JSONObject byline(double y, int color) {
            return layer(
                    "cascade", .047, color, accent, 0, y, .19, "text", sub, "font", 3, "spacing",
                    .13, "delay", span(.16));
        }

        void back(String style, int color, int secondary, int extra, double speed) {
            if (d.paper) layer(style, 1, color, secondary, 0, 0, 0, "third", extra, "speed", speed);
        }

        void loop(JSONObject c, String kind, double speed, double amount) {
            put(c, "loop", obj("style", kind, "rate", speed, "strength", amount));
        }

        void exit(JSONObject c, String style) {
            put(c, "exit", obj("style", style, "frames", Math.max(2, span(.14)), "ease", "Ease"));
        }

        Timeline create() {
            if (d.paper)
                put(project.add("solid", tr("Background", "Фон"), "", 0, 0, n), "color", bg);
            switch (d.recipe.id) {
                case "flow" -> {
                    JSONObject waves =
                            layer("liquid", .74, fg, key, 0, 0, 0, "third", accent, "speed", 1.33);
                    JSONObject mask = headline("cascade", .5, fg, 0, -.039, .32, "spacing", -.04);
                    put(waves, "matteTrack", track(mask));
                    layer(
                            "tag",
                            .044,
                            bg,
                            key,
                            0,
                            .293 * aspect,
                            .15,
                            "text",
                            sub,
                            "delay",
                            span(.2),
                            "ease",
                            "Out");
                }
                case "offset" -> {
                    headline("splittext", .33, fg, 0, -.129 * aspect, .34, "spacing", -.046);
                    layer(
                            "wipe",
                            .26,
                            key,
                            accent,
                            0,
                            .13 * aspect,
                            .37,
                            "text",
                            sub,
                            "delay",
                            span(.09),
                            "spacing",
                            -.036);
                    JSONObject star =
                            layer(
                                    "star", .126, accent, accent, .37, -.335, .24, "points", 12,
                                    "inset", .68);
                    loop(star, "Spin", .16, 1);
                    layer(
                            "underline",
                            .31,
                            fg,
                            fg,
                            -.18,
                            .298 * aspect,
                            .19,
                            "delay",
                            span(.32),
                            "stroke",
                            .045);
                }
                case "studio" -> {
                    layer(
                            "orbit", .71, accent, key, 0, 0, .22, "speed", 1.41, "weight", .54,
                            "count", 12);
                    headline("tracking", .34, fg, 0, -.026, .35, "spacing", -.02);
                    byline(.239 * aspect, key);
                    loop(lead, "Float", .37, .42);
                }
                case "gravity" -> {
                    JSONObject planet =
                            layer("disc", .56, accent, key, 0, 0, .25, "ease", "Bounce");
                    loop(planet, "Float", .4, .74);
                    JSONObject speck = layer("star", .106, key, key, 0, 0, .11, "points", 6);
                    JSONArray trail = new JSONArray();
                    for (float v :
                            MotionPaths.preset(
                                    2, project.data.optInt("width"), project.data.optInt("height")))
                        trail.put((Object) v);
                    put(speck, "path", obj("xy", trail, "frames", n, "orient", true));
                    put(speck, "trail", 5);
                    put(speck, "trailFade", .6);
                    headline("drop", .26, fg, 0, -.018, .42, "spacing", -.031, "amount", 1.14);
                    byline(.369 * aspect, fg);
                }
                case "neon" -> {
                    layer("firefly", .73, key, accent, 0, 0, .12, "count", 26);
                    headline("outline", .359, fg, 0, -.08 * aspect, .48, "stroke", .018);
                    JSONArray xy = new JSONArray();
                    for (int i = 0; i <= 70; i++) {
                        float q = i / 70f;
                        xy.put((Object) (.19f + .62f * q));
                        xy.put((Object) (.5f + aspect * (.13f - .036f * MotionArt.sin(q * .67f))));
                    }
                    layer(
                            "neon",
                            1,
                            key,
                            fg,
                            0,
                            0,
                            .29,
                            "lines",
                            new JSONArray().put(xy),
                            "stroke",
                            .009,
                            "delay",
                            span(.17));
                    byline(.27 * aspect, accent);
                }
                case "reel" -> {
                    JSONObject titleClip =
                            headline("fan", .244, fg, 0, -.08 * aspect, .27, "spacing", -.014);
                    JSONObject small = byline(.133 * aspect, fg);
                    for (JSONObject c : Arrays.asList(titleClip, small)) {
                        double y = c.optDouble("y");
                        put(
                                child(c, "curves"),
                                "y",
                                new JSONArray()
                                        .put(obj("frame", 0, "value", y + .43, "shape", "Out"))
                                        .put(
                                                obj(
                                                        "frame", span(.33), "value", y + .053,
                                                        "shape", "Linear"))
                                        .put(
                                                obj(
                                                        "frame", span(.77), "value", y - .053,
                                                        "shape", "Ease"))
                                        .put(obj("frame", n - 1, "value", y - .53)));
                    }
                    layer(
                            "ring",
                            .087,
                            key,
                            accent,
                            0,
                            .31 * aspect,
                            .63,
                            "tip",
                            true,
                            "stroke",
                            .052);
                }
                case "hills" -> {
                    back("sunset", bg, key, accent, .92);
                    headline("tracking", .23, fg, 0, -.19 * aspect, .37, "spacing", .022);
                    byline(-.35 * aspect, fg);
                    layer("spark", .83, fg, key, 0, -.116, 0, "weight", .37, "count", 19);
                }
                case "north" -> {
                    back("aurora", bg, key, accent, .76);
                    JSONObject air =
                            layer("snow", 1.09, fg, key, 0, 0, .16, "count", 128, "wind", .14);
                    put(air, "opacity", .73);
                    headline("wipe", .238, fg, 0, .027, .29, "spacing", .17);
                    byline(-.174 * aspect, fg);
                    layer(
                            "box",
                            .006,
                            fg,
                            fg,
                            0,
                            .208 * aspect,
                            .42,
                            "width",
                            4,
                            "repeater",
                            obj("layout", "Row", "copies", 5, "spread", .14, "zoom", 1, "lag", 2));
                }
                case "vector" -> {
                    back("gridFloor", bg, accent, key, 1.31);
                    layer("ripple", .64, key, accent, 0, -.137 * aspect, .23, "weight", .72);
                    headline(
                            "echo",
                            .285,
                            fg,
                            0,
                            -.112 * aspect,
                            .28,
                            "amount",
                            .64,
                            "spacing",
                            -.02);
                    layer(
                            "tag",
                            .048,
                            bg,
                            key,
                            0,
                            .178 * aspect,
                            .24,
                            "text",
                            sub,
                            "delay",
                            span(.19));
                }
                case "depth" -> {
                    layer("warp", 1.1, key, fg, 0, 0, .18, "count", 118, "weight", 1.3);
                    layer("globe3", .634, accent, key, 0, 0, .26, "detail", 1.28, "weight", 1);
                    headline("tracking", .23, fg, 0, -.024, .34, "spacing", .06, "shadow", .06);
                    layer(
                            "tag",
                            .044,
                            bg,
                            key,
                            0,
                            .263 * aspect,
                            .18,
                            "text",
                            sub,
                            "delay",
                            span(.18));
                }
                case "prism" -> {
                    back(
                            "gradient",
                            bg,
                            TopRaster.mix(bg, accent, .54f),
                            TopRaster.mix(bg, key, .37f),
                            1);
                    layer(
                            "crystal3",
                            tall ? .51 : .625,
                            key,
                            accent,
                            tall ? 0 : .192,
                            tall ? -.178 : .003,
                            .24,
                            "detail",
                            1.51,
                            "speed",
                            1.54);
                    headline(
                            "fliptype",
                            tall ? .187 : .193,
                            fg,
                            tall ? 0 : -.242,
                            tall ? .209 : -.035,
                            .32,
                            "spacing",
                            -.022);
                    layer(
                            "cascade",
                            .05,
                            fg,
                            fg,
                            tall ? 0 : -.242,
                            tall ? .348 : .121,
                            .23,
                            "text",
                            sub,
                            "font",
                            3,
                            "delay",
                            span(.18));
                }
                case "pop" -> {
                    back("halftone", bg, TopRaster.mix(bg, key, .44f), bg, 1.13);
                    JSONObject star =
                            layer(
                                    "star", .826, key, accent, 0, -.02, .18, "points", 16, "inset",
                                    .72);
                    loop(star, "Spin", .045, 1);
                    headline("drop", .365, fg, 0, -.023, .35, "spacing", -.043, "shadow", .036);
                    put(lead, "angle", -9);
                    layer(
                            "tag",
                            .051,
                            key,
                            fg,
                            .115,
                            .26 * aspect,
                            .18,
                            "text",
                            sub,
                            "delay",
                            span(.24));
                }
                case "host" -> {
                    double x =
                            project.data.optInt("width") >= project.data.optInt("height") * 1.4
                                    ? -.163
                                    : 0;
                    headline(
                            "lower",
                            .091,
                            fg,
                            x,
                            .28,
                            .21,
                            "sub",
                            sub,
                            "third",
                            TopRaster.mix(bg, fg, .09f));
                    layer(
                            "box",
                            .011,
                            key,
                            key,
                            x,
                            .28 + .139 * aspect,
                            .18,
                            "width",
                            4,
                            "repeater",
                            obj(
                                    "layout",
                                    "Row",
                                    "copies",
                                    17,
                                    "spread",
                                    .43,
                                    "zoom",
                                    .86,
                                    "lag",
                                    Math.max(1, span(.009))));
                    exit(lead, "Left");
                }
                case "record" -> {
                    layer("focus", .647, fg, accent, 0, 0, .14, "weight", .93);
                    headline("type", .059, fg, 0, .336, .19, "font", 3);
                    layer(
                            "cascade", .04, key, fg, 0, .416, .21, "text", sub, "font", 3, "delay",
                            span(.09));
                }
                case "signal" -> {
                    headline(
                            "banner",
                            .102,
                            fg,
                            0,
                            .39 - .146 * aspect,
                            .18,
                            "sub",
                            sub,
                            "third",
                            bg);
                    JSONObject band =
                            layer("box", .085, key, key, 0, .39, .16, "width", 4, "round", 0);
                    put(
                            band,
                            "scaleX",
                            3.03
                                    * Math.max(
                                            1,
                                            project.data.optInt("width")
                                                    / (double) project.data.optInt("height")));
                    layer(
                            "ticker",
                            .054,
                            bg,
                            fg,
                            0,
                            .39,
                            .19,
                            "text",
                            sub + "    /    " + title,
                            "speed",
                            1.56,
                            "font",
                            3,
                            "spacing",
                            .056);
                }
                case "place" -> {
                    if (d.paper)
                        layer(
                                "dots",
                                .93,
                                TopRaster.mix(bg, key, .34f),
                                bg,
                                0,
                                0,
                                .18,
                                "count",
                                18);
                    headline(
                            "location",
                            .113,
                            fg,
                            tall ? 0 : -.105,
                            .184,
                            .26,
                            "sub",
                            sub,
                            "third",
                            bg);
                    layer("compass", .205, key, accent, .336, -.278, .18, "speed", .38);
                }
                case "card" -> {
                    layer("confetti", .86, accent, key, 0, 0, .13, "seed", 12, "count", 86);
                    headline("ticket", .106, bg, 0, 0, .27, "sub", sub, "ease", "Elastic");
                    loop(lead, "Swing", .38, .26);
                    exit(lead, "Fall");
                }
                case "chat" -> {
                    headline(
                            "message",
                            .078,
                            fg,
                            tall ? -.029 : -.118,
                            -.104,
                            .16,
                            "sub",
                            "01",
                            "ease",
                            "Out");
                    double dx = tall ? .029 : .118;
                    JSONObject reply =
                            layer(
                                    "message", .078, bg, fg, dx, .132, .16, "text", sub, "sub",
                                    "02", "delay", span(.36));
                    JSONObject waiting =
                            layer(
                                    "disc",
                                    .033,
                                    fg,
                                    fg,
                                    dx,
                                    .132,
                                    .14,
                                    "delay",
                                    span(.14),
                                    "repeater",
                                    obj(
                                            "layout",
                                            "Row",
                                            "copies",
                                            3,
                                            "spread",
                                            .064,
                                            "zoom",
                                            1,
                                            "lag",
                                            Math.max(1, span(.025))));
                    put(
                            child(waiting, "curves"),
                            "opacity",
                            new JSONArray()
                                    .put(obj("frame", span(.32), "value", 1, "shape", "Smooth"))
                                    .put(obj("frame", span(.36), "value", 0)));
                    loop(waiting, "Bounce", .92, .17);
                    exit(reply, "Rise");
                    exit(lead, "Rise");
                }
                case "pulse" -> {
                    layer(
                            "spectrumRing",
                            .697,
                            key,
                            accent,
                            0,
                            0,
                            .21,
                            "count",
                            54,
                            "weight",
                            1.08,
                            "gain",
                            1.2);
                    headline("scramble", .089, fg, 0, 0, .33, "font", 3);
                    byline(.426, fg);
                    loop(lead, "Bass", 0, .43);
                }
                case "waveform" -> {
                    layer(
                            "audioTide",
                            .81,
                            accent,
                            key,
                            0,
                            .056,
                            .21,
                            "count",
                            36,
                            "weight",
                            .76,
                            "speed",
                            .615);
                    headline("wipe", .178, fg, 0, -.224, .29, "spacing", .043);
                    layer("tag", .044, bg, key, 0, .312, .21, "text", sub, "delay", span(.2));
                }
                case "ringdata" -> {
                    layer(
                            "donut",
                            .484,
                            key,
                            accent,
                            tall ? 0 : -.22,
                            tall ? -.157 : 0,
                            .51,
                            "numbers",
                            true,
                            "series",
                            "36 18 24 22");
                    headline(
                            "cascade",
                            .127,
                            fg,
                            tall ? 0 : .218,
                            tall ? .228 : -.028,
                            .24,
                            "spacing",
                            -.033);
                    layer(
                            "type",
                            .047,
                            key,
                            accent,
                            tall ? 0 : .218,
                            tall ? .329 : .088,
                            .3,
                            "font",
                            3,
                            "text",
                            sub,
                            "delay",
                            span(.16));
                }
                case "growth" -> {
                    layer(
                            "area",
                            .645,
                            key,
                            accent,
                            0,
                            .11,
                            .63,
                            "numbers",
                            true,
                            "weight",
                            .8,
                            "series",
                            "18 36 27 51 46 64 92");
                    headline("cascade", .132, fg, 0, -.296, .21);
                    layer("type", .043, key, accent, 0, -.183, .28, "font", 3, "text", sub);
                }
                case "count" -> {
                    layer("dial", .176, fg, key, 0, 0, .72, "text", "%", "ease", "Out");
                    headline("cascade", .087, fg, 0, -.369, .16, "spacing", .16);
                    layer("tag", .049, bg, fg, 0, .371, .12, "text", sub, "delay", span(.68));
                    layer(
                            "firework",
                            .94,
                            key,
                            accent,
                            0,
                            0,
                            .087,
                            "count",
                            42,
                            "delay",
                            span(.65));
                }
                case "monitor" -> {
                    layer(
                            "radar",
                            .538,
                            key,
                            accent,
                            tall ? 0 : -.223,
                            tall ? -.17 : .027,
                            .2,
                            "weight",
                            1.33);
                    headline(
                            "scramble",
                            .154,
                            fg,
                            tall ? 0 : .208,
                            tall ? .186 : -.022,
                            .32,
                            "font",
                            3);
                    layer(
                            "meter",
                            .057,
                            fg,
                            key,
                            tall ? 0 : .208,
                            tall ? .315 : .142,
                            .6,
                            "text",
                            sub,
                            "delay",
                            span(.12));
                }
                default -> throw invalid();
            }
            return project;
        }
    }

    /** Place all layers above intersecting clips, skipping muted lanes, in one undo step. */
    static JSONObject insert(Timeline dest, Timeline scene, int at) {
        if (at < 0
                || at > MAX - scene.duration()
                || dest.fps != scene.fps
                || scene.clips.length() == 0) throw invalid();
        int lane = 0;
        for (int i = 0; i < dest.clips.length(); i++) {
            JSONObject c = dest.clips.optJSONObject(i);
            if (start(c) < at + scene.duration() && end(c) > at)
                lane = Math.max(track(c) + 1, lane);
        }
        int[] tracks = new int[scene.video()];
        Arrays.fill(tracks, -1);
        for (JSONObject c : scene.ordered()) {
            if (track(c) < 0) throw invalid();
            if (tracks[track(c)] >= 0) continue;
            while (!dest.enabled(lane)) lane++;
            tracks[track(c)] = lane++;
        }
        if (lane > MAX / 100) throw invalid();
        JSONObject lead = null;
        String sceneId = UUID.randomUUID().toString();
        List<JSONObject> ready = new ArrayList<>();
        for (JSONObject source : scene.ordered()) {
            JSONObject c = parse(source.toString());
            put(c, "id", UUID.randomUUID().toString());
            put(c, "start", start(c) + at);
            put(c, "sceneId", sceneId);
            put(c, "sceneName", scene.data.optString("name"));
            put(c, "track", tracks[track(source)]);
            if (c.has("matteTrack")) {
                int old = c.optInt("matteTrack", -1);
                if (old < 0 || old >= tracks.length || tracks[old] < 0) throw invalid();
                put(c, "matteTrack", tracks[old]);
            }
            if (c.optBoolean("primaryTitle")) lead = c;
            ready.add(c);
        }
        put(dest.data, "videoTracks", Math.max(dest.video(), lane));
        for (JSONObject c : ready) dest.clips.put(c);
        return lead == null ? ready.get(ready.size() - 1) : lead;
    }
}
