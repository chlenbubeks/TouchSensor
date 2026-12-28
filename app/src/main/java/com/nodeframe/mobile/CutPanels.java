package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Cut Edit commands use the live project and the standard single-commit history. */
final class CutPanels {
    final CutWorkspace owner;
    final TimelineActivity a;
    final CutEffects fx;
    private CutOps.Targets target = CutOps.Targets.BEATS;
    private int stride = 1, gap = 2;

    private BeatAnalysis.Mode method = BeatAnalysis.Mode.PULSE;

    CutPanels(CutWorkspace cut) {
        owner = cut;
        a = cut.a;
        fx = new CutEffects(this);
    }

    void tryRun(Runnable run) {
        try {
            run.run();
        } catch (IllegalArgumentException ex) {
            a.fail(ex);
        }
    }

    void pair(
            String first,
            boolean selected,
            Runnable run,
            String second,
            boolean other,
            Runnable alt) {
        LinearLayout row = a.layout(true);
        for (int i = 0; i < 2; i++) {
            Runnable command = i == 0 ? run : alt;
            TextView v =
                    a.button(
                            i == 0 ? first : second,
                            i == 0 ? selected : other,
                            () -> tryRun(command));
            v.setTextSize(12);
            v.setSingleLine(false);
            v.setMaxLines(2);
            v.setPadding(a.dp(5), 0, a.dp(5), 0);
            cell(a, row, v, 42, 6);
        }
        a.row(row, 42);
    }

    JSONObject current(boolean image) {
        a.pause();
        JSONObject c = a.clip();
        if (c == null || !active(c, a.frame) || image && track(c) < 0) {
            c =
                    image
                            ? CutOps.atPicture(a.project, a.lane, a.frame)
                            : CutOps.under(a.project, a.lane, a.frame);
            if (c == null && !image && a.lane >= 0)
                c = CutOps.atPicture(a.project, a.lane, a.frame);
        }
        if (c == null) {
            if (a.project.clips.length() == 0) a.addMedia();
            else
                a.message(
                        image
                                ? tr(
                                        "Move to a picture clip",
                                        "Перейди к видеоклипу, фото или слою")
                                : tr("Place the playhead inside a clip", "Поставь курсор на клип"));
            return null;
        }
        if (c != a.clip()) {
            a.closePanel();
            a.selected = c.optString("id");
            a.lane = track(c);
            a.strip.show(a.lane);
        }
        return c;
    }

    void visual(Runnable action) {
        if (current(true) != null) action.run();
    }

    void inspect() {
        if (current(false) != null) a.inspect();
    }

    void split() {
        tryRun(
                () -> {
                    if (current(false) != null) a.split();
                });
    }

    private void commit(JSONObject select, int cursor) {
        a.closePanel();
        if (select != null) {
            a.selected = select.optString("id");
            a.lane = track(select);
        } else a.selected = "";
        a.frame = Math.max(0, cursor);
        a.changed();
        a.strip.show(a.lane);
        a.strip.follow();
    }

    void duplicate() {
        JSONObject c = current(false);
        if (c == null) return;
        JSONObject copy = CutOps.insertCopy(a.project, c);
        commit(copy, start(copy));
    }

    void trim(boolean left) {
        JSONObject c = current(false);
        if (c == null) return;
        String keep =
                left
                        ? tr(
                                "Keep this frame and everything after it",
                                "Оставить кадр и всё после него")
                        : tr("Keep through this frame", "Оставить до этого кадра включительно");
        int at = a.frame;
        a.choices(
                keep,
                new String[] {
                    tr("Leave a gap", "Оставить пробел"),
                    tr("Shift this track", "Сдвинуть эту дорожку")
                },
                i -> {
                    if (c != a.clip()) return;
                    boolean ripple = i == 1;
                    CutOps.trimAt(a.project, c, at, left, ripple);
                    commit(c, left ? start(c) : end(c) - 1);
                });
    }

    void remove(boolean ripple) {
        JSONObject c = current(false);
        if (c == null) return;
        int at = start(c);
        commit(CutOps.remove(a.project, c, ripple), at);
    }

    void reverse() {
        JSONObject c = current(false);
        if (c == null) return;
        if (!CutOps.media(c) || c.has("freeze")) {
            a.message(
                    tr(
                            "Select video or audio without a freeze",
                            "Выбери видео или звук без стоп-кадра"));
            return;
        }
        Retime.reverse(c);
        a.changed();
    }

    void replace() {
        JSONObject c = current(false);
        if (c == null) return;
        if (c.optString("uri").isEmpty()) {
            a.message(tr("Select media from a file", "Выбери клип из файла"));
            return;
        }
        a.pick(REPLACE);
    }

    void repeat(boolean freeze) {
        JSONObject c = current(true);
        if (c == null) return;
        int at = a.frame;
        if (c.has("freeze") && freeze) {
            c.remove("freeze");
            a.changed();
            return;
        }
        if (!"video".equals(c.optString("kind")) || c.has("freeze")) {
            a.message(tr("Select a moving video", "Выбери видео без стоп-кадра"));
            return;
        }
        String[] times =
                freeze
                        ? new String[] {
                            "0.10 s", "0.25 s", "0.5 s", "1 s", tr("To clip end", "До конца клипа")
                        }
                        : new String[] {
                            tr("2 frames × 3", "2 кадра × 3"),
                            tr("3 frames × 4", "3 кадра × 4"),
                            tr("4 frames × 3", "4 кадра × 3"),
                            tr("6 frames × 2", "6 кадров × 2"),
                            tr("6 frames × 4", "6 кадров × 4")
                        };
        a.choices(
                freeze
                        ? tr("Freeze from here", "Замереть отсюда")
                        : tr("Repeat from here", "Повтор отсюда"),
                times,
                i -> {
                    if (c != a.clip()) return;
                    int n =
                            freeze
                                    ? (i == 4
                                            ? end(c) - at
                                            : Math.max(
                                                    2,
                                                    Math.round(
                                                            a.project.fps
                                                                    * new float[] {
                                                                                .1f, .25f, .5f, 1
                                                                            }
                                                                            [i])))
                                    : new int[] {2, 3, 4, 6, 6}[i];
                    int copies = freeze ? 1 : new int[] {3, 4, 3, 2, 4}[i];
                    JSONObject head = CutOps.repeat(a.project, c, at, n, copies, freeze);
                    commit(head, at);
                    a.message(
                            (freeze ? tr("Hold", "Стоп-кадр") : tr("Repeat", "Повтор"))
                                    + " · "
                                    + len(head)
                                    + " × "
                                    + copies);
                });
    }

    void speed() {
        JSONObject c = current(false);
        if (c == null) return;
        if (!CutOps.media(c) || c.has("freeze")) {
            a.message(
                    tr(
                            "Select video or audio without a freeze",
                            "Выбери видео или звук без стоп-кадра"));
            return;
        }
        a.lab.speed();
    }

    void velocity(CutVelocity style) {
        JSONObject c = current(false);
        if (c == null) return;
        style.apply(c, 1);
        a.changed();
        velocityPanel(c, style);
    }

    private void velocityPanel(JSONObject c, CutVelocity style) {
        if (c != a.clip()) return;
        a.panel(tr("Speed", "Скорость") + " · " + style.label());
        pair(
                tr("Loop clip", "Цикл клипа"),
                owner.loop != null,
                () -> preview(start(c), end(c)),
                tr("Keyframes", "Ключи"),
                false,
                a.lab::speed);
        a.lab.sourceReadout(c);
        if (style != CutVelocity.FLAT) {
            a.slider(
                    tr("Curve strength", "Сила кривой"),
                    0,
                    1,
                    f(c.optJSONObject(Retime.FIELD), "cutAmount", 1),
                    v -> {
                        // Audio preview holds a frozen schedule. Resume with the new one on Play.
                        if (track(c) < 0 && a.playing) a.pause();
                        style.apply(c, clamp(v));
                    });
        }
        a.hint(
                tr(
                        "The cut stays in place. To change the source range or retime extracted"
                                + " audio, open Keyframes.",
                        "Стык остаётся на месте. Чтобы изменить диапазон исходника или перенести"
                                + " скорость на извлечённый звук, открой «Ключи»."));
        a.action(
                tr("Another shape", "Другая кривая"),
                () ->
                        a.choices(
                                tr("Velocity", "Кривая скорости"),
                                Arrays.stream(CutVelocity.values())
                                        .map(CutVelocity::label)
                                        .toArray(String[]::new),
                                i -> velocity(CutVelocity.values()[i])));
        a.action(
                tr("Reset to 1×", "Вернуть 1×"),
                () -> {
                    a.pause();
                    Retime.reset(c);
                    a.changed();
                    a.closePanel();
                });
    }

    void snap() {
        a.snap = !a.snap;
        a.snapState();
        a.message(
                a.snap
                        ? tr("Snapping on", "Привязка включена")
                        : tr("Snapping off", "Привязка выключена"));
    }

    void jump(int direction, boolean marks) {
        a.pause();
        int at = CutOps.nearest(a.project, a.frame, direction, marks, a.lane);
        a.seek(at);
        JSONObject c = CutOps.under(a.project, a.lane, at);
        if (c != null && a.sidebar.getVisibility() != View.VISIBLE) a.selected = c.optString("id");
        a.strip.follow();
    }

    void preview(int from, int to) {
        a.pause();
        int begin = Math.max(0, from), end = Math.min(a.project.duration(), to);
        if (end <= begin) return;
        owner.setLoop(new CutLoop(begin, end));
        a.toggle();
    }

    void toggleLoop() {
        if (owner.loop != null) {
            owner.setLoop(null);
            a.message(tr("Loop off", "Цикл выключен"));
            return;
        }
        JSONObject clip = a.clip();
        if (clip == null || !active(clip, a.frame)) clip = CutOps.under(a.project, a.lane, a.frame);
        if (clip == null) clip = CutOps.atPicture(a.project, a.lane, a.frame);
        if (clip == null) {
            a.message(tr("Select a clip first", "Сначала выбери клип"));
            return;
        }
        owner.setLoop(new CutLoop(start(clip), end(clip)));
        a.message(tr("Loop clip · Hold for A–B", "Цикл клипа · Удерживай для A–B"));
    }

    void loopControls() {
        a.pause();
        a.panel(tr("Preview loop", "Цикл предпросмотра"));
        TextView state = a.text("", 13, TEAL);
        a.row(state, 32);
        Runnable update =
                () ->
                        state.setText(
                                String.format(
                                        AppLanguage.locale(),
                                        "%s  →  %s",
                                        owner.firstMark < 0 ? "A" : a.project.time(owner.firstMark),
                                        a.project.time(a.frame)));
        a.playheadUpdates.add(update);
        update.run();
        pair(
                tr("Mark in", "Начало A"),
                false,
                () -> {
                    owner.firstMark = a.frame;
                    update.run();
                },
                tr("Mark out", "Конец B"),
                true,
                () -> {
                    if (owner.firstMark < 0 || owner.firstMark > a.frame) {
                        a.message(
                                tr(
                                        "Choose an earlier in point first",
                                        "Сначала выбери начало A до курсора"));
                        return;
                    }
                    int at = a.frame;
                    a.closePanel();
                    preview(owner.firstMark, at + 1);
                });
        a.action(
                tr("Loop selected clip", "Зациклить клип"),
                () -> {
                    JSONObject c = current(false);
                    if (c != null) {
                        a.closePanel();
                        preview(start(c), end(c));
                    }
                });
        if (owner.loop != null)
            a.action(
                    tr("Disable loop", "Выключить цикл"),
                    () -> {
                        owner.setLoop(null);
                        a.closePanel();
                    });
        a.hint(
                tr(
                        "Mark A, scrub to the last frame, then mark B. The loop is for preview"
                                + " only.",
                        "Поставь A, промотай до последнего кадра и поставь B. Цикл действует только"
                                + " в предпросмотре."));
    }

    private CutBeats.Band band = CutBeats.Band.FULL;
    private int sensitivity = 50, intervalMs = 180;

    void musicPicker() {
        a.pause();
        List<JSONObject> sources = new ArrayList<>();
        List<String> options = new ArrayList<>();
        for (JSONObject c : a.project.ordered())
            if (track(c) < 0) {
                sources.add(c);
                options.add(
                        "A"
                                + (-track(c))
                                + "  ·  "
                                + c.optString("name")
                                + "  ·  "
                                + a.project.time(start(c)));
            }
        JSONObject visual = CutOps.atPicture(a.project, a.lane, a.frame);
        if (CutBeats.isMusic(visual))
            options.add(tr("Extract audio", "Извлечь звук") + " · " + visual.optString("name"));
        options.add(tr("+ Add audio from file", "+ Звук из файла"));
        a.choices(
                tr("Music track", "Музыкальная дорожка"),
                options.toArray(new String[0]),
                i -> {
                    if (i < sources.size()) {
                        JSONObject c = sources.get(i);
                        if (a.project.index(c) < 0) return;
                        a.select(c);
                        owner.deck.openMusic(c);
                    } else if (i == options.size() - 1) a.pick(TimelineActivity.AUDIO);
                    else if (a.project.index(visual) >= 0) a.extractAudio(visual);
                });
    }

    private JSONObject audioSource() {
        JSONObject c = a.clip();
        if (owner.active || !CutBeats.isMusic(c) || track(c) >= 0)
            c = owner.deck.rhythm.visibleClip();
        if (c == null) musicPicker();
        return c;
    }

    private void saveSettings() {
        a.getSharedPreferences("cut-tools", 0)
                .edit()
                .putInt("sensitivity", sensitivity)
                .putInt("spacing", intervalMs)
                .putInt("band", band.ordinal())
                .putInt("beatMethod", method.ordinal())
                .apply();
    }

    void loadSettings() {
        android.content.SharedPreferences prefs = a.getSharedPreferences("cut-tools", 0);
        sensitivity = Math.max(0, Math.min(100, prefs.getInt("sensitivity", 50)));
        intervalMs = Math.max(40, Math.min(2000, prefs.getInt("spacing", 180)));
        method =
                BeatAnalysis.Mode.values()[Math.max(0, Math.min(2, prefs.getInt("beatMethod", 0)))];
        band = CutBeats.Band.values()[Math.max(0, Math.min(2, prefs.getInt("band", 0)))];
    }

    void detection() {
        a.pause();
        JSONObject c = audioSource();
        if (c != null) detection(c);
    }

    void detection(JSONObject c) {
        if (a.project.index(c) < 0) return;
        a.panel(tr("Auto beats", "Автобиты"));
        a.action(
                "A" + (-track(c)) + " · " + c.optString("name"),
                () -> {
                    a.closePanel();
                    musicPicker();
                });
        LinearLayout modes = a.layout(true);
        for (BeatAnalysis.Mode value : BeatAnalysis.Mode.values()) {
            TextView choice =
                    a.button(
                            BeatPanel.label(value),
                            value == method,
                            () -> {
                                method = value;
                                saveSettings();
                                detection(c);
                            });
            choice.setTextSize(12);
            choice.setPadding(a.dp(2), 0, a.dp(2), 0);
            cell(a, modes, choice, 40, 4);
        }
        a.row(modes, 40);
        a.hint(
                switch (method) {
                    case PULSE ->
                            tr(
                                    "Follow the main pulse. In free time, use the strongest"
                                        + " attacks.",
                                    "Основная пульсация. Если темп неустойчив, останутся заметные"
                                        + " акценты.");
                    case ACCENTS ->
                            tr(
                                    "Pick distinct attacks, including offbeats and fills.",
                                    "Отдельные удары, включая слабые доли и сбивки.");
                    case QUICK ->
                            tr(
                                    "Fast scan of cached levels in three bands.",
                                    "Быстрый поиск по громкости в трёх полосах.");
                });
        LinearLayout row = a.layout(true);
        for (CutBeats.Band value : CutBeats.Band.values()) {
            TextView choice =
                    a.button(
                            value.label(),
                            value == band,
                            () -> {
                                band = value;
                                saveSettings();
                                detection(c);
                            });
            choice.setSingleLine(false);
            choice.setMaxLines(2);
            choice.setTextSize(11);
            choice.setPadding(a.dp(2), 0, a.dp(2), 0);
            cell(a, row, choice, 42, 4);
        }
        a.row(row, 42);
        // Keep detection preferences outside the project's undo stack.
        detectionSlider(
                tr("Sensitivity", "Чувствительность"), 0, 100, sensitivity, n -> sensitivity = n);
        detectionSlider(
                tr("Min. gap, ms", "Интервал, мс"), 40, 2000, intervalMs, n -> intervalMs = n);
        pair(
                tr("Detect", "Найти"),
                true,
                () -> {
                    a.closePanel();
                    detect(c);
                },
                tr("Reset", "Сбросить"),
                false,
                () -> {
                    band = CutBeats.Band.FULL;
                    sensitivity = 50;
                    intervalMs = 180;
                    method = BeatAnalysis.Mode.PULSE;
                    saveSettings();
                    detection(c);
                });
        a.hint(
                tr(
                        "Replaces automatic beats on this track. Hand-placed beats stay.",
                        "Обновятся автоматические метки этого клипа. Ручные останутся."));
    }

    private void detectionSlider(
            String label, int lo, int hi, int current, java.util.function.IntConsumer apply) {
        LinearLayout box = a.layout(false);
        TextView value = a.text(label + "   " + current, 13, WHITE);
        value.setPadding(a.dp(12), 0, a.dp(8), 0);
        box.addView(value, -1, a.dp(24));
        android.widget.SeekBar bar = new android.widget.SeekBar(a);
        bar.setContentDescription(label);
        bar.setMax(hi - lo);
        bar.setProgress(current - lo);
        bar.setOnSeekBarChangeListener(
                new android.widget.SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(android.widget.SeekBar b) {}

                    public void onStopTrackingTouch(android.widget.SeekBar b) {
                        saveSettings();
                    }

                    public void onProgressChanged(android.widget.SeekBar b, int v, boolean user) {
                        if (user) {
                            apply.accept(v + lo);
                            value.setText(
                                    String.format(AppLanguage.locale(), "%s   %d", label, v + lo));
                        }
                    }
                });
        box.addView(bar, -1, a.dp(32));
        a.row(box, 56);
    }

    void detect() {
        a.pause();
        JSONObject c = audioSource();
        if (c != null) detect(c);
    }

    void detect(JSONObject c) {
        a.pause();
        if (!validMusic(c)) return;
        owner.deck.rhythm.select(c);
        BeatPanel.scan(
                a,
                c,
                band,
                sensitivity,
                intervalMs,
                method,
                positions -> {
                    target = CutOps.Targets.BEATS;
                    a.installBeats(c, positions);
                });
    }

    void record() {
        a.pause();
        JSONObject c = audioSource();
        if (c != null) record(c);
    }

    void record(JSONObject c) {
        a.pause();
        if (!validMusic(c)) return;
        owner.deck.rhythm.select(c);
        BeatPanel.record(a, c, () -> target = CutOps.Targets.BEATS);
    }

    private boolean validMusic(JSONObject c) {
        if (c == null || a.project.index(c) < 0 || track(c) >= 0 || !CutBeats.isMusic(c))
            return false;
        if (ProjectMedia.vacant(c)) {
            a.fillSlot(c);
            return false;
        }
        return true;
    }

    void moveBeat(int delta) {
        a.pause();
        JSONObject source = owner.deck.rhythm.music(a.frame);
        int radius = Math.max(1, a.project.fps / 5);
        JSONObject m = CutBeats.nearest(a.project, source, a.frame, radius);
        if (m == null && source != null) {
            JSONObject global = CutBeats.nearest(a.project, null, a.frame, radius);
            if (global != null && !global.has("source")) m = global;
        }
        if (m == null) {
            a.message(tr("Tap a beat first", "Сначала коснись бита"));
            return;
        }
        int at = m.optInt("at") + delta;
        if (delta == 0 ? CutBeats.remove(a.project, m) : CutBeats.move(a.project, m, at)) {
            a.changed();
            a.seek(at);
        } else
            a.message(tr("Beat outside clip or position taken", "За краем клипа или кадр занят"));
    }

    void clearTaps() {
        a.pause();
        JSONObject c = owner.deck.rhythm.visibleClip();
        a.choices(
                c == null ? tr("Clear beats", "Убрать биты") : c.optString("name"),
                new String[] {
                    tr("Automatic beats", "Автоматические биты"),
                    tr("Hand-placed beats", "Ручные биты"),
                    tr("Both types", "Оба вида")
                },
                i -> {
                    int n = CutBeats.clear(a.project, c, i != 0, i != 1);
                    if (n > 0) a.changed();
                    a.message(tr("Removed beats", "Удалено битов") + " · " + n);
                });
    }

    void beatCuts() {
        beatPanel(null, true);
    }

    void beatEffects() {
        beatPanel(null, false);
    }

    void beatPanel(JSONObject effect, boolean split) {
        beatPanel(effect, split, 0);
    }

    private void beatPanel(JSONObject effect, boolean split, int scope) {
        a.pause();
        boolean overlay = scope != 0;
        CutLoop loop = owner.loopForPlayback();
        if (scope == 2 && loop == null) {
            beatPanel(effect, split, 1);
            return;
        }
        int first = scope == 2 ? loop.first() : 0;
        int last = scope == 2 ? loop.end() : a.project.duration();
        JSONObject c =
                overlay
                        ? obj(
                                "start",
                                first,
                                "frames",
                                last - first,
                                "name",
                                scope == 2 ? "A–B" : tr("Whole edit", "Весь монтаж"))
                        : current(true);
        if (c == null) return;
        if (effect != null && !fx.attached(effect)) return;
        a.panel(split ? tr("Cut on beats", "Нарезка по битам") : tr("Beat FX", "FX по битам"));
        JSONObject music = owner.deck.rhythm.selected();
        if (target == CutOps.Targets.BEATS && music != null) {
            a.action(
                    "A" + (-track(music)) + " · " + music.optString("name") + "  ×",
                    () -> {
                        owner.deck.rhythm.select(null);
                        beatPanel(effect, split, scope);
                    });
        }
        String[] names =
                Arrays.stream(CutOps.Targets.values())
                        .map(CutOps.Targets::label)
                        .toArray(String[]::new);
        Runnable redraw = () -> beatPanel(effect, split, scope);
        if (!split && effect == null) {
            String[] ranges =
                    loop == null
                            ? new String[] {tr("Clip", "Клип"), tr("Whole edit", "Весь монтаж")}
                            : new String[] {
                                tr("Clip", "Клип"), tr("Whole edit", "Весь монтаж"), "A–B"
                            };
            a.action(
                    tr("Apply to", "Применить") + " · " + ranges[scope],
                    () ->
                            a.choices(
                                    tr("Apply to", "Применить"),
                                    ranges,
                                    i -> beatPanel(null, false, i)));
        }
        a.action(
                tr("Source", "Источник") + " · " + target.label(),
                () ->
                        a.choices(
                                tr("Points", "Точки"),
                                names,
                                i -> {
                                    target = CutOps.Targets.values()[i];
                                    redraw.run();
                                }));
        pair(
                tr("Step", "Шаг") + " ×" + stride,
                false,
                () ->
                        a.choices(
                                tr("Take every", "Брать каждую"),
                                new String[] {"×1", "×2", "×3", "×4", "×8"},
                                i -> {
                                    stride = new int[] {1, 2, 3, 4, 8}[i];
                                    redraw.run();
                                }),
                tr("Gap", "Зазор") + " · " + gap + tr(" fr", " к."),
                false,
                () ->
                        a.input(
                                tr("Minimum spacing in frames", "Минимум кадров"),
                                "" + gap,
                                true,
                                s -> {
                                    gap = Math.max(1, Math.min(MAX, Integer.parseInt(s.trim())));
                                    redraw.run();
                                }));
        int[] points;
        try {
            points =
                    CutOps.points(
                            a.project, c, target, stride, gap, split, owner.deck.rhythm.selected());
            if (split) CutOps.checkSplits(c, points.length);
        } catch (IllegalArgumentException e) {
            a.hint(e.getMessage());
            return;
        }
        if (points.length == 0) {
            a.hint(
                    tr(
                            "No points in this clip. Add beats, select a different source or reduce"
                                    + " the gap.",
                            "В клипе нет подходящих точек. Добавь биты, смени источник или уменьши"
                                    + " зазор."));
            pair(
                    tr("Detect beats", "Найти биты"),
                    false,
                    () -> {
                        a.closePanel();
                        detect();
                    },
                    tr("Tempo grid", "Сетка темпа"),
                    false,
                    a.lab::tempo);
            return;
        }
        a.action(
                (split ? tr("Split at ", "Разрезать · ") : tr("Apply FX · ", "Применить FX · "))
                        + points.length,
                true,
                () ->
                        tryRun(
                                () -> {
                                    if (!overlay && c != a.clip()) return;
                                    if (split) {
                                        JSONObject select =
                                                CutOps.slice(a.project, c, points, a.frame);
                                        commit(select, a.frame);
                                    } else if (effect == null) {
                                        fx.choose(c, points, overlay, false);
                                    } else fx.retarget(effect, points);
                                }));
        a.hint(
                c.optString("name")
                        + " · "
                        + a.project.time(points[0])
                        + " → "
                        + a.project.time(points[points.length - 1]));
        a.hint(
                split
                        ? tr(
                                "Only this clip will be split. Undo restores all cuts at once.",
                                "Разрезы только на выбранном клипе. Отмена уберёт их одним"
                                        + " действием.")
                        : overlay
                                ? tr(
                                        "Adds an adjustment layer above the clips. Original clips"
                                                + " stay intact.",
                                        "Добавится корректирующий слой поверх клипов. Исходные"
                                                + " клипы сохранятся.")
                                : tr(
                                        "Hits become editable keys. Moving markers later does not"
                                                + " move the keys.",
                                        "Акценты станут ключами. Перенос меток после применения не"
                                                + " сдвигает ключи."));
    }

    void addEffect(CutStyle style) {
        JSONObject c = current(true);
        if (c != null) fx.add(c, style, new int[] {a.frame});
    }

    private JSONObject targetJoint() {
        JSONObject c = current(true);
        if (c == null) return null;
        JSONObject join = CutOps.joint(a.project, c, a.frame);
        if (join == null)
            throw CutOps.issue(
                    "Place two video clips side by side",
                    "Поставь два клипа вплотную на одной дорожке");
        if (Math.min(len(join), len(a.project.before(join))) < 2)
            throw CutOps.issue(
                    "Each clip needs at least two frames",
                    "В каждом клипе нужно хотя бы два кадра");
        return join;
    }

    void transition(int id) {
        JSONObject join = targetJoint();
        if (join == null) return;
        JSONObject prev = a.project.before(join);
        int limit = Math.min(len(prev), len(join));
        if (limit < 3)
            throw CutOps.issue(
                    "A visible transition needs three frames per clip",
                    "Для видимого перехода нужно хотя бы три кадра на клип");
        int frames = Math.min(limit, Math.max(3, Math.round(.32f * a.project.fps)));
        put(join, "transition", TimelineLooks.transition(id, frames));
        a.changed();
        joint(join);
    }

    void joint(JSONObject incoming) {
        a.pause();
        JSONObject join = incoming == null ? targetJoint() : incoming;
        if (join == null) return;
        JSONObject prev = a.project.before(join);
        if (prev == null) return;
        a.selected = join.optString("id");
        a.lane = track(join);
        int at = start(join);
        a.seek(at);
        JSONObject trans = join.optJSONObject("transition");
        int max = Math.min(len(prev), len(join));
        if (trans == null
                || max < 2
                || trans.optInt("transitionId", -1) >= 0
                        && (max < 3 || trans.optInt("frames") < 3)) {
            a.tools.transitions();
            return;
        }
        int id = trans.optInt("transitionId", -1);
        String label =
                id >= 0 && id < TimelineLooks.TRANS_EN.length
                        ? TimelineLooks.transitionName(id)
                        : tr("Transition", "Переход");
        a.panel(label);
        a.hint(prev.optString("name") + "  →  " + join.optString("name"));
        pair(
                tr("Preview loop", "Цикл стыка"),
                true,
                () -> {
                    int n = Math.min(max, trans.optInt("frames", 3));
                    preview(Math.max(start(prev), at - n), Math.min(end(join), at + n));
                },
                tr("Remove", "Удалить"),
                false,
                () -> {
                    a.pause();
                    join.remove("transition");
                    a.changed();
                    a.closePanel();
                });
        int minimum = id >= 0 ? 3 : 2;
        if (max > minimum)
            a.integerSlider(
                    tr("Frames", "Кадры"),
                    minimum,
                    max,
                    Math.min(max, trans.optInt("frames")),
                    v -> put(trans, "frames", v));
        else a.hint(tr("Frames", "Кадры") + " · " + max);
        if (trans.has("graph"))
            a.action("Nodes  ·  A → B", () -> a.tools.graph(trans, true, () -> joint(join)));
        a.action(tr("All transitions", "Все переходы"), a.tools::transitions);
    }

    void removeTransition() {
        JSONObject join = targetJoint();
        if (join == null) return;
        join.remove("transition");
        commit(join, start(join));
    }

    static String ratio(Timeline t) {
        int w = t.data.optInt("width"), h = t.data.optInt("height");
        int n = w, d = h;
        while (d != 0) {
            int next = n % d;
            n = d;
            d = next;
        }
        return w / n > 99 || h / n > 99 ? tr("Size", "Размер") : (w / n) + ":" + (h / n);
    }

    void format() {
        a.pause();
        Timeline t = a.project;
        a.panel(
                tr("Canvas", "Формат кадра")
                        + " · "
                        + t.data.optInt("width")
                        + " × "
                        + t.data.optInt("height"));
        int[][] sizes = {
            {1080, 1920}, {1080, 1080}, {1080, 1350}, {1920, 1080}, {1080, 1440}, {1440, 1080}
        };
        String[] labels = {"9:16", "1:1", "4:5", "16:9", "3:4", "4:3"};
        for (int k = 0; k < sizes.length; k += 3) {
            LinearLayout row = a.layout(true);
            for (int j = k; j < k + 3; j++) {
                int w = sizes[j][0], h = sizes[j][1];
                TextView v =
                        a.button(
                                labels[j] + "\n" + w + "×" + h,
                                t.data.optInt("width") == w && t.data.optInt("height") == h,
                                () -> {
                                    if (t != a.project) return;
                                    put(t.data, "width", w);
                                    put(t.data, "height", h);
                                    a.changed();
                                    format();
                                });
                v.setSingleLine(false);
                v.setMaxLines(2);
                v.setTextSize(12);
                v.setPadding(0, 0, 0, 0);
                cell(a, row, v, 50, 5);
            }
            a.row(row, 50);
        }
        JSONObject c = a.clip();
        if (c == null || !CutOps.picture(c) || !active(c, a.frame))
            c = CutOps.atPicture(t, a.lane, a.frame);
        if (c != null
                && ("image".equals(c.optString("kind")) || "video".equals(c.optString("kind")))) {
            final JSONObject media = c;
            a.selected = c.optString("id");
            a.lane = track(c);
            a.strip.show(a.lane);
            a.section(c.optString("name"));
            pair(
                    tr("Fill", "Заполнить"),
                    !media.optBoolean("fit"),
                    () -> {
                        put(media, "fit", false);
                        a.changed();
                        format();
                    },
                    tr("Fit", "Вписать"),
                    media.optBoolean("fit"),
                    () -> {
                        put(media, "fit", true);
                        a.changed();
                        format();
                    });
            if (!c.optBoolean("fit")) {
                a.action(
                        tr("Reframe on preview", "Сдвинуть на кадре"),
                        true,
                        () ->
                                CutFocus.start(
                                        a, media, media, "cropX", "cropY", true, this::format));
                a.tools.param(media, "cropX", tr("Crop X", "Область X"), 0, 1, .5f, this::format);
                a.tools.param(media, "cropY", tr("Crop Y", "Область Y"), 0, 1, .5f, this::format);
                a.hint(
                        tr(
                                "Move the part that spills outside the frame. Only the cropped axis"
                                        + " moves.",
                                "Выбери, какая часть исходника останется видимой. Смещается только"
                                        + " обрезанная сторона."));
            }
        }
        a.action(tr("Custom size", "Свой размер"), a::settings);
        a.hint(
                tr(
                        "Size affects the whole project. Switching to Cut Edit alone keeps the"
                                + " original size.",
                        "Размер меняется во всём проекте. Сам вход в Cut Edit сохраняет исходный"
                                + " формат."));
    }

    void help() {
        a.panel("Cut Edit");
        a.hint(
                tr(
                        "Beats · Tap the waveform to mark. Drag a diamond to move it. Hold to"
                                + " edit. Tap A1 to change music.",
                        "Биты · Коснись волны для метки. Перетащи ромб для сдвига, удерживай для"
                                + " настройки. Нажми A1 для выбора музыки."));
        a.hint(
                tr(
                        "FX · Hold a style to save it. Tap Here to sync to beats.",
                        "FX · Удерживай стиль для добавления в избранное. Кнопка «Здесь»"
                                + " переключает синхронизацию с битами."));
        a.hint(
                tr(
                        "Clip → Move enables one drag to a free space or another track. Tap a"
                                + " colored stripe on a selected clip to edit its effect.",
                        "«Клип → Сдвинуть» разрешает один перенос в свободное место или на другую"
                                + " дорожку. Нажми на цветную полоску выбранного клипа для правки"
                                + " эффекта."));
        a.hint(
                tr(
                        "Swipe a clip to scrub under the cursor. Pinch to zoom. Tap a clip and drag"
                                + " its handles to trim. Hold it for quick actions.",
                        "Веди клипы под курсором, масштабируй двумя пальцами. Коснись клипа и тяни"
                                + " за ручки, чтобы обрезать. Удерживай для меню."));
        a.hint(
                tr(
                        "Tap the picture to play or pause. Double-tap for full screen. Hold the"
                                + " frame arrows to jump between cuts. Hold Loop for A–B.",
                        "Касание кадра запускает и останавливает просмотр, двойное раскрывает его."
                                + " Удерживай стрелки для перехода к стыкам или значок цикла для"
                                + " A–B."));
        a.hint(
                tr(
                        "Add music on Beats. Tap along as it plays, or analyze an audio clip."
                                + " Choose Auto cut or Beat FX on a picture clip.",
                        "На вкладке «Биты» добавь музыку. Ставь биты в такт или выбери анализ"
                                + " аудио. На видеоклипе нажми «Нарезка» или «FX по битам»."));
        a.hint(
                tr(
                        "Undo reverses a whole batch. Hold Undo for saved versions. Tap the"
                                + " top-left arrow to return to Timeline.",
                        "Одно нажатие отменяет всю серию правок. Удерживай отмену для истории."
                                + " Стрелка слева сверху вернёт в Timeline."));
    }
}
