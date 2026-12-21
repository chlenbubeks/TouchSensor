package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;

import org.json.*;

import java.io.*;
import java.util.*;

/** Inspector panels operate on the same clip JSON that the renderer receives. */
final class TimelineTools {
    final TimelineActivity a;
    String copiedKeys;
    JSONObject copiedFx;
    String[] shapes = {"Smooth", "Ease", "Out", "Linear", "Elastic", "Bounce", "Hold", "Bezier"};
    int wheel, channel;

    TimelineTools(TimelineActivity host) {
        a = host;
    }

    void motion() {
        JSONObject c = a.clip();
        if (c == null) return;
        a.panel(tr("Motion", "Движение"));
        animation(c, "enter", tr("In", "Вход"));
        animation(c, "exit", tr("Out", "Выход"));
        param(c, "opacity", tr("Opacity", "Непрозрачность"), 0, 1, 1, this::motion);
        param(c, "zoom", tr("Zoom", "Масштаб"), 0, 3, 1, this::motion);
        param(c, "angle", tr("Rotation", "Поворот"), -180, 180, 0, this::motion);
        param(c, "x", "X", -1, 1, 0, this::motion);
        param(c, "y", "Y", -1, 1, 0, this::motion);
    }

    void animation(JSONObject c, String side, String title) {
        JSONObject m = c.optJSONObject(side);
        String[] styles = {"Off", "Fade", "Zoom", "Left", "Right", "Up", "Spin"};
        String[] names =
                AppLanguage.isRussian()
                        ? new String[] {
                            "Выкл.", "Плавно", "Зум", "Слева", "Справа", "Снизу", "Вращение"
                        }
                        : styles;
        int index =
                m == null ? 0 : Math.max(0, Arrays.asList(styles).indexOf(m.optString("style")));
        a.action(
                title + "  ·  " + names[index],
                m != null,
                () ->
                        a.choices(
                                title,
                                names,
                                i -> {
                                    if (i == 0) c.remove(side);
                                    else
                                        put(
                                                c,
                                                side,
                                                obj(
                                                        "style",
                                                        styles[i],
                                                        "frames",
                                                        Math.max(
                                                                2,
                                                                Math.min(
                                                                        len(c), a.project.fps / 2)),
                                                        "ease",
                                                        "Smooth"));
                                    a.changed();
                                    motion();
                                }));
        if (m == null) return;
        a.slider(
                tr("Frames", "Кадры"),
                1,
                Math.max(2, len(c)),
                m.optInt("frames"),
                v -> put(m, "frames", Math.max(1, Math.round(v))));
        a.action(
                m.optString("ease"),
                () ->
                        a.choices(
                                tr("Easing", "Кривая"),
                                Arrays.copyOf(shapes, 6),
                                i -> {
                                    put(m, "ease", shapes[i]);
                                    a.changed();
                                    motion();
                                }));
    }

    void param(
            JSONObject owner,
            String key,
            String label,
            float min,
            float max,
            float def,
            Runnable back) {
        a.slider(label, min, max, f(owner, key, def), v -> put(owner, key, v));
        boolean hasKeys =
                owner.optJSONObject("curves") != null && owner.optJSONObject("curves").has(key);
        boolean hasBand =
                owner.optJSONObject("bands") != null && owner.optJSONObject("bands").has(key);
        LinearLayout l = a.layout(true);
        a.weight(
                l,
                a.button(
                        "◇ " + tr("Keys", "Ключи"),
                        hasKeys,
                        () -> curve(owner, key, label, min, max, def, back)));
        a.weight(
                l,
                a.button("♫ " + tr("Audio", "Звук"), hasBand, () -> band(owner, key, label, back)));
        a.row(l, 36);
    }

    void band(JSONObject owner, String key, String name, Runnable back) {
        a.panel(name);
        a.action("‹ " + tr("Back", "Назад"), back);
        a.hint(
                tr(
                        "Base value + band level × gain. Uses all audio tracks.",
                        "Значение + уровень частоты × усиление. Учитываются все аудиодорожки."));
        JSONObject bands = child(owner, "bands"), selected = bands.optJSONObject(key);
        String[] names = {tr("Bass", "Бас"), tr("Mids", "Средние"), tr("Treble", "Высокие")};
        for (int i = 0; i < 3; i++) {
            int channel = i;
            a.action(
                    names[i],
                    selected != null && selected.optInt("band") == i,
                    () -> {
                        put(bands, key, obj("band", channel, "gain", f(selected, "gain", 1)));
                        a.changed();
                        band(owner, key, name, back);
                    });
        }
        if (selected != null) {
            a.slider(
                    tr("Gain", "Усиление"),
                    -5,
                    5,
                    f(selected, "gain", 1),
                    v -> put(selected, "gain", v));
            a.action(
                    tr("Disconnect", "Отвязать"),
                    () -> {
                        bands.remove(key);
                        a.changed();
                        back.run();
                    });
        }
    }

    void curve(
            JSONObject owner,
            String name,
            String caption,
            float min,
            float max,
            float def,
            Runnable back) {
        JSONObject c = a.clip();
        if (c == null) return;
        a.pause();
        a.panel(caption);
        Runnable open = () -> curve(owner, name, caption, min, max, def, back);
        a.action("‹ " + tr("Back", "Назад"), back);
        JSONObject curves = child(owner, "curves");
        JSONArray keys = list(curves, name);
        int offset = c.optInt("timeOffset"), length = len(c);
        a.hint(
                tr(
                        "Tap to add. Drag keys or orange Bézier handles.",
                        "Коснись графика для ключа. Тяни точки и оранжевые ручки Безье."));
        TimelinePlots.Curve plot = new TimelinePlots.Curve(a, keys, offset, length, min, max);
        a.row(plot, 148);
        plot.setOnClickListener(
                v -> {
                    int scroll = a.properties.getScrollY();
                    open.run();
                    a.properties.post(() -> a.properties.scrollTo(0, scroll));
                });
        a.slider(
                tr("Frame", "Кадр"),
                0,
                Math.max(1, length - 1),
                local(c, a.frame),
                v -> {
                    a.seek(start(c) + Math.min(length - 1, Math.max(0, Math.round(v))));
                    a.strip.follow();
                    plot.invalidate();
                });
        a.action(
                tr("Add key here", "Поставить ключ"),
                true,
                () -> {
                    int frame = offset + local(c, a.frame);
                    a.input(
                            caption,
                            num(Timeline.curve(keys, frame, f(owner, name, def))),
                            true,
                            s -> {
                                key(
                                        keys,
                                        obj(
                                                "frame",
                                                frame,
                                                "value",
                                                Float.parseFloat(s.replace(',', '.')),
                                                "shape",
                                                "Smooth"));
                                a.changed();
                                open.run();
                            });
                });
        a.action(
                tr("Interpolation", "Интерполяция"),
                () ->
                        a.choices(
                                caption,
                                shapes,
                                i -> {
                                    if (keys.length() == 0) {
                                        key(
                                                keys,
                                                obj("frame", offset, "value", f(owner, name, def)));
                                        key(keys, obj("frame", offset + length - 1, "value", max));
                                    }
                                    for (int j = 0; j < keys.length(); j++)
                                        put(keys.optJSONObject(j), "shape", shapes[i]);
                                    a.changed();
                                    open.run();
                                }));
        a.action(
                tr("Copy keys", "Скопировать ключи"),
                () -> {
                    copiedKeys = obj("offset", offset, "length", length, "keys", keys).toString();
                    open.run();
                });
        if (copiedKeys != null)
            a.action(
                    tr("Paste · fit to clip", "Вставить по длине клипа"),
                    () -> {
                        JSONObject src = parse(copiedKeys);
                        JSONArray pasted = new JSONArray(), arr = src.optJSONArray("keys");
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject k = arr.optJSONObject(i);
                            int to =
                                    Math.round(
                                            (k.optInt("frame") - src.optInt("offset"))
                                                    * (length - 1f)
                                                    / Math.max(1, src.optInt("length") - 1));
                            if (to >= 0 && to < length) key(pasted, put(k, "frame", to + offset));
                        }
                        put(curves, name, pasted);
                        a.changed();
                        open.run();
                    });
        a.action(
                tr("Clear curve", "Убрать кривую"),
                () -> {
                    curves.remove(name);
                    a.changed();
                    back.run();
                });
        for (int i = 0; i < keys.length(); i++) {
            int index = i;
            JSONObject k = keys.optJSONObject(i);
            a.action(
                    "◇ "
                            + (k.optInt("frame") - offset)
                            + "  ·  "
                            + num(f(k, "value", 0))
                            + "  ·  "
                            + k.optString("shape", "Smooth"),
                    () -> {
                        a.seek(start(c) + k.optInt("frame") - offset);
                        plot.invalidate();
                        a.strip.follow();
                        a.choices(
                                caption,
                                new String[] {
                                    tr("Value", "Значение"),
                                    tr("Interpolation", "Интерполяция"),
                                    tr("Delete", "Удалить")
                                },
                                which -> {
                                    if (which == 0)
                                        a.input(
                                                caption,
                                                num(f(k, "value", 0)),
                                                true,
                                                s -> {
                                                    put(
                                                            k,
                                                            "value",
                                                            Float.parseFloat(s.replace(',', '.')));
                                                    a.changed();
                                                    open.run();
                                                });
                                    if (which == 1)
                                        a.choices(
                                                caption,
                                                shapes,
                                                n -> {
                                                    put(k, "shape", shapes[n]);
                                                    a.changed();
                                                    open.run();
                                                });
                                    if (which == 2) {
                                        keys.remove(index);
                                        a.changed();
                                        open.run();
                                    }
                                });
                    });
        }
    }

    void color() {
        if (!a.visual()) return;
        JSONObject c = a.clip(), g = child(c, "colorGrade");
        a.panel(tr("Color", "Цвет"));
        a.action(
                tr("Wheels", "Цветовые круги") + " · " + TimelineGrade.WHEELS[wheel],
                true,
                () ->
                        a.choices(
                                tr("Wheels", "Круги"),
                                TimelineGrade.WHEELS,
                                i -> {
                                    wheel = i;
                                    color();
                                }));
        String name = TimelineGrade.WHEELS[wheel];
        a.row(new TimelinePlots.Wheel(a, g, name), 155);
        a.slider(name, -1, 1, f(g, name, 0), v -> put(g, name, v));
        a.action(
                tr("Reset", "Сброс") + " " + name,
                () -> {
                    g.remove(name);
                    g.remove(name + "X");
                    g.remove(name + "Y");
                    a.changed();
                    color();
                });
        a.action(
                tr("Curves", "Кривые") + " · " + TimelineGrade.RGB[channel],
                () ->
                        a.choices(
                                "RGB",
                                TimelineGrade.RGB,
                                i -> {
                                    channel = i;
                                    color();
                                }));
        a.row(new TimelinePlots.Tone(a, g, channel), 139);
        a.action(tr("Import LUT · .cube", "Загрузить LUT · .cube"), () -> a.pick(LUT));
        if (g.has("lut")) {
            a.slider("LUT", 0, 1, f(g, "lutMix", 1), v -> put(g, "lutMix", clamp(v)));
            a.action(
                    tr("Remove LUT", "Убрать LUT"),
                    () -> {
                        g.remove("lut");
                        a.changed();
                        color();
                    });
        }
        a.hint(tr("Selective color · target hue", "Выборочный цвет · исходный оттенок"));
        a.slider(tr("Hue", "Тон"), 0, 360, f(g, "hue", 0), v -> put(g, "hue", v));
        a.slider(tr("Width", "Диапазон"), 1, 180, f(g, "width", 35), v -> put(g, "width", v));
        a.slider(tr("Shift", "Сдвиг"), -180, 180, f(g, "shift", 0), v -> put(g, "shift", v));
        a.slider(tr("Saturation", "Насыщенность"), 0, 3, f(g, "sat", 1), v -> put(g, "sat", v));
        a.action(
                tr("Scopes", "Приборы"),
                () ->
                        a.choices(
                                tr("Scopes", "Приборы"),
                                new String[] {
                                    tr("Picture", "Кадр"), "Histogram", "Waveform", "Vectorscope"
                                },
                                i -> {
                                    a.monitor.mode = i == 0 ? 0 : i + 2;
                                    a.monitor.invalidate();
                                }));
        a.action(
                tr("Reset grade", "Сбросить цвет"),
                () -> {
                    c.remove("colorGrade");
                    a.changed();
                    color();
                });
    }

    void mask() {
        if (!a.visual()) return;
        JSONObject c = a.clip();
        a.panel(tr("Mask & tracking", "Маска и трекинг"));
        a.pause();
        a.monitor.mode = 1;
        a.monitor.targetX = -1;
        a.hint(
                tr(
                        "Draw a closed outline on the picture. Draw again on a different frame to"
                            + " animate.",
                        "Обведи объект на видео. Нарисуй контур в другом кадре для анимации."));
        a.action(
                tr("Draw mask", "Рисовать маску"),
                true,
                () -> {
                    a.monitor.mode = 1;
                    a.monitor.invalidate();
                });
        a.action(
                c.optBoolean("cutout")
                        ? tr("Cut out", "Вырезать объект")
                        : tr("Effects inside", "Эффекты внутри"),
                () -> {
                    put(c, "cutout", !c.optBoolean("cutout"));
                    a.changed();
                    mask();
                });
        a.action(
                tr("Invert", "Инверсия"),
                c.optBoolean("inverse"),
                () -> {
                    put(c, "inverse", !c.optBoolean("inverse"));
                    a.changed();
                    mask();
                });
        a.action(
                tr("Pick tracking point", "Выбрать точку трекинга"),
                () -> {
                    a.monitor.mode = 2;
                    a.monitor.targetX = -1;
                    a.message(
                            tr(
                                    "Tap a high-contrast detail in the mask",
                                    "Коснись контрастной детали внутри маски"));
                });
        a.action(tr("Track mask forward", "Вести маску вперёд"), this::trackMask);
        a.action(
                tr("Delete mask key", "Удалить ключ маски"),
                () -> {
                    JSONArray keys = list(c, "masks");
                    int here = local(c, a.frame) + c.optInt("timeOffset");
                    for (int i = keys.length() - 1; i >= 0; i--)
                        if (keys.optJSONObject(i).optInt("frame") == here) keys.remove(i);
                    a.changed();
                    mask();
                });
        a.action(
                tr("Remove mask", "Убрать маску"),
                () -> {
                    c.remove("masks");
                    a.changed();
                    mask();
                });
    }

    void trackMask() {
        JSONObject c = a.clip();
        TimelineMonitor m = a.monitor;
        if (c == null
                || m.targetX < 0
                || m.targetFrame != a.frame
                || !"video".equals(c.optString("kind"))) {
            a.message(
                    tr(
                            "Select a tracking point on a video frame",
                            "Выбери точку трекинга на текущем кадре видео"));
            return;
        }
        a.pause();
        int at = a.frame;
        float x = m.targetX, y = m.targetY;
        Timeline copy = new Timeline(a.project.data.toString());
        JSONObject target = copy.byId(a.selected);
        java.util.concurrent.atomic.AtomicBoolean stop =
                new java.util.concurrent.atomic.AtomicBoolean();
        String msg = tr("Tracking · ", "Трекинг · ");
        AlertDialog d =
                new AlertDialog.Builder(a)
                        .setMessage(msg + "0")
                        .setNegativeButton(tr("Cancel", "Отмена"), null)
                        .show();
        d.setOnDismissListener(v -> stop.set(true));
        a.io.execute(
                () -> {
                    try (TimelineRenderer r =
                            new TimelineRenderer(
                                    a, a.sound, false, () -> a.destroyed || stop.get())) {
                        JSONArray result =
                                TimelineTracker.run(
                                        r,
                                        copy,
                                        target,
                                        at,
                                        x,
                                        y,
                                        () -> a.destroyed || stop.get(),
                                        n -> a.main.post(() -> d.setMessage(msg + n)));
                        a.main.post(
                                () -> {
                                    if (a.destroyed || stop.get() || result == null) return;
                                    d.dismiss();
                                    if (a.clip() != c) return;
                                    if (result.length() == 0) return;
                                    JSONArray keys = list(c, "masks"), merged = new JSONArray();
                                    int first = result.optJSONObject(0).optInt("frame"),
                                            last =
                                                    result.optJSONObject(result.length() - 1)
                                                            .optInt("frame");
                                    for (int i = 0; i < keys.length(); i++) {
                                        JSONObject old = keys.optJSONObject(i);
                                        if (old.optInt("frame") < first
                                                || old.optInt("frame") > last) merged.put(old);
                                    }
                                    for (int i = 0; i < result.length(); i++)
                                        merged.put(result.optJSONObject(i));
                                    put(c, "masks", merged);
                                    a.changed();
                                    a.message(msg + result.length() + " / " + (end(c) - at));
                                    mask();
                                });
                    } catch (Exception e) {
                        a.main.post(
                                () -> {
                                    if (!a.destroyed && !stop.get()) {
                                        d.dismiss();
                                        a.fail(e);
                                    }
                                });
                    }
                });
    }

    void transitions() {
        JSONObject c = a.clip();
        if (c == null) return;
        a.panel(tr("Transition", "Переход"));
        JSONObject b = c;
        if (a.project.before(b) == null) {
            for (JSONObject other : a.project.ordered())
                if (track(other) == track(c) && start(other) == end(c)) {
                    b = other;
                    break;
                }
        }
        JSONObject prev = a.project.before(b);
        if (prev == null
                || "adjust".equals(prev.optString("kind"))
                || "adjust".equals(b.optString("kind"))) {
            a.hint(
                    tr(
                            "Place two video clips edge to edge on one track. Select the incoming"
                                + " clip.",
                            "Поставь два клипа вплотную на одну дорожку и выбери второй."));
            return;
        }
        JSONObject target = b;
        if (c != target) {
            a.selected = target.optString("id");
            a.strip.invalidate();
        }
        a.hint(prev.optString("name") + "  →  " + target.optString("name"));
        JSONObject trans = target.optJSONObject("transition");
        int limit = Math.min(len(prev), len(target));
        if (limit < 2) {
            a.hint(tr("Clips need two frames", "Нужно хотя бы два кадра на клип"));
            return;
        }
        int duration =
                Math.min(
                        limit,
                        trans == null ? Math.max(2, a.project.fps / 2) : trans.optInt("frames", 2));
        a.action(
                "Nodes  ·  A → B",
                true,
                () -> {
                    if (trans == null || !trans.has("graph")) {
                        put(
                                target,
                                "transition",
                                put(TimelineGraph.make(null, true), "frames", duration));
                        a.changed();
                    }
                    a.seek(start(target));
                    a.strip.follow();
                    transitions();
                    graph(target.optJSONObject("transition"), true, this::transitions);
                });
        if (trans != null) {
            a.slider(
                    tr("Frames", "Кадры"),
                    2,
                    limit,
                    duration,
                    v -> put(trans, "frames", Math.min(limit, Math.max(2, Math.round(v)))));
            a.action(
                    tr("Play transition", "Просмотреть переход"),
                    () -> {
                        a.pause();
                        a.seek(Math.max(0, start(target) - trans.optInt("frames")));
                        a.strip.follow();
                        a.toggle();
                    });
        }
        for (Montage.Transition t : Montage.Transition.values()) {
            a.action(
                    t.label(),
                    trans == null
                            ? t == Montage.Transition.CUT
                            : t.name().equals(trans.optString("type")),
                    () -> {
                        if (t == Montage.Transition.CUT) target.remove("transition");
                        else
                            put(
                                    target,
                                    "transition",
                                    obj(
                                            "type",
                                            t.name(),
                                            "frames",
                                            trans == null
                                                    ? duration
                                                    : trans.optInt("frames", duration)));
                        a.seek(start(target));
                        a.strip.follow();
                        a.changed();
                        transitions();
                    });
        }
    }

    void clipGraph() {
        JSONObject c = a.clip();
        if (c == null) return;
        if (!c.has("nodes")) {
            put(c, "nodes", TimelineGraph.make(null, false));
            a.changed();
        }
        graph(c.optJSONObject("nodes"), false, a::inspect);
    }

    void effects() {
        if (!a.visual()) return;
        JSONObject c = a.clip();
        JSONArray list = c.optJSONArray("fx");
        a.panel(tr("Effects", "Эффекты"));
        a.action(tr("+ Effect library", "+ Библиотека"), true, this::library);
        if (copiedFx != null)
            a.action(
                    tr("Paste effect", "Вставить эффект"),
                    () -> {
                        list.put(parse(copiedFx.toString()));
                        a.changed();
                        effects();
                    });
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            int index = i;
            TextView b =
                    a.action(
                            (i + 1)
                                    + "   "
                                    + fxName(item)
                                    + " · "
                                    + cost(item)
                                    + (item.optBoolean("off") ? "  ◌" : "")
                                    + "   ≡",
                            () -> effectAt(index));
            b.setOnLongClickListener(
                    v -> {
                        v.startDragAndDrop(
                                ClipData.newPlainText("fx", "fx"),
                                new View.DragShadowBuilder(v),
                                item,
                                0);
                        return true;
                    });
            b.setOnDragListener(
                    (v, event) -> {
                        if (!(event.getLocalState() instanceof JSONObject)) return false;
                        if (event.getAction() == DragEvent.ACTION_DRAG_ENTERED) v.setAlpha(.5f);
                        if (event.getAction() == DragEvent.ACTION_DRAG_EXITED
                                || event.getAction() == DragEvent.ACTION_DRAG_ENDED) v.setAlpha(1);
                        if (event.getAction() == DragEvent.ACTION_DROP) {
                            for (int from = 0; from < list.length(); from++)
                                if (list.opt(from) == event.getLocalState()) {
                                    reorder(list, from, index);
                                    break;
                                }
                        }
                        return true;
                    });
        }
        if (list.length() > 0)
            a.hint(
                    tr(
                            "Hold and drag effects to change order.",
                            "Удерживай и перетаскивай эффекты для смены порядка."));
        else library();
    }

    void reorder(JSONArray list, int from, int to) {
        if (to < 0 || to >= list.length() || from == to) return;
        JSONArray sorted = new JSONArray();
        Object value = list.remove(from);
        for (int i = 0, j = 0; i <= list.length(); i++) sorted.put(i == to ? value : list.opt(j++));
        put(a.clip(), "fx", sorted);
        a.changed();
        effects();
    }

    String fxName(JSONObject item) {
        String name = item.optString("name");
        try {
            return GraphDocument.Type.valueOf(name).title();
        } catch (Exception ignored) {
            return name;
        }
    }

    String cost(JSONObject item) {
        int score = 0;
        JSONObject graph = item.optJSONObject("graph");
        JSONArray nodes = graph == null ? null : graph.optJSONArray("nodes");
        for (int i = 0; nodes != null && i < nodes.length(); i++) {
            GraphDocument.Type type;
            try {
                type = GraphDocument.Type.valueOf(nodes.optJSONObject(i).optString("type"));
            } catch (RuntimeException e) {
                continue;
            }
            if (type == GraphDocument.Type.IMAGE
                    || type == GraphDocument.Type.OUTPUT
                    || type == GraphDocument.Type.MATH_CONSTANT) continue;
            score += TimelineGraph.cost(type);
        }
        return TimelineGraph.load(score);
    }

    void library() {
        a.panel(tr("Effect library", "Библиотека"));
        JSONArray list = a.clip().optJSONArray("fx");
        if (list.length() > 0)
            a.action("‹ " + tr("Effect stack", "Цепочка эффектов"), this::effects);
        else if (copiedFx != null)
            a.action(
                    tr("Paste effect", "Вставить эффект"),
                    true,
                    () -> {
                        list.put(parse(copiedFx.toString()));
                        a.changed();
                        effects();
                    });
        a.hint(
                tr(
                        "Tap to apply. Cost is an estimate.",
                        "Коснись для применения. Нагрузка указана примерно."));
        JSONObject mine = a.store.effects();
        for (Iterator<String> it = mine.keys(); it.hasNext(); ) {
            String name = it.next();
            preset(
                    mine.optJSONObject(name),
                    name,
                    tr("Custom", "Свой") + " · " + cost(mine.optJSONObject(name)));
        }
        for (GraphDocument.Type type : TimelineGraph.LIBRARY)
            preset(TimelineGraph.make(type, false), type.title(), TimelineGraph.load(type));
    }

    void preset(JSONObject item, String title, String cost) {
        if (item == null) return;
        JSONArray stack = a.clip().optJSONArray("fx");
        LinearLayout row = a.layout(true);
        row.setBackground(a.rounded(SOFT, 13));
        Mini v = new Mini(a);
        row.addView(v, a.dp(87), a.dp(54));
        TextView label = a.text(title + "\n" + cost, 12, WHITE);
        label.setPadding(a.dp(7), 0, a.dp(3), 0);
        a.weight(row, label);
        a.row(row, 56);
        row.setOnClickListener(
                view -> {
                    stack.put(parse(item.toString()));
                    a.changed();
                    effectAt(stack.length() - 1);
                });
        Bitmap source = a.monitor.picture;
        a.worker.execute(
                () -> {
                    if (a.destroyed || v.cancelled) return;
                    try (TimelineGraph graph = new TimelineGraph(a, item)) {
                        Bitmap small =
                                source == null
                                        ? Bitmap.createBitmap(112, 66, Bitmap.Config.ARGB_8888)
                                        : Bitmap.createScaledBitmap(source, 112, 66, true);
                        Bitmap result = graph.render(small, null, 0, 0, 30, null, null);
                        a.main.post(
                                () -> {
                                    if (!v.cancelled) {
                                        v.first = small;
                                        v.last = result;
                                        v.invalidate();
                                    }
                                });
                    } catch (Exception ignored) {
                        /* The full editor reports a disconnected graph on apply. */
                    }
                });
    }

    static final class Mini extends View {
        final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        final RectF dst = new RectF();
        Bitmap first, last;
        volatile boolean cancelled;

        Mini(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (last == null || first == null) return;
            dst.set(4, 6, getWidth() - 2, getHeight() - 6);
            p.setAlpha(255);
            c.drawBitmap(first, null, dst, p);
            p.setAlpha((int) (127 + 127 * Math.sin(android.os.SystemClock.uptimeMillis() * .0033)));
            c.drawBitmap(last, null, dst, p);
            postInvalidateDelayed(75);
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelled = true;
            super.onDetachedFromWindow();
        }
    }

    void effectAt(int index) {
        if (a.clip() == null) return;
        JSONArray list = a.clip().optJSONArray("fx");
        JSONObject item = list.optJSONObject(index);
        if (item == null) return;
        Runnable reload = () -> effectAt(index);
        a.panel(fxName(item));
        a.action("‹ " + tr("Effects", "Эффекты"), this::effects);
        a.action(
                        tr("Remove", "Удалить"),
                        () -> {
                            list.remove(index);
                            a.changed();
                            effects();
                        })
                .setTextColor(RED);
        a.action("Nodes", true, () -> graph(item, false, reload));
        param(item, "mix", tr("Strength", "Сила"), 0, 1, 1, reload);
        GraphDocument d = GraphDocument.fromJson(item.optString("graph"));
        for (GraphDocument.Node n : d.nodes()) {
            if (n.type == GraphDocument.Type.IMAGE || n.type == GraphDocument.Type.OUTPUT) continue;
            if (n.parameters().isEmpty() && n.type != GraphDocument.Type.TRANSFORM) continue;
            a.action(
                    n.name() + " · " + tr("Settings", "Настройки"),
                    () -> controls(item, n, reload));
        }
        a.action(
                item.optBoolean("off") ? tr("Enable", "Включить") : tr("Bypass", "Отключить"),
                () -> {
                    put(item, "off", !item.optBoolean("off"));
                    a.changed();
                    reload.run();
                });
        if (index > 0)
            a.action("↑ " + tr("Move up", "Выше"), () -> reorder(list, index, index - 1));
        if (index + 1 < list.length())
            a.action("↓ " + tr("Move down", "Ниже"), () -> reorder(list, index, index + 1));
        a.action(
                tr("Copy", "Скопировать"),
                () -> {
                    copiedFx = parse(item.toString());
                    a.message(tr("Copied", "Скопировано"));
                });
        a.action(tr("Save as preset", "Сохранить пресет"), () -> savePreset(item));
    }

    void savePreset(JSONObject item) {
        a.input(
                tr("Preset name", "Имя пресета"),
                fxName(item),
                false,
                name -> {
                    if (name.isEmpty()) return;
                    try {
                        JSONObject copy = parse(item.toString());
                        put(copy, "name", name);
                        a.store.saveEffect(name, copy);
                        a.message(tr("Saved in Effects", "Сохранено в эффектах"));
                    } catch (IOException e) {
                        a.fail(e);
                    }
                });
    }

    void controls(JSONObject effect, GraphDocument.Node node, Runnable back) {
        a.panel(node.name());
        a.action("‹ " + tr("Back", "Назад"), back);
        Runnable refresh = () -> controls(effect, node, back);
        GraphDocument.Step step = new GraphDocument.Step(node);
        for (int i = 0; i < step.valueCount(); i++) {
            int index = i;
            if (node.type == GraphDocument.Type.TRANSFORM && i >= 8) break;
            String key = node.id + "." + i;
            GraphDocument.Parameter p =
                    node.type == GraphDocument.Type.TRANSFORM ? null : node.parameters().get(i);
            String label =
                    p != null
                            ? p.label()
                            : new String[] {
                                        "Zoom", "°", "X", "Y", "Scale X", "Scale Y", "Pivot X",
                                        "Pivot Y"
                                    }
                                    [i];
            if (node.binding(i) != null) {
                a.hint(label + " · " + node.binding(i));
                continue;
            }
            if (p != null && p.choices().length > 0) {
                int choice =
                        Math.max(
                                0,
                                Math.min(
                                        p.choices().length - 1,
                                        Math.round(f(effect, key, step.value(i)))));
                a.action(
                        label + " · " + p.choices()[choice],
                        () ->
                                a.choices(
                                        label,
                                        p.choices(),
                                        v -> {
                                            put(effect, key, v);
                                            a.changed();
                                            refresh.run();
                                        }));
            } else {
                float lo = p == null ? (index == 1 ? -180 : -2) : p.min,
                        hi = p == null ? (index == 1 ? 180 : 3) : p.max;
                param(effect, key, label, lo, hi, step.value(i), refresh);
            }
        }
    }

    void graph(JSONObject fx, boolean transition, Runnable back) {
        a.pause();
        new TimelineNodes(this, fx, transition, back).show();
    }
}
