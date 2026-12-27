package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Materialize selected hit positions into editable curves just once, before changing the project.
 */
final class CutStamp {
    private CutStamp() {}

    record Plan(JSONObject clip, int[] frames, boolean overlay) {}

    static Plan plan(Timeline t, JSONObject c, JSONObject music, int at, int timing, CutLoop loop) {
        if (timing < 0 || timing > 4) throw invalid();
        boolean overlay = timing == 3 || timing == 4;
        if (timing == 4 && loop == null)
            throw CutOps.issue("Set an A–B loop first", "Сначала задай цикл A–B");
        if (overlay) {
            int from = timing == 4 ? loop.first() : 0;
            int until = timing == 4 ? loop.end() : t.duration();
            if (from < 0 || until > t.duration() || from >= until) throw invalid();
            c = obj("start", from, "frames", until - from);
        } else if (!CutOps.picture(c) || t.index(c) < 0 || !active(c, at)) {
            throw CutOps.issue("Move to a picture clip", "Перейди на видеоклип или фото");
        }
        int[] frames =
                timing == 0
                        ? new int[] {at}
                        : CutOps.points(
                                t, c, CutOps.Targets.BEATS, timing == 2 ? 2 : 1, 1, false, music);
        if (frames.length == 0)
            throw CutOps.issue(
                    "No beats here. Open Beats or switch to Here.",
                    "Здесь нет битов. Открой «Биты» или выбери «Здесь».");
        return new Plan(c, frames, overlay);
    }

    static JSONObject apply(Timeline t, Plan plan, CutStyle style, CutCombo combo) {
        JSONObject c = plan.clip();
        if ((style == null) == (combo == null)
                || plan.frames().length == 0
                || (!plan.overlay() && t.index(c) < 0)) throw invalid();
        JSONArray layers =
                combo != null
                        ? combo.build(c, plan.frames(), t.fps)
                        : new JSONArray()
                                .put(
                                        CutCue.make(
                                                style,
                                                c,
                                                plan.frames(),
                                                style.frames(t.fps),
                                                CutCue.Shape.HIT));
        if (plan.overlay()) return CutCombo.overlay(t, start(c), end(c), layers);
        CutCombo.attach(c, layers);
        return c;
    }

    static String countLabel(int n) {
        return tr("Hits", "Акценты") + " · " + n;
    }
}
