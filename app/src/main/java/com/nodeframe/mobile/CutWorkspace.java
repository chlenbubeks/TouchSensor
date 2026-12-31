package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

/**
 * An alternative layout of the existing Timeline editor. No project conversion, second renderer,
 * copy of the undo stack or Activity handoff is needed when changing the phone orientation.
 */
final class CutWorkspace {
    final TimelineActivity a;
    final CutPanels panels;
    final CutDeck deck;
    private LinearLayout header, transport;
    private TextView time, duration, name, size, undo, redo, play, loopButton, export;
    private float ratio = CutLayout.DEFAULT, landscapeZoom, lastZoom;
    private boolean unsavedTaps;
    boolean active;
    CutLoop loop;
    int firstMark = -1;

    CutWorkspace(TimelineActivity activity) {
        a = activity;
        panels = new CutPanels(this);
        deck = new CutDeck(this);
    }

    private int dp(float v) {
        return a.dp(v);
    }

    private TextView iconButton(
            LinearLayout line,
            StudioIcon.Kind glyph,
            String label,
            int color,
            int bg,
            int width,
            Runnable run) {
        TextView v = icon(a, glyph, label, color, bg, 20, run);
        v.setFocusable(true);
        if (width == 0) line.addView(v, new LinearLayout.LayoutParams(0, -1, 1));
        else line.addView(v, dp(width), dp(40));
        return v;
    }

    private TextView small(String title, int sp, int color) {
        TextView v = a.text(title, sp, color);
        v.setTypeface(MEDIUM);
        v.setSingleLine();
        v.setIncludeFontPadding(false);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    void build() {
        header = a.layout(true);
        header.setBackgroundColor(PANEL);
        header.setPadding(dp(3), 0, dp(8), 0);
        TextView rotate =
                iconButton(
                        header, ROTATE, tr("Rotate", "Поворот"), WHITE, 0, 39, a::rotateWorkspace);
        rotate.setOnLongClickListener(
                v -> {
                    a.settings();
                    return true;
                });
        LinearLayout identity = a.layout(false);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        identity.setBackground(ripple(a, 0, 10));
        identity.setPadding(dp(3), 0, dp(4), 0);
        identity.addView(small("Cut Edit", 15, WHITE), -1, dp(21));
        name = small("", 10, MUTED);
        identity.addView(name, -1, dp(15));
        identity.setOnClickListener(
                v -> {
                    a.pause();
                    if (ExportService.isRunning()) a.showExport();
                    else a.settings();
                });
        a.weight(header, identity);
        a.preview.button(header);
        size = small("", 12, TEAL);
        size.setGravity(Gravity.CENTER);
        size.setBackground(ripple(a, 0xff17342f, 11));
        size.setOnClickListener(v -> panels.format());
        header.addView(size, dp(51), dp(35));
        undo = iconButton(header, UNDO, tr("Undo", "Отменить"), WHITE, 0, 38, () -> a.undo(false));
        redo = iconButton(header, REDO, tr("Redo", "Повторить"), WHITE, 0, 38, () -> a.undo(true));
        undo.setOnLongClickListener(
                v -> {
                    a.history();
                    return true;
                });
        export =
                iconButton(
                        header,
                        EXPORT,
                        tr("Export", "Экспорт"),
                        0xff102f28,
                        TEAL,
                        44,
                        a::exportMenu);
        header.setVisibility(View.GONE);
        a.column.addView(header, 1, new LinearLayout.LayoutParams(-1, dp(CutLayout.HEADER)));

        transport = a.layout(true);
        transport.setPadding(dp(5), dp(3), dp(5), dp(3));
        transport.setBackgroundColor(PANEL);
        TextView add =
                iconButton(
                        transport,
                        PLUS,
                        tr("Add media", "Добавить медиа"),
                        TEAL,
                        0xff17342f,
                        0,
                        a::addMedia);
        add.setOnLongClickListener(
                v -> {
                    a.pick(TimelineActivity.AUDIO);
                    return true;
                });
        LinearLayout clock = a.layout(false);
        clock.setBackground(ripple(a, 0, 10));
        clock.setGravity(Gravity.CENTER);
        time = small("", 11, WHITE);
        duration = small("", 9, MUTED);
        for (TextView t : new TextView[] {time, duration}) {
            t.setTypeface(Typeface.MONOSPACE);
            t.setGravity(Gravity.CENTER);
            clock.addView(t, -1, dp(t == time ? 17 : 13));
        }
        clock.setContentDescription(tr("Jump to frame", "Перейти к кадру"));
        clock.setOnClickListener(v -> a.clock.performLongClick());
        clock.setOnLongClickListener(
                v -> {
                    a.clock.performClick();
                    return true;
                });
        transport.addView(clock, dp(72), -1);
        TextView prev =
                iconButton(
                        transport,
                        REWIND,
                        tr("Back one frame", "Кадр назад"),
                        MUTED,
                        0,
                        0,
                        () -> a.step(-1));
        prev.setOnLongClickListener(
                v -> {
                    panels.jump(-1, false);
                    return true;
                });
        play = iconButton(transport, PLAY, tr("Play", "Пуск"), MINT, TINT, 0, a::toggle);
        play.setOnLongClickListener(v -> { a.preview.prepareAndPlay(); return true; });
        TextView next =
                iconButton(
                        transport,
                        ADVANCE,
                        tr("Forward one frame", "Кадр вперёд"),
                        MUTED,
                        0,
                        0,
                        () -> a.step(1));
        next.setOnLongClickListener(
                v -> {
                    panels.jump(1, false);
                    return true;
                });
        iconButton(
                transport, SPLIT, tr("Split here", "Разрезать здесь"), TEAL, 0, 0, panels::split);
        loopButton =
                iconButton(
                        transport,
                        LOOP,
                        tr("Loop clip", "Зациклить клип"),
                        MUTED,
                        0,
                        0,
                        panels::toggleLoop);
        loopButton.setOnLongClickListener(
                v -> {
                    panels.loopControls();
                    return true;
                });
        deck.transportKey(transport);
        transport.setVisibility(View.GONE);
        a.stack.addView(
                transport,
                a.stack.indexOfChild(a.strip),
                new LinearLayout.LayoutParams(-1, dp(46)));
        deck.build();
    }

    void restore(Bundle b) {
        if (b == null || !b.getBoolean("cut_edit")) return;
        ratio = b.getFloat("cut_ratio", CutLayout.DEFAULT);
        lastZoom = b.getFloat("cut_zoom", 0);
        landscapeZoom = b.getFloat("timeline_zoom", 0);
        deck.index = b.getInt("cut_tab", 0);
        deck.folded=b.getBoolean("cut_folded");
        int start = b.getInt("cut_in", -1), end = b.getInt("cut_out", -1);
        if (start >= 0 && end > start && end <= a.project.duration())
            loop = new CutLoop(start, end);
        set(true);
    }

    void save(Bundle b) {
        if (!active) return;
        flushTaps();
        b.putBoolean("cut_edit", true);
        b.putInt("cut_tab", deck.index);
        b.putBoolean("cut_folded",deck.folded);
        b.putFloat("cut_ratio", ratio);
        b.putFloat("cut_zoom", a.strip.zoom);
        b.putFloat("timeline_zoom", landscapeZoom);
        if (loop != null) {
            b.putInt("cut_in", loop.first());
            b.putInt("cut_out", loop.end());
        }
    }

    void set(boolean portrait) {
        RenderTrace.event(portrait?"cut.enter":"timeline.enter");
        if (active == portrait || a.destroyed) return;
        a.pause();
        if (a.full) a.fullscreen();
        a.closePanel();
        active = portrait;
        if (active) {
            if (landscapeZoom <= 0) landscapeZoom = a.strip.zoom;
            a.strip.zoom =
                    lastZoom > 0
                            ? lastZoom
                            : Math.max(a.strip.zoom, dp(105) / (float) a.project.fps);
            if (a.clip() == null) {
                JSONObject c = CutOps.atPicture(a.project, a.lane, a.frame);
                if (c != null) {
                    a.selected = c.optString("id");
                    a.lane = track(c);
                }
            }
            deck.open();
        } else {
            lastZoom = a.strip.zoom;
            a.strip.zoom = landscapeZoom;
            landscapeZoom = 0;
            a.strip.scroll = 0;
            loop = null;
            firstMark = -1;
            deck.exit();
        }
        arrange(false, 0);
        visibility();
        a.setRequestedOrientation(
                portrait
                        ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        a.resize();
        a.column.requestApplyInsets();
        a.strip.post(
                () -> {
                    if (!a.destroyed) {
                        a.strip.show(a.lane);
                        a.strip.follow();
                    }
                });
        refresh();
        a.request();
        arrive(active ? header : a.topbar, 0, -dp(9));
    }

    private static void show(View v, boolean yes) {
        int visibility = yes ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != visibility) v.setVisibility(visibility);
    }

    void visibility() {
        boolean visible = !a.full;
        show(a.topbar, visible && !active);
        show(a.dock, visible && !active);
        show(header, visible && active);
        show(transport, visible && active);
        show(a.divider, visible);
        show(a.strip, visible);
        show(deck.root, visible && active && a.sidebar.getVisibility() != View.VISIBLE);
        if (!active) height(a.divider, dp(10));
        a.resize();
    }

    void dragHeight(float value) {
        ratio = Math.min(.60f, Math.max(.10f, value / Math.max(1, a.body.getHeight())));
    }

    private static void height(View v, int size) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.height != size) {
            lp.height = size;
            v.requestLayout();
        }
    }

    private void arrange(boolean bottom, int size) {
        int orientation = bottom ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL;
        if (a.body.getOrientation() != orientation) {
            a.body.setOrientation(orientation);
            a.stack.setLayoutParams(
                    new LinearLayout.LayoutParams(bottom ? -1 : 0, bottom ? 0 : -1, 1));
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) a.sidebar.getLayoutParams();
        int w = bottom ? -1 : size, h = bottom ? size : -1;
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            a.sidebar.requestLayout();
        }
    }

    void resize(int width, int height) {
        float density = a.getResources().getDisplayMetrics().density;
        boolean panel = a.sidebar.getVisibility() == View.VISIBLE;
        CutLayout plan =
                CutLayout.plan(
                        Math.round(width / density),
                        Math.round(height / density),
                        ratio,
                        panel,
                        deck.index,deck.folded);
        deck.fitExtras(Math.round(height / density));
        arrange(plan.bottom(), dp(plan.inspector()));
        show(a.vertical, false);
        show(deck.root, !panel && !a.full);
        show(a.strip, !a.full && plan.tracks() > 0);
        show(a.divider, !a.full && plan.tracks() > 0);
        height(a.divider, dp(CutLayout.HANDLE));
        height(transport, dp(plan.transport()));
        height(a.strip, dp(plan.tracks()));
        if (!panel) height(deck.root, dp(plan.deck()));
        a.sidebar.setBackgroundColor(PANEL);
    }

    void transportState() {
        if (!active || play == null) return;
        String s = a.playing ? tr("Pause", "Пауза") : tr("Play", "Пуск");
        if (!s.equals(play.getContentDescription())) {
            play.setContentDescription(s);
            if (android.os.Build.VERSION.SDK_INT >= 26) play.setTooltipText(s);
            drawIcon(a, play, a.playing ? PAUSE : PLAY, MINT, TINT, 18);
        }
        if (loopButton.isSelected() == (loop != null)) return;
        loopButton.setSelected(loop != null);
        loopButton.setContentDescription(
                loop == null
                        ? tr("Loop clip", "Зациклить клип")
                        : tr("Stop loop", "Выключить цикл"));
        if (android.os.Build.VERSION.SDK_INT >= 26)
            loopButton.setTooltipText(loopButton.getContentDescription());
        drawIcon(
                a,
                loopButton,
                LOOP,
                loop == null ? MUTED : TEAL,
                loop == null ? 0 : 0xff17342f,
                19);
    }

    void setLoop(CutLoop next) {
        RenderTrace.event(next==null?"loop.clear":"loop.set");
        boolean playing = a.playing;
        a.pause();
        loop = next;
        if (loop != null) {
            a.seek(loop.first());
            a.strip.follow();
        }
        transportState();
        deck.refresh();
        a.strip.invalidate();
        if (playing) a.toggle();
    }

    CutLoop loopForPlayback() {
        return !active || loop == null ? null : loop.within(a.project.duration());
    }

    void exportState(ExportService.Snapshot s) {
        if (!active) return;
        boolean running = s.state == ExportService.State.RUNNING;
        String caption =
                running
                        ? Math.max(0, s.progress) + "% · " + s.frame + "/" + s.totalFrames
                        : a.project.data.optString("name");
        if (!caption.contentEquals(name.getText())) name.setText(caption);
        if (name.getCurrentTextColor() != (running ? TEAL : MUTED))
            name.setTextColor(running ? TEAL : MUTED);
    }

    void refresh() {
        if (!active) return;
        int n = a.project.duration();
        if (loop != null) loop = loop.within(n);
        if (firstMark >= n) firstMark = -1;
        duration.setText(a.project.time(n));
        String aspect = CutPanels.ratio(a.project);
        size.setText(aspect);
        size.setContentDescription(tr("Canvas", "Формат") + " · " + aspect);
        exportState(ExportService.snapshot());
        for (TextView v : new TextView[] {undo, redo}) {
            boolean enabled = v == undo ? (!a.past.isEmpty() || unsavedTaps) : !a.future.isEmpty();
            v.setEnabled(enabled);
            v.setAlpha(enabled ? 1 : .36f);
        }
        transportState();
        position();
        deck.refresh();
    }

    void position() {
        if (!active) return;
        time.setText(a.clock.getText());
        a.strip.follow();
        if (deck.index == 2) deck.rhythm.invalidate();
    }

    void selected() {
        if (active) {
            if (a.clip() != null && track(a.clip()) < 0) deck.rhythm.select(a.clip());
            deck.refresh();
        }
    }

    void panelClosed() {
        if (active) deck.resume();
    }

    void picture(Bitmap b, int at) {
        if (active && !a.playing && a.frame == at) deck.picture(b);
    }

    void tap(View v, int contact) {
        int at = contact < 0 ? (a.playing ? a.playbackFrame() : a.frame) : contact;
        at = Math.min(a.project.duration() - 1, at);
        JSONObject source = deck.rhythm.music(at);
        if (!CutBeats.tap(a.project, source, at)) {
            if (!a.playing) a.message(tr("Beat already here", "Здесь уже есть бит"));
            return;
        }
        deck.pulse(v);
        if (motion(a)) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (a.playing) {
            unsavedTaps = true;
            undo.setEnabled(true);
            undo.setAlpha(1);
            redo.setEnabled(false);
            redo.setAlpha(.36f);
            a.strip.invalidate();
        } else a.changed();
        deck.tapState();
    }

    boolean hasPendingTaps() {
        return unsavedTaps;
    }

    void flushTaps() {
        if (!unsavedTaps) return;
        unsavedTaps = false;
        a.changed();
    }
}
