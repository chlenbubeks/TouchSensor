package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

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

import java.util.ArrayList;

/** Thumb-reachable tool shelf. Only the active shelf is instantiated. */
final class CutDeck {
    private final CutWorkspace owner;
    private final TimelineActivity a;
    private final CutPanels p;
    LinearLayout root, tabs, row;
    HorizontalScrollView viewport;
    TextView taps, move;
    boolean moving;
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

    private record Sample(ImageView view, CutStyle style) {}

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
        root = a.layout(false);
        root.setVisibility(View.GONE);
        root.setBackgroundColor(PANEL);
        root.setPadding(0, dp(5), 0, dp(3));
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
        tabs.setPadding(dp(4), dp(6), dp(4), dp(1));
        root.addView(tabs, -1, dp(CutLayout.TAB));
        a.stack.addView(root, -1, dp(136));
    }

    void exit() {
        generation++;
        waiting = false;
        a.main.removeCallbacks(afterScrub);
        scroll[index] = viewport.getScrollX();
        samples.clear();
        row.removeAllViews();
        tabs.removeAllViews();
    }

    void open() {
        index = Math.max(0, Math.min(scroll.length - 1, index));
        setTab(index);
    }

    private void setTab(int next) {
        if (tabs.getChildCount() > 0) scroll[index] = viewport.getScrollX();
        index = next;
        tabs.removeAllViews();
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
            int color = index == i ? TEAL : MUTED;
            TextView v = label(names[i], color);
            v.setContentDescription(i == 1 ? tr("Impact effects", "Эффекты Cut Edit") : names[i]);
            v.setCompoundDrawables(null, new StudioIcon(icons[i], color, dp(19)), null, null);
            v.setCompoundDrawablePadding(dp(3));
            v.setSelected(index == i);
            v.setFocusable(true);
            v.setBackground(ripple(a, index == i ? 0xff1b3d3a : 0, 14));
            v.setOnClickListener(
                    clicked -> {
                        if (index == pos) viewport.smoothScrollTo(0, 0);
                        else setTab(pos);
                    });
            a.weight(tabs, v);
        }
        generation++;
        samples.clear();
        row.removeAllViews();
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
        card.setBackground(ripple(a, tone, 13));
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
        int width = Math.max(71, Math.min(112, 20 + title.length() * 6));
        LinearLayout card = item(title, width, SURFACE, run);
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
        LinearLayout card = item(name, 80, SURFACE, run);
        ImageView v = new ImageView(a);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(a.rounded(0xff192a3d, 10));
        v.setClipToOutline(true);
        v.setImageDrawable(new StudioIcon(SPARK, style.tint, dp(20)));
        card.addView(v, new LinearLayout.LayoutParams(-1, 0, 1));
        card.addView(label(name, WHITE), -1, dp(19));
        samples.add(new Sample(v, style));
    }

    private void effects() {
        String[] groups = {
            tr("All styles", "Все стили"),
            tr("Camera", "Камера"),
            tr("Anime", "Аниме"),
            tr("Signal", "Сигнал"),
            tr("Cinema", "Кино")
        };
        action(
                GRID,
                groups[category + 1],
                TEAL,
                () ->
                        a.choices(
                                tr("FX collection", "Набор FX"),
                                groups,
                                i -> {
                                    category = i - 1;
                                    setTab(1);
                                    scroll[1] = 0;
                                }));
        action(LAYERS, tr("FX stack", "Мои FX"), LILAC, () -> p.visual(a.tools::effects));
        action(MAGIC, tr("Combos", "Комбо"), ORANGE, p.fx::combos);
        for (CutStyle style : CutStyle.ALL) {
            if (category >= 0 && style.ordinal() / 6 != category) continue;
            effectCard(style.label(), style, () -> p.addEffect(style));
        }
        action(MAGIC, tr("Library", "Библиотека"), MINT, () -> p.visual(a.tools::library));
    }

    private void velocity() {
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
                contact = a.playing ? a.playbackFrame(event.getEventTime()) : a.frame;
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

    private void beats() {
        LinearLayout tap = new BeatKey();
        styleItem(tap, tr("Tap to mark a beat", "Поставить бит касанием"), 87, 0xff463128);
        taps = label("", ORANGE);
        taps.setCompoundDrawables(null, new StudioIcon(PULSE, ORANGE, dp(22)), null, null);
        taps.setCompoundDrawablePadding(dp(4));
        tap.addView(taps, -1, -1);
        action(MUSIC, tr("Find beats", "Найти биты"), TEAL, p::detect);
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
        action(TRASH, tr("Clear taps", "Убрать тапы"), RED, p::clearTaps);
    }

    void tapState() {
        if (taps == null) return;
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
                            CutStyle style = sample.style;
                            node.setValue(0, style.ordinal());
                            node.setValue(1, style.strength);
                            node.setValue(3, .23f);
                            node.setValue(6, style.angle);
                            for (int i = 0; i < 3; i++)
                                node.setValue(9 + i, ((style.tint >>> (16 - 8 * i)) & 255) / 255f);
                            Bitmap img = TopEdit.apply(src, new GraphDocument.Step(node), 0);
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
