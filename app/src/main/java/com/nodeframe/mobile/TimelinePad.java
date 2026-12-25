package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;

final class TimelinePad implements GestureSurface.Host {
    private final TimelineActivity a;
    private final JSONObject c, pad;
    private final String[] modes = {
        tr("Live · set value", "Пульт · задать значение"),
        tr("Record gesture", "Запись движения"),
        tr("Punch one bar", "Перезапись такта")
    };
    private final String[] axis = {"x", "y"};
    private PadTake take;
    private int mode;
    private float previousX, previousY;

    private record Target(JSONObject owner, String key, String label, float min, float max) {}

    TimelinePad(TimelineActivity a) {
        this.a = a;
        c = a.clip();
        pad = child(c, "xyPad");
    }

    private int offset() {
        return c.optInt("timeOffset");
    }

    private int clock() {
        return offset() + local(c, a.frame);
    }

    private int wall(int at) {
        return at - offset() + start(c);
    }

    void show() {
        a.panel(tr("XY pad", "Пульт XY"));
        a.action("‹ " + tr("Motion", "Движение"), a.tools::motion);
        if (!active(c, a.frame)) a.seek(start(c));
        GestureSurface view = new GestureSurface(a, this, mode != 0);
        a.row(view, 183);
        a.playheadUpdates.add(view::invalidate);
        a.action(
                modes[mode],
                mode != 0,
                () ->
                        a.choices(
                                tr("Touch behavior", "При касании"),
                                modes,
                                i -> {
                                    mode = i;
                                    show();
                                }));
        a.hint(
                mode == 0
                        ? tr(
                                "Route the axes below. Drag to edit at the playhead.",
                                "Привяжи оси ниже. Двигай палец, чтобы изменить текущий кадр.")
                        : tr(
                                "Hold to record with playback. Bar mode uses the tempo grid, or 120"
                                    + " BPM if unset.",
                                "Удерживай для записи под музыку. Дубль такта следует сетке темпа,"
                                    + " по умолчанию 120 BPM."));
        boolean off = pad.optBoolean("off");
        a.action(
                tr("Bypass", "Временно отключить"),
                off,
                () -> {
                    put(pad, "off", !off);
                    a.changed();
                    show();
                });
        a.action(tr("Add parameter…", "Добавить параметр…"), true, this::targets);
        a.tools.param(pad, "x", "X", 0, 1, .5f, this::show);
        a.tools.param(pad, "y", "Y", 0, 1, .5f, this::show);
        if (pad.has("curves"))
            a.action(
                    tr("Clear gesture keys", "Очистить ключи жеста"),
                    () -> {
                        pad.remove("curves");
                        a.changed();
                        show();
                    });
        ArrayList<Target> list = options();
        for (Target t : list) {
            JSONObject routes = t.owner.optJSONObject("xyRoutes");
            JSONObject r = routes == null ? null : routes.optJSONObject(t.key);
            if (r != null)
                a.action((r.optInt("axis") == 0 ? "X" : "Y") + " → " + t.label, () -> route(t));
        }
    }

    private ArrayList<Target> options() {
        ArrayList<Target> list = new ArrayList<>();
        list.add(new Target(c, "angle", tr("Rotation", "Поворот"), -180, 180));
        list.add(new Target(c, "zoom", tr("Zoom", "Масштаб"), .25f, 2));
        list.add(new Target(c, "opacity", tr("Opacity", "Непрозрачность"), 0, 1));
        list.add(new Target(c, "x", tr("Position X", "Смещение X"), -.5f, .5f));
        list.add(new Target(c, "y", tr("Position Y", "Смещение Y"), .5f, -.5f));
        JSONObject art = c.optJSONObject("art");
        if (art != null) {
            list.add(new Target(art, "size", tr("Graphic size", "Размер графики"), .01f, 1));
            list.add(new Target(art, "letterCenter", tr("Letter center", "Центр влияния"), 0, 1));
            list.add(new Target(art, "phase", tr("Phase", "Фаза"), 0, 1));
        }
        addGraph(list, c.optJSONObject("nodes"), "Nodes");
        JSONArray fx = c.optJSONArray("fx");
        for (int i = 0; i < fx.length(); i++) {
            JSONObject f = fx.optJSONObject(i);
            addGraph(list, f, (i + 1) + " · " + f.optString("name", "FX"));
        }
        addGraph(list, c.optJSONObject("transition"), tr("Transition", "Переход"));
        return list;
    }

    private void addGraph(List<Target> list, JSONObject spec, String label) {
        if (spec == null || !spec.has("graph")) return;
        list.add(new Target(spec, "mix", label + " · " + tr("Strength", "Сила"), 0, 1));
        GraphDocument doc = GraphDocument.fromJson(spec.optString("graph"));
        for (GraphDocument.Node n : doc.nodes()) {
            boolean transform = n.type == GraphDocument.Type.TRANSFORM;
            for (int i = 0; i < (transform ? 8 : n.parameters().size()); i++) {
                if (n.binding(i) != null) continue;
                GraphDocument.Parameter p = transform ? null : n.parameters().get(i);
                if (p != null && p.choices.length > 0) continue;
                String name =
                        transform
                                ? new String[] {
                                            "Scale", "°", "X", "Y", "Scale X", "Scale Y", "Pivot X",
                                            "Pivot Y"
                                        }
                                        [i]
                                : p.label();
                float lo = transform ? new float[] {0, -180, -1, -1, -3, -3, 0, 0}[i] : p.min;
                float hi = transform ? new float[] {3, 180, 1, 1, 3, 3, 1, 1}[i] : p.max;
                list.add(
                        new Target(
                                spec,
                                n.id + "." + i,
                                label + " · " + n.name() + " · " + name,
                                lo,
                                hi));
            }
        }
    }

    private void targets() {
        ArrayList<Target> list = options();
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = list.get(i).label;
        a.choices(tr("Target parameter", "Куда привязать"), names, i -> route(list.get(i)));
    }

    private void route(Target t) {
        a.panel(t.label);
        a.action("‹ " + tr("XY pad", "Пульт XY"), this::show);
        JSONObject routes = child(t.owner, "xyRoutes"), r = routes.optJSONObject(t.key);
        for (int i = 0; i < 2; i++) {
            int k = i;
            a.action(
                    i == 0 ? "X" : "Y",
                    r != null && r.optInt("axis") == i,
                    () -> {
                        if (r == null)
                            put(routes, t.key, obj("axis", k, "min", t.min, "max", t.max));
                        else put(r, "axis", k);
                        PadMapping.index(c);
                        a.changed();
                        route(t);
                    });
        }
        if (r == null) return;
        boolean add = r.optBoolean("add");
        a.action(
                tr("Add to existing animation", "Прибавить к анимации"),
                add,
                () -> {
                    put(r, "add", !add);
                    a.changed();
                    route(t);
                });
        a.slider(
                tr("At zero", "При нуле"),
                Math.min(t.min, t.max),
                Math.max(t.min, t.max),
                f(r, "min", 0),
                v -> put(r, "min", v));
        a.slider(
                tr("At one", "При единице"),
                Math.min(t.min, t.max),
                Math.max(t.min, t.max),
                f(r, "max", 1),
                v -> put(r, "max", v));
        a.action(
                tr("Disconnect", "Отвязать"),
                () -> {
                    routes.remove(t.key);
                    a.changed();
                    show();
                });
    }

    @Override
    public float read(int i) {
        return PadMapping.read(pad, axis[i], clock(), null);
    }

    @Override
    public boolean playing() {
        return a.playing;
    }

    @Override
    public void down(float x, float y) {
        a.pause();
        int startFrame = active(c, a.frame) ? a.frame : start(c), stop = end(c);
        if (mode == 2) {
            BeatGrid grid = new BeatGrid(a.project);
            Map.Entry<Integer, Double> tempo = grid.tempos.floorEntry(startFrame);
            Integer next = grid.tempos.higherKey(startFrame);
            int[] b =
                    PadTake.measure(
                            startFrame,
                            tempo == null ? 0 : tempo.getKey(),
                            tempo == null ? 120 : tempo.getValue(),
                            a.project.fps,
                            start(c),
                            next == null ? stop : Math.min(stop, next));
            startFrame = b[0];
            stop = b[1];
        }
        a.seek(startFrame);
        take = new PadTake(clock(), offset() + stop - start(c));
        previousX = previousY = Float.NaN;
        if (mode != 0 && stop > startFrame + 1) a.toggle();
        hold(x, y);
    }

    @Override
    public boolean hold(float x, float y) {
        if (take == null || a.clip() != c || a.frame >= wall(take.limit)) return false;
        take.sample(clock(), x, y);
        if (x != previousX || y != previousY) {
            put(pad, "live", obj("x", x, "y", y));
            previousX = x;
            previousY = y;
            a.edited();
        }
        return mode == 0 || a.playing;
    }

    @Override
    public void up(float x, float y, boolean cancelled) {
        if (take == null) return;
        pad.remove("live");
        if (a.clip() != c || a.destroyed) return;
        a.pause();
        if (cancelled || take.size() == 0) {
            a.edited();
            return;
        }
        take.sample(clock(), x, y);
        for (int i = 0; i < axis.length; i++) {
            String name = axis[i];
            if (mode == 0)
                writeValue(
                        pad, name, BeatGrid.snapKey(a.project, c, clock()), i == 0 ? x : y, false);
            else {
                JSONObject curves = child(pad, "curves");
                put(
                        curves,
                        name,
                        take.splice(
                                curves.optJSONArray(name),
                                f(pad, name, .5f),
                                i,
                                offset() + len(c),
                                mode == 2));
            }
        }
        a.seek(wall(take.last()));
        a.changed();
        show();
    }
}
