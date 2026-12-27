package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Review hard cuts in an already rendered slow-motion pack before touching the timeline. */
final class CutScenes {
    private static final int EDGE = 96;
    private final TimelineActivity a;
    private final Timeline t;
    private final JSONObject clip;
    private final String original;
    private int from, until;
    private final CutPanels buttons;
    private boolean spacers, holds;
    private int sensitivity = 50, gap;
    private volatile boolean cancelled;
    private CutScenesDetector analysis;
    private final List<Choice> choices = new ArrayList<>();
    private int focus;
    private LinearLayout panel;
    private TextView split, markers, toggle;

    private static final class Choice {
        final CutScenesDetector.Point point;
        int frame;
        boolean enabled = true;

        Choice(CutScenesDetector.Point point) {
            this.point = point;
            frame = point.frame();
        }
    }

    static void open(TimelineActivity a) {
        a.pause();
        JSONObject c = a.clip();
        if (c == null
                || !"video".equals(c.optString("kind"))
                || c.has("freeze")
                || c.optString("uri").isEmpty()
                || len(c) < 2) {
            a.message(tr("Select a moving video first", "Выбери видео без стоп-кадра"));
            return;
        }
        CutScenes tool = new CutScenes(a, c);
        CutLoop loop = a.cut.loopForPlayback();
        if (loop != null && (loop.first() > start(c) || loop.end() < end(c))) {
            int from = Math.max(start(c), loop.first()), until = Math.min(end(c), loop.end());
            if (until - from >= 2) {
                a.choices(
                        tr("Twixtor · Scan range", "Twixtor · Область поиска"),
                        new String[] {
                            tr("Whole clip", "Весь клип"), tr("Inside loop A–B", "Внутри цикла A–B")
                        },
                        i -> {
                            if (a.destroyed
                                    || a.project != tool.t
                                    || a.clip() != c
                                    || !tool.original.equals(c.toString())) return;
                            if (i == 1) {
                                tool.from = from;
                                tool.until = until;
                            }
                            tool.scan();
                        });
                return;
            }
        }
        tool.scan();
    }

    private CutScenes(TimelineActivity a, JSONObject clip) {
        this.a = a;
        t = a.project;
        this.clip = clip;
        original = clip.toString();
        from = start(clip);
        until = end(clip);
        buttons = a.cut.panels;
        gap = Math.max(1, Math.min(len(clip) / 4, Math.round(t.fps * .15f)));
    }

    /**
     * A private reader never seeks the monitor decoder. Use forward FFmpeg decoding when possible.
     */
    private static final class Frames implements AutoCloseable, CutScenesDetector.Reader {
        final Context app;
        final Uri uri;
        final int fps, mode;
        final BooleanSupplier stop;
        private SoftwareVideo software;
        private IndexedExportVideo indexed;
        private MovieSource fallback;
        private int[] pixels = new int[EDGE * EDGE];
        private Bitmap previous;

        Frames(Context context, JSONObject c, int fps, BooleanSupplier stop) {
            app = context.getApplicationContext();
            uri = Uri.parse(c.optString("uri"));
            this.fps = fps;
            this.stop = stop;
            mode = EngineOptions.effective().decoder;
            if (mode != EngineOptions.SYSTEM) software = SoftwareVideo.open(app, uri);
        }

        @Override
        public void read(int sample, CutScenesDetector.Picture target) throws IOException {
            long us = sample * 1_000_000L / fps;
            Bitmap frame = software == null ? null : software.frame(us, EDGE);
            if (frame == null) {
                if (mode == EngineOptions.SOFTWARE) throw new IOException();
                if (software != null) {
                    software.close();
                    software = null;
                }
                if (indexed == null) indexed = new IndexedExportVideo(app, stop);
                indexed.beginPicture();
                frame = indexed.frame(uri.toString(), us / 1000, EDGE, EDGE);
            }
            if (frame == null) {
                if (fallback == null) fallback = new MovieSource(app, uri, EngineOptions.SYSTEM);
                frame = fallback.at(us, EDGE);
            }
            if (frame == null) throw new IOException();
            int w = frame.getWidth(), h = frame.getHeight();
            if (previous != frame) {
                if (previous != null) previous.recycle();
                previous = frame;
                if (pixels.length < w * h) pixels = new int[w * h];
                frame.getPixels(pixels, 0, w, 0, 0, w, h);
            }
            target.set(pixels, w, h);
        }

        @Override
        public void close() {
            if (software != null) software.close();
            if (indexed != null) indexed.close();
            if (fallback != null) fallback.close();
            if (previous != null) previous.recycle();
        }
    }

    private void show(String caption) {
        a.panel(caption);
        panel = a.inspector;
    }

    private boolean valid() {
        return !a.destroyed && a.inspector == panel && panel.getParent() != null && !cancelled;
    }

    private boolean unchanged() {
        if (!valid()) return false;
        if (a.project == t
                && a.clip() == clip
                && t.index(clip) >= 0
                && original.equals(clip.toString())) return true;
        a.closePanel();
        a.message(tr("Clip changed. Scan again.", "Клип изменился. Повтори поиск."));
        return false;
    }

    private void scan() {
        show(tr("Twixtor · Finding cuts", "Twixtor · Поиск склеек"));
        TextView progress = a.text(clip.optString("name"), 13, TimelineActivity.WHITE);
        a.row(progress, 28);
        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(until - from);
        a.row(bar, 12);
        a.action(
                tr("Cancel", "Отмена"),
                () -> {
                    cancelled = true;
                    a.closePanel();
                });
        a.hint(
                tr(
                        "Scanning original footage. Review cuts before applying.",
                        "Анализ исходного видео. Перед нарезкой можно проверить каждый стык."));
        panel.addOnAttachStateChangeListener(
                new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {}

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        if (analysis == null) cancelled = true;
                    }
                });
        a.io.execute(
                () -> {
                    BooleanSupplier stopped =
                            () ->
                                    cancelled
                                            || a.destroyed
                                            || Thread.currentThread().isInterrupted();
                    if (stopped.getAsBoolean()) return;
                    try {
                        JSONObject snapshot = parse(original);
                        if (start(snapshot) != from || end(snapshot) != until)
                            trim(snapshot, from, until);
                        int count = len(snapshot);
                        CutScenesDetector result;
                        try (Frames reader = new Frames(a, snapshot, t.fps, stopped)) {
                            result =
                                    CutScenesDetector.scan(
                                            snapshot,
                                            t.fps,
                                            reader,
                                            stopped,
                                            n ->
                                                    a.main.post(
                                                            () -> {
                                                                if (valid() && analysis == null) {
                                                                    bar.setProgress(n);
                                                                    progress.setText(
                                                                            String.format(
                                                                                    AppLanguage
                                                                                            .locale(),
                                                                                    "%d%%    %d /"
                                                                                            + " %d",
                                                                                    n * 100L
                                                                                            / count,
                                                                                    n,
                                                                                    count));
                                                                }
                                                            }));
                        }
                        if (!stopped.getAsBoolean())
                            a.main.post(
                                    () -> {
                                        if (!unchanged()) return;
                                        analysis = result;
                                        rebuild();
                                    });
                    } catch (CancellationException ignored) {
                        // Closing the panel requests cancellation even on an in-flight indexed
                        // seek.
                    } catch (IOException | RuntimeException | OutOfMemoryError ex) {
                        a.main.post(
                                () -> {
                                    if (!valid()) return;
                                    a.closePanel();
                                    a.message(
                                            tr(
                                                    "Could not scan this video. Check file access"
                                                            + " and decoder.",
                                                    "Не удалось прочитать видео. Проверь доступ к"
                                                            + " файлу и декодер."));
                                });
                    }
                });
    }

    private void rebuild() {
        choices.clear();
        int min = Integer.MAX_VALUE;
        focus = 0;
        for (CutScenesDetector.Point point : analysis.choose(sensitivity, gap, spacers, holds)) {
            int distance = Math.abs(point.frame() - a.frame);
            if (distance < min) {
                focus = choices.size();
                min = distance;
            }
            choices.add(new Choice(point));
        }
        review(false);
    }

    private void options() {
        if (!unchanged()) return;
        show(tr("Twixtor · Detection", "Twixtor · Детектор"));
        TextView label = a.text("", 13, TimelineActivity.WHITE);
        Runnable update =
                () ->
                        label.setText(
                                String.format(
                                        AppLanguage.locale(),
                                        tr(
                                                "Sensitivity %d · %d points",
                                                "Чувствительность %d · точек %d"),
                                        sensitivity,
                                        analysis.choose(sensitivity, gap, spacers, holds).size()));
        update.run();
        a.row(label, 26);
        SeekBar control = new SeekBar(a);
        control.setContentDescription(tr("Sensitivity", "Чувствительность"));
        control.setMax(100);
        control.setProgress(sensitivity);
        control.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar bar) {}

                    public void onProgressChanged(SeekBar bar, int n, boolean user) {
                        if (user) {
                            sensitivity = n;
                            update.run();
                        }
                    }

                    public void onStopTrackingTouch(SeekBar bar) {}
                });
        a.row(control, 34);
        buttons.pair(
                tr("Refresh cuts", "Обновить точки"),
                true,
                this::rebuild,
                tr("Back", "Назад"),
                false,
                () -> review(false));
        a.action(
                tr("Min. shot, frames", "Мин. длина плана, кадров") + " · " + gap,
                () ->
                        a.input(
                                tr("Frames", "Кадров"),
                                String.valueOf(gap),
                                true,
                                s -> {
                                    gap =
                                            Math.max(
                                                    1,
                                                    Math.min(
                                                            len(clip), Integer.parseInt(s.trim())));
                                    options();
                                }));
        buttons.pair(
                tr("Black / white gaps", "Чёрные / белые паузы"),
                spacers,
                () -> {
                    spacers = !spacers;
                    options();
                },
                tr("Still runs", "Стоп-кадры"),
                holds,
                () -> {
                    holds = !holds;
                    options();
                });
        a.hint(
                tr(
                        "Spacing filters scene changes. Optional gaps get both edges. Refresh"
                                + " rebuilds the list and resets manual adjustments. No frames are"
                                + " removed.",
                        "Интервал фильтрует смены сцен. Для пауз можно отметить оба края."
                                + " Обновление списка сбросит ручную подгонку точек. Все кадры"
                                + " сохранятся."));
    }

    private String kind(CutScenesDetector.Kind kind) {
        return switch (kind) {
            case SCENE -> tr("Scene", "Смена плана");
            case SEPARATOR -> tr("Gap", "Разделитель");
            case STILL -> tr("Still", "Стоп-кадр");
        };
    }

    private void pick(int index) {
        if (!unchanged() || index < 0 || index >= choices.size()) return;
        focus = index;
        review(true);
    }

    private void nudge(int delta) {
        int next = choices.get(focus).frame + delta;
        int low = focus == 0 ? from : choices.get(focus - 1).frame;
        int high = focus + 1 == choices.size() ? until : choices.get(focus + 1).frame;
        if (next > low && next < high) {
            choices.get(focus).frame = next;
            pick(focus);
        }
    }

    private void jump(int frame) {
        a.pause();
        a.seek(frame);
        a.strip.follow();
    }

    private void review(boolean seek) {
        if (!unchanged()) return;
        show(tr("Twixtor · Review", "Twixtor · Проверка"));
        if (choices.isEmpty()) {
            a.hint(
                    tr(
                            "No hard cuts here. Increase sensitivity or include separators.",
                            "Резких склеек нет. Увеличь чувствительность или включи разделители."));
            a.action(tr("Detection settings", "Настройки поиска"), true, this::options);
            return;
        }
        Choice selected = choices.get(focus);
        if (seek) jump(selected.frame);
        LinearLayout row = a.layout(true);
        row.addView(
                TimelineUI.icon(
                        a,
                        StudioIcon.Kind.REWIND,
                        tr("Previous cut", "Прошлый стык"),
                        TimelineActivity.WHITE,
                        TimelineUI.SURFACE,
                        18,
                        () -> pick((focus + choices.size() - 1) % choices.size())),
                a.dp(43),
                -1);
        toggle =
                a.button(
                        "",
                        selected.enabled,
                        () -> {
                            selected.enabled = !selected.enabled;
                            review(false);
                        });
        toggle.setTextSize(12);
        a.weight(row, toggle);
        row.addView(
                TimelineUI.icon(
                        a,
                        StudioIcon.Kind.ADVANCE,
                        tr("Next cut", "Следующий стык"),
                        TimelineActivity.WHITE,
                        TimelineUI.SURFACE,
                        18,
                        () -> pick((focus + 1) % choices.size())),
                a.dp(43),
                -1);
        a.row(row, 42);
        buttons.pair(
                tr("Before", "До") + " · " + t.time(selected.frame - 1),
                false,
                () -> jump(selected.frame - 1),
                tr("After", "После") + " · " + t.time(selected.frame),
                false,
                () -> jump(selected.frame));
        split = a.action("", true, () -> apply(true));
        markers = a.action("", () -> apply(false));
        int count = 0;
        for (Choice item : choices) if (item.enabled) count++;
        split.setText(
                String.format(
                        AppLanguage.locale(), tr("Split at %d points", "Разрезать · %d"), count));
        markers.setText(
                String.format(
                        AppLanguage.locale(),
                        tr("Place markers · %d", "Поставить метки · %d"),
                        count));
        toggle.setText(
                String.format(
                        AppLanguage.locale(),
                        "%s %d / %d · %s",
                        selected.enabled ? "✓" : "○",
                        focus + 1,
                        choices.size(),
                        kind(selected.point.kind())));
        toggle.setSelected(selected.enabled);
        for (TextView button : new TextView[] {split, markers}) {
            button.setEnabled(count > 0);
            button.setAlpha(count > 0 ? 1f : .4f);
        }
        try {
            CutOps.checkSplits(clip, count);
        } catch (IllegalArgumentException ex) {
            split.setEnabled(false);
            split.setAlpha(.4f);
            a.hint(
                    tr(
                            "Select fewer points for this batch, or keep them as markers.",
                            "Выбери меньше точек для одной нарезки или сохрани их как метки."));
        }
        buttons.pair(
                tr("−1 frame", "−1 кадр"),
                false,
                () -> nudge(-1),
                tr("+1 frame", "+1 кадр"),
                false,
                () -> nudge(1));
        buttons.pair(
                tr("Select all", "Выбрать все"),
                false,
                () -> setAll(true),
                tr("Clear all", "Снять все"),
                false,
                () -> setAll(false));
        a.action(tr("Detection settings", "Настройки поиска"), this::options);
        a.hint(
                tr(
                        "Tap the center button to include or exclude a point. Only this clip"
                                + " changes. Undo the batch in one step.",
                        "Кнопка между стрелками включает и исключает точку. Нарезка затронет только"
                                + " этот клип. Одна отмена уберёт всю серию."));
        a.section(tr("Jump to cut", "Перейти к стыку"));
        int start = focus / 8 * 8;
        for (int i = start; i < Math.min(choices.size(), start + 8); i++) {
            Choice item = choices.get(i);
            int index = i;
            a.action(
                    (item.enabled ? "✓ " : "○ ")
                            + t.time(item.frame)
                            + "  ·  "
                            + kind(item.point.kind()),
                    index == focus,
                    () -> pick(index));
        }
        if (choices.size() > 8) {
            buttons.pair(
                    tr("Previous page", "Назад"),
                    false,
                    () -> pick(Math.max(0, start - 8)),
                    tr("Next page", "Далее"),
                    false,
                    () -> pick(Math.min(choices.size() - 1, start + 8)));
        }
    }

    private void setAll(boolean enable) {
        for (Choice item : choices) item.enabled = enable;
        review(false);
    }

    private void apply(boolean split) {
        if (!unchanged()) return;
        a.pause();
        int[] points = choices.stream().filter(x -> x.enabled).mapToInt(x -> x.frame).toArray();
        if (points.length == 0) return;
        int cursor = choices.get(focus).frame;
        try {
            if (split) {
                JSONObject piece = CutOps.slice(t, clip, points, cursor);
                a.selected = piece.optString("id");
                a.lane = track(piece);
            } else {
                for (Choice c : choices)
                    if (c.enabled) t.marker(c.frame, kind(c.point.kind()), TimelineUI.LILAC);
            }
            a.closePanel();
            a.changed();
            jump(cursor);
            a.strip.show(a.lane);
        } catch (IllegalArgumentException e) {
            a.fail(e);
        }
    }
}
