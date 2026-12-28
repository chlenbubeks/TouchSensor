package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Thumb-reachable tool shelf. Only the active shelf is instantiated. */
final class CutDeck {
    private final CutWorkspace owner;
    private final TimelineActivity a;
    private final CutPanels p;
    LinearLayout root, tabs, row;
    HorizontalScrollView viewport;
    TextView taps, move;
    boolean moving, keepClip, folded;
    CutRhythm rhythm;
    private LinearLayout filters, groupRail;
    private HorizontalScrollView groups;
    private SharedPreferences prefs;
    private final Set<String> stars = new HashSet<>();
    private static final int ALL = -1, COMBOS = 7, SAVED = 8;
    private int timing;
    private static final int[] TONES = {TEAL, LILAC, ORANGE, 0xff85c4ff, 0xffffa7be, MINT};
    private TextView sync;
    private final ArrayList<TextView> rateButtons = new ArrayList<>();
    private TextView customRate;
    private double displayedRate = Double.NaN;
    private volatile int generation;
    private final int[] scroll = new int[6];
    private final ArrayList<Sample> samples = new ArrayList<>();
    private boolean waiting;
    private final Runnable afterScrub = this::resume;

    void settled() {
        if (samples.isEmpty() || !owner.active || a.destroyed) return;
        a.main.removeCallbacks(afterScrub);
        a.main.postDelayed(afterScrub, 155);
    }

    int index;
    private int category = -1;

    private record Sample(ImageView view, CutStyle style, CutCombo combo) {}

    CutDeck(CutWorkspace cut) {
        owner = cut;
        a = cut.a;
        p = cut.panels;
    }

    private int dp(float value) {
        return a.dp(value);
    }

    private TextView label(String name, int color) {
        TextView v = a.text(name, 11, color);
        v.setSingleLine();
        v.setTypeface(MEDIUM);
        v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(false);
        v.setEllipsize(TextUtils.TruncateAt.END);
        if (Build.VERSION.SDK_INT >= 26)
            v.setAutoSizeTextTypeUniformWithConfiguration(
                    9, 11, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
        return v;
    }

    void build() {
        p.loadSettings();
        prefs = a.getSharedPreferences("cut-tools", 0);
        stars.addAll(prefs.getStringSet("starred", java.util.Collections.emptySet()));
        root = a.layout(false);
        root.setVisibility(View.GONE);
        root.setBackgroundColor(BG);
        root.setPadding(0, dp(2), 0, dp(2));
        rhythm = new CutRhythm(owner);
        rhythm.setVisibility(View.GONE);
        root.addView(rhythm, -1, dp(70));
        filters = a.layout(true);
        filters.setVisibility(View.GONE);
        filters.setPadding(dp(6), 0, dp(4), dp(4));
        root.addView(filters, -1, dp(38));
        groups = new HorizontalScrollView(a);
        groups.setHorizontalScrollBarEnabled(false);
        groupRail = a.layout(true);
        groups.addView(groupRail, new android.view.ViewGroup.LayoutParams(-2, -1));
        a.weight(filters, groups);
        viewport = new HorizontalScrollView(a);
        viewport.setHorizontalScrollBarEnabled(false);
        viewport.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        viewport.setFadingEdgeLength(dp(9));
        viewport.setHorizontalFadingEdgeEnabled(true);
        viewport.setFillViewport(true);
        row = a.layout(true);
        row.setPadding(dp(7), 0, dp(3), 0);
        viewport.addView(row, new android.view.ViewGroup.LayoutParams(-2, -1));
        root.addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1));
        tabs = a.layout(true);
        tabs.setPadding(dp(3), dp(3), dp(3), dp(1));
        tabs.setBackgroundColor(PANEL);
        root.addView(tabs, -1, dp(CutLayout.TAB));
        a.stack.addView(root, -1, dp(136));
    }

    void exit() {
        generation++;
        waiting = false;
        a.main.removeCallbacks(afterScrub);
        scroll[index] = viewport.getScrollX();
        timing = 0;
        keepClip = false;
        samples.clear();
        row.removeAllViews();
        tabs.removeAllViews();
    }

    void open() {
        index = Math.max(0, Math.min(scroll.length - 1, index));
        setTab(index);
    }

    void fitExtras(int h) {
        int extra = folded?0:CutLayout.extra(index, h);
        viewport.setVisibility(folded?View.GONE:View.VISIBLE);
        for (View view : new View[] {filters, rhythm}) {
            boolean show = extra > 0 && (view == filters ? index == 1 : index == 2);
            view.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show && view.getLayoutParams().height != dp(extra)) {
                view.getLayoutParams().height = dp(extra);
                view.requestLayout();
            }
        }
    }

    void openMusic(JSONObject clip) {
        rhythm.select(clip);
        if (index != 2) {
            scroll[2] = 0;
            setTab(2);
        } else viewport.smoothScrollTo(0, 0);
        a.strip.show(Timeline.track(clip));
    }

    void openFX(int group, int mode) {
        category = group;
        timing = mode;
        setTab(1);
        scroll[1] = 0;
    }

    private void setTab(int next) {
        if(tabs.getChildCount()>0)folded=false;
        if (tabs.getChildCount() > 0) scroll[index] = viewport.getScrollX();
        index = next;
        if (next != 1) timing = 0;
        tabs.removeAllViews();
        a.resize();
        StudioIcon.Kind[] icons = {CLIP, SPARK, PULSE, VELOCITY, TRANSITION, MORE};
        String[] names = {
            tr("Clip", "Клип"),
            "FX",
            tr("Beats", "Биты"),
            tr("Speed", "Скорость"),
            tr("Joins", "Стыки"),
            tr("More", "Ещё")
        };
        for (int i = 0; i < icons.length; i++) {
            int pos = i;
            int color = index == i ? TONES[i] : MUTED;
            TextView v = label(names[i], color);
            v.setContentDescription(i == 1 ? tr("Impact effects", "Эффекты Cut Edit") : names[i]);
            v.setCompoundDrawables(null, new StudioIcon(icons[i], color, dp(19)), null, null);
            v.setCompoundDrawablePadding(dp(2));
            v.setSelected(index == i);
            v.setFocusable(true);
            v.setBackground(ripple(a, index == i && !folded ? (color & 0x00ffffff) | 0x21000000 : 0, 11));
            if(Build.VERSION.SDK_INT>=26)v.setTooltipText(tr("Tap the active tab to collapse or expand","Повторное нажатие сворачивает и раскрывает инструменты"));
            v.setOnLongClickListener(q->{if(pos==index&&!folded)viewport.smoothScrollTo(0,0);else setTab(pos);return true;});
            v.setOnClickListener(
                    clicked -> {
                        keepClip = pos == 0;
                        if (index == pos) {
                            folded=!folded;
                            v.setBackground(ripple(a,folded?0:(color&0xffffff)|0x21000000,11));
                            a.resize();
                            if(!folded)arrive(row,0,dp(5));
                        }
                        else setTab(pos);
                    });
            a.weight(tabs, v);
        }
        generation++;
        samples.clear();
        row.removeAllViews();
        rateButtons.clear();
        customRate = null;
        displayedRate = Double.NaN;
        taps = null;
        moving = false;
        move = null;
        switch (index) {
            case 0 -> clip();
            case 1 -> effects();
            case 2 -> beats();
            case 3 -> velocity();
            case 4 -> transitions();
            case 5 -> more();
        }
        int tab = index;
        viewport.post(
                () -> {
                    if (owner.active && index == tab) viewport.scrollTo(scroll[tab], 0);
                });
        arrive(row, 0, dp(6));
        refresh();
        waiting = !samples.isEmpty();
        if (waiting && !a.playing && !a.rendering) picture(a.monitor.picture);
    }

    private LinearLayout item(String name, int width, int tone, Runnable run) {
        LinearLayout card = a.layout(false);
        styleItem(card, name, width, tone);
        card.setOnClickListener(v -> p.tryRun(run));
        return card;
    }

    private void styleItem(LinearLayout card, String name, int width, int tone) {
        card.setBackground(ripple(a, tone, 10));
        card.setClipToOutline(true);
        card.setPadding(dp(3), dp(3), dp(3), dp(2));
        card.setContentDescription(name);
        card.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 26) card.setTooltipText(name);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), -1);
        lp.rightMargin = dp(5);
        row.addView(card, lp);
    }

    private TextView action(StudioIcon.Kind glyph, String title, int tone, Runnable run) {
        int width = Math.max(63, Math.min(112, 18 + title.length() * 6));
        LinearLayout card = item(title, width, tone == RED ? 0xff322028 : 0xff1b222f, run);
        TextView v = label(title, WHITE);
        v.setCompoundDrawables(null, new StudioIcon(glyph, tone, dp(21)), null, null);
        v.setCompoundDrawablePadding(dp(5));
        card.addView(v, -1, -1);
        return v;
    }

    void endMove() {
        moving = false;
        if (move != null) {
            ((View) move.getParent()).setBackground(ripple(a, SURFACE, 13));
            move.setText(tr("Move", "Сдвинуть"));
        }
    }

    private void clip() {
        action(SHAKE, "Shake", ORANGE, () -> openFX(4, 0));
        action(SPLIT, "Twixtor", MINT, () -> p.visual(() -> CutScenes.open(a)));
        action(LAYERS, tr("Layers", "Слои"), LILAC, a::layers);
        action(MAGIC, tr("Combos", "Комбо"), LILAC, () -> openFX(COMBOS, 0));
        action(SLIDERS, tr("Inspector", "Параметры"), TEAL, p::inspect);
        move =
                action(
                        MOTION,
                        tr("Move", "Сдвинуть"),
                        TEAL,
                        () -> {
                            if (moving) {
                                endMove();
                                return;
                            }
                            if (p.current(false) == null) return;
                            moving = true;
                            ((View) move.getParent()).setBackground(ripple(a, 0xff1b5046, 13));
                            move.setText(tr("Moving", "Перенос"));
                            a.message(
                                    tr(
                                            "Drag a clip to a free space. The next swipe scrubs"
                                                    + " again.",
                                            "Перетащи клип на свободное место. После переноса снова"
                                                    + " можно листать."));
                        });
        action(COPY, tr("Duplicate", "Дубликат"), MINT, p::duplicate);
        action(REWIND, tr("Trim left", "Слева"), MINT, () -> p.trim(true));
        action(ADVANCE, tr("Trim right", "Справа"), MINT, () -> p.trim(false));
        action(TRASH, tr("Delete", "Удалить"), RED, () -> p.remove(false));
        action(TRASH, tr("Ripple delete", "Уд. со сдвигом"), RED, () -> p.remove(true));
        action(RECORD, tr("Hold frame", "Стоп-кадр"), LILAC, () -> p.repeat(true));
        action(LOOP, tr("Stutter", "Повтор"), LILAC, () -> p.repeat(false));
        action(UNDO, tr("Reverse", "Реверс"), ORANGE, p::reverse);
        action(IMPORT, tr("Replace", "Замена"), TEAL, p::replace);
        action(SCAN, tr("Crop", "Кадр"), TEAL, p::format);
        action(SNAP, tr("Snapping", "Привязка"), MINT, p::snap);
        action(BACK, tr("Previous cut", "К стыку ←"), MUTED, () -> p.jump(-1, false));
        action(NEXT, tr("Next cut", "К стыку →"), MUTED, () -> p.jump(1, false));
    }

    private void effectCard(String name, CutStyle style, Runnable run) {
        effectCard(name, style, null, run);
    }

    private void effectCard(String name, CutStyle style, CutCombo combo, Runnable run) {
        String id = (combo == null ? "style/" + style.name() : "combo/" + combo.name());
        boolean star = index == 1 && stars.contains(id);
        LinearLayout card =
                item(name, combo == null ? 78 : 97, star ? 0xff423746 : 0xff202938, run);
        ImageView v = new ImageView(a);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(a.rounded(0xff192a3d, 10));
        v.setClipToOutline(true);
        v.setImageDrawable(new StudioIcon(style.shake() ? SHAKE : SPARK, style.tint, dp(20)));
        card.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView title = label(star ? "★ " + name : name, star ? ORANGE : WHITE);
        card.addView(title, -1, dp(19));
        samples.add(new Sample(v, style, combo));
        if (index == 1)
            card.setOnLongClickListener(
                    view -> {
                        boolean add = stars.add(id);
                        if (!add) stars.remove(id);
                        prefs.edit().putStringSet("starred", new HashSet<>(stars)).apply();
                        title.setText(add ? "★ " + name : name);
                        title.setTextColor(add ? ORANGE : WHITE);
                        card.setBackground(ripple(a, add ? 0xff423746 : 0xff202938, 13));
                        a.message(
                                add
                                        ? tr("Saved to favorites", "В избранном")
                                        : tr("Removed from favorites", "Убрано из избранного"));
                        if (category == SAVED) setTab(1);
                        return true;
                    });
    }

    private void chooseTiming() {
        String[] times = {
            tr("Here", "Здесь"),
            tr("Every beat · clip", "Каждый бит клипа"),
            tr("Every second beat · clip", "Через бит на клипе"),
            tr("Every beat · whole edit", "Все биты монтажа"),
            tr("Every beat · loop A–B", "Каждый бит цикла A–B")
        };
        a.choices(
                tr("Trigger effects", "Расстановка FX"),
                owner.loopForPlayback() == null ? java.util.Arrays.copyOf(times, 4) : times,
                i -> {
                    timing = i;
                    updateTiming();
                });
    }

    private void updateTiming() {
        if (sync == null) return;
        if (timing == 4 && owner.loopForPlayback() == null) timing = 0;
        String[] titles = {tr("Here", "Здесь"), tr("Clip", "Клип"), "×2", tr("All", "Все"), "A–B"};
        sync.setText(titles[timing]);
        sync.setContentDescription(tr("FX timing", "Расстановка FX") + " · " + titles[timing]);
        sync.setTextColor(timing == 0 ? MUTED : ORANGE);
        sync.setBackground(ripple(a, timing == 0 ? SURFACE : 0xff402f27, 11));
        sync.setCompoundDrawables(
                new StudioIcon(timing == 0 ? MARKER : PULSE, timing == 0 ? MUTED : ORANGE, dp(15)),
                null,
                null,
                null);
    }

    private void effects() {
        if (filters.getChildCount() == 1) {
            sync = label("", MUTED);
            sync.setCompoundDrawablePadding(dp(3));
            sync.setPadding(dp(6), 0, dp(5), 0);
            sync.setOnClickListener(v -> chooseTiming());
            filters.addView(sync, dp(68), -1);
            filters.addView(
                    icon(
                            a,
                            LAYERS,
                            tr("FX stack", "Мои FX"),
                            LILAC,
                            0,
                            19,
                            () -> p.visual(a.tools::effects)),
                    dp(38),
                    -1);
        }
        updateTiming();
        groupRail.removeAllViews();
        String[] names = {
            tr("Camera", "Камера"),
            tr("Anime", "Аниме"),
            tr("Signal", "Сигнал"),
            tr("Cinema", "Кино"),
            "Shake",
            "Drag",
            tr("Digital", "Цифра"),
            tr("Combos", "Комбо"),
            "★"
        };
        int[] order = {ALL, 4, COMBOS, 5, 6, SAVED, 1, 0, 2, 3};
        for (int id : order) {
            String name = id < 0 ? tr("All", "Все") : names[id];
            boolean current = id == category;
            TextView v = label(name, current ? INK : MUTED);
            v.setPadding(dp(12), 0, dp(12), 0);
            v.setMinWidth(dp(42));
            v.setBackground(ripple(a, current ? LILAC : 0, 12));
            v.setSelected(current);
            v.setFocusable(true);
            v.setContentDescription(id == SAVED ? tr("Favorites", "Избранное") : name);
            v.setOnClickListener(click -> openFX(id, timing));
            groupRail.addView(v, -2, -1);
            if (current)
                groups.post(
                        () -> {
                            if (v.getParent() != groupRail) return;
                            if (v.getLeft() < groups.getScrollX()
                                    || v.getRight() > groups.getScrollX() + groups.getWidth())
                                groups.scrollTo(Math.max(0, v.getLeft() - dp(18)), 0);
                        });
        }
        if (category == COMBOS || category == SAVED || category == ALL) {
            for (int i = CutCombo.ALL.length - 1; i >= 0; i--) {
                CutCombo combo = CutCombo.ALL[i];
                if (category == SAVED && !stars.contains("combo/" + combo.name())) continue;
                if (category == ALL
                        && combo != CutCombo.JUGG
                        && combo != CutCombo.DRAG_EDIT
                        && combo != CutCombo.JERK) continue;
                effectCard(
                        combo.label(),
                        combo.parts[0].style(),
                        combo,
                        () -> p.fx.stamp(null, combo, timing));
            }
        }
        for (int block : new int[] {4, 5, 6, 1, 0, 2, 3}) {
            for (CutStyle style : CutStyle.ALL) {
                int group = style.shake() ? 4 : style.ordinal() / 6;
                if (group != block) continue;
                if (category == SAVED && !stars.contains("style/" + style.name())) continue;
                if (category >= 0 && category != SAVED && category != group) continue;
                effectCard(style.label(), style, () -> p.fx.stamp(style, null, timing));
            }
        }
        if (category == SAVED && stars.isEmpty()) {
            TextView hint =
                    label(
                            tr(
                                    "Hold an effect to save it here",
                                    "Удерживай FX, чтобы добавить сюда"),
                            MUTED);
            row.addView(hint, dp(224), -1);
        }
        action(
                GRID,
                tr("Collections", "Категории"),
                LILAC,
                () -> a.choices(tr("FX collection", "Набор FX"), names, i -> openFX(i, timing)));
        action(PULSE, tr("FX timing", "По битам"), ORANGE, this::chooseTiming);
        action(LAYERS, tr("FX stack", "Мои FX"), LILAC, () -> p.visual(a.tools::effects));
        action(MAGIC, tr("Library", "Библиотека"), MINT, () -> p.visual(a.tools::library));
    }

    private void rateButton(double v) {
        String label = ClipSpeedPanel.label(v);
        LinearLayout card = item(label, v < 1 ? 57 : 49, SURFACE, () -> a.clipSpeed.quick(v));
        TextView rate = label(label, WHITE);
        rate.setTag(v);
        if (Build.VERSION.SDK_INT >= 26)
            rate.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        rate.setTextSize(15);
        card.addView(rate, -1, -1);
        rateButtons.add(rate);
    }

    private void speedState() {
        if (rateButtons.isEmpty()) return;
        JSONObject c = a.clip();
        double value = ClipSpeed.supported(c) ? ClipSpeed.rate(c) : -1;
        if (displayedRate == value) return;
        displayedRate = value;
        boolean preset = false;
        for (TextView rate : rateButtons) {
            boolean selected = (double) rate.getTag() == value;
            preset |= selected;
            View card = (View) rate.getParent();
            card.setSelected(selected);
            card.setBackground(ripple(a, selected ? TEAL : SURFACE, 13));
            rate.setTextColor(selected ? INK : WHITE);
        }
        if (customRate != null) {
            boolean custom = value > 0 && !preset;
            customRate.setText(custom ? ClipSpeedPanel.label(value) : tr("Custom", "Своя"));
            customRate.setTextColor(custom ? TEAL : WHITE);
        }
    }

    private void velocity() {
        for (double rate : ClipSpeedPanel.FAST) rateButton(rate);
        customRate = action(SLIDERS, tr("Custom", "Своя"), TEAL, a.clipSpeed::custom);
        for (double rate : ClipSpeedPanel.OTHER) rateButton(rate);
        action(VELOCITY, tr("Speed settings", "Настройки скорости"), TEAL, a.clipSpeed::show);
        action(SPLIT, "Twixtor", MINT, () -> p.visual(() -> CutScenes.open(a)));
        action(SLIDERS, tr("Curve", "Кривая"), TEAL, p::speed);
        for (CutVelocity curve : CutVelocity.values()) {
            LinearLayout card = item(curve.label(), 79, SURFACE, () -> p.velocity(curve));
            card.addView(new Wave(a, curve), new LinearLayout.LayoutParams(-1, 0, 1));
            card.addView(label(curve.label(), WHITE), -1, dp(19));
        }
        action(UNDO, tr("Reverse", "Реверс"), ORANGE, p::reverse);
        action(LOOP, tr("Stutter", "Повтор"), LILAC, () -> p.repeat(false));
        action(RECORD, tr("Hold frame", "Стоп-кадр"), LILAC, () -> p.repeat(true));
    }

    /** Remember when the finger landed. Android handles clicks, scrolling and accessibility. */
    private final class BeatKey extends LinearLayout {
        private int contact = -1;
        private int gesture;

        BeatKey() {
            super(CutDeck.this.a);
            setOrientation(VERTICAL);
            setOnClickListener(
                    v -> {
                        int at = contact;
                        contact = -1;
                        owner.tap(v, at);
                    });
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                gesture++;
                contact = a.playing ? a.beatFrame(event.getEventTime()) : a.frame;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                contact = -1;
            }
            boolean handled = super.dispatchTouchEvent(event);
            if (action == MotionEvent.ACTION_UP && contact >= 0) {
                // A long press or a release outside the key can end without a click.
                // Clear after Android's queued click, leaving a newer gesture intact.
                int finished = gesture;
                post(
                        () -> {
                            if (gesture == finished) contact = -1;
                        });
            }
            return handled;
        }
    }

    void transportKey(LinearLayout transport) {
        BeatKey mark = new BeatKey();
        mark.setFocusable(true);
        mark.setBackground(ripple(a, 0xff392a25, 14));
        mark.setContentDescription(tr("Mark beat", "Отметить бит"));
        android.widget.ImageView glyph = new android.widget.ImageView(a);
        glyph.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        glyph.setImageDrawable(new StudioIcon(PULSE, ORANGE, dp(21)));
        mark.addView(glyph, -1, -1);
        mark.setOnLongClickListener(
                v -> {
                    setTab(2);
                    return true;
                });
        a.weight(transport, mark);
    }

    void pulse(View v) {
        rhythm.invalidate();
        if (v == rhythm || v == a.strip || !motion(a)) return;
        v.animate().cancel();
        v.setScaleX(.88f);
        v.setScaleY(.88f);
        v.animate()
                .scaleX(1)
                .scaleY(1)
                .setDuration(185)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.7f))
                .start();
    }

    private void beats() {
        LinearLayout tap = new BeatKey();
        styleItem(tap, tr("Tap to mark a beat", "Поставить бит касанием"), 87, 0xff463128);
        taps = label("", ORANGE);
        taps.setCompoundDrawables(null, new StudioIcon(PULSE, ORANGE, dp(22)), null, null);
        taps.setCompoundDrawablePadding(dp(4));
        tap.addView(taps, -1, -1);
        action(RECORD, tr("Tap 3·2·1", "Запись 3·2·1"), ORANGE, p::record);
        action(MAGIC, tr("Auto beats", "Автобиты"), TEAL, p::detect);
        action(SHAKE, tr("Beat shake", "Шейк в бит"), ORANGE, () -> openFX(4, 3));
        action(SLIDERS, tr("Detection", "Анализ"), TEAL, p::detection);
        action(MUSIC, tr("Track", "Музыка"), LILAC, p::musicPicker);
        action(REWIND, tr("−1 frame", "−1 кадр"), MINT, () -> p.moveBeat(-1));
        action(ADVANCE, tr("+1 frame", "+1 кадр"), MINT, () -> p.moveBeat(1));
        action(TRASH, tr("Remove beat", "Убрать бит"), RED, () -> p.moveBeat(0));
        action(SPLIT, tr("Auto cut", "Нарезка"), MINT, p::beatCuts);
        action(SPARK, tr("Beat FX", "FX по битам"), LILAC, p::beatEffects);
        action(GRID, tr("Tempo grid", "Сетка BPM"), TEAL, a.lab::tempo);
        action(REWIND, tr("Prev mark", "Назад"), MUTED, () -> p.jump(-1, true));
        action(ADVANCE, tr("Next mark", "Вперёд"), MUTED, () -> p.jump(1, true));
        action(
                StudioIcon.Kind.AUDIO,
                tr("Add audio", "Звук"),
                TEAL,
                () -> a.pick(TimelineActivity.AUDIO));
        action(MARKER, tr("Markers", "Метки"), MINT, a::markers);
        action(TRASH, tr("Clear beats", "Очистка"), RED, p::clearTaps);
        action(INFO, tr("Gestures", "Жесты"), MUTED, p::help);
    }

    void tapState() {
        if (taps == null) return;
        rhythm.invalidate();
        int n = 0;
        for (int i = 0; i < a.project.markers.length(); i++)
            if (a.project.markers.optJSONObject(i).optBoolean("cutTap")) n++;
        taps.setText(String.format(AppLanguage.locale(), tr("Tap  ·  %d", "Бит  ·  %d"), n));
    }

    private void transitions() {
        action(SLIDERS, tr("Edit join", "Стык"), TEAL, () -> p.joint(null));
        for (int i = 0; i < TimelineLooks.CUT_TRANSITIONS.length; i++) {
            int id = i + TimelineLooks.CUT_BASE;
            effectCard(
                    TimelineLooks.transitionName(id),
                    TimelineLooks.CUT_TRANSITIONS[i],
                    () -> p.transition(id));
        }
        action(MORE, tr("All joins", "Все стыки"), MINT, () -> p.visual(a.tools::transitions));
        action(TRASH, tr("Remove", "Удалить"), RED, p::removeTransition);
    }

    private void more() {
        action(LAYERS, tr("Layers", "Слои"), LILAC, a::layers);
        action(FIT, tr("Full screen", "На весь экран"), MINT, a::fullscreen);
        action(OVERLAY, tr("Graphics", "Графика"), LILAC, a.graphics::shelf);
        action(WHEELS, tr("Color", "Цвет"), ORANGE, () -> p.visual(a.tools::color));
        action(MOTION, tr("Motion", "Движение"), MINT, () -> p.visual(a.tools::motion));
        action(MASK, tr("Mask", "Маска"), LILAC, () -> p.visual(a.tools::mask));
        action(BRAND, "Nodes", MINT, () -> p.visual(a.tools::clipGraph));
        action(MAGIC, tr("Scenes", "Сцены"), TEAL, a.scenes::open);
        action(LOOP, tr("Loop A–B", "Цикл A–B"), TEAL, p::loopControls);
        action(
                StudioIcon.Kind.AUDIO,
                tr("Audio mixer", "Микшер"),
                TEAL,
                () -> new SoundPanel(a).show());
        action(LAYERS, tr("Tracks", "Дорожки"), MINT, a::tracks);
        action(SNAP, tr("Snapping", "Привязка"), LILAC, p::snap);
        action(HISTORY, tr("History", "История"), MINT, a::history);
        action(SETTINGS, tr("Settings", "Настройки"), MUTED, a::settings);
        action(INFO, tr("Gestures", "Жесты"), TEAL, p::help);
    }

    void refresh() {
        speedState();
        if (timing == 4 && owner.loopForPlayback() == null) updateTiming();
        tapState();
    }

    void resume() {
        if (samples.isEmpty()
                || !owner.active
                || a.destroyed
                || a.playing
                || a.sidebar.getVisibility() == View.VISIBLE) return;
        waiting = true;
        if (!a.rendering) picture(a.monitor.picture);
    }

    /** Render cards on a worker from a small snapshot, never by seeking the playback decoder. */
    void picture(Bitmap original) {
        if (!waiting
                || a.playing
                || original == null
                || original.isRecycled()
                || !owner.active
                || a.destroyed
                || samples.isEmpty()
                || a.sidebar.getVisibility() == View.VISIBLE) return;
        waiting = false;
        int gen = ++generation;
        ArrayList<Sample> items = new ArrayList<>(samples);
        Bitmap src = Bitmap.createBitmap(150, 90, Bitmap.Config.ARGB_8888);
        float s = Math.max(150f / original.getWidth(), 90f / original.getHeight());
        float l = (150 - s * original.getWidth()) * .5f, t = (90 - s * original.getHeight()) * .5f;
        new Canvas(src)
                .drawBitmap(
                        original,
                        null,
                        new RectF(l, t, 150 - l, 90 - t),
                        new Paint(Paint.FILTER_BITMAP_FLAG));
        a.thumbnails.execute(
                () -> {
                    try {
                        GraphDocument doc = new GraphDocument();
                        GraphDocument.Node node = doc.add(GraphDocument.Type.TOP_IMPACT, 0, 0);
                        for (Sample sample : items) {
                            if (a.destroyed || generation != gen) break;
                            Bitmap img = thumbnail(src, node, sample);
                            a.main.post(
                                    () -> {
                                        if (!a.destroyed && generation == gen)
                                            sample.view.setImageBitmap(img);
                                        else if (img != src) img.recycle();
                                    });
                        }
                    } finally {
                        src.recycle();
                    }
                });
    }

    private static Bitmap thumbnail(Bitmap src, GraphDocument.Node node, Sample sample) {
        Bitmap img = src;
        CutCombo.Part[] parts = sample.combo == null ? null : sample.combo.parts;
        for (int p = 0; p < (parts == null ? 1 : parts.length); p++) {
            CutStyle style = parts == null ? sample.style : parts[p].style();
            node.setValue(0, style.ordinal());
            node.setValue(1, parts == null ? style.strength : parts[p].strength());
            node.setValue(3, .23f);
            node.setValue(6, style.angle);
            for (int i = 0; i < 3; i++)
                node.setValue(9 + i, ((style.tint >>> (16 - 8 * i)) & 255) / 255f);
            Bitmap next = TopEdit.apply(img, new GraphDocument.Step(node), 0);
            if (img != src && img != next) img.recycle();
            img = next;
        }
        return img == src ? src.copy(Bitmap.Config.ARGB_8888, false) : img;
    }

    private static final class Wave extends View {
        private final CutVelocity shape;
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path trace = new Path();

        Wave(TimelineActivity a, CutVelocity v) {
            super(a);
            shape = v;
            pen.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float density = getResources().getDisplayMetrics().density, pad = 5 * density;
            float w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
            if (w <= 0 || h <= 0) return;
            pen.setColor(0xff445365);
            pen.setStrokeWidth(density);
            c.drawLine(pad, pad + h * .52f, pad + w, pad + h * .52f, pen);
            trace.rewind();
            float max = 2;
            for (float q : shape.weights) max = Math.max(max, q);
            float prevY = 0, prevX = 0;
            for (int i = 0; i < shape.weights.length; i++) {
                float x = pad + w * i / (shape.weights.length - 1),
                        y = pad + h * (1 - shape.weights[i] / max);
                if (i == 0) trace.moveTo(x, y);
                else if (shape == CutVelocity.STEP) {
                    trace.lineTo(x, prevY);
                    trace.lineTo(x, y);
                } else trace.cubicTo((prevX + x) * .5f, prevY, (prevX + x) * .5f, y, x, y);
                prevY = y;
                prevX = x;
            }
            pen.setColor(TEAL);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(density * 1.7f);
            c.drawPath(trace, pen);
        }
    }
}
