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
import java.util.function.Consumer;

/** Inspector panels operate on the same clip JSON that the renderer receives. */
final class TimelineTools {
    final TimelineActivity a;
    String copiedKeys;
    JSONObject copiedFx;
    final String[] shapes = MotionEase.KEYS;
    int wheel, channel;

    TimelineTools(TimelineActivity host) {
        a = host;
    }

    void motion() {
        JSONObject c = a.clip();
        if (c == null) return;
        a.panel(tr("Motion", "Движение"));
        a.graphics.motionHead(c);
        animation(c, "enter", tr("In", "Вход"));
        animation(c, "exit", tr("Out", "Выход"));
        param(c, "opacity", tr("Opacity", "Непрозрачность"), 0, 1, 1, this::motion);
        param(c, "zoom", tr("Zoom", "Масштаб"), 0, 3, 1, this::motion);
        param(c, "angle", tr("Rotation", "Поворот"), -180, 180, 0, this::motion);
        param(c, "x", "X", -1, 1, 0, this::motion);
        param(c, "y", "Y", -1, 1, 0, this::motion);
        a.graphics.motionDetails(c);
    }

    void animation(JSONObject c, String side, String title) {
        JSONObject m = c.optJSONObject(side);
        String[] styles = MotionRig.SIDES;
        String[] names =
                AppLanguage.isRussian()
                        ? new String[] {
                            "Выкл.",
                            "Плавно",
                            "Зум",
                            "Слева",
                            "Справа",
                            "Снизу",
                            "Вращение",
                            "Сверху",
                            "Пружина",
                            "Рывок",
                            "Разворот X",
                            "Разворот Y",
                            "Качели",
                            "Всплытие",
                            "Растяжение",
                            "Падение",
                            "Прокат",
                            "Удар"
                        }
                        : styles;
        int index =
                m == null ? 0 : Math.max(0, Arrays.asList(styles).indexOf(m.optString("style")));
        a.action(
                title + "  ·  " + names[index],
                m != null,
                () ->
                        MotionChooser.show(
                                a,
                                title,
                                side.equals("enter")
                                        ? MotionChooser.Family.ENTER
                                        : MotionChooser.Family.EXIT,
                                names,
                                index,
                                i -> {
                                    if (i == 0) c.remove(side);
                                    else {
                                        JSONObject settings = child(c, side);
                                        settings.remove("splitOffset");
                                        put(settings, "style", styles[i]);
                                        if (!settings.has("frames"))
                                            put(
                                                    settings,
                                                    "frames",
                                                    Math.max(
                                                            2,
                                                            Math.min(len(c), a.project.fps / 2)));
                                        if (!settings.has("ease")) put(settings, "ease", "Smooth");
                                    }
                                    a.changed();
                                    motion();
                                }));
        if (m == null) return;
        a.slider(
                tr("Frames", "Кадры"),
                1,
                Math.max(2, len(c)),
                m.optInt("frames"),
                v -> {
                    m.remove("splitOffset");
                    put(m, "frames", Math.max(1, Math.round(v)));
                });
        a.action(
                MotionEase.label(m.optString("ease", "Smooth")),
                () ->
                        MotionChooser.ease(
                                a,
                                tr("Easing", "Кривая"),
                                m.optString("ease", "Smooth"),
                                false,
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
        JSONObject c = a.clip();
        int at = c == null ? 0 : c.optInt("timeOffset") + local(c, a.frame);
        JSONObject curves = owner.optJSONObject("curves");
        JSONArray points = curves == null ? null : curves.optJSONArray(key);
        boolean hasKeys = points != null && points.length() > 0;
        boolean hasBand =
                owner.optJSONObject("bands") != null && owner.optJSONObject("bands").has(key);
        Consumer<Float> display =
                a.slider(
                        label,
                        min,
                        max,
                        value(owner, key, def, at, null),
                        v -> {
                            if (hasKeys) a.pause();
                            writeValue(
                                    owner,
                                    key,
                                    c == null ? 0 : BeatGrid.snapKey(a.project,c,c.optInt("timeOffset") + local(c, a.frame)),
                                    v,
                                    false);
                        },
                        () -> curve(owner, key, label, min, max, def, back),
                        hasKeys,
                        () -> band(owner, key, label, back),
                        hasBand,
                        false);
        if (hasKeys && c != null)
            a.playheadUpdates.add(
                    () ->
                            display.accept(
                                    value(
                                            owner,
                                            key,
                                            def,
                                            c.optInt("timeOffset") + local(c, a.frame),
                                            null)));
    }

    void band(JSONObject owner, String key, String name, Runnable back) {
        a.panel(name);
        a.action("‹ " + tr("Back", "Назад"), back);
        a.hint(
                tr(
                        "Base value + band level × gain. Uses unmuted audio tracks.",
                        "Значение + уровень частоты × усиление. Учитываются включённые"
                                + " аудиодорожки."));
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
        new SoundPanel(a).custom(bands,key,()->band(owner,key,name,back));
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
        if(owner==c.optJSONObject(Retime.FIELD))a.lab.sourceReadout(c);
        TimelinePlots.Curve plot = new TimelinePlots.Curve(a, keys, offset, length, min, max);
        a.row(plot, 148);
        plot.setOnClickListener(
                v -> {
                    int scroll = a.properties.getScrollY();
                    open.run();
                    a.properties.post(() -> a.properties.scrollTo(0, scroll));
                });
        Consumer<Float> cursor =
                a.frameSlider(
                        length - 1,
                        local(c, a.frame),
                        v -> {
                            a.seek(start(c) + Math.min(length - 1, Math.max(0, Math.round(v))));
                            a.strip.follow();
                            plot.invalidate();
                        });
        a.playheadUpdates.add(
                () -> {
                    cursor.accept((float) local(c, a.frame));
                    plot.invalidate();
                });
        a.action(
                tr("Add key here", "Поставить ключ"),
                true,
                () -> {
                    int frame = BeatGrid.snapKey(a.project,c,offset + local(c, a.frame));
                    a.input(
                            caption,
                            num(Timeline.curve(keys, frame, f(owner, name, def))),
                            true,
                            s -> {
                                float next = Float.parseFloat(s.replace(',', '.'));
                                if (!Float.isFinite(next)) throw invalid();
                                writeValue(owner, name, frame, next, true);
                                a.changed();
                                open.run();
                            });
                });
        a.action(
                tr("Interpolation", "Интерполяция"),
                () ->
                        MotionChooser.ease(
                                a,
                                caption,
                                keys.length() == 0
                                        ? ""
                                        : keys.optJSONObject(0).optString("shape", "Smooth"),
                                true,
                                i -> {
                                    if (keys.length() == 0) {
                                        key(
                                                keys,
                                                obj("frame", offset, "value", f(owner, name, def)));
                                        if (length > 1)
                                            key(
                                                    keys,
                                                    obj(
                                                            "frame",
                                                            offset + length - 1,
                                                            "value",
                                                            max));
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
                        JSONArray pasted =
                                TimelineLooks.fitKeys(
                                        src.optJSONArray("keys"),
                                        src.optInt("offset"),
                                        src.optInt("length"),
                                        offset,
                                        length);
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
        // Gesture recordings may contain thousands of samples. Keep all keys
        // editable without constructing thousands of Android Views on the UI thread.
        List<Integer> order=new ArrayList<>();
        for(int i=0;i<keys.length();i++)order.add(i);
        order.sort(Comparator.comparingInt(i->keys.optJSONObject(i).optInt("frame")));
        int point=offset+local(c,a.frame),before=0;
        while(before<order.size()&&keys.optJSONObject(order.get(before)).optInt("frame")<point)before++;
        int page=Math.max(0,Math.min(before-24,order.size()-48));
        if(order.size()>48){
            a.hint((page+1)+"–"+(page+48)+" / "+order.size());
            for(int step:new int[]{-1,1}){
                int at=step<0?Math.max(0,page-24):Math.min(order.size()-1,page+72);
                TextView arrow=a.action(step<0?tr("Earlier keys","Назад по ключам"):tr("Later keys","Дальше по ключам"),()->{
                    a.seek(start(c)+keys.optJSONObject(order.get(at)).optInt("frame")-offset);
                    a.strip.follow();open.run();
                });
                arrow.setEnabled(step<0?page>0:page+48<order.size());
            }
        }
        for (int i=page;i<Math.min(order.size(),page+48);i++) {
            int index=order.get(i);
            JSONObject k = keys.optJSONObject(index);
            a.action(
                    "◇ "
                            + (k.optInt("frame") - offset)
                            + "  ·  "
                            + num(f(k, "value", 0))
                            + "  ·  "
                            + MotionEase.label(k.optString("shape", "Smooth")),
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
                                        MotionChooser.ease(
                                                a,
                                                caption,
                                                k.optString("shape", "Smooth"),
                                                true,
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
        follow(null, m.targetX, m.targetY);
    }

    void follow(TimelineRegion region, float x, float y) {
        JSONObject c = a.clip();
        if (c == null) return;
        a.pause();
        int at = a.frame;
        float[] center = region == null ? null : new float[] {region.get(1), region.get(2)};
        Timeline copy = new Timeline(a.project.data.toString());
        JSONObject target = copy.byId(a.selected);
        java.util.concurrent.atomic.AtomicBoolean stop =
                new java.util.concurrent.atomic.AtomicBoolean();
        String msg = tr("Tracking · ", "Трекинг · ");
        TimelineUI.Sheet d = new TimelineUI.Sheet(a, msg + "0", true);
        d.add(a.button(tr("Cancel", "Отмена"), false, d::dismiss), 42);
        d.show();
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
                                        n -> a.main.post(() -> d.setMessage(msg + n)),
                                        region == null ? -1 : region.index,
                                        center);
                        a.main.post(
                                () -> {
                                    if (a.destroyed || stop.get() || result == null) return;
                                    d.dismiss();
                                    if (a.clip() != c) return;
                                    if (result.length() == 0) return;
                                    if (region != null) {
                                        if (a.monitor.region != region) return;
                                        if (result.length() < 2) {
                                            a.message(
                                                    tr(
                                                            "Tracking lost. Pick a sharper detail.",
                                                            "Точка потеряна. Выбери более"
                                                                    + " контрастную деталь."));
                                            return;
                                        }
                                        TimelineTracker.applyRegion(
                                                region.fx, region.node.id, result);
                                        a.changed();
                                        a.message(msg + result.length() + " / " + (end(c) - at));
                                        region.back.run();
                                        return;
                                    }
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

    private static int transitionFrames(JSONObject trans, int fallback, int minimum, int limit) {
        int requested = trans == null ? fallback : trans.optInt("frames", fallback);
        return Math.min(limit, Math.max(minimum, requested));
    }

    void transitions() {
        JSONObject c = a.clip();
        if (c == null) return;
        a.pause();
        a.panel(tr("Transition", "Переход"));
        JSONObject b = a.cut.active ? CutOps.joint(a.project, c, a.frame) : c;
        if (b == null) b = c;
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
        int duration = transitionFrames(trans, a.project.fps / 2, 2, limit);
        a.action(
                "Nodes  ·  A → B",
                true,
                () -> {
                    if (trans == null || !trans.has("graph")) {
                        put(
                                target,
                                "transition",
                                put(TimelineGraph.make(null, true), "frames",
                                        transitionFrames(trans, duration, 2, limit)));
                        a.changed();
                    }
                    a.seek(start(target));
                    a.strip.follow();
                    transitions();
                    graph(target.optJSONObject("transition"), true, this::transitions);
                });
        if (trans != null) {
            // A preset has neutral endpoints. It needs an interior frame to show its effect.
            int minimum = trans.optInt("transitionId", -1) >= 0 ? 3 : 2;
            if (duration < minimum && limit >= minimum) {
                a.action(tr("Extend preset to 3 frames", "Удлинить пресет до 3 кадров"), () -> {
                    put(trans, "frames", minimum);
                    a.changed();
                    a.seek(start(target));
                    transitions();
                });
            } else if (limit > minimum) {
                a.integerSlider(tr("Frames", "Кадры"), minimum, limit, duration,
                        v -> put(trans, "frames", v));
            } else {
                a.hint(tr("Frames", "Кадры") + " · " + duration);
            }
            a.action(
                    a.cut.active ? tr("Preview loop", "Цикл стыка")
                            : tr("Play transition", "Просмотреть переход"),
                    () -> {
                        int n = TimelineRenderer.span(prev, target);
                        if (a.cut.active) {
                            a.cut.panels.preview(start(target) - n, start(target) + n);
                            return;
                        }
                        a.pause();
                        a.seek(start(target) - n);
                        a.strip.follow();
                        a.toggle();
                    });
        }
        a.section(tr("Node presets", "Переходы на нодах"));
        if (limit < 3)
            a.hint(tr("Node presets need at least 3 frames per clip",
                    "Для пресетов на нодах в каждом клипе нужно хотя бы 3 кадра"));
        for (int i = 0; limit >= 3 && i < TimelineLooks.TRANS_EN.length; i += 2) {
            LinearLayout line = a.layout(true);
            for (int j = i; j < i + 2 && j < TimelineLooks.TRANS_EN.length; j++) {
                int id = j;
                TextView cell =
                        a.button(
                                TimelineLooks.transitionName(j),
                                trans != null && trans.optInt("transitionId", -1) == j,
                                () -> {
                                    JSONObject next =
                                            TimelineLooks.transition(
                                                    id,
                                                    transitionFrames(trans, duration, 3, limit));
                                    put(target, "transition", next);
                                    a.seek(start(target));
                                    a.strip.follow();
                                    a.changed();
                                    transitions();
                                });
                cell.setTextSize(12);
                cell.setSingleLine(false);
                cell.setMaxLines(2);
                TimelineUI.cell(a, line, cell, 43, 6);
            }
            a.row(line, 43);
        }
        a.section(tr("Classic", "Классические"));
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
                                            transitionFrames(trans, duration, 2, limit)));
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
        if (a.clip().optJSONArray("fx").length() == 0) {
            library();
            return;
        }
        JSONObject c = a.clip();
        JSONArray list = c.optJSONArray("fx");
        a.panel(tr("Effects", "Эффекты"));
        a.action(tr("+ Effect library", "+ Библиотека"), true, this::library);
        if (copiedFx != null)
            a.action(
                    tr("Paste effect", "Вставить эффект"),
                    () -> {
                        list.put(TimelineLooks.paste(copiedFx, c.optInt("timeOffset"), len(c)));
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
        if (CutCue.editable(item)) return "Cut · " + CutCue.style(item).label();
        int look = item.optInt("look", -1);
        if (look >= 0 && look < TimelineLooks.EN.length) return TimelineLooks.name(look);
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

    final TimelineGallery.State filters = new TimelineGallery.State();

    void library() {
        if (!a.visual()) return;
        new TimelineGallery(this, filters).open();
    }

    void effectAt(int index) {
        if(a.clip()==null)return;
        JSONObject effect=a.clip().optJSONArray("fx").optJSONObject(index);
        if(a.cut.active && CutCue.editable(effect))a.cut.panels.fx.edit(effect);
        else effectDetails(index);
    }

    void effectDetails(int index) {
        if (a.clip() == null) return;
        JSONArray list = a.clip().optJSONArray("fx");
        JSONObject item = list.optJSONObject(index);
        if (item == null) return;
        Runnable reload = () -> effectDetails(index);
        a.panel(fxName(item));
        a.lab.activeFx=item;
        if(a.cut.active&&CutCue.editable(item))
            a.action("‹ Cut · "+CutCue.style(item).label(),true,()->a.cut.panels.fx.edit(item));
        a.action("‹ " + tr("Effects", "Эффекты"), this::effects);
        a.action(
                        tr("Remove", "Удалить"),
                        () -> {
                            list.remove(index);
                            a.changed();
                            effects();
                        })
                .setTextColor(RED);
        GraphDocument d = GraphDocument.fromJson(item.optString("graph"));
        if (d.nodes().size() == 3)
            for (GraphDocument.Node n : d.nodes()) {
                if (n.type == GraphDocument.Type.TOP_REGION
                        && n.binding(1) == null
                        && n.binding(2) == null) {
                    a.action(
                            tr("Position on frame", "Область на кадре"),
                            true,
                            () -> new TimelineRegion(this, item, index, n, reload).show());
                    int mode = Math.round(f(item, n.id + ".0", new GraphDocument.Step(n).value(0)));
                    if (mode == 0 || mode == 1 || mode == 2)
                        a.hint(
                                tr(
                                        "Check every frame before sharing. For opaque cover, keep"
                                                + " both strength and opacity at 100%.",
                                        "Проверь каждый кадр перед публикацией. Для сплошной"
                                            + " заливки оставь силу и непрозрачность на 100%."));
                }
                if (n.type == GraphDocument.Type.TOP_CARD) {
                    a.action(
                            tr("Fit full source", "Вписать исходник целиком"),
                            item.optBoolean("fitMedia"),
                            () -> {
                                put(item, "fitMedia", !item.optBoolean("fitMedia"));
                                a.changed();
                                reload.run();
                            });
                }
            }
        if (item.optInt("look", -1) == 83)
            a.hint(
                    tr(
                            "Zoom follows bass from audible timeline tracks. Change gain under Zoom"
                                    + " → Audio.",
                            "Зум следует за басом включённых аудиодорожек. Усиление меняется в"
                                    + " параметре «Масштаб» через значок звука."));
        a.action(tr("Linked copies", "Связанные копии")+" · "+LinkedEffects.count(a.project,item),
                item.has("linkId"),()->a.lab.links(item,reload));
        param(item, "mix", tr("Strength", "Сила"), 0, 1, 1, reload);
        LinearLayout ops = a.layout(true);
        TimelineUI.cell(a, ops, a.button("Nodes", true, () -> graph(item, false, reload)), 38, 6);
        TimelineUI.cell(
                a,
                ops,
                a.button(
                        item.optBoolean("off")
                                ? tr("Enable", "Включить")
                                : tr("Bypass", "Отключить"),
                        false,
                        () -> {
                            put(item, "off", !item.optBoolean("off"));
                            a.changed();
                            reload.run();
                        }),
                38,
                6);
        a.row(ops, 38);
        a.section(tr("Parameters", "Параметры"));
        for (GraphDocument.Node n : d.nodes()) {
            if (n.type == GraphDocument.Type.IMAGE || n.type == GraphDocument.Type.OUTPUT) continue;
            if (n.parameters().isEmpty() && n.type != GraphDocument.Type.TRANSFORM) continue;
            if (d.nodes().size() == 3 && quickControls(item, n, reload)) continue;
            a.action(
                    n.name() + " · " + tr("Settings", "Настройки"),
                    () -> controls(item, n, reload));
        }
        a.section(tr("Actions", "Действия"));
        if (index > 0)
            a.action("↑ " + tr("Move up", "Выше"), () -> reorder(list, index, index - 1));
        if (index + 1 < list.length())
            a.action("↓ " + tr("Move down", "Ниже"), () -> reorder(list, index, index + 1));
        a.action(
                tr("Copy", "Скопировать"),
                () -> {
                    copiedFx = TimelineLooks.capture(item, a.clip());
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
                        JSONObject copy = TimelineLooks.capture(item, a.clip());
                        put(copy, "name", name);
                        copy.remove("look");
                        a.store.saveEffect(name, copy);
                        a.message(tr("Saved in Effects", "Сохранено в эффектах"));
                    } catch (IOException e) {
                        a.fail(e);
                    }
                });
    }

    // The short inspector exposes just the controls relevant to a preset. The full
    // node, including alternate modes and custom bindings, remains one tap away.
    boolean quickControls(JSONObject fx, GraphDocument.Node node, Runnable reload) {
        GraphDocument.Step step = new GraphDocument.Step(node);
        int mode = Math.round(f(fx, node.id + ".0", step.value(0)));
        int[] params =
                switch (node.type) {
                    case TOP_REGION ->
                            switch (mode) {
                                case 2, 6 -> new int[] {7, 3, 4, 8, 9, 10, 5, 6};
                                default -> new int[] {7, 3, 4, 5, 6};
                            };
                    case TOP_BALANCE ->
                            switch (fx.optInt("look")) {
                                case 56 -> new int[] {6, 8};
                                case 57 -> new int[] {7, 4, 5};
                                case 58, 59, 62 -> new int[] {0, 1, 2};
                                case 61 -> new int[] {3, 0};
                                default -> new int[] {4, 5, 7};
                            };
                    case TOP_CLEANUP -> new int[] {0, 1, 2, 3, 4};
                    case TOP_HUE_RANGE -> new int[] {0, 1, 2, 3, 4, 5};
                    case TOP_MOTION_BLUR ->
                            switch (mode) {
                                case 0 -> new int[] {1, 2, 7};
                                case 3 -> new int[] {1, 5, 6, 2, 4};
                                default -> new int[] {1, 3, 4, 7};
                            };
                    case TOP_CARD ->
                            mode == 0
                                    ? new int[] {1, 7, 8, 2, 3, 4, 5, 6}
                                    : new int[] {1, 2, 3, 4, 5, 6};
                    case TOP_MATTE_BARS -> mode == 0 ? new int[] {1, 4} : new int[] {2, 3, 4};
                    case TOP_CAMERA_MOVE -> new int[] {0, 1, 2, 4, 5, 3};
                    default -> null;
                };
        if (params == null) return false;
        a.action(tr("All node settings", "Все настройки ноды"), () -> controls(fx, node, reload));
        for (int i : params) {
            if (node.binding(i) != null) continue;
            GraphDocument.Parameter p = node.parameters().get(i);
            String label = p.label();
            if (node.type == GraphDocument.Type.TOP_REGION && i == 7)
                label =
                        switch (mode) {
                            case 0, 5 -> tr("Blur radius", "Радиус размытия");
                            case 1 -> tr("Block size", "Размер блока");
                            case 4 -> tr("Magnification", "Увеличение");
                            case 6 -> tr("Line width", "Толщина линии");
                            default -> tr("Opacity", "Непрозрачность");
                        };
            param(fx, node.id + "." + i, label, p.min, p.max, step.value(i), reload);
        }
        return true;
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
            if(node.type==GraphDocument.Type.MATH_PYTHON){
                if(node.take!=null){a.hint("Bake  ·  "+node.take.frames);break;}
                java.util.List<Python.Param> defs=Python.params(node.text);
                if(i>=defs.size())break;
                var def=defs.get(i);
                if(node.binding(i)!=null)a.hint(def.key()+" · "+node.binding(i));
                else param(effect,key,def.key(),def.min(),def.max(),step.value(i),refresh);
                continue;
            }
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
