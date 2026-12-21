package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;

import com.nodeframe.mobile.GraphDocument.Node;
import com.nodeframe.mobile.GraphDocument.Type;

import org.json.JSONObject;

import java.util.*;

/**
 * Recipes serialize as ordinary TOP graphs. No preset store is required on the receiving device.
 */
final class TimelineLooks {
    static final String[] EN = {
        "Amber hour", "Ice blue", "Bleach bypass", "Teal & orange", "Faded film", "Silver print",
                "Infrared", "Sepia",
        "Rose mist", "Vignette", "Light leak", "Dream glow", "Light streaks", "Prism",
                "Soft highlights", "Sunrise",
        "Two-tone ink", "Pencil", "Electric edges", "Blueprint", "Comic print", "Night vision",
                "Thermal", "Hologram",
        "Mirror", "Four mirrors", "Kaleidoscope", "Cut glass", "Tiled lens", "Bulge", "Orbit",
                "Heat haze",
        "RGB split", "VHS drift", "CRT", "Film grain", "Broken glass", "Data blocks", "Scan lines",
                "Signal loss",
        "Motion smear", "Miniature", "Threshold", "Edge light", "Embossed foil", "Luma detail",
                "Halation", "Soft skin"
    };
    static final String[] RU = {
        "Янтарный час", "Лёд", "Без отбеливания", "Бирюза и медь", "Выцветшая плёнка", "Серебро",
                "Инфракрасный", "Сепия",
        "Розовый туман", "Виньетка", "Засветка", "Сияние", "Шлейфы света", "Призма", "Мягкий свет",
                "Рассвет",
        "Две краски", "Карандаш", "Неоновый контур", "Чертёж", "Комикс", "Ночное зрение",
                "Тепловизор", "Голограмма",
        "Зеркало", "Четыре зеркала", "Калейдоскоп", "Грани", "Мультилинза", "Лупа", "Орбита",
                "Марево",
        "Сдвиг RGB", "Кассета VHS", "Кинескоп", "Зерно", "Битое стекло", "Блоки данных", "Строки",
                "Потеря сигнала",
        "Смаз", "Миниатюра", "Порог", "Свет по краям", "Фольга", "Детали", "Ореол", "Мягкая кожа"
    };
    static final String[] TRANS_EN = {
        "Flash",
        "Defocus",
        "Pixel burst",
        "Whip pan",
        "Exposure dip",
        "Solarize",
        "Color sweep",
        "Lens pulse"
    };
    static final String[] TRANS_RU = {
        "Засветка",
        "Расфокус",
        "Пиксели",
        "Панорама",
        "Затемнение",
        "Соляризация",
        "Смена тона",
        "Пульс линзы"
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
            default -> throw invalid();
        }
    }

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
            default -> throw invalid();
        }
        if (!b.g.setBinding(b.current.id, param, expression)) throw invalid();
        put(b.spec, "transitionId", index);
        put(b.spec, "frames", frames);
        return b.finish(TRANS_EN[index]);
    }
}
