package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Locale;

/** The viewer's resolution and the pre-render controls share a compact, scrollable sheet. */
final class PreviewSheet extends TimelineUI.Sheet {
    private final TimelinePreview preview;
    private final TextView detail, info, auto, go;
    private final ProgressBar bar;
    private final TextView[] quality = new TextView[PreviewProfile.DIVISORS.length];
    private final TextView[] limits = new TextView[PreviewProfile.LIMITS.length];

    PreviewSheet(TimelineActivity host, TimelinePreview preview) {
        super(host, tr("Preview", "Предпросмотр"), true);
        this.preview = preview;
        detail = label(12, MINT);
        add(detail, 24);
        LinearLayout row = null;
        for (int i = 0; i < quality.length; i++) {
            int d = PreviewProfile.DIVISORS[i];
            PreviewProfile size = preview.size(d);
            if (i % 3 == 0) { row = a.layout(true); add(row, 47); }
            String title = TimelinePreview.name(d) + "\n" + size.width() + "×" + size.height();
            TextView b = chip(title, () -> {
                if (preview.choice != d) preview.configure(d, preview.diskMB);
            });
            b.setSingleLine(false);
            b.setMaxLines(2);
            quality[i] = b;
            cell(a, row, b, 47, 5);
        }
        bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(MINT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
        add(bar, 9);
        info = label(12, WHITE);
        info.setMaxLines(3);
        add(info, 52);
        auto = chip("", () -> preview.setAutomatic(!preview.automatic));
        add(auto, 37);
        row = a.layout(true);
        add(row, 37);
        for (int i = 0; i < limits.length; i++) {
            int mb = PreviewProfile.LIMITS[i];
            String title = mb >= 1024 ? (mb / 1024) + tr(" GB", " ГБ") : mb + tr(" MB", " МБ");
            TextView b = chip(title, () -> {
                if (preview.diskMB != mb) preview.configure(preview.choice, mb);
            });
            b.setContentDescription(tr("Cache limit", "Лимит кэша") + " · " + title);
            limits[i] = b;
            cell(a, row, b, 37, 4);
        }
        row = a.layout(true);
        add(row, 43);
        TextView clear = chip(tr("Clear", "Очистить"), preview::clear);
        row.addView(clear, a.dp(82), a.dp(43));
        go = chip(tr("Cache & play", "Просчитать и смотреть"), () -> {
            dismiss();
            a.main.post(() -> {
                if (a.started && !a.destroyed) preview.prepareAndPlay();
            });
        });
        go.setTextColor(INK);
        go.setBackground(ripple(a, MINT, 11));
        cell(a, row, go, 43, 5);
        TextView tip = label(11, MUTED);
        tip.setPadding(a.dp(4), a.dp(2), a.dp(4), a.dp(5));
        tip.setText(tr("Green marks show cached frames. Hold Play to prepare the timeline or A–B loop. Clearing stops auto-cache. Export keeps its own resolution.",
                "Зелёным отмечены готовые кадры. Удерживай ▶ для просчёта монтажа или цикла A–B. Очистка выключает автопросчёт. Разрешение экспорта не меняется."));
        add(tip, -1);
        update();
    }

    private TextView label(int size, int color) {
        TextView text = a.text("", size, color);
        text.setGravity(Gravity.CENTER);
        return text;
    }

    private TextView chip(String label, Runnable action) {
        TextView button = a.button(label, false, action);
        button.setTextSize(12);
        button.setPadding(a.dp(2), 0, a.dp(2), 0);
        return button;
    }

    private void select(TextView button, boolean selected) {
        if (button.isSelected() == selected && button.getTag() != null) return;
        button.setTag(Boolean.TRUE);
        button.setSelected(selected);
        button.setTextColor(selected ? MINT : WHITE);
        button.setBackground(ripple(a, selected ? TINT : SOFT, 10));
    }

    static String problem(PreviewStore.Problem kind) {
        return switch (kind) {
            case SPACE -> tr("Low storage. Free space or clear the cache.", "Мало места. Освободи память или очисти кэш.");
            case LIMIT -> tr("Cache full. Lower resolution or raise the limit.", "Кэш заполнен. Уменьши разрешение или увеличь лимит.");
            case IO -> tr("Cache unavailable. Live preview is still on.", "Кэш недоступен. Просмотр работает вживую.");
            case MEMORY -> tr("Low memory. Choose a lower resolution.", "Мало оперативной памяти. Уменьши разрешение.");
            case RENDER -> tr("Check the source clips, then retry.", "Проверь исходные клипы и повтори просчёт.");
            case NONE -> "";
        };
    }

    void update() {
        PreviewProfile p = preview.sync();
        for (int i = 0; i < quality.length; i++)
            select(quality[i], preview.choice == PreviewProfile.DIVISORS[i]);
        for (int i = 0; i < limits.length; i++)
            select(limits[i], preview.diskMB == PreviewProfile.LIMITS[i]);
        select(auto, preview.automatic);
        auto.setText(preview.automatic ? tr("✓  Auto-cache when idle", "✓  Автопросчёт на паузе")
                : tr("Auto-cache off", "Автопросчёт выключен"));
        PreviewStore.Status status = preview.status;
        String res = p.width() + " × " + p.height() + "   ·   " + a.project.fps + " FPS";
        detail.setText(p.limited() ? res + tr(" · RAM limit", " · Лимит ОЗУ") : res);
        bar.setProgress((int) (status.frames() * 1000L / p.length()));
        boolean blocked = status.problem() != PreviewStore.Problem.NONE;
        String state = blocked ? problem(status.problem())
                : status.frames() == p.length() ? tr("Ready", "Готово")
                : ExportService.isRunning() ? tr("Paused for export", "Пауза на время экспорта")
                : tr("Cached frames", "Готовые кадры");
        String counts = String.format(Locale.ROOT, "%d / %d   ·   %d%%   ·   %.1f / %d ",
                status.frames(), p.length(), status.percent(p.length()),
                status.bytes() / (double) PreviewProfile.MB, preview.diskMB);
        info.setTextColor(blocked ? ORANGE : WHITE);
        String text = state + "\n" + counts + tr("MB", "МБ");
        info.setText(text);
        go.setText(status.frames() == p.length() ? tr("Play", "Смотреть")
                : a.cut.loopForPlayback() != null ? tr("Cache & play A–B", "Просчитать A–B и ▶")
                : tr("Cache & play", "Просчитать и смотреть"));
    }

    @Override protected void onStop() {
        preview.dismissed(this);
        super.onStop();
    }
}
