package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;

/**
 * Shortcuts for the two timing curves of an Impact graph, including clips split after authoring.
 */
final class CutEffects {
    final CutPanels p;
    final TimelineActivity a;

    CutEffects(CutPanels panels) {
        p = panels;
        a = p.a;
    }

    private int indexOf(JSONObject effect) {
        JSONObject c = a.clip();
        JSONArray fx = c == null ? null : c.optJSONArray("fx");
        for (int i = 0; fx != null && i < fx.length(); i++)
            if (fx.optJSONObject(i) == effect) return i;
        return -1;
    }

    boolean attached(JSONObject effect) {
        return indexOf(effect) >= 0 && CutCue.editable(effect);
    }

    String[] names() {
        return Arrays.stream(CutStyle.ALL).map(CutStyle::label).toArray(String[]::new);
    }

    void add(JSONObject c, CutStyle style, int[] points) {
        if(RenderTrace.recording() && style!=null)RenderTrace.event("cut.impact "+style.name());
        if (c != a.clip() || points.length == 0) return;
        a.pause();
        JSONObject effect =
                CutCue.make(style, c, points, style.frames(a.project.fps), CutCue.Shape.HIT);
        list(c, "fx").put(effect);
        a.changed();
        if (points.length > 1 || a.frame != points[0]) a.seek(CutCue.closest(effect, c, a.frame));
        edit(effect);
    }

    void combos() {
        JSONObject c = p.current(true);
        if (c != null) choose(c, new int[] {a.frame}, false, true);
    }

    void stamp(CutStyle style, CutCombo combo, int timing) {
        a.pause();
        JSONObject c = timing >= 3 ? null : p.current(true);
        if (timing < 3 && c == null) return;
        CutStamp.Plan plan =
                CutStamp.plan(
                        a.project,
                        c,
                        p.owner.deck.rhythm.selected(),
                        a.frame,
                        timing,
                        p.owner.loopForPlayback());
        finish(plan, style, combo);
    }

    private void finish(CutStamp.Plan plan, CutStyle style, CutCombo combo) {
        a.pause();
        JSONObject target = CutStamp.apply(a.project, plan, style, combo);
        a.selected = target.optString("id");
        a.lane = track(target);
        a.strip.show(a.lane);
        a.changed();
        JSONArray stack = list(target, "fx");
        JSONObject first =
                stack.optJSONObject(stack.length() - (combo == null ? 1 : combo.parts.length));
        int at = CutCue.closest(first, target, a.frame);
        if (at >= 0) a.seek(at);
        if (combo == null) edit(first);
        else a.tools.effects();
        if (plan.frames().length > 1) a.message(CutStamp.countLabel(plan.frames().length));
    }

    private void pickStyle(java.util.function.Consumer<CutStyle> select, Runnable combos) {
        String[] groups = {
            tr("Camera", "Камера"),
            tr("Anime", "Аниме"),
            tr("Signal", "Сигнал"),
            tr("Cinema", "Кино"),
            "Shake",
            "Drag",
            tr("Digital", "Цифра")
        };
        int[] order = {4, 5, 6, 1, 0, 2, 3};
        String[] names = new String[groups.length + (combos == null ? 0 : 1)];
        for (int i = 0; i < groups.length; i++) names[i] = groups[order[i]];
        if (combos != null) names[groups.length] = tr("Combos", "Комбо");
        a.choices(
                tr("Choose collection", "Набор эффектов"),
                names,
                i -> {
                    if (i == groups.length) {
                        combos.run();
                        return;
                    }
                    CutStyle[] styles =
                            Arrays.stream(CutStyle.ALL)
                                    .filter(s -> (s.shake() ? 4 : s.ordinal() / 6) == order[i])
                                    .toArray(CutStyle[]::new);
                    a.choices(
                            names[i],
                            Arrays.stream(styles).map(CutStyle::label).toArray(String[]::new),
                            n -> p.tryRun(() -> select.accept(styles[n])));
                });
    }

    void choose(JSONObject c, int[] points, boolean overlay, boolean combosOnly) {
        a.pause();
        Timeline project = a.project;
        CutStamp.Plan plan = new CutStamp.Plan(c, points, overlay);
        Runnable combos =
                () ->
                        a.choices(
                                tr("Combos", "Комбо"),
                                Arrays.stream(CutCombo.ALL)
                                        .map(CutCombo::description)
                                        .toArray(String[]::new),
                                i -> {
                                    if (a.project != project || !overlay && c != a.clip()) return;
                                    p.tryRun(() -> finish(plan, null, CutCombo.ALL[i]));
                                });
        if (combosOnly) combos.run();
        else
            pickStyle(
                    style -> {
                        if (a.project == project && (overlay || c == a.clip()))
                            finish(plan, style, null);
                    },
                    combos);
    }

    void retarget(JSONObject effect, int[] frames) {
        if (!attached(effect)) return;
        int[] clocks = new int[frames.length];
        for (int i = 0; i < frames.length; i++) {
            if (!active(a.clip(), frames[i])) throw invalid();
            clocks[i] = CutCue.clock(a.clip(), frames[i]);
        }
        apply(effect, clocks, length(effect), CutCue.shape(effect));
    }

    private int length(JSONObject effect) {
        return Math.max(
                1,
                Math.min(
                        MAX,
                        effect.optInt("cutFrames", CutCue.style(effect).frames(a.project.fps))));
    }

    private void apply(JSONObject effect, int[] times, int duration, CutCue.Shape shape) {
        if (!attached(effect)) return;
        a.pause();
        CutCue.timing(effect, times, duration, shape);
        a.changed();
        int at = CutCue.closest(effect, a.clip(), a.frame);
        if (at >= 0) a.seek(at);
        edit(effect);
    }

    private int inside(JSONObject c) {
        if (!active(c, a.frame))
            throw CutOps.issue("Move to this clip", "Поставь курсор на этот клип");
        return CutCue.clock(c, a.frame);
    }

    private void hits(JSONObject effect) {
        if (!attached(effect)) return;
        a.pause();
        JSONObject c = a.clip();
        int[] times = CutCue.clocks(effect);
        int nearest = CutCue.closest(effect, c, a.frame);
        a.panel(tr("Hit points", "Акценты") + " · " + times.length);
        a.lab.activeFx = effect;
        a.action("‹ " + CutCue.style(effect).label(), () -> edit(effect));
        p.pair(
                tr("+ Here", "+ Здесь"),
                true,
                () -> {
                    int point = inside(c);
                    if (Arrays.binarySearch(times, point) >= 0) {
                        edit(effect);
                        return;
                    }
                    int[] next = Arrays.copyOf(times, times.length + 1);
                    next[times.length] = point;
                    apply(effect, next, length(effect), CutCue.shape(effect));
                },
                tr("Only here", "Только здесь"),
                false,
                () -> apply(effect, new int[] {inside(c)}, length(effect), CutCue.shape(effect)));
        if (nearest >= 0) {
            a.section(tr("Nearest", "Ближайший") + " · " + a.project.time(nearest));
            p.pair(
                    tr("Move here", "Сдвинуть сюда"),
                    false,
                    () -> {
                        int[] next = times.clone();
                        int at = Arrays.binarySearch(next, CutCue.clock(c, nearest));
                        if (at < 0) throw invalid();
                        next[at] = inside(c);
                        apply(effect, next, length(effect), CutCue.shape(effect));
                    },
                    times.length > 1
                            ? tr("Delete hit", "Удалить акцент")
                            : tr("Remove FX", "Удалить FX"),
                    false,
                    () -> {
                        if (times.length == 1) {
                            remove(effect);
                            return;
                        }
                        int point = CutCue.clock(c, nearest);
                        int[] next = Arrays.stream(times).filter(t -> t != point).toArray();
                        apply(effect, next, length(effect), CutCue.shape(effect));
                    });
            int lo = c.optInt("timeOffset");
            int[] visible =
                    Arrays.stream(times)
                            .filter(v -> v >= lo && v < lo + len(c))
                            .map(v -> start(c) + v - lo)
                            .toArray();
            a.action(
                    tr("Jump to hit", "Перейти к акценту") + " · " + visible.length,
                    () ->
                            a.choices(
                                    tr("Hit points", "Акценты"),
                                    Arrays.stream(visible)
                                            .mapToObj(a.project::time)
                                            .toArray(String[]::new),
                                    i -> {
                                        a.seek(visible[i]);
                                        hits(effect);
                                    }));
        }
        a.hint(
                tr(
                        "Changing timing rewrites Envelope and Phase. Other keys stay in place.",
                        "Правка времени заменяет ключи огибающей и фазы. Остальные ключи"
                                + " сохраняются."));
    }

    private void remove(JSONObject effect) {
        int index = indexOf(effect);
        if (index < 0) return;
        a.clip().optJSONArray("fx").remove(index);
        a.changed();
        a.closePanel();
    }

    void edit(JSONObject effect) {
        if (!attached(effect)) {
            if (indexOf(effect) >= 0) a.tools.effectDetails(indexOf(effect));
            else a.closePanel();
            return;
        }
        JSONObject c = a.clip();
        CutStyle style = CutCue.style(effect);
        String q = effect.optString("cutNode") + ".";
        int[] times = CutCue.clocks(effect);
        int duration = length(effect);
        CutCue.Shape shape = CutCue.shape(effect);
        Runnable reload = () -> edit(effect);
        a.panel("Cut · " + style.label());
        a.lab.activeFx = effect;
        p.pair(
                tr("Remove FX", "Удалить FX"),
                false,
                () -> remove(effect),
                effect.optBoolean("off") ? tr("Enable", "Включить") : tr("Bypass", "Отключить"),
                effect.optBoolean("off"),
                () -> {
                    put(effect, "off", !effect.optBoolean("off"));
                    a.changed();
                    reload.run();
                });
        p.pair(
                tr("Loop hit", "Цикл акцента"),
                true,
                () -> {
                    int at = CutCue.closest(effect, c, a.frame);
                    if (at < 0) {
                        p.preview(start(c), end(c));
                        return;
                    }
                    int margin = Math.max(1, a.project.fps / 4);
                    p.preview(
                            Math.max(start(c), at - margin),
                            Math.min(end(c), at + length(effect) + margin));
                },
                tr("Hits", "Акценты") + " · " + times.length,
                false,
                () -> hits(effect));
        if (effect.has("linkId")) {
            a.tools.param(
                    effect, "mix", tr("Strength · this clip", "Сила · этот клип"), 0, 1, 1, reload);
            a.tools.param(
                    effect,
                    q + "1",
                    tr("Impact · linked clips", "Сила · все копии"),
                    0,
                    1,
                    style.strength,
                    reload);
        } else a.tools.param(effect, q + "1", tr("Impact", "Сила"), 0, 1, style.strength, reload);
        if (style.shake() || style.drag()) {
            a.tools.param(effect, q + "7", style.detailLabel(), .25f, 3, 1, reload);
            if (style.directed())
                a.tools.param(
                        effect,
                        q + "6",
                        tr("Direction, °", "Направление, °"),
                        -180,
                        180,
                        style.angle,
                        reload);
        }
        if (times.length > 0) {
            a.integerSlider(
                    tr("Frames per hit", "Кадров на акцент"),
                    1,
                    Math.max(duration, Math.min(len(c), a.project.fps * 3)),
                    duration,
                    n -> {
                        if (n != length(effect)) CutCue.timing(effect, times, n, shape);
                    });
            a.action(
                    tr("Exact duration…", "Точная длительность…"),
                    () ->
                            a.input(
                                    tr("Frames per hit", "Кадров на акцент"),
                                    String.valueOf(length(effect)),
                                    true,
                                    s -> apply(effect, times, Integer.parseInt(s.trim()), shape)));
            p.pair(
                    tr("Curve", "Кривая") + " · " + shape.label(),
                    false,
                    () ->
                            a.choices(
                                    tr("Envelope", "Огибающая"),
                                    Arrays.stream(CutCue.Shape.values())
                                            .map(CutCue.Shape::label)
                                            .toArray(String[]::new),
                                    i ->
                                            apply(
                                                    effect,
                                                    times,
                                                    length(effect),
                                                    CutCue.Shape.values()[i])),
                    tr("On beats", "По битам"),
                    false,
                    () -> p.beatPanel(effect, false));
        }
        p.pair(
                tr("Clip start", "В начало"),
                false,
                () -> retarget(effect, new int[] {start(c)}),
                tr("Whole clip", "Весь клип"),
                false,
                () -> apply(effect, new int[] {c.optInt("timeOffset")}, len(c), CutCue.Shape.HOLD));
        p.pair(
                tr("Style", "Стиль") + " · " + style.label(),
                false,
                () ->
                        pickStyle(
                                next -> {
                                    if (!attached(effect)) return;
                                    CutCue.configure(effect, next);
                                    a.changed();
                                    reload.run();
                                },
                                null),
                tr("All FX", "Все FX"),
                false,
                a.tools::effects);
        if (style.tinted())
            a.action(
                    tr("Tint", "Цвет"),
                    () ->
                            a.chooseColor(
                                    col -> {
                                        CutCue.color(effect, col);
                                        a.changed();
                                        reload.run();
                                    }));
        if (style.hasCenter()) {
            a.action(
                    tr("Place center on preview", "Задать центр на кадре"),
                    true,
                    () -> CutFocus.start(a, c, effect, q + "4", q + "5", false, reload));
            a.tools.param(effect, q + "4", tr("Center X", "Центр X"), 0, 1, .5f, reload);
            a.tools.param(effect, q + "5", tr("Center Y", "Центр Y"), 0, 1, .5f, reload);
        }
        if (style.directed() && !style.shake() && !style.drag())
            a.tools.param(
                    effect, q + "6", tr("Angle, °", "Угол, °"), -180, 180, style.angle, reload);
        if (style.detailed() && !style.shake() && !style.drag())
            a.tools.param(effect, q + "7", style.detailLabel(), .25f, 3, 1, reload);
        if (style.seeded())
            a.tools.param(effect, q + "8", tr("Seed", "Вариант"), 0, 999, 7, reload);
        a.section(tr("Animation", "Анимация"));
        a.tools.param(effect, q + "2", tr("Envelope", "Огибающая"), 0, 1, 1, reload);
        a.tools.param(effect, q + "3", tr("Phase", "Фаза"), 0, 1, 0, reload);
        a.hint(
                tr(
                        "Changing hit timing regenerates these two curves.",
                        "Изменение времени акцентов заново создаёт эти две кривые."));
        p.pair(
                "Nodes",
                true,
                () -> a.tools.graph(effect, false, reload),
                tr("Copy, link & reorder", "Копии, связь и порядок"),
                false,
                () -> a.tools.effectDetails(indexOf(effect)));
    }
}
