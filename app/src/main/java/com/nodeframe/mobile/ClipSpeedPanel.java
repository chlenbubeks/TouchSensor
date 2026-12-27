package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

/** Shared fixed-speed controls for the landscape inspector and the portrait shelf. */
final class ClipSpeedPanel {
    static final double[] FAST = {1, 2, 3, 4};
    static final double[] OTHER = {.25, .5, .75, 1.5};
    private final TimelineActivity a;
    private boolean withSound = true;

    ClipSpeedPanel(TimelineActivity activity) {
        a = activity;
    }

    static String label(double rate) {
        return rate == 0 ? tr("Curve", "Кривая") : ClipSpeed.number(rate) + "×";
    }

    private JSONObject current() {
        a.pause();
        JSONObject c = a.clip();
        if (c == null) c = a.cut.panels.current(false);
        if (c == null) return null;
        if (!ClipSpeed.supported(c)) {
            a.message(
                    tr(
                            "Select a video or audio clip without a freeze",
                            "Выбери видео или аудио без стоп-кадра"));
            return null;
        }
        return c;
    }

    void show() {
        JSONObject c = current();
        if (c != null) panel(c);
    }

    private void panel(JSONObject c) {
        if (a.clip() != c) return;
        a.panel(tr("Speed", "Скорость"));
        a.action("‹ " + tr("Clip", "Клип"), a::inspect);
        double selected = ClipSpeed.rate(c);
        TextView summary =
                a.text(
                        label(selected)
                                + "   ·   "
                                + a.project.time(len(c))
                                + "   ·   "
                                + String.format(
                                        AppLanguage.locale(),
                                        tr("%.2f s", "%.2f с"),
                                        len(c) / (double) a.project.fps),
                        13,
                        TEAL);
        summary.setTypeface(MEDIUM);
        summary.setPadding(a.dp(6), 0, 0, 0);
        a.row(summary, 24);
        row(c, selected, FAST);
        row(c, selected, OTHER);
        a.action(tr("Custom speed…", "Своя скорость…"), () -> custom(c, true));
        JSONObject paired = ClipSpeed.soundtrack(a.project, c);
        if (paired != null)
            a.action(
                    (withSound ? "✓  " : "")
                            + tr("Include audio", "Вместе со звуком")
                            + "  A"
                            + (-track(paired)),
                    withSound,
                    () -> {
                        withSound = !withSound;
                        panel(c);
                    });
        a.action(tr("Speed curve", "Скорость по кривой"), selected == 0, a.lab::speed);
        a.hint(
                tr(
                        "Keeps the source range and moves later clips on the same track. A"
                            + " multiplier replaces any speed curve.",
                        "Исходный фрагмент сохранится. Следующие клипы на этой дорожке сдвинутся."
                            + " Множитель заменит кривую скорости."));
        if (paired != null || track(c) < 0)
            a.hint(
                    tr(
                            "Audio pitch changes with speed.",
                            "Высота звука меняется вместе со скоростью."));
    }

    private void row(JSONObject clip, double selected, double[] options) {
        LinearLayout row = a.layout(true);
        for (double v : options) {
            TextView button = a.button(label(v), v == selected, () -> apply(clip, v, true));
            button.setPadding(a.dp(2), 0, a.dp(2), 0);
            button.setSelected(v == selected);
            cell(a, row, button, 44, 5);
        }
        a.row(row, 44);
    }

    void quick(double rate) {
        JSONObject c = current();
        if (c != null) apply(c, rate, false);
    }

    void custom() {
        JSONObject c = current();
        if (c != null) custom(c, false);
    }

    private void custom(JSONObject c, boolean keepOpen) {
        double rate = ClipSpeed.rate(c);
        if (rate == 0)
            rate =
                    Retime.safe(
                            value(
                                    c.optJSONObject(Retime.FIELD),
                                    "rate",
                                    1,
                                    local(c, a.frame) + c.optInt("timeOffset"),
                                    null));
        TimelineUI.input(
                a,
                tr("Custom speed · 0.05–16×", "Своя скорость · 0,05–16×"),
                ClipSpeed.number(rate),
                true,
                text -> apply(c, ClipSpeed.parseRate(text), keepOpen),
                true);
    }

    private void apply(JSONObject c, double rate, boolean keepOpen) {
        if (a.clip() != c) return;
        a.pause();
        CutLoop loop = a.cut.loopForPlayback();
        boolean loopClip = loop != null && loop.first() == start(c) && loop.end() == end(c);
        boolean linked = withSound && ClipSpeed.soundtrack(a.project, c) != null;
        try {
            int cursor = ClipSpeed.apply(a.project, c, rate, a.frame, linked);
            if (loopClip) a.cut.loop = new CutLoop(start(c), end(c));
            a.frame = cursor;
            // changed() refreshes the clock and requests the new frame. Old curve widgets may
            // still reference the replaced speed map until the inspector is rebuilt.
            a.changed();
            a.strip.follow();
            if (keepOpen) panel(c);
            else {
                if (!a.cut.active) a.inspect();
                a.message(
                        label(rate)
                                + "  ·  "
                                + a.project.time(len(c))
                                + (linked ? tr("  ·  with audio", "  ·  со звуком") : ""));
            }
        } catch (IllegalArgumentException e) {
            a.fail(e);
        }
    }
}
