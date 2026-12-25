package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;

import org.json.*;

import java.util.*;

final class SoundPanel {
    final TimelineActivity a;
    final String[] groups = {
        tr("Main", "Общая"), tr("Voice", "Голос"), tr("Music", "Музыка"), tr("Effects", "Эффекты")
    };

    SoundPanel(TimelineActivity a) {
        this.a = a;
    }

    void show() {
        a.pause();
        a.panel(tr("Audio mixer", "Аудиомикшер"));
        if (a.clip() != null) a.action("‹ " + tr("Clip", "Клип"), a::inspect);
        JSONObject root = child(a.project.data, "mixer");
        a.hint(
                tr(
                        "Route tracks to groups. Play again to hear changes in the mix.",
                        "Направь дорожки в группы. Запусти воспроизведение заново, чтобы услышать"
                            + " изменения."));
        a.section(tr("Tracks", "Дорожки"));
        // Empty tracks beyond the first page need no audio routing until a clip is placed.
        TreeSet<Integer> tracks = new TreeSet<>();
        for (int j = 1; j <= Math.min(12, a.project.audio()); j++) tracks.add(j);
        for (JSONObject clip : a.project.ordered()) if (track(clip) < 0) tracks.add(-track(clip));
        for (int track : tracks) {
            JSONObject sends = child(root, "tracks");
            int g = Math.min(3, Math.max(0, sends.optInt("" + (-track))));
            a.action(
                    "A" + track + "   →   " + groups[g],
                    () ->
                            a.choices(
                                    "A" + track,
                                    groups,
                                    i -> {
                                        put(sends, "" + (-track), i);
                                        a.changed();
                                        show();
                                    }));
        }
        a.section(tr("Groups", "Группы"));
        for (int j = 0; j < 4; j++) {
            int idx = j;
            JSONObject bus = MixBus.bus(root, j);
            a.action(
                    groups[j]
                            + "  ·  "
                            + num(f(bus, "gain", 1))
                            + "×"
                            + (bus != null && bus.optBoolean("mute") ? "   M" : "")
                            + (root.optInt("solo", -1) == j ? "   S" : ""),
                    () -> group(root, idx));
        }
        a.section(tr("Voice ducks music", "Голос приглушает музыку"));
        a.hint(
                tr(
                        "Send speech to Voice and the backing track to Music. 0 keeps the original"
                            + " music level.",
                        "Назначь речь в «Голос», фон в «Музыку». При значении 0 музыка остаётся на"
                            + " исходном уровне."));
        a.slider(
                tr("Reduction", "Приглушение"),
                0,
                1,
                f(root, "duck", 0),
                v -> put(root, "duck", clamp(v)));
        a.slider(
                tr("Voice threshold", "Порог голоса"),
                .002f,
                .5f,
                f(root, "threshold", .055f),
                v -> put(root, "threshold", clamp(v)));
        a.slider(
                tr("Attack, ms", "Атака, мс"),
                10,
                500,
                f(root, "attack", 30),
                v -> put(root, "attack", v));
        a.slider(
                tr("Release, ms", "Восстановление, мс"),
                10,
                2000,
                f(root, "release", 320),
                v -> put(root, "release", v));
    }

    void group(JSONObject root, int i) {
        a.pause();
        a.panel(groups[i]);
        a.action("‹ " + tr("Mixer", "Микшер"), this::show);
        JSONObject bus = child(root, "" + i);
        boolean muted = bus.optBoolean("mute"), solo = root.optInt("solo", -1) == i;
        a.action(
                tr("Mute", "Без звука"),
                muted,
                () -> {
                    put(bus, "mute", !muted);
                    a.changed();
                    group(root, i);
                });
        a.action(
                tr("Solo", "Соло"),
                solo,
                () -> {
                    put(root, "solo", solo ? -1 : i);
                    a.changed();
                    group(root, i);
                });
        a.slider(
                tr("Gain", "Усиление"),
                0,
                2,
                f(bus, "gain", 1),
                v -> put(bus, "gain", Math.max(0, Math.min(4, v))));
        a.slider(
                tr("Balance · L / R", "Баланс · Л / П"),
                -1,
                1,
                f(bus, "pan", 0),
                v -> put(bus, "pan", Math.max(-1, Math.min(1, v))));
    }

    void custom(JSONObject bands, String key, Runnable back) {
        a.section(tr("Project bands", "Полосы проекта"));
        JSONObject all = a.project.data.optJSONObject("frequencyBands");
        for (int i = 3; i < 7; i++) {
            int ix = i;
            JSONObject settings = all == null ? null : all.optJSONObject("" + i);
            String label = "F" + (i - 2);
            if (settings != null)
                label +=
                        "  "
                                + num(f(settings, "low", 45))
                                + "–"
                                + num(f(settings, "high", 85))
                                + " Hz";
            else label += "  " + tr("Set range", "Задать диапазон");
            JSONObject current = bands.optJSONObject(key);
            a.action(
                    label,
                    current != null && current.optInt("band") == i,
                    () -> range(ix, bands, key, back));
        }
    }

    void range(int index, JSONObject bands, String key, Runnable back) {
        a.panel(tr("Custom band", "Своя полоса") + " F" + (index - 2));
        a.action("‹ " + tr("Back", "Назад"), back);
        JSONObject all = a.project.data.optJSONObject("frequencyBands");
        JSONObject settings = all == null ? null : all.optJSONObject("" + index);
        float[] values = {
            f(settings, "low", index == 4 ? 6000 : 45),
            f(settings, "high", index == 4 ? 10000 : 85),
            f(settings, "attack", 15),
            f(settings, "release", 140)
        };
        a.hint(
                tr(
                        "This frequency range is shared across this project. Each binding keeps its"
                            + " own gain.",
                        "Полоса общая для проекта. Усиление можно задать отдельно для каждой"
                            + " привязки."));
        String[] labels = {
            tr("From, Hz", "От, Гц"),
            tr("To, Hz", "До, Гц"),
            tr("Attack, ms", "Атака, мс"),
            tr("Release, ms", "Затухание, мс")
        };
        for (int i = 0; i < 4; i++) {
            int j = i;
            a.slider(
                    labels[i],
                    i < 2 ? 10 : 0,
                    i < 2 ? 20000 : i == 2 ? 3000 : 5000,
                    values[i],
                    v -> values[j] = v);
        }
        a.action(
                tr("Apply and bind", "Применить и привязать"),
                true,
                () -> {
                    if (!(values[0] >= 10
                            && values[0] < values[1]
                            && values[1] <= 20000
                            && values[2] >= 0
                            && values[2] <= 3000
                            && values[3] >= 0
                            && values[3] <= 5000)) {
                        a.message(
                                tr(
                                        "Use 10–20,000 Hz, low < high. Check attack and release.",
                                        "Частоты от 10 до 20 000 Гц, нижняя меньше верхней. Проверь"
                                            + " атаку и затухание."));
                        return;
                    }
                    put(
                            child(a.project.data, "frequencyBands"),
                            "" + index,
                            obj(
                                    "low", values[0], "high", values[1], "attack", values[2],
                                    "release", values[3]));
                    put(
                            bands,
                            key,
                            obj("band", index, "gain", f(bands.optJSONObject(key), "gain", 1)));
                    a.changed();
                    back.run();
                });
    }
}
