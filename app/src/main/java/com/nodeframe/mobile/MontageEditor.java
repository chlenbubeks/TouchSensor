package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/** A landscape, frame-based editing surface with a private draft and preview transport. */
final class MontageEditor {
    final LinearLayout panel;
    final MontageDraft draft;
    final Switch matchDuration;
    private final MainActivity ui;
    private final ProjectSettings project;
    private final NodePreviews frames;
    private final View monitor;
    private final View controls;
    private final MontageStrip strip;
    private final ImageButton undo, redo, play;
    private final TextView heading, clock, selection, source, length, start, speed, effect, overlap;
    private final TextView earlier, later, remove, reverse, split, insert, copy, status;
    private final Runnable tick = this::tick;
    private boolean playing, closed;
    private long playStart;
    private int playFrom;
    private boolean available;
    private final Runnable close;

    MontageEditor(MainActivity ui, GraphDocument document, String id, ProjectSettings project, int frame,
                  Consumer<MontageEditor> apply, Runnable close) {
        this.ui = ui;
        this.close = close;
        this.project = project;
        draft = new MontageDraft(document, id);
        draft.seek(frame);
        boolean small = ui.getResources().getDisplayMetrics().heightPixels < dp(300);
        panel = ui.column();
        panel.setPadding(dp(12), dp(7), dp(12), dp(9));
        LinearLayout top = ui.row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        heading = ui.label("", 16, true);
        limit(heading);
        ui.addWeighted(top, heading, -2, 0);
        undo = ui.iconButton(StudioIcon.Kind.UNDO, tr("Undo edit", "Отменить правку"), () -> change(() -> draft.history(false)));
        redo = ui.iconButton(StudioIcon.Kind.REDO, tr("Redo edit", "Повторить правку"), () -> change(() -> draft.history(true)));
        fixed(top, ui.iconButton(StudioIcon.Kind.FIT, tr("Toggle large preview", "Развернуть или свернуть просмотр"),
                this::expand), 39);
        fixed(top, undo, 39);
        fixed(top, redo, 39);
        TextView save = ui.button(tr("Apply", "Применить"), true, false, () -> {
            pause();
            apply.accept(this);
        });
        fixed(top, save, 0);
        fixed(top, ui.iconButton(StudioIcon.Kind.CLOSE, tr("Close", "Закрыть"), this::cancel), 39);
        ui.addRow(panel, top, 0, dp(small ? 35 : 40));

        LinearLayout body = ui.row();
        LinearLayout.LayoutParams bodySize = new LinearLayout.LayoutParams(-1, 0, 1);
        bodySize.topMargin = dp(7);
        panel.addView(body, bodySize);
        LinearLayout left = ui.column();
        body.addView(left, new LinearLayout.LayoutParams(0, -1, 1.45f));
        monitor = new View(ui) {
            private final RectF rect = new RectF();
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                drawFrame(canvas, rect, getWidth(), getHeight());
            }
        };
        monitor.setContentDescription(tr("Montage preview", "Просмотр монтажа"));
        monitor.setBackground(ui.shape(ui.palette().preview(), 0, 12));
        monitor.setClipToOutline(true);
        monitor.setOnClickListener(v -> {
            if (available) toggle();
            else chooseSource(false);
        });
        frames = new NodePreviews(ui, monitor::invalidate, true);
        frames.setProjectCanvas(project);
        frames.setRenderWidth(480);
        frames.setFrameRate(Math.min(60, project.frameRate));
        frames.setTimelineClock(() -> draft.cursor, () -> project.frameRate, () -> playing);
        left.addView(monitor, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout transport = ui.row();
        transport.setGravity(Gravity.CENTER_VERTICAL);
        play = ui.iconButton(StudioIcon.Kind.PLAY, tr("Play", "Воспроизвести"), this::toggle);
        fixed(transport, play, 38);
        clock = ui.button("", false, false, () -> number(tr("Go to frame", "Перейти к кадру"), draft.cursor + 1,
                n -> scrub(whole(n, 1, draft.edit().frames) - 1, -1, true)));
        limit(clock);
        clock.setTextSize(12 * dp(10) / (10f * ui.getResources().getDisplayMetrics().density));
        clock.setPadding(0, 0, 0, 0);
        ui.addWeighted(transport, clock, -1, 4);
        fixed(transport, button("−1", () -> scrub(draft.cursor - 1, -1, true)), 37);
        fixed(transport, button("+1", () -> scrub(draft.cursor + 1, -1, true)), 37);
        split = button(tr("Split", "Разрез"), () -> change(draft::split));
        fixed(transport, split, 0);
        ui.addRow(left, transport, 5, dp(small ? 32 : 38));
        strip = new MontageStrip(ui, draft, project.frameRate, this::scrub);
        ui.addRow(left, strip, 5, dp(small ? 50 : 68));
        status = ui.label("", 11, false);
        status.setTextColor(ui.palette().onSurfaceVariant());
        status.setContentDescription(tr("Toggle matching project duration", "Переключить подгонку длины проекта"));
        status.setOnClickListener(v -> toggleDuration());
        limit(status);
        ui.addRow(left, status, 4, -2);

        LinearLayout right = ui.column();
        LinearLayout.LayoutParams rightSize = new LinearLayout.LayoutParams(0, -1, 1);
        rightSize.setMarginStart(dp(10));
        controls = ui.dialogScroll(right);
        body.addView(controls, rightSize);
        LinearLayout nav = ui.row();
        nav.setGravity(Gravity.CENTER_VERTICAL);
        TextView previous = button("‹", () -> select(-1));
        previous.setContentDescription(tr("Previous clip", "Предыдущий фрагмент"));
        fixed(nav, previous, 33);
        selection = ui.label("", 13, true);
        selection.setGravity(Gravity.CENTER);
        limit(selection);
        ui.addWeighted(nav, selection, -1, 1);
        TextView following = button("›", () -> select(1));
        following.setContentDescription(tr("Next clip", "Следующий фрагмент"));
        fixed(nav, following, 33);
        insert = ui.button(tr("+ Clip", "+ Клип"), true, false, () -> chooseSource(true));
        insert.setPadding(dp(8), 0, dp(8), 0);
        fixed(nav, insert, 0);
        ui.addRow(right, nav, 0, dp(39));
        source = field(right, () -> chooseSource(false));
        length = field(right, () -> number(tr("Duration in frames", "Длина в кадрах"), current().frames(),
                n -> editNumber(() -> draft.replace(current().duration(whole(n, 1, Integer.MAX_VALUE))))));
        start = field(right, () -> number(tr("Source in frame · from zero", "Начало источника · от нуля"), current().inFrame(),
                n -> editNumber(() -> draft.replace(timing(n, current().speed())))));
        speed = field(right, () -> number(tr("Speed · 0 freezes", "Скорость · 0 замораживает"), current().speed(),
                n -> editNumber(() -> draft.replace(timing(current().inFrame(), n)))));
        LinearLayout trim = ui.row();
        ui.addWeighted(trim, button(tr("Set in", "Начало здесь"), () -> change(() -> draft.trim(true))), -1, 0);
        ui.addWeighted(trim, button(tr("Set out", "Конец здесь"), () -> change(() -> draft.trim(false))), -1, 5);
        ui.addRow(right, trim, 5, dp(39));
        effect = field(right, this::chooseTransition);
        overlap = field(right, () -> number(tr("Transition frames", "Длина перехода в кадрах"), current().overlap(),
                n -> editNumber(() -> draft.replace(current().effect(current().transition(), whole(n, 1, Integer.MAX_VALUE))))));
        reverse = field(right, () -> change(() -> draft.replace(current().reverse())));
        reverse.setText(tr("Reverse this clip", "Развернуть фрагмент"));
        LinearLayout order = ui.row();
        earlier = button(tr("← Earlier", "← Раньше"), () -> change(() -> draft.move(-1)));
        later = button(tr("Later →", "Позже →"), () -> change(() -> draft.move(1)));
        ui.addWeighted(order, earlier, -1, 0);
        ui.addWeighted(order, later, -1, 5);
        ui.addRow(right, order, 6, dp(40));
        copy = field(right, () -> change(() -> draft.insert(current())));
        copy.setText(tr("Duplicate clip", "Дублировать фрагмент"));
        remove = ui.button(tr("Remove clip", "Удалить фрагмент"), false, true, () -> change(draft::remove));
        ui.addRow(right, remove, 5, dp(40));
        matchDuration = ui.setting(right, tr("Match project length to montage", "Подогнать длину проекта под монтаж"),
                project.durationFrames() == draft.edit().frames, (control, checked) -> updateStatus());
        TextView hint = ui.label(tr("Drag the strip to seek. Start uses frame 0. A transition goes into the next clip. Audio follows the project.",
                "Веди по ленте для перемотки. Начало считается от 0. Переход ведёт к следующему фрагменту. Звук идёт по времени проекта."), 12, false);
        hint.setTextColor(ui.palette().onSurfaceVariant());
        ui.addRow(right, hint, 8, -2);
        refresh();
    }

    private void toggleDuration() {
        matchDuration.toggle();
        ui.toast(matchDuration.isChecked() ? tr("Match project length on Apply", "При применении длина проекта изменится вместе с монтажом")
                : tr("Keep project length", "Длина проекта не изменится"));
    }
    private void expand() {
        boolean large = controls.getVisibility() == View.VISIBLE;
        controls.setVisibility(large ? View.GONE : View.VISIBLE);
        strip.setVisibility(large ? View.GONE : View.VISIBLE);
        status.setVisibility(large ? View.GONE : View.VISIBLE);
    }
    private int dp(int value) { return ui.dp(value); }
    private Montage.Shot current() { return draft.current(); }
    private Montage.Shot timing(double start, double rate) {
        return new Montage.Shot(current().port(), current().frames(), start, rate, current().transition(), current().overlap());
    }
    private static int whole(double n, int min, int max) {
        if (n != (int) n || n < min || n > max) throw new IllegalArgumentException(
                tr("Enter a whole number from ", "Введи целое число от ") + min + tr(" to ", " до ") + max);
        return (int) n;
    }
    private void fixed(LinearLayout row, View child, int width) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width == 0 ? -2 : dp(width), -1);
        if (row.getChildCount() > 0) p.setMarginStart(dp(4));
        row.addView(child, p);
    }
    private static void limit(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
    }
    private TextView button(String text, Runnable click) {
        TextView view = ui.button(text, false, false, click);
        view.setPadding(dp(4), 0, dp(4), 0);
        limit(view);
        return view;
    }
    private TextView field(LinearLayout parent, Runnable action) {
        TextView value = button("", action);
        value.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        value.setPadding(dp(11), 0, dp(9), 0);
        value.setCompoundDrawablesRelative(null, null, new StudioIcon(StudioIcon.Kind.NEXT,
                ui.palette().onSurfaceVariant(), dp(15)), null);
        ui.addRow(parent, value, 5, dp(41));
        return value;
    }
    private void drawFrame(Canvas canvas, RectF bounds, int width, int height) {
        NodePreviews.Frame frame = frames.getPreview(draft.node.id);
        if (frame != null && available) {
            bounds.set(0, 0, width, height);
            frame.draw(canvas, bounds);
        }
    }
    private void number(String title, double now, DoubleConsumer save) {
        pause();
        EditText input = ui.input(title, fmt(now), true);
        input.setMinHeight(dp(46));
        StudioDialog dialog = ui.prompt().setTitle(title).setView(input)
                .setNegativeButton(tr("Cancel", "Отмена"), null)
                .setPositiveButton(tr("Apply", "Применить"), null).create();
        ui.showImmersive(dialog);
        TextView ok = dialog.getButton(StudioDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v -> {
            try {
                double n = Double.parseDouble(input.getText().toString().trim().replace(',', '.').replace('−', '-'));
                if (!Double.isFinite(n)) throw new NumberFormatException();
                save.accept(n);
                dialog.dismiss();
            } catch (NumberFormatException problem) {
                input.setError(tr("Enter a number", "Введи число"));
            } catch (IllegalArgumentException problem) {
                input.setError(problem.getMessage());
            }
        });
        input.setOnEditorActionListener((v, code, event) -> {
            if (code != EditorInfo.IME_ACTION_DONE) return false;
            ok.performClick();
            return true;
        });
        input.requestFocus();
        input.selectAll();
        input.post(() -> ui.getSystemService(android.view.inputmethod.InputMethodManager.class)
                .showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));
    }
    private void chooseSource(boolean add) {
        pause();
        ArrayList<GraphDocument.Node> choices = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        for (boolean linked : new boolean[]{true, false}) {
            for (GraphDocument.Node n : draft.graph.nodes()) {
                int port = draft.portOf(n.id);
                if ((port >= 0) != linked || draft.graph.connectionError(n.id, draft.node.id, 0) != null) continue;
                choices.add(n);
                String prefix = port < 0 ? "+ " : draft.node.inputLabel(port) + "  ·  ";
                labels.add(prefix + n.name() + (n.label == null ? "" : "  ·  " + n.label));
            }
        }
        boolean append = add && !(draft.edit().size() == 1 && draft.source(current().port()) == null);
        if (choices.isEmpty()) {
            ui.toast(tr("Add a movie, image or TOP source to your graph first", "Сначала добавь в граф видео, картинку или источник TOP"));
            return;
        }
        ui.showImmersive(ui.prompt().setTitle(append ? tr("Insert after clip", "Вставить после фрагмента")
                        : tr("Choose a TOP source", "Выбери источник TOP"))
                .setItems(labels.toArray(new String[0]), (dialog, which) -> change(() ->
                        draft.assign(choices.get(which).id, append, (int) Math.min(Integer.MAX_VALUE, project.frameRate * 3L))))
                .create());
    }
    private void chooseTransition() {
        pause();
        Montage.Transition[] kinds = Montage.Transition.values();
        String[] choices = new String[kinds.length];
        for (int i = 0; i < choices.length; i++) choices[i] = kinds[i].label();
        ui.showImmersive(ui.prompt().setTitle(tr("Transition to next clip", "Переход к следующему фрагменту"))
                .setSingleChoiceItems(choices, current().transition().ordinal(), (d, i) -> change(() -> {
                    int frames = current().overlap() > 0 ? current().overlap() : Math.max(1, project.frameRate / 2);
                    draft.replace(current().effect(kinds[i], frames));
                    int n = draft.edit().overlap(draft.selected);
                    draft.cursor = draft.edit().start(draft.selected + 1) + (n == 0 ? -1 : (n - 1) / 2);
                })).create());
    }
    // Let the numeric dialog show a validation error in place without losing the typed value.
    private void editNumber(Runnable edit) {
        edit.run();
        refresh();
    }
    private void change(Runnable edit) {
        pause();
        try {
            edit.run();
            refresh();
        } catch (IllegalArgumentException ex) {
            ui.toast(ex.getMessage());
        }
    }
    private void refresh() {
        frames.setDocument(draft.graph, draft.node.id);
        available = draft.graph.resolve(draft.node.id).available();
        frames.updateTimelinePosition();
        heading.setText(String.format(AppLanguage.locale(), tr("%s  ·  %.2f s", "%s  ·  %.2f с"), draft.node.name(),
                (double) draft.edit().frames / project.frameRate));
        enabled(undo, draft.canUndo());
        enabled(redo, draft.canRedo());
        updateControls();
        syncCursor();
        monitor.invalidate();
    }
    private static void enabled(View control, boolean enabled) {
        control.setEnabled(enabled);
        control.setAlpha(enabled ? 1 : .4f);
    }
    private static String fmt(double v) { return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString(); }
    private void updateControls() {
        Montage edit = draft.edit();
        int i = draft.selected;
        Montage.Shot shot = current();
        GraphDocument.Node n = draft.source(shot.port());
        selection.setText(String.format(Locale.ROOT, "%d / %d", i + 1, edit.size()));
        String label = n == null ? tr("Choose source", "Выбрать источник") : (n.label == null ? n.name() : n.label);
        source.setText(String.format(Locale.ROOT, "%s  ·  %s", draft.node.inputLabel(shot.port()), label));
        length.setText(String.format(AppLanguage.locale(), tr("Length  ·  %d f  /  %.2f s", "Длина  ·  %d к.  /  %.2f с"),
                shot.frames(), shot.frames() / (double) project.frameRate));
        start.setText(String.format(Locale.ROOT, tr("In frame  ·  %s", "Начало  ·  %s"), fmt(shot.inFrame())));
        speed.setText(String.format(Locale.ROOT, tr("Speed  ·  %s×", "Скорость  ·  %s×"), fmt(shot.speed())));
        boolean local = draft.node.value(3) < .5f;
        for (View v : new View[]{start, speed, reverse}) enabled(v, local);
        int actual = edit.overlap(i);
        boolean next = i < edit.size() - 1;
        effect.setText(next ? String.format(Locale.ROOT, tr("Transition  ·  %s", "Переход  ·  %s"), shot.transition().label())
                : tr("Add another clip for a transition", "Для перехода добавь ещё клип"));
        enabled(effect, next);
        overlap.setVisibility(next && shot.transition() != Montage.Transition.CUT ? View.VISIBLE : View.GONE);
        overlap.setText(String.format(Locale.ROOT, tr("Transition length  ·  %d f", "Длина перехода  ·  %d к."), actual));
        if (next && actual < shot.overlap()) overlap.append(tr("  (limited)", "  (предел)"));
        enabled(earlier, i > 0);
        enabled(later, next);
        enabled(remove, edit.size() > 1);
        enabled(copy, edit.size() < Montage.LIMIT);
        enabled(insert, edit.size() < Montage.LIMIT);
        enabled(split, edit.size() < Montage.LIMIT && current().frames() >= 2);
        updateStatus();
    }
    private void updateStatus() {
        String message;
        if (!available || draft.source(current().port()) == null) {
            message = tr("Choose a connected TOP source", "Выбери источник TOP");
        } else if (draft.node.common(0) >= .5f) {
            message = tr("Bypass is on · showing A", "Включён обход · показан вход A");
        } else if (draft.node.value(3) >= .5f) {
            message = tr("Project clock · clip timing disabled", "Время проекта · скорость клипа отключена");
        } else {
            long count = matchDuration.isChecked() ? draft.edit().frames : project.durationFrames();
            message = String.format(AppLanguage.locale(), tr("%d FPS  ·  Project %d f", "%d FPS  ·  Проект %d к."), project.frameRate, count);
            if (count < draft.edit().frames) message += tr("  ·  Cropped", "  ·  Обрезан");
            else if (matchDuration.isChecked()) message += tr("  ·  Linked", "  ·  Синхр.");
        }
        status.setText(message);
    }
    private void select(int delta) {
        pause();
        draft.select(draft.selected + delta);
        updateControls();
        syncCursor();
        frames.updateTimelinePosition();
    }
    private void scrub(int frame, int lane, boolean finished) {
        pause();
        int old = draft.selected;
        draft.seek(frame);
        if (lane != -1 && (draft.selected & 1) != lane && draft.selected > 0
                && draft.cursor < draft.edit().start(draft.selected - 1) + draft.edit().shot(draft.selected - 1).frames()) {
            draft.selected--;
        }
        if (old != draft.selected) updateControls();
        syncCursor();
        if (finished) frames.updateTimelinePosition();
        else frames.refreshExternalSources();
    }
    private void syncCursor() {
        clock.setText(String.format(Locale.ROOT, "%d / %d", draft.cursor + 1, draft.edit().frames));
        strip.invalidate();
    }
    private void tick() {
        if (!playing || closed) return;
        long elapsed = SystemClock.uptimeMillis() - playStart;
        int next = (int) ((playFrom + elapsed * project.frameRate / 1000L) % draft.edit().frames);
        if (next != draft.cursor) {
            int was = draft.selected;
            draft.seek(next);
            if (was != draft.selected) updateControls();
            syncCursor();
        }
        panel.postOnAnimation(tick);
    }
    private void toggle() {
        if (playing) { pause(); return; }
        playFrom = draft.cursor;
        playStart = SystemClock.uptimeMillis();
        playing = true;
        play.setContentDescription(tr("Pause", "Пауза"));
        play.setImageDrawable(new StudioIcon(StudioIcon.Kind.PAUSE, ui.palette().primary(), dp(20)));
        frames.updateTimelinePosition();
        tick();
    }
    private void pause() {
        if (!playing) return;
        playing = false;
        panel.removeCallbacks(tick);
        play.setImageDrawable(new StudioIcon(StudioIcon.Kind.PLAY, ui.palette().onSurface(), dp(20)));
        play.setContentDescription(tr("Play", "Воспроизвести"));
        frames.updateTimelinePosition();
    }
    void cancel() {
        pause();
        if (!draft.canUndo()) { close.run(); return; }
        ui.showImmersive(ui.prompt().destructive().setTitle(tr("Discard montage changes?", "Отменить правки монтажа?"))
                .setNegativeButton(tr("Continue editing", "Продолжить"), null)
                .setPositiveButton(tr("Discard", "Не сохранять"), (d, i) -> close.run()).create());
    }
    void onStart() { if (!closed) frames.onHostStart(); }
    void onStop() { pause(); frames.onHostStop(); }
    void release() { closed = true; pause(); frames.release(); }
}
