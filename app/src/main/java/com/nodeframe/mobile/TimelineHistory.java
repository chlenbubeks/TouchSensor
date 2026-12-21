package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import org.json.*;

import java.io.*;
import java.util.*;

final class TimelineHistory {
    private TimelineHistory() {}

    record Entry(String label, String detail, File file, boolean valid) {}

    static void show(TimelineActivity a) {
        Sheet d = new Sheet(a, tr("History", "История"), false);
        d.add(a.text(tr("Loading versions…", "Загружаю версии…"), 12, MUTED), 36);
        d.show();
        List<File> files = a.store.history(a.projectId);
        java.util.concurrent.atomic.AtomicBoolean stopped =
                new java.util.concurrent.atomic.AtomicBoolean();
        d.setOnDismissListener(v -> stopped.set(true));
        a.io.execute(
                () -> {
                    List<Entry> rows = new ArrayList<>();
                    Timeline older = null;
                    java.text.DateFormat date =
                            new java.text.SimpleDateFormat(
                                    "dd MMM  ·  HH:mm:ss", AppLanguage.locale());
                    for (int i = files.size() - 1; i >= 0; i--) {
                        if (a.destroyed || stopped.get()) return;
                        File file = files.get(i);
                        String stamp = date.format(new Date(file.lastModified()));
                        try {
                            Timeline t = new Timeline(TimelineStore.read(file));
                            rows.add(
                                    new Entry(
                                            i == 0
                                                    ? tr("Current edit", "Текущая версия")
                                                    : older == null
                                                            ? tr(
                                                                    "Saved project",
                                                                    "Сохранённый проект")
                                                            : label(older, t),
                                            stamp + "   /   " + t.time(t.duration()),
                                            file,
                                            true));
                            older = t;
                        } catch (Exception ex) {
                            rows.add(
                                    new Entry(tr("Unavailable", "Недоступна"), stamp, file, false));
                        }
                    }
                    Collections.reverse(rows);
                    a.main.post(
                            () -> {
                                if (a.destroyed || !d.isShowing()) return;
                                d.list.removeAllViews();
                                for (int i = 0; i < rows.size(); i++) {
                                    Entry item = rows.get(i);
                                    boolean current = i == 0 && item.valid;
                                    LinearLayout row = a.layout(true);
                                    row.setBackground(ripple(a, current ? TINT : SURFACE, 13));
                                    row.setPadding(a.dp(9), 0, a.dp(9), 0);
                                    TextView n = a.text("", 11, MUTED);
                                    glyph(n, current ? CHECK : HISTORY, current ? MINT : MUTED, 18);
                                    row.addView(n, a.dp(30), -1);
                                    LinearLayout labels = a.layout(false);
                                    labels.setGravity(Gravity.CENTER_VERTICAL);
                                    a.weight(row, labels);
                                    TextView title = a.text(item.label, 13, current ? MINT : WHITE);
                                    title.setSingleLine();
                                    title.setEllipsize(TextUtils.TruncateAt.END);
                                    title.setTypeface(MEDIUM);
                                    labels.addView(title);
                                    TextView desc = a.text(item.detail, 11, MUTED);
                                    desc.setIncludeFontPadding(false);
                                    labels.addView(desc);
                                    if (!item.valid) row.setAlpha(.6f);
                                    else if (!current)
                                        row.setOnClickListener(
                                                v -> {
                                                    Sheet confirm =
                                                            new Sheet(
                                                                    a,
                                                                    tr(
                                                                            "Restore version?",
                                                                            "Вернуть версию?"),
                                                                    true);
                                                    confirm.add(
                                                            a.text(
                                                                    item.label + "\n" + item.detail,
                                                                    13,
                                                                    MUTED),
                                                            50);
                                                    confirm.add(
                                                            a.button(
                                                                    tr("Restore", "Восстановить"),
                                                                    true,
                                                                    () -> {
                                                                        confirm.dismiss();
                                                                        d.dismiss();
                                                                        try {
                                                                            Timeline restored =
                                                                                    new Timeline(
                                                                                            TimelineStore
                                                                                                    .read(
                                                                                                            item.file));
                                                                            a.project = restored;
                                                                            a.deselect();
                                                                            a.lane = 0;
                                                                            a.changed();
                                                                            a.loadAudio();
                                                                            a.strip.follow();
                                                                        } catch (IOException
                                                                                | RuntimeException
                                                                                        e) {
                                                                            a.fail(e);
                                                                        }
                                                                    }),
                                                            43);
                                                    confirm.show();
                                                });
                                    d.add(row, 55);
                                }
                                arrive(d.list, 0, a.dp(7));
                            });
                });
    }

    private static boolean diff(JSONObject a, JSONObject b, String key) {
        return !a.optString(key).equals(b.optString(key));
    }

    static String label(Timeline from, Timeline to) {
        if (to.clips.length() != from.clips.length())
            return to.clips.length() > from.clips.length()
                    ? tr("Clips added", "Добавлены клипы")
                    : tr("Clip removed", "Клип удалён");
        if (diff(from.data, to.data, "markers")) return tr("Markers", "Маркеры");
        for (int i = 0; i < to.clips.length(); i++) {
            JSONObject b = to.clips.optJSONObject(i), a = from.byId(b.optString("id"));
            if (a == null) continue;
            String name = "  ·  " + b.optString("name");
            if (diff(a, b, "matteTrack") || diff(a, b, "blend") || diff(a, b, "matteMode"))
                return tr("Compositing", "Наложение") + name;
            if (diff(a, b, "art")) return tr("Graphics", "Графика") + name;
            if (diff(a, b, "path")) return tr("Motion path", "Траектория") + name;
            if (diff(a, b, "loop") || diff(a, b, "trail")) return tr("Motion", "Анимация") + name;
            if (diff(a, b, "fx")) return tr("Effects", "Эффекты") + name;
            if (diff(a, b, "nodes")) return tr("Clip graph", "Граф клипа") + name;
            if (diff(a, b, "transition")) return tr("Transition", "Переход") + name;
            if (diff(a, b, "colorGrade")) return tr("Color", "Цвет") + name;
            if (diff(a, b, "masks")) return tr("Mask", "Маска") + name;
            if (diff(a, b, "frames")) return tr("Trim", "Обрезка") + name;
            if (diff(a, b, "start") || diff(a, b, "track")) return tr("Move", "Перемещение") + name;
            if (diff(a, b, "curves") || diff(a, b, "enter") || diff(a, b, "exit"))
                return tr("Motion", "Анимация") + name;
            if (!a.toString().equals(b.toString())) return tr("Edit", "Правка") + name;
        }
        return tr("Project settings", "Настройки проекта");
    }
}
