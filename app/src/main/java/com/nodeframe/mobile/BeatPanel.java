package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.*;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;
import java.util.function.Consumer;

/** Shared Timeline and Cut Edit sheets. All changes stay local until Apply. */
abstract class BeatPanel extends TimelineUI.Sheet {
    final JSONObject clip;
    final Timeline project;
    final String snapshot;
    private volatile boolean closed;
    final TextView status;
    final ProgressBar progress;
    final Rail rail;
    TimelineAudio.Sound sound;

    static String label(BeatAnalysis.Mode mode) {
        return switch (mode) {
            case PULSE -> tr("Pulse", "Ритм");
            case ACCENTS -> tr("Accents", "Акценты");
            case QUICK -> tr("Quick", "Быстро");
        };
    }

    BeatPanel(TimelineActivity a, JSONObject clip, String title) {
        super(a, title, true);
        this.clip = clip;
        this.project = a.project;
        snapshot = clip.toString();
        setCanceledOnTouchOutside(false);
        TextView file =
                a.text("A" + (-track(clip)) + "   ·   " + clip.optString("name"), 12, MUTED);
        file.setSingleLine(true);
        file.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        file.setGravity(Gravity.CENTER);
        add(file, 21);
        status = a.text(tr("Preparing audio…", "Подготовка звука…"), 13, WHITE);
        status.setGravity(Gravity.CENTER);
        status.setMaxLines(2);
        status.setTypeface(MEDIUM);
        add(status, 34);
        progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        progress.setIndeterminate(true);
        add(progress, 12);
        rail = new Rail();
        rail.setVisibility(View.GONE);
        add(rail, 46);
    }

    boolean cancelled() {
        return closed || a.destroyed;
    }

    boolean valid() {
        if (cancelled() || !isShowing() || a.isFinishing()) return false;
        if (a.project == project && project.index(clip) >= 0 && clip.toString().equals(snapshot))
            return true;
        dismiss();
        a.message(tr("Clip changed. Try again.", "Клип изменился. Повтори ещё раз."));
        return false;
    }

    @Override
    protected void onStop() {
        closed = true;
        if (a.beatPanel == this) a.beatPanel = null;
        super.onStop();
    }

    abstract void ready(JSONObject copy) throws Exception;

    void open() {
        if (a.beatPanel != null || a.destroyed || a.isFinishing()) return;
        a.closePanel();
        a.beatPanel = this;
        show();
        a.io.execute(
                () -> {
                    try {
                        if (cancelled()) return;
                        JSONObject copy = parse(snapshot);
                        a.sound.load(copy, this::cancelled);
                        if (cancelled()) return;
                        sound = a.sound.get(copy);
                        ready(copy);
                    } catch (Exception e) {
                        a.main.post(
                                () -> {
                                    if (!valid()) return;
                                    dismiss();
                                    a.fail(e);
                                });
                    }
                });
    }

    final LinearLayout actions() {
        LinearLayout buttons = a.layout(true);
        add(buttons, 44);
        return buttons;
    }

    TextView button(LinearLayout row, String title, boolean primary, Runnable action) {
        TextView v = a.button(title, primary, action);
        v.setPadding(a.dp(3), 0, a.dp(3), 0);
        v.setTextSize(12);
        cell(a, row, v, 44, 5);
        return v;
    }

    /** The overview always represents this clip, even when the editor is zoomed in. */
    final class Rail extends View {
        final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final WavePeaks peaks = new WavePeaks();
        List<Integer> found;
        BeatTake take;
        int at = -1;

        Rail() {
            super(BeatPanel.this.a);
            setBackground(a.rounded(0xff10141c, 9));
        }

        @Override
        protected void onDraw(Canvas c) {
            if (sound == null) return;
            float d = getResources().getDisplayMetrics().density;
            float w = getWidth() - 10 * d, h = getHeight(), unit = w / len(clip);
            int origin = start(clip);
            if (w <= 0) return;
            peaks.bind(sound, clip, project.fps, a.revision, true);
            pen.setStrokeWidth(1.5f * d);
            for (float x = 0; x < w; x += 2.5f * d) {
                int f = origin + Math.min(len(clip) - 1, (int) (x / unit));
                float size = (float) Math.sqrt(peaks.at(f)) * .37f * h + 1;
                pen.setColor(f <= at ? 0xff8c82c7 : 0xff505979);
                c.drawLine(x + 5 * d, h * .5f - size, x + 5 * d, h * .5f + size, pen);
            }
            int n = take != null ? take.size() : found != null ? found.size() : 0;
            pen.setColor(take == null ? MINT : ORANGE);
            for (int j = 0; j < n; j++) {
                float x = 5 * d + unit * ((take != null ? take.get(j) : found.get(j)) - origin);
                c.drawLine(x, 4 * d, x, h - 4 * d, pen);
            }
            if (at >= 0) {
                float x = 5 * d + unit * (at - origin);
                pen.setColor(WHITE);
                c.drawLine(x, 0, x, h, pen);
            }
        }
    }

    static void scan(
            TimelineActivity host,
            JSONObject music,
            CutBeats.Band band,
            int strength,
            int gap,
            BeatAnalysis.Mode mode,
            Consumer<List<Integer>> install) {
        if(RenderTrace.recording())RenderTrace.event("beats.scan "+mode.name());
        new BeatPanel(host, music, tr("Auto beats", "Автобиты") + "  ·  " + label(mode)) {
            final TextView cancel = a.button(tr("Cancel", "Отмена"), false, this::dismiss);

            {
                add(cancel, 42);
            }

            @Override
            void ready(JSONObject copy) throws Exception {
                BeatAnalysis.Result result =
                        BeatAnalysis.analyze(
                                sound,
                                copy,
                                project.fps,
                                band,
                                strength,
                                gap,
                                mode,
                                this::cancelled,
                                p ->
                                        a.main.post(
                                                () -> {
                                                    if (cancelled()) return;
                                                    progress.setIndeterminate(false);
                                                    progress.setProgress(p);
                                                    status.setText(
                                                            String.format(
                                                                    AppLanguage.locale(),
                                                                    "%s   ·   %d%%",
                                                                    band.label(),
                                                                    p));
                                                }));
                a.main.post(
                        () -> {
                            if (!valid()) return;
                            cancel.setVisibility(View.GONE);
                            progress.setVisibility(View.GONE);
                            int n = result.frames().size();
                            String bpm =
                                    result.bpm() > 0
                                            ? "   ·   ≈"
                                                    + result.bpm()
                                                    + tr(" BPM (source)", " BPM исходника")
                                            : mode == BeatAnalysis.Mode.PULSE
                                                    ? tr(
                                                            "   ·   Free rhythm",
                                                            "   ·   Свободный ритм")
                                                    : "";
                            String summary =
                                    n == 0
                                            ? tr(
                                                    "No beats. Try higher sensitivity.",
                                                    "Нет битов. Повысь чувствительность.")
                                            : tr("Found", "Найдено") + "  " + n + bpm;
                            status.setText(summary);
                            rail.found = result.frames();
                            rail.setVisibility(View.VISIBLE);
                            TextView info =
                                    a.text(
                                            tr(
                                                    "Only automatic markers on this clip will be"
                                                        + " replaced.",
                                                    "Заменятся только автоматические биты этого"
                                                        + " клипа."),
                                            12,
                                            MUTED);
                            info.setGravity(Gravity.CENTER);
                            add(info, -1);
                            LinearLayout row = actions();
                            button(
                                    row,
                                    tr("Adjust", "Настроить"),
                                    false,
                                    () -> {
                                        if (!valid()) return;
                                        dismiss();
                                        a.cut.panels.detection(clip);
                                    });
                            button(
                                    row,
                                    n == 0 ? tr("Close", "Закрыть") : tr("Apply", "Применить"),
                                    n > 0,
                                    () -> {
                                        if (!valid()) return;
                                        dismiss();
                                        if (n > 0) install.accept(result.frames());
                                    });
                        });
            }
        }.open();
    }

    static void record(TimelineActivity a, JSONObject clip, Runnable applied) {
        new Pad(a, clip, applied).open();
    }

    private static final class Pad extends BeatPanel {
        final Runnable applied;
        final BeatTake take;
        final TextView pad, back, stop;
        final LinearLayout live;
        final boolean motion;
        final BeatClock audioClock = new BeatClock();
        final boolean small;
        private volatile boolean finished;
        private boolean playing;
        private long startMs;
        private final Runnable tick = this::advance;

        Pad(TimelineActivity host, JSONObject clip, Runnable applied) {
            super(host, clip, tr("Tap to the music", "Запись битов"));
            this.applied = applied;
            take = new BeatTake(clip, a.frame, project.fps);
            motion = motion(a);
            small = a.getResources().getConfiguration().screenHeightDp < 380;
            rail.take = take;
            rail.at = take.first;
            pad = new TapKey(host);
            pad.setText("3");
            pad.setTextSize(34);
            pad.setTextColor(ORANGE);
            pad.setIncludeFontPadding(false);
            pad.setSoundEffectsEnabled(false);
            pad.setGravity(Gravity.CENTER);
            pad.setBackground(ripple(a, 0xff452e25, 17));
            pad.setTypeface(MEDIUM);
            pad.setContentDescription(tr("Mark a beat", "Поставить бит"));
            pad.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            pad.setEnabled(false);
            pad.setFocusable(true);
            add(pad, small ? 68 : 125);
            pad.setVisibility(View.GONE);
            live = actions();
            back = button(live, tr("Undo tap", "Убрать бит"), false, this::undo);
            back.setEnabled(false);
            back.setAlpha(.5f);
            stop =
                    button(
                            live,
                            tr("Cancel", "Отмена"),
                            false,
                            () -> {
                                if (playing) review();
                                else dismiss();
                            });
        }

        /** Fire on contact. Accessibility and keyboard clicks use the same path. */
        private final class TapKey extends TextView {
            private long contact = -1;

            TapKey(android.content.Context context) {
                super(context);
                setOnClickListener(v -> tap(contact < 0 ? SystemClock.uptimeMillis() : contact));
            }

            @Override
            public boolean performClick() {
                return super.performClick();
            }

            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (!isEnabled()) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> {
                        getParent().requestDisallowInterceptTouchEvent(true);
                        setPressed(true);
                        contact = event.getEventTime();
                        performClick();
                        contact = -1;
                    }
                    case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> setPressed(false);
                }
                return true;
            }
        }

        @Override
        void ready(JSONObject copy) {
            // Solo the selected source, preserving its original trim, speed map and direction.
            Timeline solo = new Timeline("Tap", 360, 640, project.fps);
            put(copy, "track", -1);
            put(copy, "gain", f(copy, "gain", 1) > 0 ? Math.min(1, f(copy, "gain", 1)) : 1);
            solo.clips.put(copy);
            a.main.post(
                    () -> {
                        if (!valid()) return;
                        progress.setVisibility(View.GONE);
                        if (!small) rail.setVisibility(View.VISIBLE);
                        pad.setVisibility(View.VISIBLE);
                        status.setText(
                                String.format(
                                        AppLanguage.locale(),
                                        tr("Solo from %s", "Соло с %s"),
                                        project.time(take.first)));
                        startMs = SystemClock.uptimeMillis() + 3000;
                        count(solo);
                    });
        }

        private void count(Timeline solo) {
            if (finished || cancelled()) return;
            long remain = startMs - SystemClock.uptimeMillis();
            if (remain > 0) {
                int number = (int) ((remain + 999) / 1000);
                pad.setText(String.valueOf(number));
                pad.setContentDescription(String.valueOf(number));
                if (motion) pad.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                a.main.postDelayed(() -> count(solo), remain - (number - 1) * 1000L);
                return;
            }
            if (!valid()) return;
            playing = true;
            pad.setText(tr("TAP", "БИТ"));
            pad.setContentDescription(tr("Mark a beat", "Поставить бит"));
            pad.setEnabled(true);
            stop.setText(tr("Stop", "Стоп"));
            stop.setBackground(ripple(a, TINT, 10));
            stop.setTextColor(MINT);
            new Thread(
                            () -> {
                                boolean ended =
                                        a.sound.play(
                                                solo,
                                                take.first,
                                                null,
                                                () -> finished || cancelled(),
                                                audioClock);
                                a.main.post(
                                        () -> {
                                            if (finished || cancelled()) return;
                                            if (ended) review();
                                            else {
                                                dismiss();
                                                a.message(
                                                        tr(
                                                                "Audio playback failed",
                                                                "Не удалось воспроизвести звук"));
                                            }
                                        });
                            },
                            "Beat-playback")
                    .start();
            advance();
        }

        private int position(long eventTime) {
            return Math.min(
                    take.limit - 1, audioClock.read(take.first, take.fps, eventTime, rail.at));
        }

        private void advance() {
            if (finished || cancelled()) return;
            rail.at = position(SystemClock.uptimeMillis());
            update();
            a.main.postDelayed(tick, 40);
        }

        private void update() {
            rail.invalidate();
            back.setEnabled(take.size() > 0);
            back.setAlpha(take.size() > 0 ? 1 : .5f);
            String info =
                    finished
                            ? tr("Offset ", "Сдвиг ")
                                    + (take.shift() >= 0 ? "+" : "")
                                    + take.shift()
                                    + tr(" frames", " кадр.")
                            : project.time(rail.at);
            status.setText(
                    String.format(
                            AppLanguage.locale(),
                            tr("Beats %d    ·    %s", "Битов %d    ·    %s"),
                            take.size(),
                            info));
        }

        private void tap(long eventTime) {
            RenderTrace.event("beats.tap");
            if (!playing || finished || cancelled() || !take.tap(position(eventTime))) return;
            a.cut.deck.pulse(pad);
            if (motion) pad.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            update();
        }

        private void undo() {
            if (take.back()) update();
        }

        private void shift(int delta) {
            if (take.offset(delta, start(clip))) update();
            else a.message(tr("Clip boundary", "Граница клипа"));
        }

        private void end() {
            finished = true;
            playing = false;
            a.main.removeCallbacks(tick);
        }

        private void review() {
            if (finished || !valid()) return;
            end();
            caption.setText(tr("Review beats", "Проверка битов"));
            pad.setVisibility(View.GONE);
            live.setVisibility(View.GONE);
            rail.at = -1;
            rail.setVisibility(View.VISIBLE);
            update();
            if (take.size() > 0) {
                LinearLayout offset = actions();
                button(offset, tr("−1 frame", "−1 кадр"), false, () -> shift(-1));
                button(offset, tr("+1 frame", "+1 кадр"), false, () -> shift(1));
            }
            LinearLayout footer = actions();
            button(
                    footer,
                    tr("Retry", "Заново"),
                    false,
                    () -> {
                        if (!valid()) return;
                        dismiss();
                        record(a, clip, applied);
                    });
            button(
                    footer,
                    take.size() == 0 ? tr("Close", "Закрыть") : tr("Apply", "Применить"),
                    take.size() > 0,
                    () -> {
                        if (!valid()) return;
                        dismiss();
                        if (take.size() == 0) return;
                        int added = take.commit(project, clip);
                        if (added > 0) {
                            applied.run();
                            a.changed();
                            a.seek(take.get(0));
                            a.strip.follow();
                        }
                        a.message(tr("Saved beats", "Сохранено битов") + " · " + added);
                    });
        }

        @Override
        protected void onStop() {
            end();
            super.onStop();
        }
    }
}
