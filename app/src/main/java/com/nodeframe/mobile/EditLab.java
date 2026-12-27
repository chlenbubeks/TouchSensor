package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;

import android.widget.*;

import org.json.*;

import java.util.*;

final class EditLab {
    final TimelineActivity a;
    JSONObject activeFx;

    EditLab(TimelineActivity a) {
        this.a = a;
    }

    void sync() {
        LinkedEffects.sync(a.project, a.clip(), activeFx);
    }

    void links(JSONObject fx, Runnable back) {
        JSONObject src = a.clip();
        if (src == null) return;
        a.panel(tr("Linked effects", "Связанные эффекты"));
        a.action("‹ " + tr("Back", "Назад"), back);
        a.hint(
                tr(
                        "Graph and base parameters are shared. Strength, keys, sound and bypass"
                                + " stay local. Tap a clip to add a linked copy.",
                        "Общие граф и базовые параметры. Сила, ключи, звук и отключение остаются у"
                                + " каждого клипа. Коснись клипа для связанной копии."));
        if (fx.has("linkId"))
            a.action(
                    tr("Make this copy independent", "Отвязать эту копию"),
                    () -> {
                        LinkedEffects.unlink(fx);
                        a.changed();
                        back.run();
                    });
        int eligible = 0;
        for (JSONObject c : a.project.ordered()) {
            if (track(c) < 0 || c == src) continue;
            eligible++;
            JSONObject existing = LinkedEffects.find(c, fx.optString("linkId"));
            String label =
                    "V"
                            + (track(c) + 1)
                            + " · "
                            + a.project.time(start(c))
                            + "   "
                            + c.optString("name");
            a.action(
                    (existing == null ? "＋ " : "✓ ") + label,
                    existing != null,
                    () -> {
                        if (existing == null) LinkedEffects.attach(src, fx, c);
                        else LinkedEffects.unlink(existing);
                        a.changed();
                        links(fx, back);
                    });
        }
        if (eligible == 0)
            a.hint(
                    tr(
                            "Add another picture clip first.",
                            "Сначала добавь второй клип с изображением."));
    }

    void tempo() {
        a.pause();
        a.panel(tr("Beat grid", "Сетка тактов"));
        a.action("‹ " + tr("Markers", "Маркеры"), a::markers);
        BeatGrid grid = new BeatGrid(a.project);
        Map.Entry<Integer, Double> active = grid.tempos.floorEntry(a.frame);
        double[] bpm = {active == null ? 120 : active.getValue()};
        BeatGrid.Tap tap = new BeatGrid.Tap();
        a.hint(
                tr(
                        "Tap at least twice, then set the downbeat at the playhead. Each change"
                                + " starts a new 4/4 section.",
                        "Настучи темп и задай первую долю в позиции курсора. Каждая смена темпа"
                                + " начинает новый участок 4/4."));
        TextView display = a.text("", 16, MINT);
        a.row(display, 32);
        Runnable refresh =
                () ->
                        display.setText(
                                String.format(
                                        Locale.ROOT,
                                        "%s BPM  ·  %s",
                                        num((float) bpm[0]),
                                        a.project.time(a.frame)));
        refresh.run();
        a.playheadUpdates.add(refresh);
        a.action(
                tr("Tap tempo", "Настучать темп"),
                true,
                () -> {
                    double n = tap.pulse(android.os.SystemClock.uptimeMillis());
                    if (n > 0) {
                        bpm[0] = n;
                        refresh.run();
                    } else display.setText(tr("Tap again", "Ещё раз"));
                });
        a.action(
                tr("Enter BPM", "Ввести BPM"),
                () ->
                        a.input(
                                "BPM · 20–400",
                                num((float) bpm[0]),
                                true,
                                s -> {
                                    double next = Double.parseDouble(s.replace(',', '.'));
                                    if (!(next >= 20 && next <= 400)) throw invalid();
                                    bpm[0] = next;
                                    refresh.run();
                                }));
        a.action(
                tr("Set downbeat here", "Первая доля здесь"),
                true,
                () -> {
                    BeatGrid.set(a.project, a.frame, bpm[0]);
                    a.changed();
                    tempo();
                });
        if (grid.tempos.isEmpty()) return;
        a.action(
                grid.sub == 2
                        ? tr("Eighth notes · 1/8", "Восьмые · 1/8")
                        : tr("Quarter notes · 1/4", "Четверти · 1/4"),
                () -> {
                    put(child(a.project.data, "beatGrid"), "sub", grid.sub == 1 ? 2 : 1);
                    a.changed();
                    tempo();
                });
        a.action(
                tr("Snap keys to beats", "Привязка ключей к долям")
                        + "  "
                        + (grid.snap ? "✓" : "○"),
                grid.snap,
                () -> {
                    put(child(a.project.data, "beatGrid"), "snap", !grid.snap);
                    a.changed();
                    tempo();
                });
        a.action(
                tr("Nearest beat", "К ближайшей доле"),
                () -> {
                    a.seek(grid.nearest(a.frame));
                    a.strip.follow();
                });
        a.section(tr("Tempo changes", "Смена темпа"));
        for (Map.Entry<Integer, Double> p : grid.tempos.entrySet()) {
            a.action(
                    a.project.time(p.getKey()) + "  ·  " + num(p.getValue().floatValue()) + " BPM",
                    () -> {
                        a.choices(
                                "BPM",
                                new String[] {
                                    tr("Go to beat", "Перейти"),
                                    tr("Change tempo", "Изменить темп"),
                                    tr("Remove change", "Удалить точку")
                                },
                                i -> {
                                    if (i == 0) {
                                        a.seek(p.getKey());
                                        a.strip.follow();
                                        tempo();
                                    } else if (i == 1)
                                        a.input(
                                                "BPM",
                                                num(p.getValue().floatValue()),
                                                true,
                                                s -> {
                                                    BeatGrid.set(
                                                            a.project,
                                                            p.getKey(),
                                                            Double.parseDouble(
                                                                    s.replace(',', '.')));
                                                    a.changed();
                                                    tempo();
                                                });
                                    else {
                                        JSONArray arr =
                                                child(a.project.data, "beatGrid")
                                                        .optJSONArray("tempo");
                                        for (int k = arr.length() - 1; k >= 0; k--)
                                            if (arr.optJSONObject(k).optInt("frame") == p.getKey())
                                                arr.remove(k);
                                        if (arr.length() == 0) a.project.data.remove("beatGrid");
                                        a.changed();
                                        tempo();
                                    }
                                });
                    });
        }
    }

    void speed() {
        JSONObject c = a.clip();
        if (c == null) return;
        a.pause();
        String title = tr("Speed curve", "Скорость по кривой");
        a.panel(title);
        a.action("‹ " + tr("Clip", "Клип"), a::inspect);
        a.action(tr("Fixed speed", "Постоянная скорость"), a.clipSpeed::show);
        JSONObject map = c.optJSONObject(Retime.FIELD);
        a.hint(
                tr(
                        "Rates are multipliers. Slower sections use fewer source frames. Fit length"
                                + " to reach the end. Audio speed also changes pitch.",
                        "Скорость в долях исходной. Замедление расходует меньше кадров. Подгони"
                                + " длину до конца файла. У звука изменяется и высота тона."));
        if (map == null) {
            a.action(
                    tr("Create speed curve", "Создать кривую"),
                    true,
                    () -> {
                        Retime.create(c);
                        a.changed();
                        speed();
                    });
            return;
        }
        sourceReadout(c);
        a.action(
                tr("Edit curve", "Править кривую"),
                true,
                () -> a.tools.curve(map, "rate", title, .05f, 4, 1, this::speed));
        a.action(
                tr("Align source frame here", "Совместить с кадром исходника"),
                () -> {
                    int to =
                            start(c)
                                    + BeatGrid.snapKey(
                                            a.project,
                                            c,
                                            c.optInt("timeOffset") + local(c, a.frame))
                                    - c.optInt("timeOffset");
                    a.input(
                            tr("Source frame at ", "Кадр исходника в ") + a.project.time(to),
                            Integer.toString(source(c, to)),
                            true,
                            s -> {
                                Retime.align(c, to, Integer.parseInt(s.trim()));
                                a.seek(to);
                                a.strip.follow();
                                a.changed();
                                speed();
                            });
                });
        a.action(
                tr("Add speed key here", "Скорость в позиции курсора"),
                () -> {
                    int when =
                            BeatGrid.snapKey(
                                    a.project, c, c.optInt("timeOffset") + local(c, a.frame));
                    a.input(
                            "× 0.05 … 16",
                            num(value(map, "rate", 1, when, null)),
                            true,
                            s -> {
                                float rate = Float.parseFloat(s.replace(',', '.'));
                                if (rate != Retime.safe(rate)) throw invalid();
                                writeValue(map, "rate", when, rate, true);
                                a.changed();
                                speed();
                            });
                });
        a.action(
                tr("Replace with preset", "Заменить пресетом"),
                () -> {
                    float[][] presets = {
                        {.5f, .5f},
                        {1, 1},
                        {2, 2},
                        {1, .25f, 1},
                        {.25f, 2, .25f},
                        {.25f, 2},
                        {2, .25f}
                    };
                    a.choices(
                            title,
                            new String[] {
                                "0.5×",
                                "1×",
                                "2×",
                                "1 → 0.25 → 1",
                                "0.25 → 2 → 0.25",
                                "0.25 → 2",
                                "2 → 0.25"
                            },
                            i -> {
                                setPreset(c, presets[i]);
                                a.changed();
                                speed();
                            });
                });
        int size = Retime.of(c).duration(c);
        a.action(
                tr("Fit to media end", "Подогнать до конца файла") + "  ·  " + size,
                () -> {
                    try {
                        a.project.resizeRight(c, size);
                        a.changed();
                        speed();
                    } catch (RuntimeException e) {
                        a.message(tr("Make room on this track", "Освободи место на дорожке"));
                    }
                });
        if ("video".equals(c.optString("kind"))) {
            for (JSONObject audio : a.project.ordered()) {
                if (track(audio) >= 0
                        || !audio.optString("uri").equals(c.optString("uri"))
                        || start(audio) != start(c)) continue;
                a.action(
                        tr("Apply to audio", "Применить к звуку") + " A" + (-track(audio)),
                        () -> {
                            if (a.project.free(audio, track(audio), start(c), len(c)) != start(c)) {
                                a.message(tr("Track occupied", "Дорожка занята"));
                                return;
                            }
                            for (String k : new String[] {"frames", "timeOffset", "reverse", "in"})
                                put(audio, k, c.opt(k));
                            put(audio, Retime.FIELD, parse(map.toString()));
                            a.changed();
                            speed();
                        });
            }
        }
        a.action(
                tr("Reset to 1×", "Вернуть 1×"),
                () -> {
                    if (map.has(ClipSpeed.SPAN)) {
                        a.clipSpeed.quick(1);
                        if (a.cut.active) a.closePanel();
                    } else {
                        Retime.reset(c);
                        a.changed();
                        speed();
                    }
                });
    }

    static void setPreset(JSONObject c, float[] speeds) {
        JSONObject m = Retime.create(c);
        int offset = c.optInt("timeOffset");
        put(m, "base", Retime.of(c).boundary(c, 0));
        put(m, "origin", offset);
        JSONArray keys = new JSONArray();
        put(child(m, "curves"), "rate", keys);
        for (int j = 0; j < speeds.length; j++)
            key(
                    keys,
                    obj(
                            "frame",
                            offset + Math.round(j * (len(c) - 1f) / Math.max(1, speeds.length - 1)),
                            "value",
                            speeds[j],
                            "shape",
                            "Smooth"));
        Retime.dirty(c);
    }

    void sourceReadout(JSONObject clip) {
        TextView label = a.text("", 12, MINT);
        a.row(label, -1);
        Runnable draw =
                () -> {
                    int off = local(clip, a.frame);
                    JSONObject map = clip.optJSONObject(Retime.FIELD);
                    float speed =
                            map == null
                                    ? 1
                                    : value(map, "rate", 1, off + clip.optInt("timeOffset"), null);
                    label.setText(
                            String.format(
                                    AppLanguage.locale(),
                                    tr(
                                            "%s×  ·  Edit %d  →  Source %d",
                                            "%s×  ·  Монтаж %d  →  Исходник %d"),
                                    num(Retime.safe(speed)),
                                    off,
                                    source(clip, a.frame)));
                };
        draw.run();
        a.playheadUpdates.add(draw);
    }
}
