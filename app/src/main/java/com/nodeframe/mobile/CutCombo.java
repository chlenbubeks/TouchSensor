package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.CutStyle.*;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

/** One action creates two or three ordinary, separately editable effects with different decays. */
enum CutCombo {
    BREAK(
            "Impact frame",
            "Импакт",
            hit(PUNCH, .66f, 265),
            hit(INK, .98f, 97),
            hit(RAYS, .93f, 318)),
    DASH(
            "Side dash",
            "Рывок вбок",
            hit(SWIPE, .49f, 185),
            hit(STREAKS, .87f, 270),
            hit(RGB, .31f, 150)),
    PRINT("Comic punch", "Комикс", hit(ROLL, .54f, 368), hit(MANGA, .79f, 300)),
    ECLIPSE("Negative echo", "Эхо негатива", hit(INVERSE, .87f, 98), hit(ECHO, .78f, 355)),
    BREAKUP(
            "Lost signal",
            "Срыв сигнала",
            hit(TAPE, .62f, 450),
            hit(GLITCH, .62f, 191),
            hit(JOLT, .28f, 211)),
    CYAN(
            "Electric wave",
            "Разряд",
            hit(NEON, .68f, 242),
            hit(WAVE, .72f, 411),
            hit(RGB, .33f, 245)),
    FILM(
            "Reel change",
            "Смена катушки",
            hit(JOLT, .28f, 330),
            hit(BURN, .67f, 550),
            hit(HALO, .39f, 280)),
    DREAM("Dream lens", "Во сне", hit(ZOOM, .52f, 386), hit(HALO, .61f, 571), hit(ECHO, .33f, 305)),
    CRUSH(
            "Hard cut",
            "Удар камеры",
            hit(STRETCH, .69f, 242),
            hit(JOLT, .77f, 284),
            hit(RGB, .36f, 130)),
    SHUTTER("Film gate", "Кинозатвор", hit(NOIR, .8f, 500), hit(BARS, .65f, 360)),
    JERK(
            "Jerk Edit",
            "Jerk Edit",
            hit(SNAP, .77f, 280),
            hit(SLITS, .38f, 151),
            hit(PRISM, .52f, 221)),
    DRAG_EDIT(
            "Drag Edit",
            "Drag Edit",
            hit(KICK, .56f, 296),
            hit(DRAG, .76f, 257),
            hit(GHOST, .52f, 386)),
    BASS_HIT(
            "Bass hit",
            "Басовый удар",
            hit(BASS, .91f, 341),
            hit(WAVE, .49f, 420),
            hit(RGB, .3f, 169)),
    SHIVER("Aftershock", "Афтершок", hit(QUAKE, .68f, 565), hit(JITTER, .43f, 240)),
    CRYSTAL(
            "Crystal",
            "Кристалл",
            hit(SPIN, .37f, 465),
            hit(PRISM, .35f, 300),
            hit(STARS, .97f, 501)),
    PCB("Circuit", "Схема", hit(SORT, .72f, 440), hit(PIXELS, .57f, 310), hit(LASER, .95f, 375)),
    INK_DROP(
            "Pop print",
            "Поп-арт",
            hit(ELASTIC, .83f, 501),
            hit(MANGA, .67f, 301),
            hit(DUOTONE, .9f, 363)),
    TRACKING(
            "Tape jam",
            "Зажевало",
            hit(HANDHELD, .77f, 811),
            hit(SCAN, .78f, 574),
            hit(TAPE, .54f, 611)),
    JUGG("Jugg Edit", "Джагг", hit(KICK, .73f, 236), hit(LASER, .92f, 204), hit(RGB, .53f, 151));

    record Part(CutStyle style, float strength, int millis) {}

    private static Part hit(CutStyle style, float strength, int millis) {
        return new Part(style, strength, millis);
    }

    final String en, ru;
    final Part[] parts;
    static final CutCombo[] ALL = values();

    CutCombo(String en, String ru, Part... parts) {
        this.en = en;
        this.ru = ru;
        this.parts = parts;
    }

    String label() {
        return tr(en, ru);
    }

    String description() {
        StringBuilder s = new StringBuilder(label()).append("  ·  ");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) s.append(" + ");
            s.append(parts[i].style.label());
        }
        return s.toString();
    }

    JSONArray build(JSONObject clip, int[] points, int fps) {
        JSONArray layers = new JSONArray();
        for (Part part : parts) {
            int frames = Math.max(1, Math.round(fps * (part.millis / 1000f)));
            JSONObject fx = CutCue.make(part.style, clip, points, frames, CutCue.Shape.HIT);
            put(fx, fx.optString("cutNode") + ".1", part.strength);
            layers.put(fx);
        }
        return layers;
    }

    static void attach(JSONObject clip, JSONArray layers) {
        JSONArray list = list(clip, "fx");
        for (int i = 0; i < layers.length(); i++) list.put(layers.optJSONObject(i));
    }

    /** One non-destructive effect stack over the sequence. Adding it does not extend the edit. */
    static JSONObject overlay(Timeline t, int from, int until, JSONArray layers) {
        if (from < 0 || until <= from || until > t.duration() || layers.length() == 0)
            throw invalid();
        int track = 0;
        for (JSONObject c : t.ordered())
            if (track(c) >= 0 && start(c) < until && end(c) > from && t.enabled(track(c))) {
                track = Math.max(track, track(c) + 1);
            }
        if (track == 0)
            throw CutOps.issue("Add a picture clip first", "Сначала добавь видео или фото");
        while (!t.enabled(track) || t.free(null, track, from, until - from) != from) track++;
        if (track >= MAX / 100) throw invalid();
        JSONObject layer =
                t.add("adjust", tr("Beat FX", "FX по битам"), "", track, from, until - from);
        put(t.data, "videoTracks", Math.max(t.video(), track + 1));
        attach(layer, layers);
        return layer;
    }
}
