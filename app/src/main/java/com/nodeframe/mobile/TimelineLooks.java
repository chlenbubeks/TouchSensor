package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;

import com.nodeframe.mobile.GraphDocument.Node;
import com.nodeframe.mobile.GraphDocument.Type;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/**
 * Recipes serialize as ordinary TOP graphs. No preset store is required on the receiving device.
 */
final class TimelineLooks {
    static final String[] EN = {
        "Amber hour",
        "Ice blue",
        "Bleach bypass",
        "Teal & orange",
        "Faded film",
        "Silver print",
        "Infrared",
        "Sepia",
        "Rose mist",
        "Vignette",
        "Light leak",
        "Dream glow",
        "Light streaks",
        "Prism",
        "Soft highlights",
        "Sunrise",
        "Two-tone ink",
        "Pencil",
        "Electric edges",
        "Blueprint",
        "Comic print",
        "Night vision",
        "Thermal",
        "Hologram",
        "Mirror",
        "Four mirrors",
        "Kaleidoscope",
        "Cut glass",
        "Tiled lens",
        "Bulge",
        "Orbit",
        "Heat haze",
        "RGB split",
        "VHS drift",
        "CRT",
        "Film grain",
        "Broken glass",
        "Data blocks",
        "Scan lines",
        "Signal loss",
        "Motion smear",
        "Miniature",
        "Threshold",
        "Edge light",
        "Embossed foil",
        "Luma detail",
        "Halation",
        "Soft skin",
        "Face blur",
        "Mosaic patch",
        "Redaction bar",
        "Spotlight",
        "Magnifier",
        "Soft background",
        "Focus box",
        "Color window",
        "Auto levels",
        "Auto white balance",
        "Lift shadows",
        "Compress highlights",
        "Cool tungsten",
        "Vibrance",
        "Low light",
        "Remove green cast",
        "Edge-aware denoise",
        "Chroma denoise",
        "Midtone clarity",
        "Color isolation",
        "Hue replacement",
        "Directional blur",
        "Zoom blur",
        "Spin blur",
        "Tilt shift",
        "Blurred fill",
        "Round corners",
        "Photo frame",
        "Picture in picture",
        "Cinema bars",
        "Caption shade",
        "Handheld",
        "Impact shake",
        "Slow push",
        "Photo pan",
        "Bass zoom"
    };
    static final String[] RU = {
        "Янтарный час",
        "Лёд",
        "Без отбеливания",
        "Бирюза и медь",
        "Выцветшая плёнка",
        "Серебро",
        "Инфракрасный",
        "Сепия",
        "Розовый туман",
        "Виньетка",
        "Засветка",
        "Сияние",
        "Шлейфы света",
        "Призма",
        "Мягкий свет",
        "Рассвет",
        "Две краски",
        "Карандаш",
        "Неоновый контур",
        "Чертёж",
        "Комикс",
        "Ночное зрение",
        "Тепловизор",
        "Голограмма",
        "Зеркало",
        "Четыре зеркала",
        "Калейдоскоп",
        "Грани",
        "Мультилинза",
        "Выпуклая линза",
        "Орбита",
        "Марево",
        "Сдвиг RGB",
        "Кассета VHS",
        "Кинескоп",
        "Зерно",
        "Битое стекло",
        "Блоки данных",
        "Строки",
        "Потеря сигнала",
        "Смаз",
        "Миниатюра",
        "Порог",
        "Свет по краям",
        "Фольга",
        "Детали",
        "Ореол",
        "Мягкая кожа",
        "Скрыть лицо",
        "Мозаика на участке",
        "Скрыть текст",
        "Подсветить объект",
        "Лупа",
        "Размыть фон",
        "Рамка на объекте",
        "Цвет в области",
        "Автоконтраст",
        "Автобаланс белого",
        "Осветлить тени",
        "Смягчить света",
        "Убрать желтизну",
        "Сочность",
        "Тёмный кадр",
        "Убрать зелень",
        "Уменьшить шум",
        "Цветовой шум",
        "Локальный контраст",
        "Оставить один цвет",
        "Заменить цвет",
        "Смаз по углу",
        "Зум-размытие",
        "Вращение",
        "Полоса фокуса",
        "Размытые поля",
        "Скруглить углы",
        "Белая рамка",
        "Картинка в картинке",
        "Кинополосы",
        "Тень для титров",
        "С рук",
        "Удар камеры",
        "Плавный наезд",
        "Панорама фото",
        "Зум под бас"
    };
    // Never renumber a saved look. "look" is persisted in projects and favorite IDs.
    static final int EDIT_BASE = 48;
    private static final String[] KEYWORDS = {
        "лицо номер цензура блюр локально номерной знак blur area hide privacy license plate",
        "лицо номер цензура пиксели pixelate blur block",
        "цензура замазать закрыть чёрная полоса black censor text privacy cover",
        "прожектор затемнить фон фокус highlight dim background",
        "приблизить зум круг увеличение деталь zoom magnify",
        "портрет фокус глубина bokeh background blur portrait",
        "выделить обводка контур указатель label border callout",
        "выделить цвет чб фон spotlight isolate black white",
        "авто уровни контраст exposure auto contrast",
        "авто цвет температура оттенок баланс белого grey world correct",
        "детали темно тёмный lighten dark",
        "пересвет яркость светлые участки exposure whites",
        "желтый жёлтый лампа баланс белого холодный white balance correct yellow",
        "блеклый цвет насыщенность boost saturation",
        "экспозиция темно тёмный ночь осветлить exposure brighten night",
        "люминесцентный свет оттенок баланс белого tint fluorescent",
        "шумоподавление сгладить зерно фото видео кожа noise reduction grain",
        "шумоподавление цветные точки noise reduction color speckles",
        "убрать дымку чёткость структура резкость sharpness detail haze",
        "красный черно-белый выделение диапазон hue red monochrome",
        "оттенок перекрасить выборочный синий change color selective blue",
        "движение скорость размытие motion blur speed",
        "радиальный смаз скорость наезд размытие radial blur speed",
        "смаз радиальный поворот размытие radial motion swirl blur",
        "размытие макет миниатюра фокус глубина blur miniature tilt-shift",
        "вертикальное видео заполнить фон вписать обои портрет без полос blur fill background"
                + " portrait",
        "скругление прозрачный фон рамка cutout rounded edges transparent",
        "фото тень поля карточка border white print shadow",
        "пип вставка окно в углу реакция pip inset overlay reaction",
        "чёрные полосы каше формат кино cinematic black letterbox 2.39",
        "затемнение градиент субтитры фон текст gradient subtitles lower third",
        "живая камера дрожание качание тряска handheld shake",
        "встряска дрожание толчок shake hit bump",
        "приближение зум движение камера медленно zoom ken burns",
        "анимация движение камера слайд горизонтально pan ken burns",
        "музыка звук бас аудио ритм бит пульс audio beat reactive punch"
    };

    static int group(int id) {
        if (id < EDIT_BASE) return 5 + id / 8;
        if (id < 56) return 0;
        if (id < 69) return 1;
        if (id < 73) return 2;
        if (id < 79) return 3;
        return 4;
    }

    static String terms(int id) {
        return EN[id] + " " + RU[id] + (id < EDIT_BASE ? "" : " " + KEYWORDS[id - EDIT_BASE]);
    }

    static final String[] TRANS_EN = {
        "Flash",
        "Defocus",
        "Pixel burst",
        "Whip pan",
        "Exposure dip",
        "Solarize",
        "Color sweep",
        "Lens pulse",
        "Snap zoom", "Camera shake", "Roll", "Shockwave",
        "Ink cut", "Speed lines", "Glitch cut", "Light leak",
        "RGB shift", "Zoom blur", "Whip left", "Shutter"
    };
    static final String[] TRANS_RU = {
        "Засветка",
        "Расфокус",
        "Пиксели",
        "Панорама",
        "Затемнение",
        "Соляризация",
        "Смена тона",
        "Пульс линзы",
        "Зум", "Тряска", "Поворот", "Ударная волна",
        "Тушь", "Лучи", "Глитч", "Засветка плёнки",
        "Сдвиг RGB", "Зум-блюр", "Рывок влево", "Затвор"
    };

    static String name(int n) {
        return tr(EN[n], RU[n]);
    }

    static String transitionName(int n) {
        return tr(TRANS_EN[n], TRANS_RU[n]);
    }

    static int group(Type type) {
        return switch (type) {
            case LEVEL, HSV_ADJUST, MONOCHROME, TOP_TONE_MAP -> 0;
            case BLOOM -> 1;
            case POSTERIZE, EDGE_DETECT, TOP_EMBOSS, INVERT -> 2;
            case LENS_DISTORT, FLIP, TILE -> 3;
            case PIXELATE -> 4;
            default -> 5;
        };
    }

    private final GraphDocument g = new GraphDocument();
    private final JSONObject spec = obj();
    private Node current;
    private final int offset, length;

    private TimelineLooks(int offset, int length) {
        this.offset = offset;
        this.length = Math.max(1, length);
        current = g.add(IMAGE, 0, 0);
        current.uri = "clip:A";
        g.renameNode(current.id, "ClipA");
    }

    private static void set(Node node, float... pairs) {
        for (int i = 0; i < pairs.length; i += 2) node.setValue((int) pairs[i], pairs[i + 1]);
    }

    private Node branch(Type type, float... pairs) {
        Node n = g.add(type, current.x, 174);
        set(n, pairs);
        return n;
    }

    private void link(Node src, Node dst, int port) {
        if (!g.connect(src.id, dst.id, port))
            throw new IllegalStateException(src.type + " → " + dst.type);
    }

    private TimelineLooks add(Type type, float... pairs) {
        Node n = g.add(type, current.x + 242, 0);
        set(n, pairs);
        link(current, n, 0);
        current = n;
        return this;
    }

    private TimelineLooks mix(Node top, int mode, float power) {
        Node base = current;
        Node composite = g.add(COMPOSITE, Math.max(top.x, base.x) + 242, 0);
        set(composite, 0, mode, 1, power);
        link(top, composite, 0);
        link(base, composite, 1);
        current = composite;
        return this;
    }

    private TimelineLooks overlay(Type type, int mode, float strength, float... pairs) {
        Node n = branch(type, pairs);
        if (n.hasInput()) {
            n.x += 242;
            link(current, n, 0);
        }
        return mix(n, mode, strength);
    }

    private TimelineLooks matrix(float r, float green, float b, float x, float y, float z) {
        return add(TOP_CHANNEL_MIX, 0, r, 5, green, 10, b, 16, x, 17, y, 18, z);
    }

    private TimelineLooks ink(float r, float green, float b, float x, float y, float z) {
        return add(MONOCHROME).matrix(r, green, b, x, y, z);
    }

    private TimelineLooks grid(int rows, float gain) {
        return overlay(
                GRID, 2, gain, 0, 1, 1, rows, 2, .5f, 4, .27f, 5, 0, 6, 0, 7, 0, 9, 1, 10, 1, 11, 1,
                12, 1);
    }

    private TimelineLooks split(float delta) {
        Node shifted = branch(TILE, 0, 1, 1, 1, 2, delta, 4, 2);
        shifted.x += 242;
        link(current, shifted, 0);
        Node other = branch(TILE, 0, 1, 1, 1, 2, -delta, 4, 2);
        other.x += 242;
        other.y = -174;
        link(current, other, 0);
        add(CHANNEL_SHUFFLE, 0, 4);
        link(shifted, current, 1);
        add(CHANNEL_SHUFFLE, 2, 6);
        link(other, current, 1);
        return this;
    }

    private TimelineLooks distort(
            float radiusX, float radiusY, float scale, int algorithm, float speed) {
        Node map = branch(NOISE, 0, scale, 1, 17, 2, speed, 3, 2, 5, 1, 9, algorithm);
        add(DISPLACE, 0, radiusX, 1, radiusY, 3, 0);
        link(map, current, 1);
        return this;
    }

    private void keys(Node node, int param, float... values) {
        if (length < 2) return;
        org.json.JSONArray arr = list(child(spec, "curves"), node.id + "." + param);
        for (int i = 0; i < values.length; i++)
            key(
                    arr,
                    obj(
                            "frame",
                            offset + Math.round(i * (length - 1f) / (values.length - 1)),
                            "shape",
                            "Smooth",
                            "value",
                            values[i]));
    }

    private JSONObject finish(String name) {
        add(OUTPUT);
        g.setOutput(current.id);
        g.setPreview(current.id);
        put(spec, "name", name);
        put(spec, "graph", parse(g.toJson()));
        return spec;
    }

    static JSONObject make(int id, int offset, int length) {
        TimelineLooks b = new TimelineLooks(offset, length);
        b.recipe(id);
        put(b.spec, "look", id);
        return b.finish(EN[id]);
    }

    /** Copy the time base with the preset rather than baking a trimmed clip's offset into keys. */
    static JSONObject capture(JSONObject spec, JSONObject clip) {
        JSONObject out = parse(spec.toString());
        out.remove("linkId");
        if (clip != null && out.has("curves"))
            put(out, "presetTiming", obj("start", clip.optInt("timeOffset"), "frames", len(clip)));
        return out;
    }

    static JSONObject paste(JSONObject preset, int offset, int length) {
        JSONObject result = parse(preset.toString());
        JSONObject span = result.optJSONObject("presetTiming");
        result.remove("presetTiming");
        JSONObject curves = result.optJSONObject("curves");
        if (span == null || curves == null) return result; // 1.1 presets use absolute key times.
        int from = span.optInt("start"), n = Math.max(1, span.optInt("frames", 1));
        if (offset == from && n == length) return result;
        JSONObject scaled = obj();
        for (Iterator<String> it = curves.keys(); it.hasNext(); ) {
            String name = it.next();
            org.json.JSONArray points = curves.optJSONArray(name);
            if (points == null || points.length() == 0) continue;
            put(scaled, name, fitKeys(points, from, n, offset, length));
        }
        boolean rebuild=CutCue.generated(result,from);
        put(result, "curves", scaled);
        CutCue.scaleHints(result, from, n, offset, length);
        // An attack and its trailing zero can round onto the same frame when pasting onto
        // a short clip. Regenerate only the original, unedited pair of timing curves.
        int[] hits=CutCue.clocks(result);
        if(rebuild&&hits.length>0)
            CutCue.timing(result,hits,result.optInt("cutFrames"),CutCue.shape(result));
        return result;
    }

    /** Keep both visible endpoints when copying keys across clip lengths and trims. */
    static JSONArray fitKeys(JSONArray points, int from, int n, int offset, int length) {
        JSONArray retimed = new JSONArray();
        if (points == null || points.length() == 0 || n < 1 || length < 1) return retimed;
        TreeMap<Integer, JSONObject> keys = new TreeMap<>();
        for (int j = 0; j < points.length(); j++) {
            JSONObject point = points.optJSONObject(j);
            if (point == null) continue;
            int at = point.optInt("frame");
            if (at < from || at >= from + n) continue;
            int f =
                    offset
                            + (int)
                                    Math.round(
                                            (at - (double) from)
                                                    * (length - 1)
                                                    / Math.max(1, n - 1));
            if (f == offset && at != from || f == offset + length - 1 && at != from + n - 1)
                continue;
            keys.put(f, point);
        }
        // Preserve exact endpoints even when the source has been trimmed through a curve.
        for (int frame : new int[] {offset, offset + length - 1}) {
            if (!keys.containsKey(frame) || length == 1)
                keys.put(
                        frame,
                        obj(
                                "shape",
                                "Smooth",
                                "value",
                                curve(points, frame == offset ? from : from + n - 1, 0)));
        }
        for (Map.Entry<Integer, JSONObject> entry : keys.entrySet()) {
            JSONObject copy = parse(entry.getValue().toString());
            retimed.put(put(copy, "frame", entry.getKey()));
        }
        return retimed;
    }

    private void card(
            int background,
            float zoom,
            float x,
            float y,
            float rounding,
            float border,
            float shadow) {
        add(TOP_CARD, 0, background, 1, zoom, 2, x, 3, y, 4, rounding, 5, border, 6, shadow);
        put(spec, "fitMedia", true);
    }

    private void recipe(int i) {
        switch (i) {
            case 0 -> matrix(1.14f, .99f, .79f, .045f, .012f, .02f).add(TOP_LUMA_LEVEL, 1, 1.13f);
            case 1 -> matrix(.74f, .99f, 1.13f, 0, .04f, .08f).add(HSV_ADJUST, 1, .83f);
            case 2 -> add(HSV_ADJUST, 1, .37f).overlay(MONOCHROME, 8, .85f).add(LEVEL, 1, 1.31f);
            case 3 ->
                    matrix(1.24f, .9f, .7f, -.075f, .08f, .16f)
                            .add(HSV_ADJUST, 1, 1.32f)
                            .add(TOP_TONE_MAP, 0, 1, 1, -.7f);
            case 4 ->
                    add(LEVEL, 1, .92f, 2, 1.11f, 6, .11f, 7, .92f)
                            .add(HSV_ADJUST, 1, .65f)
                            .matrix(1, .96f, 1.02f, .04f, .01f, 0);
            case 5 -> ink(.92f, .96f, 1, .015f, .025f, .054f).add(LEVEL, 1, 1.4f, 2, .86f);
            case 6 -> add(TOP_REORDER, 0, 1, 1, 2, 2, 0).add(HSV_ADJUST, 0, -35, 1, 1.4f);
            case 7 -> ink(1.05f, .82f, .57f, .107f, .051f, .033f);
            case 8 ->
                    matrix(1, .76f, .91f, .10f, .07f, .1f)
                            .add(BLOOM, 0, .56f, 2, 16, 3, .44f, 4, 1);
            case 9 ->
                    overlay(
                            RAMP, 2, .78f, 0, 1, 2, 1.2f, 7, 1, 8, 1, 9, 1, 10, .08f, 11, .08f, 12,
                            .10f, 15, 1);
            case 10 -> {
                Node sun =
                        branch(
                                RAMP, 0, 1, 5, .08f, 6, .12f, 7, 1, 8, .30f, 9, .04f, 10, 0, 11, 0,
                                12, 0, 15, 1);
                keys(sun, 5, -.15f, .17f, -.18f);
                mix(sun, 3, .82f);
            }
            case 11 -> overlay(BLUR, 3, .65f, 0, 10, 2, 1).add(HSV_ADJUST, 1, .86f);
            case 12 -> overlay(BLUR, 3, .64f, 0, 26, 1, 1, 2, 1).add(LEVEL, 1, 1.19f, 0, -.09f);
            case 13 -> split(.015f).add(BLOOM, 0, .53f, 2, 8, 3, .63f);
            case 14 -> add(TOP_TONE_MAP, 0, 2, 1, .68f).add(BLOOM, 0, .58f, 2, 13, 3, .64f, 4, 1);
            case 15 ->
                    overlay(
                            RAMP, 8, .77f, 1, 90, 7, .97f, 8, .38f, 9, .13f, 10, .37f, 11, .14f, 12,
                            .67f);
            case 16 -> add(THRESHOLD, 0, .47f).matrix(.94f, .66f, .25f, .06f, .08f, .2f);
            case 17 -> add(EDGE_DETECT, 0, 2.15f).add(INVERT).add(MONOCHROME).add(LEVEL, 1, 2);
            case 18 ->
                    add(EDGE_DETECT, 0, 2, 2, 2, 4, .15f, 5, .89f, 6, 1)
                            .add(BLOOM, 0, .21f, 2, 7, 3, 1.8f);
            case 19 -> add(EDGE_DETECT, 0, 3).matrix(.85f, .82f, .75f, 0, .18f, .42f);
            case 20 ->
                    add(HSV_ADJUST, 1, 1.6f)
                            .add(POSTERIZE, 0, 5)
                            .add(EDGE_DETECT, 0, 1.15f, 3, 1, 4, .03f, 5, .03f, 6, .03f);
            case 21 ->
                    ink(.15f, 1.3f, .46f, .025f, .12f, .01f)
                            .grid(45, .28f)
                            .overlay(NOISE, 8, .27f, 0, 64, 2, 3, 9, 2);
            case 22 ->
                    add(MONOCHROME)
                            .matrix(2, 1.5f, -1.45f, -.23f, -.51f, .98f)
                            .add(TOP_LIMIT, 2, 1.4f, 3, 2);
            case 23 -> ink(.32f, 1.1f, 1.4f, .02f, .07f, .18f).grid(32, .61f).split(.011f);
            case 24 -> add(TILE, 0, 2, 1, 1, 4, 1);
            case 25 -> add(TILE, 0, 2, 1, 2, 4, 1);
            case 26 -> add(KALEIDOSCOPE, 0, 8, 1, 13, 2, 1.23f, 5, 3);
            case 27 ->
                    add(KALEIDOSCOPE, 0, 4, 1, 45, 2, .66f, 5, 3).add(LENS_DISTORT, 0, .4f, 5, 2);
            case 28 -> add(LENS_DISTORT, 0, -.39f, 5, 2).add(TILE, 0, 3, 1, 3, 4, 1);
            case 29 -> add(LENS_DISTORT, 0, .65f, 1, .16f, 4, 1.19f, 5, 1);
            case 30 -> {
                add(KALEIDOSCOPE, 0, 9, 5, 3);
                keys(current, 1, 0, 177, 360);
                keys(current, 2, 1, .55f, 1);
            }
            case 31 -> distort(.025f, .073f, 9, 1, 1.73f);
            case 32 -> split(.028f);
            case 33 ->
                    split(.006f)
                            .distort(.04f, 0, 23, 0, 2.3f)
                            .grid(41, .48f)
                            .add(HSV_ADJUST, 1, .81f);
            case 34 ->
                    add(LENS_DISTORT, 0, .23f, 4, .94f, 5, 0)
                            .grid(48, .5f)
                            .overlay(
                                    RAMP, 2, .64f, 0, 1, 7, 1, 8, 1, 9, 1, 10, .18f, 11, .21f, 12,
                                    .4f);
            case 35 -> overlay(NOISE, 8, .39f, 0, 128, 1, 9, 2, 4, 9, 2);
            case 36 -> distort(.19f, .15f, 7, 3, 0);
            case 37 ->
                    add(PIXELATE, 0, 4, 1, 14)
                            .distort(.27f, .02f, 17, 2, 1.62f)
                            .add(POSTERIZE, 0, 6);
            case 38 -> grid(26, .67f);
            case 39 -> {
                distort(.18f, .01f, 19, 2, 4).split(.02f).add(INVERT, 0, .02f);
                keys(current, 0, 0, .06f, .95f, .0f, .03f, 1, .0f);
            }
            case 40 -> add(BLUR, 0, 20, 1, 0, 2, 2);
            case 41 -> {
                Node map =
                        branch(
                                RAMP, 0, 0, 1, 90, 2, 2, 4, 2, 7, 1, 8, 1, 9, 1, 10, 0, 11, 0, 12,
                                0);
                add(LUMA_BLUR, 1, 15, 2, 1.3f);
                link(map, current, 1);
                add(HSV_ADJUST, 1, 1.36f);
            }
            case 42 -> add(THRESHOLD);
            case 43 -> overlay(SLOPE, 3, .86f, 0, 2, 1, 2.88f, 3, 1);
            case 44 -> add(TOP_NORMAL_MAP, 0, 4, 1, 3).add(TOP_TONE_MAP, 0, 1, 1, .75f);
            case 45 ->
                    add(TOP_LUMA_LEVEL, 1, 1.28f, 2, .98f).add(SHARPEN, 0, 1.66f, 1, 2, 2, .035f);
            case 46 -> {
                Node original = current;
                add(BLOOM, 0, .48f, 2, 18, 3, 1.4f, 4, 5);
                matrix(1, .27f, .1f, 0, 0, 0);
                Node red = current;
                current = original;
                mix(red, 3, .64f);
                original.y = 174;
            }
            case 47 -> overlay(BLUR, 0, .52f, 0, 4, 2, 1).add(LEVEL, 1, 1.05f, 2, 1.12f);
            case 48 -> add(TOP_REGION, 3, .29f, 4, .45f, 5, 1, 6, .1f, 7, .9f);
            case 49 -> add(TOP_REGION, 0, 1, 3, .42f, 4, .29f, 5, .12f, 6, 0, 7, .52f);
            case 50 -> add(TOP_REGION, 0, 2, 3, .58f, 4, .17f, 5, 0, 6, 0, 7, 1, 8, 0, 9, 0, 10, 0);
            case 51 -> add(TOP_REGION, 0, 3, 3, .59f, 4, .76f, 5, 1, 6, .38f, 7, .69f);
            case 52 ->
                    add(TOP_REGION, 0, 4, 3, .34f, 4, .58f, 5, 1, 6, 0, 7, .34f, 8, 1, 9, 1, 10, 1);
            case 53 -> add(TOP_REGION, 0, 5, 3, .65f, 4, 1.08f, 5, 1, 6, .45f, 7, .58f);
            case 54 -> add(TOP_REGION, 0, 6, 3, .47f, 4, .51f, 5, .18f, 6, 0, 7, .43f);
            case 55 -> add(TOP_REGION, 0, 7, 3, .56f, 4, .88f, 5, 1, 6, .32f, 7, 1);
            case 56 -> add(TOP_BALANCE, 1, 0, 6, .87f, 8, 2);
            case 57 -> add(TOP_BALANCE, 1, 0, 7, .86f);
            case 58 -> add(TOP_BALANCE, 1, .72f);
            case 59 -> add(TOP_BALANCE, 1, 0, 2, -.81f);
            case 60 -> add(TOP_BALANCE, 1, 0, 4, -.54f, 5, .07f);
            case 61 -> add(TOP_BALANCE, 1, 0, 3, .9f);
            case 62 -> add(TOP_BALANCE, 0, .57f, 1, .43f, 2, -.8f, 3, .12f);
            case 63 -> add(TOP_BALANCE, 1, 0, 5, .5f);
            case 64 -> add(TOP_CLEANUP, 0, .92f, 1, .83f, 2, .25f);
            case 65 -> add(TOP_CLEANUP, 0, 0, 1, 1, 2, .4f);
            case 66 -> add(TOP_CLEANUP, 0, 0, 1, 0, 3, .89f, 4, .53f);
            case 67 -> add(TOP_HUE_RANGE, 0, 8, 1, 25, 2, 13);
            case 68 -> add(TOP_HUE_RANGE, 0, 225, 1, 35, 2, 24, 3, -74, 5, 1);
            case 69 -> add(TOP_MOTION_BLUR, 0, 0, 1, .62f, 2, 20, 7, 13);
            case 70 -> add(TOP_MOTION_BLUR, 0, 1, 1, .8f, 7, 13);
            case 71 -> add(TOP_MOTION_BLUR, 0, 2, 1, .68f, 7, 13);
            case 72 -> add(TOP_MOTION_BLUR, 0, 3, 1, .49f, 2, -9, 5, .16f, 6, .27f);
            case 73 -> card(0, .92f, .5f, .5f, .03f, 0, .28f);
            case 74 -> card(1, .95f, .5f, .5f, .32f, 0, 0);
            case 75 -> card(1, .81f, .5f, .45f, .04f, .04f, .48f);
            case 76 -> card(1, .36f, .95f, .91f, .16f, .008f, .58f);
            case 77 -> add(TOP_MATTE_BARS, 0, 0, 1, 2.39f);
            case 78 -> add(TOP_MATTE_BARS, 0, 1, 2, .42f, 3, 1, 4, .86f);
            case 79 -> add(TOP_CAMERA_MOVE, 0, 1.026f, 4, .24f, 5, 1.17f);
            case 80 -> {
                add(TOP_CAMERA_MOVE, 0, 1.06f, 4, .88f, 5, 7.3f);
                keys(current, 4, .94f, .43f, .12f, 0, 0);
            }
            case 81 -> {
                add(TOP_CAMERA_MOVE, 0, 1.05f, 4, 0);
                keys(current, 0, 1.025f, 1.28f);
            }
            case 82 -> {
                add(TOP_CAMERA_MOVE, 0, 1.28f, 4, 0);
                keys(current, 1, .03f, .97f);
            }
            case 83 -> {
                add(TOP_CAMERA_MOVE, 0, 1.07f, 4, 0);
                put(child(spec, "bands"), current.id + ".0", obj("band", 0, "gain", .54f));
            }
            default -> throw invalid();
        }
    }

    static final CutStyle[] CUT_TRANSITIONS = {
        CutStyle.PUNCH, CutStyle.JOLT, CutStyle.ROLL, CutStyle.WAVE,
        CutStyle.INK, CutStyle.RAYS, CutStyle.GLITCH, CutStyle.BURN,
        CutStyle.RGB, CutStyle.ZOOM, CutStyle.SWIPE, CutStyle.BARS
    };
    static final int CUT_BASE = 8;

    static JSONObject transition(int index, int frames) {
        TimelineLooks b = new TimelineLooks(0, frames);
        Node target = b.branch(IMAGE);
        target.uri = "clip:B";
        b.g.renameNode(target.id, "ClipB");
        Node progress = b.g.add(MATH_CONSTANT, 242, 181);
        b.g.renameNode(progress.id, "Progress");
        b.mix(target, 0, 1);
        if (!b.g.bindParameter(b.current.id, 1, progress.id, "chan1")) throw invalid();
        String u = "op('Progress')['chan1']";
        String hill = "(4*" + u + "*(1-" + u + "))";
        int param = 0;
        String expression;
        switch (index) {
            case 0 -> {
                b.add(LEVEL);
                expression = ".86*" + hill;
            }
            case 1 -> {
                b.add(BLUR, 2, 1);
                expression = "18*" + hill;
            }
            case 2 -> {
                b.add(PIXELATE);
                expression = "1+48*" + hill;
            }
            case 3 -> {
                b.add(BLUR, 1, 0, 2, 1, 3, 1);
                expression = "31*" + hill;
            }
            case 4 -> {
                b.add(LEVEL);
                expression = "-0.94*" + hill;
            }
            case 5 -> {
                b.add(INVERT);
                expression = hill;
            }
            case 6 -> {
                b.add(HSV_ADJUST);
                expression = "165*" + hill;
            }
            case 7 -> {
                b.add(LENS_DISTORT, 5, 1);
                expression = "0.86*" + hill;
            }
            default -> {
                if (index < CUT_BASE || index >= TRANS_EN.length) throw invalid();
                CutStyle style = CUT_TRANSITIONS[index - CUT_BASE];
                int tint = style.tint;
                b.add(TOP_IMPACT, 0, style.ordinal(), 1, style.strength, 6,
                        style == CutStyle.SWIPE ? 180 : style.angle,
                        9, (tint >> 16 & 255) / 255f, 10, (tint >> 8 & 255) / 255f,
                        11, (tint & 255) / 255f);
                if (!b.g.setBinding(b.current.id, 3, u)) throw invalid();
                param = 2;
                expression = hill;
            }
        }
        if (!b.g.setBinding(b.current.id, param, expression)) throw invalid();
        put(b.spec, "transitionId", index);
        put(b.spec, "frames", frames);
        return b.finish(TRANS_EN[index]);
    }
}
