package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.LayerWarp.*;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.view.MotionEvent;

import org.json.*;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Timeline layer constraints, camera tracking and direct manipulation of mesh keyframes. */
final class WarpEditor {
    private final TimelineActivity a;
    private final JSONObject c;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean plane, reference, lock = true;
    private int side, selected = -1, clock;
    private float[] drag;
    private final Matrix localToView = new Matrix(), viewToLocal = new Matrix();
    private String ref = "";
    private int smoothing;

    WarpEditor(TimelineActivity host, JSONObject clip) {
        a = host;
        c = clip;
        smoothing =
                Math.min(
                        120,
                        Math.max(
                                1,
                                c.optJSONObject("stabilize") == null
                                        ? a.project.fps / 2
                                        : c.optJSONObject("stabilize").optInt("radius", 15)));
    }

    private int time() {
        return local(c, a.frame) + c.optInt("timeOffset");
    }

    private String type() {
        return plane ? "plane" : "mesh";
    }

    private String name(JSONObject o) {
        return "V"
                + (track(o) + 1)
                + " · "
                + o.optString("name")
                + "   "
                + a.project.time(start(o));
    }

    private void section(String title) {
        a.panel(title);
        a.action("‹ " + tr("Motion", "Движение"), a.tools::motion);
    }

    void back() {
        a.tools.motion();
    }

    void menu() {
        a.action(tr("Parent layer", "Родительский слой"), c.has("parentId"), this::parent);
        a.action(tr("Mesh warp", "Деформация сетки"), c.has("mesh"), () -> pins(false));
        a.action(
                tr("Corner pin · planar track", "Плоскость · трекинг"),
                c.has("plane"),
                () -> pins(true));
        if (c.optString("kind").equals("video"))
            a.action(
                    tr("Stabilize video", "Стабилизация видео"),
                    c.has("stabilize"),
                    this::stabilize);
        a.action(
                tr("Motion blur", "Размытие в движении"),
                c.optInt("shutterSamples") > 1,
                this::shutter);
        JSONObject art = c.optJSONObject("art");
        if (art != null && (MotionClip.group(art) == 0 || MotionClip.group(art) == MotionClip.TYPE))
            a.action(
                    tr("Text · range animator", "Текст · область влияния"),
                    art.optBoolean("letterField"),
                    this::letters);
    }

    void letters() {
        JSONObject art = c.optJSONObject("art");
        section(tr("Per letter", "По буквам"));
        toggle(art, "letterField", tr("Range animator", "Область влияния"), false, this::letters);
        a.hint(
                tr(
                        "Animate Center with keys or let the range travel using the graphic's"
                            + " Speed.",
                        "Задай ключи центра или включи пробег со скоростью из настроек графики."));
        toggle(art, "letterSweep", tr("Auto sweep", "Автопробег"), true, this::letters);
        a.tools.param(art, "letterCenter", tr("Center", "Центр"), -.5f, 1.5f, .5f, this::letters);
        a.tools.param(art, "letterRadius", tr("Radius", "Радиус"), .01f, 1, .24f, this::letters);
        String[] shapes = {"Smooth", "Linear", "Hard", "Cosine"};
        String[] names = {
            tr("Smooth", "Плавный"),
            tr("Linear", "Линейный"),
            tr("Hard", "Ступенька"),
            tr("Cosine", "Косинус")
        };
        String title = tr("Falloff", "Спад");
        int selected = Math.max(0, Arrays.asList(shapes).indexOf(art.optString("letterFalloff")));
        a.action(
                title + " · " + names[selected],
                () ->
                        a.choices(
                                title,
                                names,
                                k -> {
                                    put(art, "letterFalloff", shapes[k]);
                                    a.changed();
                                    letters();
                                }));
        a.tools.param(
                art,
                "letterSlide",
                tr("Horizontal offset", "Сдвиг по горизонтали"),
                -2,
                2,
                0,
                this::letters);
        a.tools.param(
                art,
                "letterOpacity",
                tr("Opacity at center", "Непрозрачность в центре"),
                0,
                1,
                1,
                this::letters);
        a.tools.param(
                art,
                "letterTint",
                tr("Accent color mix", "Доля акцентного цвета"),
                0,
                1,
                0,
                this::letters);
        a.tools.param(art, "letterLift", tr("Lift", "Подъём"), -2, 2, .5f, this::letters);
        a.tools.param(
                art,
                "letterWidth",
                tr("Extra width", "Изменение ширины"),
                -.98f,
                3,
                .18f,
                this::letters);
        a.tools.param(
                art,
                "letterHeight",
                tr("Extra height", "Изменение высоты"),
                -.98f,
                3,
                .42f,
                this::letters);
        a.tools.param(art, "letterAngle", tr("Angle", "Поворот"), -180, 180, 15, this::letters);
    }

    void toggle(JSONObject o, String k, String name, boolean def, Runnable reload) {
        boolean state = o.optBoolean(k, def);
        a.action(
                name + (state ? " ✓" : ""),
                state,
                () -> {
                    put(o, k, !state);
                    a.changed();
                    reload.run();
                });
    }

    void parent() {
        section(tr("Parent layer", "Родительский слой"));
        JSONObject parent = LayerMotion.resolve(a.project, c.optString("parentId"), a.frame);
        a.hint(
                tr(
                        "Parents add position, rotation and scale to your own keys. The nearest end"
                            + " pose is held outside their clip.",
                        "Родитель добавляет движение к твоим ключам. Вне его клипа используется"
                            + " крайняя поза."));
        if (parent != null) {
            a.action(
                    tr("Detach · ", "Отвязать · ") + name(parent),
                    () -> {
                        LayerMotion.parent(a.project, c, null);
                        a.changed();
                        parent();
                    });
            toggle(
                    c,
                    "inheritOpacity",
                    tr("Inherit opacity", "Наследовать прозрачность"),
                    false,
                    this::parent);
        }
        Set<String> shown = new HashSet<>();
        for (JSONObject p : a.project.ordered()) {
            if (track(p) < 0
                    || LayerMotion.root(p).equals(LayerMotion.root(c))
                    || !shown.add(LayerMotion.root(p))) continue;
            a.action(
                    name(p),
                    LayerMotion.root(p).equals(c.optString("parentId")),
                    () -> {
                        try {
                            LayerMotion.parent(a.project, c, p);
                            a.changed();
                            parent();
                        } catch (IllegalArgumentException ex) {
                            a.fail(ex);
                        }
                    });
        }
        if (shown.isEmpty())
            a.hint(tr("Add another visual layer to follow.", "Добавь ещё один визуальный слой."));
    }

    void shutter() {
        section(tr("Motion blur", "Размытие в движении"));
        a.hint(
                tr(
                        "Samples layer motion, parents, mesh and corner pins between frames. 180°"
                            + " exposes half a frame.",
                        "Учитывает движение слоя, родителей, сетки и углов между кадрами. 180° —"
                            + " выдержка в половину кадра."));
        int n = c.optInt("shutterSamples", 1);
        a.action(
                tr("Samples · ", "Сэмплы · ") + n,
                n > 1,
                () ->
                        a.choices(
                                tr("Samples", "Сэмплы"),
                                new String[] {
                                    tr("Off", "Выкл."), "2", "4", "8", "12", "16", "24", "32"
                                },
                                i -> {
                                    put(
                                            c,
                                            "shutterSamples",
                                            new int[] {1, 2, 4, 8, 12, 16, 24, 32}[i]);
                                    a.changed();
                                    shutter();
                                }));
        a.tools.param(
                c,
                "shutter",
                tr("Shutter angle, °", "Угол затвора, °"),
                0,
                720,
                180,
                this::shutter);
    }

    private void stabilize() {
        section(tr("Stabilization", "Стабилизация"));
        a.hint(
                tr(
                        "Smooths small movements and preserves pans. Analyze again after changing"
                            + " speed or trimming the source.",
                        "Сглаживает дрожание, сохраняя панорамы. Повтори анализ при изменении"
                            + " скорости или обрезке исходника."));
        a.slider(
                tr("Smoothing radius · frames", "Сглаживание · кадров"),
                1,
                120,
                smoothing,
                v -> smoothing = Math.max(1, Math.min(120, Math.round(v))));
        a.action(tr("Analyze motion", "Анализировать движение"), true, () -> run(c, 0));
        JSONObject field = c.optJSONObject("stabilize");
        if (field == null) return;
        float factor = f(field, "crop", 1);
        a.hint(
                tr("Auto crop at full strength · ", "Автообрезка при полной силе · ")
                        + Math.round((1 - 1 / factor) * 1000) / 10f
                        + tr("% of width and height", "% ширины и высоты")
                        + "\n"
                        + tr("Cuts or lost tracks · ", "Склеек или потерь · ")
                        + field.optInt("cuts"));
        toggle(field, "off", tr("Bypass", "Временно отключить"), false, this::stabilize);
        toggle(field, "auto", tr("Auto crop", "Автообрезка"), true, this::stabilize);
        if (!field.optBoolean("auto", true))
            a.tools.param(field, "zoom", tr("Zoom", "Масштаб"), 1, 2, 1, this::stabilize);
        a.tools.param(field, "amount", tr("Strength", "Сила"), 0, 1, 1, this::stabilize);
        a.action(
                tr("Remove stabilization", "Убрать стабилизацию"),
                () -> {
                    c.remove("stabilize");
                    a.changed();
                    stabilize();
                });
    }

    private void set(float[] xy, int at) {
        JSONObject field = child(c, type());
        if (!plane) put(field, "side", side);
        key(list(field, "keys"), point(at, xy));
    }

    void pins(boolean isPlane) {
        plane = isPlane;
        section(plane ? tr("Corner pin", "Четыре угла") : tr("Mesh warp", "Деформация сетки"));
        JSONObject field = c.optJSONObject(type());
        side = plane ? 0 : Math.max(2, Math.min(12, field == null ? 3 : field.optInt("side", 3)));
        a.monitor.warp = this;
        a.hint(
                tr(
                        "Drag a handle to key this frame. Scrub and move it again to animate.",
                        "Перетаскивание точки ставит ключ. Перемотай и передвинь точку ещё раз для"
                            + " анимации."));
        if (plane) {
            ArrayList<JSONObject> videos = new ArrayList<>();
            for (JSONObject src : a.project.ordered())
                if (src != c
                        && "video".equals(src.optString("kind"))
                        && start(src) < end(c)
                        && start(c) < end(src)) videos.add(src);
            if (!videos.isEmpty()) {
                if (a.project.byId(ref) == null) ref = videos.get(0).optString("id");
                JSONObject src = a.project.byId(ref);
                a.action(
                        tr("Track on · ", "Источник · ") + name(src),
                        () -> {
                            String[] names = new String[videos.size()];
                            for (int i = 0; i < names.length; i++) names[i] = name(videos.get(i));
                            a.choices(
                                    tr("Reference video", "Видео для трекинга"),
                                    names,
                                    i -> {
                                        ref = videos.get(i).optString("id");
                                        pins(true);
                                    });
                        });
                a.action(
                        tr("Show source only", "Показать исходник"),
                        reference,
                        () -> {
                            reference = !reference;
                            pins(true);
                        });
                a.action(tr("Track forward  →", "Трекинг вперёд  →"), () -> run(src, 1));
                a.action(tr("←  Track backward", "←  Трекинг назад"), () -> run(src, -1));
                a.hint(
                        tr(
                                "Place the handles clockwise around a textured area of the"
                                    + " untransformed video. For a moving background, parent the"
                                    + " overlay to that clip.",
                                "Обведи фактурную область исходника по часовой стрелке. Если фон"
                                    + " анимирован, выбери его родителем накладки."));
            } else
                a.hint(
                        tr(
                                "For tracking, place this layer above a video.",
                                "Для трекинга размести слой над видео."));
        } else {
            a.action(
                    tr("Lock four corners", "Закрепить углы"),
                    lock,
                    () -> {
                        lock = !lock;
                        pins(false);
                    });
            a.action(
                    tr("Grid · ", "Сетка · ") + side + " × " + side,
                    () ->
                            a.choices(
                                    tr("Reset mesh and keys", "Сбросить сетку и ключи"),
                                    new String[] {"3 × 3", "4 × 4", "5 × 5", "6 × 6", "8 × 8"},
                                    i -> {
                                        side = new int[] {3, 4, 5, 6, 8}[i];
                                        c.remove("mesh");
                                        set(base(side), time());
                                        a.changed();
                                        pins(false);
                                    }));
        }
        JSONArray keys = field == null ? null : field.optJSONArray("keys");
        a.section(tr("Keys · ", "Ключи · ") + (keys == null ? 0 : keys.length()));
        a.action(
                tr("Add key", "Добавить ключ"),
                () -> {
                    set(at(c.optJSONObject(type()), time(), side), time());
                    a.changed();
                    pins(plane);
                });
        a.action(
                tr("Reset at playhead", "Сбросить на этом кадре"),
                () -> {
                    set(base(side), time());
                    a.changed();
                    pins(plane);
                });
        if (field != null) {
            a.action(
                    tr("Remove current key", "Удалить текущий ключ"),
                    () -> {
                        for (int j = keys == null ? -1 : keys.length() - 1; j >= 0; j--)
                            if (keys.optJSONObject(j).optInt("frame") == time()) keys.remove(j);
                        a.changed();
                        pins(plane);
                    });
            toggle(field, "off", tr("Bypass", "Временно отключить"), false, () -> pins(plane));
            a.action(
                    tr("Remove all", "Убрать всё"),
                    () -> {
                        c.remove(type());
                        a.changed();
                        pins(plane);
                    });
        }
        a.request();
        a.monitor.invalidate();
    }

    String solo() {
        return plane && reference ? ref : "";
    }

    private boolean locked(int i) {
        return !plane
                && lock
                && (i == 0 || i == side - 1 || i == side * side - side || i == side * side - 1);
    }

    void draw(Canvas cv, RectF bounds) {
        if (!active(c, a.frame)) return;
        float[] xy = drag == null ? at(c.optJSONObject(type()), time(), side) : drag.clone();
        localToView.setTranslate(bounds.left, bounds.top);
        int w = Math.round(bounds.width()), h = Math.round(bounds.height());
        if (w == 0 || h == 0) return;
        if (solo().isEmpty()) {
            for (MotionRig.Pose p :
                    LayerMotion.stack(a.project, c, local(c, a.frame), w, h, null)) {
                localToView.preTranslate((p.ax + p.x) * w, (p.ay + p.y) * h);
                localToView.preRotate(p.angle);
                localToView.preScale(p.sx, p.sy);
                localToView.preTranslate(-p.ax * w, -p.ay * h);
            }
        }
        localToView.preScale(w, h);
        if (!plane && c.has("plane") && !c.optJSONObject("plane").optBoolean("off")) {
            Matrix m = new Matrix();
            if (m.setPolyToPoly(UNIT, 0, at(c.optJSONObject("plane"), time(), 0), 0, 4))
                localToView.preConcat(m);
        }
        if (!localToView.invert(viewToLocal)) return;
        localToView.mapPoints(xy);
        paint.setStyle(Paint.Style.STROKE);
        for (int pass = 0; pass < 2; pass++) {
            paint.setColor(pass == 0 ? 0xa5000000 : 0xff7ef4e0);
            paint.setStrokeWidth(a.dp(pass == 0 ? 3 : 1));
            for (int j = 0; j < xy.length; j += 2) {
                if (plane || j / 2 % side != side - 1) {
                    int k = (j + 2) % xy.length;
                    cv.drawLine(xy[j], xy[j + 1], xy[k], xy[k + 1], paint);
                }
                if (!plane && j + side * 2 < xy.length) {
                    int k = j + side * 2;
                    cv.drawLine(xy[j], xy[j + 1], xy[k], xy[k + 1], paint);
                }
            }
        }
        paint.setStyle(Paint.Style.FILL);
        for (int j = 0; j < xy.length; j += 2) {
            paint.setColor(0xdf161822);
            cv.drawCircle(xy[j], xy[j + 1], a.dp(7), paint);
            paint.setColor(locked(j / 2) ? 0xff9a9dad : 0xff8cefd9);
            cv.drawCircle(xy[j], xy[j + 1], a.dp(j == selected ? 6 : 4), paint);
        }
    }

    boolean touch(MotionEvent e, RectF bounds) {
        if (!active(c, a.frame)) return true;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            a.pause();
            clock = time();
            selected = -1;
            float[] xy = at(c.optJSONObject(type()), clock, side);
            float[] screen = xy.clone();
            localToView.mapPoints(screen);
            double nearest = a.dp(32);
            for (int i = 0; i < screen.length; i += 2) {
                double d = Math.hypot(screen[i] - e.getX(), screen[i + 1] - e.getY());
                if (d <= nearest && !locked(i / 2)) {
                    selected = i;
                    nearest = d;
                }
            }
            if (selected >= 0) drag = xy;
        } else if (drag != null) {
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                float[] p = {e.getX(), e.getY()};
                viewToLocal.mapPoints(p);
                float oldX = drag[selected], oldY = drag[selected + 1];
                drag[selected] = Math.min(2, Math.max(-1, p[0]));
                drag[selected + 1] = Math.min(2, Math.max(-1, p[1]));
                if (plane && !PlanarTracker.convex(drag)) {
                    drag[selected] = oldX;
                    drag[selected + 1] = oldY;
                }
                set(drag, clock);
                a.edited();
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                drag = null;
                selected = -1;
                a.changed();
                pins(plane);
            }
        }
        a.monitor.invalidate();
        return true;
    }

    private void run(JSONObject src, int direction) {
        boolean camera = direction == 0;
        int first = camera ? start(c) : a.frame;
        int count =
                camera
                        ? len(c)
                        : direction == 1
                                ? Math.min(end(c), end(src)) - first
                                : first - Math.max(start(c), start(src)) + 1;
        if (count < 2 || !active(c, first) || !active(src, first)) {
            a.message(
                    tr(
                            "Start where both clips overlap for two frames or more.",
                            "Нужно пересечение клипов хотя бы на два кадра."));
            return;
        }
        if (count > Math.max(6000, Runtime.getRuntime().maxMemory() / 6000)) {
            a.message(
                    tr(
                            "Split the clip to analyze a shorter range in memory.",
                            "Разрежь клип, чтобы для анализа хватило памяти."));
            return;
        }
        a.pause();
        int offset = c.optInt("timeOffset") + first - start(c);
        float[] initial = at(c.optJSONObject("plane"), offset, 0);
        Timeline data = new Timeline(a.project.data.toString());
        JSONObject video = data.byId(src.optString("id"));
        AtomicBoolean cancel = new AtomicBoolean();
        String title = camera ? tr("Camera path", "Путь камеры") : tr("Tracking", "Трекинг");
        TimelineUI.Sheet d = new TimelineUI.Sheet(a, title, true);
        d.add(a.button(tr("Cancel", "Отмена"), false, d::dismiss), 42);
        d.setOnDismissListener(v -> cancel.set(true));
        d.show();
        a.io.execute(
                () -> {
                    try (TimelineRenderer r =
                            new TimelineRenderer(
                                    a, a.sound, false, () -> cancel.get() || a.destroyed)) {
                        int[] size = data.settings().previewSize(480);
                        int w = Math.max(32, size[0]), h = Math.max(32, size[1]);
                        PlanarTracker.Frame last = null;
                        JSONArray keys = new JSONArray();
                        PlanarTracker.Camera[] path = new PlanarTracker.Camera[camera ? count : 0];
                        float[] poly = initial;
                        for (int i = 0; i < count; i++) {
                            if (cancel.get() || a.destroyed) return;
                            r.video.beginPicture();
                            PlanarTracker.Frame next =
                                    new PlanarTracker.Frame(
                                            r.sourceFrame(
                                                    video,
                                                    first + i * (camera ? 1 : direction),
                                                    data.fps,
                                                    w,
                                                    h,
                                                    0));
                            if (camera)
                                path[i] =
                                        i == 0
                                                ? new PlanarTracker.Camera()
                                                : new PlanarTracker.Camera(
                                                        path[i - 1],
                                                        PlanarTracker.estimate(
                                                                last, next, UNIT, true),
                                                        w,
                                                        h);
                            else {
                                if (i > 0) poly = PlanarTracker.follow(last, next, poly);
                                if (poly == null) break;
                                keys.put(point(offset + i * direction, poly));
                            }
                            last = next;
                            if (i % 5 == 0) {
                                int step = i + 1;
                                a.main.post(
                                        () -> {
                                            if (!cancel.get())
                                                d.setMessage(title + " · " + step + " / " + count);
                                        });
                            }
                        }
                        JSONObject correction =
                                camera ? PlanarTracker.smooth(path, smoothing, w, h, offset) : null;
                        a.main.post(
                                () -> {
                                    if (cancel.get() || a.destroyed) return;
                                    d.dismiss();
                                    if (c != a.clip()) return;
                                    if (camera) {
                                        if (correction.optInt("cuts") >= count - 1) {
                                            lost();
                                            return;
                                        }
                                        put(c, "stabilize", correction);
                                        a.changed();
                                        stabilize();
                                        return;
                                    }
                                    if (keys.length() < 2) {
                                        lost();
                                        return;
                                    }
                                    int finish = offset + (keys.length() - 1) * direction;
                                    JSONObject f = child(c, "plane");
                                    JSONArray old = f.optJSONArray("keys");
                                    for (int i = 0; old != null && i < old.length(); i++) {
                                        int frame = old.optJSONObject(i).optInt("frame");
                                        if (frame < Math.min(offset, finish)
                                                || frame > Math.max(offset, finish))
                                            keys.put(old.optJSONObject(i));
                                    }
                                    put(f, "keys", keys);
                                    reference = false;
                                    a.changed();
                                    pins(true);
                                    if (Math.abs(finish - offset) + 1 < count) {
                                        a.seek(start(c) + finish - c.optInt("timeOffset"));
                                        lost();
                                    }
                                });
                    } catch (Exception ex) {
                        a.main.post(
                                () -> {
                                    if (!cancel.get() && !a.destroyed) {
                                        d.dismiss();
                                        a.fail(ex);
                                    }
                                });
                    }
                });
    }

    private void lost() {
        a.message(
                tr(
                        "Lost tracking. Adjust the pins or choose more detail.",
                        "Трекинг потерян. Уточни углы или выбери более контрастный участок."));
    }
}
