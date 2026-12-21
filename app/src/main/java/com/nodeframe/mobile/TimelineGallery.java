package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.content.*;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

import org.json.*;

import java.util.*;
import java.util.function.Supplier;

/** A contact sheet for the selected frame. Only visible cards occupy the thumbnail worker. */
final class TimelineGallery {
    static final class State {
        int tab;
        String query = "";
        int scroll;
    }

    private final TimelineActivity a;
    private final TimelineTools tools;
    private final State state;
    private final JSONObject clip;
    private final JSONArray stack;
    private final int offset, length, fps;
    private int at;
    private final SharedPreferences prefs;
    private final ArrayList<Item> items = new ArrayList<>();
    private final List<TextView> tabs = new ArrayList<>();
    private final String[] groups = {
        tr("All", "Все"),
        "★",
        tr("My presets", "Свои"),
        tr("Region", "Область"),
        tr("Repair", "Коррекция"),
        tr("Blur", "Размытие"),
        tr("Framing", "Кадр"),
        tr("Camera", "Камера"),
        tr("Color", "Цвет"),
        tr("Light", "Свет"),
        tr("Art", "Стиль"),
        tr("Optics", "Оптика"),
        tr("Glitch", "Глитч"),
        tr("Detail", "Детали")
    };
    private Bitmap frame;
    private LinearLayout body, grid;
    private HorizontalScrollView categories;
    private EditText input;
    private TextView title;
    private volatile Card holding;
    private volatile int generation;
    private int columns;

    private record Item(
            String id, String name, String terms, int tab, Supplier<JSONObject> factory) {}

    TimelineGallery(TimelineTools tools, State state) {
        this.tools = tools;
        this.a = tools.a;
        this.state = state;
        clip = a.clip();
        stack = clip.optJSONArray("fx");
        length = len(clip);
        offset = clip.optInt("timeOffset");
        at = offset + local(clip, a.frame);
        fps = a.project.fps;
        prefs = a.getSharedPreferences("timeline-gallery", Context.MODE_PRIVATE);
    }

    private void collect() {
        for (int i = 0; i < TimelineLooks.EN.length; i++) {
            int id = (i + TimelineLooks.EDIT_BASE) % TimelineLooks.EN.length;
            items.add(
                    new Item(
                            "look-" + id,
                            TimelineLooks.name(id),
                            TimelineLooks.terms(id),
                            TimelineLooks.group(id) + 3,
                            () -> TimelineLooks.make(id, offset, length)));
        }
        for (GraphDocument.Type type : TimelineGraph.LIBRARY)
            items.add(
                    new Item(
                            type.name(),
                            type.title(),
                            type.title() + " " + type.name().replace('_', ' '),
                            TimelineLooks.group(type) + 8,
                            () -> TimelineGraph.make(type, false)));
        JSONObject own = a.store.effects();
        for (Iterator<String> it = own.keys(); it.hasNext(); ) {
            String key = it.next();
            if (own.optJSONObject(key) != null)
                items.add(
                        new Item(
                                "user-" + key,
                                key,
                                key,
                                2,
                                () -> TimelineLooks.paste(own.optJSONObject(key), offset, length)));
        }
    }

    private boolean starred(Item i) {
        return prefs.getBoolean(i.id, false);
    }

    void open() {
        a.pause();
        if (!active(clip, a.frame)) {
            a.seek(start(clip));
            a.strip.follow();
        }
        collect();
        frame = a.monitor.picture;
        a.panel(tr("Effects", "Эффекты"));
        body = a.inspector;
        a.gallery = this;
        title = (TextView) a.panelHead.getChildAt(0);
        if (stack.length() > 0)
            a.action("‹ " + tr("Effect stack", "Цепочка эффектов"), tools::effects);
        else if (tools.copiedFx != null)
            a.panelHead.addView(
                    icon(
                            a,
                            COPY,
                            tr("Paste", "Вставить"),
                            MINT,
                            0,
                            18,
                            () -> apply(TimelineLooks.paste(tools.copiedFx, offset, length))),
                    a.panelHead.getChildCount() - 1,
                    new LinearLayout.LayoutParams(a.dp(33), a.dp(36)));
        a.panelHead.addView(
                icon(a, SEARCH, tr("Search", "Поиск"), MINT, 0, 19, this::search),
                a.panelHead.getChildCount() - 1,
                new LinearLayout.LayoutParams(a.dp(34), a.dp(36)));
        LinearLayout header = a.layout(false);
        a.filters = header;
        header.setPadding(a.dp(6), 0, a.dp(9), a.dp(5));
        a.sidebar.addView(header, 1, new LinearLayout.LayoutParams(-1, -2));
        input = new EditText(a);
        input.setTextSize(13);
        input.setTextColor(WHITE);
        input.setHintTextColor(MUTED);
        input.setBackground(a.rounded(SOFT, 10));
        input.setPadding(a.dp(10), 0, a.dp(10), 0);
        input.setHint(tr("Search all effects", "Поиск по эффектам"));
        input.setSingleLine(true);
        input.setText(state.query);
        input.setImeOptions(
                EditorInfo.IME_FLAG_NO_EXTRACT_UI
                        | EditorInfo.IME_FLAG_NO_FULLSCREEN
                        | EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener(
                (v, id, e) -> {
                    hideKeyboard();
                    return true;
                });
        input.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int f, int c, int af) {}

                    public void onTextChanged(CharSequence s, int f, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        if (!live()) return;
                        state.query = s.toString().trim();
                        state.tab = 0;
                        state.scroll = 0;
                        redraw();
                    }
                });
        header.addView(input, -1, a.dp(34));
        input.setVisibility(state.query.isEmpty() ? View.GONE : View.VISIBLE);
        categories = new HorizontalScrollView(a);
        categories.setHorizontalScrollBarEnabled(false);
        LinearLayout line = a.layout(true);
        categories.addView(line);
        header.addView(categories, -1, a.dp(36));
        for (int i = 0; i < groups.length; i++) {
            int index = i;
            TextView chip =
                    a.button(
                            groups[i],
                            false,
                            () -> {
                                hideKeyboard();
                                input.setVisibility(View.GONE);
                                if (!state.query.isEmpty()) input.setText("");
                                state.tab = index;
                                state.scroll = 0;
                                redraw();
                            });
            chip.setTextSize(i == 1 ? 16 : 12);
            chip.setMinHeight(0);
            chip.setMinWidth(a.dp(35));
            chip.setPadding(a.dp(10), 0, a.dp(10), 0);
            if (i == 1) chip.setContentDescription(tr("Favorites", "Избранное"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(30));
            lp.rightMargin = a.dp(5);
            line.addView(chip, lp);
            tabs.add(chip);
        }
        grid = a.layout(false);
        a.row(grid, -1);
        grid.addOnLayoutChangeListener(
                (v, l, t, r, b, x, y, x2, y2) -> {
                    int desired = r - l >= a.dp(370) ? 3 : 2;
                    if (live() && columns != desired) {
                        columns = desired;
                        grid.post(
                                () -> {
                                    if (live()) redraw();
                                });
                    }
                });
        columns = 2;
        redraw();
        body.addOnAttachStateChangeListener(
                new View.OnAttachStateChangeListener() {
                    public void onViewAttachedToWindow(View view) {}

                    public void onViewDetachedFromWindow(View view) {
                        generation++;
                        holding = null;
                        hideKeyboard();
                    }
                });
    }

    void observe(Bitmap picture, int frameIndex) {
        if (!live() || picture == null || frame == picture) return;
        frame = picture;
        at = offset + local(clip, frameIndex);
        state.scroll = a.properties.getScrollY();
        grid.removeCallbacks(reload);
        grid.postDelayed(reload, 115);
    }

    final Runnable reload =
            () -> {
                if (live() && holding == null) redraw();
            };

    boolean live() {
        return !a.destroyed && a.inspector == body && a.filters != null && clip == a.clip();
    }

    private void hideKeyboard() {
        if (input != null && input.hasFocus()) {
            a.getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(input.getWindowToken(), 0);
            input.clearFocus();
        }
    }

    private void search() {
        if (input.getVisibility() == View.VISIBLE) {
            hideKeyboard();
            input.setVisibility(View.GONE);
            input.setText("");
            return;
        }
        input.setVisibility(View.VISIBLE);
        input.requestFocus();
        input.post(() -> a.getSystemService(InputMethodManager.class).showSoftInput(input, 0));
    }

    private void redraw() {
        if (!live()) return;
        generation++;
        holding = null;
        a.monitor.audition = null;
        a.monitor.invalidate();
        grid.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            TextView v = tabs.get(i);
            v.setBackground(ripple(a, i == state.tab ? MINT : SOFT, 14));
            v.setTextColor(i == state.tab ? INK : i == 1 ? ORANGE : WHITE);
        }
        categories.post(
                () -> {
                    if (live()) {
                        View v = tabs.get(state.tab);
                        categories.smoothScrollTo(
                                Math.max(0, v.getLeft() - categories.getWidth() / 3), 0);
                    }
                });
        String query = state.query.toLowerCase(Locale.ROOT);
        int count = 0;
        LinearLayout line = null;
        for (Item item : items) {
            if (state.tab == 1 ? !starred(item) : state.tab != 0 && state.tab != item.tab) continue;
            if (!item.terms
                    .toLowerCase(Locale.ROOT)
                    .replace('ё', 'е')
                    .contains(query.replace('ё', 'е'))) continue;
            if (count % columns == 0) {
                line = a.layout(true);
                grid.addView(line, -1, a.dp(124));
            }
            cell(a, line, new Card(item), 117, 7);
            count++;
        }
        while (count % columns != 0 && line.getChildCount() < columns)
            cell(a, line, new Space(a), 117, 7);
        title.setText(
                String.format(AppLanguage.locale(), "%s  ·  %d", tr("Effects", "Эффекты"), count));
        String tip =
                count == 0
                        ? (state.tab == 1
                                ? tr(
                                        "Tap a star to save an effect here.",
                                        "Нажми звезду на эффекте, чтобы добавить его сюда.")
                                : state.tab == 2
                                        ? tr(
                                                "Save a preset from any effect.",
                                                "Сохрани пресет в настройках эффекта.")
                                        : tr("No matches", "Совпадений нет"))
                        : tr(
                                "Tap to apply. Hold to preview. Cost is estimated.",
                                "Нажми для применения. Удерживай для просмотра. Нагрузка"
                                        + " примерная.");
        TextView t = a.text(tip, 11, MUTED);
        t.setPadding(a.dp(6), a.dp(8), a.dp(6), a.dp(10));
        grid.addView(t, -1, -2);
        int scroll = state.scroll;
        a.properties.post(
                () -> {
                    if (live()) a.properties.scrollTo(0, scroll);
                });
    }

    private void apply(JSONObject spec) {
        if (!live()) return;
        hideKeyboard();
        state.scroll = a.properties.getScrollY();
        stack.put(spec);
        a.changed();
        tools.effectAt(stack.length() - 1);
    }

    private Bitmap process(Bitmap src, JSONObject spec, int width, int time) {
        if (src == null) return null;
        float scale = width / (float) Math.max(src.getWidth(), src.getHeight());
        int h = Math.max(2, Math.round(scale * src.getHeight()));
        width = Math.max(2, Math.round(scale * src.getWidth()));
        Bitmap scaled = Bitmap.createScaledBitmap(src, width, h, true);
        try (TimelineGraph g = new TimelineGraph(a, spec)) {
            Bitmap out = g.render(scaled, null, 0, time, fps, null, null);
            float mix = clamp(value(spec, "mix", 1, time, null));
            return mix >= 1
                    ? out
                    : MontagePixels.blend(scaled, out, Montage.Transition.DISSOLVE, mix, 0);
        } catch (Exception e) {
            return null;
        }
    }

    private class Card extends FrameLayout {
        final Item item;
        final ImageView picture;
        final TextView cost, star;
        boolean requested;
        final int version;

        Card(Item i) {
            super(a);
            item = i;
            version = generation;
            setClipToOutline(true);
            setBackground(a.rounded(SURFACE, 13));
            setForeground(ripple(a, 0, 13));
            picture = new ImageView(a);
            picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
            picture.setBackgroundColor(TINT);
            addView(picture, new FrameLayout.LayoutParams(-1, a.dp(63)));
            TextView text = a.text(i.name, 12, WHITE);
            text.setTypeface(MEDIUM);
            text.setMaxLines(2);
            text.setIncludeFontPadding(false);
            text.setGravity(Gravity.CENTER_VERTICAL);
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setPadding(a.dp(7), 0, a.dp(5), 0);
            FrameLayout.LayoutParams label = new FrameLayout.LayoutParams(-1, a.dp(33));
            label.topMargin = a.dp(64);
            addView(text, label);
            cost = a.text("", 10, MUTED);
            cost.setPadding(a.dp(7), 0, 0, a.dp(3));
            addView(cost, new FrameLayout.LayoutParams(-1, a.dp(21), Gravity.BOTTOM));
            star = a.text("", 18, WHITE);
            star.setGravity(Gravity.CENTER);
            star.setBackground(ripple(a, 0x99090c18, 14));
            styleStar();
            FrameLayout.LayoutParams fav =
                    new FrameLayout.LayoutParams(a.dp(31), a.dp(31), Gravity.END | Gravity.TOP);
            fav.setMargins(0, a.dp(3), a.dp(3), 0);
            addView(star, fav);
            star.setOnClickListener(
                    v -> {
                        prefs.edit().putBoolean(i.id, !starred(i)).apply();
                        styleStar();
                        if (state.tab == 1) {
                            state.scroll = a.properties.getScrollY();
                            redraw();
                        }
                    });
            setOnClickListener(
                    v -> {
                        if (live())
                            try {
                                apply(item.factory.get());
                            } catch (RuntimeException error) {
                                a.fail(error);
                            }
                    });
            setOnLongClickListener(
                    v -> {
                        if (!live()) return false;
                        holding = this;
                        if (picture.getDrawable()
                                instanceof android.graphics.drawable.BitmapDrawable d) {
                            a.monitor.audition = d.getBitmap();
                            a.monitor.invalidate();
                        }
                        String saved = a.project.data.toString(), clipId = clip.optString("id");
                        int seekAt = Math.max(start(clip), Math.min(end(clip) - 1, a.frame));
                        a.worker.execute(
                                () -> {
                                    if (holding != this
                                            || version != generation
                                            || a.renderer == null
                                            || a.destroyed) return;
                                    try {
                                        Timeline temp = new Timeline(saved);
                                        list(temp.byId(clipId), "fx").put(item.factory.get());
                                        int[] dim = temp.settings().previewSize(480);
                                        Bitmap result =
                                                a.renderer.render(temp, seekAt, dim[0], dim[1]);
                                        a.main.post(
                                                () -> {
                                                    if (live()
                                                            && holding == this
                                                            && result != null) {
                                                        a.monitor.audition = result;
                                                        a.monitor.invalidate();
                                                    }
                                                });
                                    } catch (Exception error) {
                                        a.main.post(
                                                () -> {
                                                    if (holding == this && live()) a.fail(error);
                                                });
                                    }
                                });
                        return true;
                    });
            setContentDescription(i.name);
        }

        void styleStar() {
            boolean yes = starred(item);
            star.setText(yes ? "★" : "☆");
            star.setTextColor(yes ? ORANGE : WHITE);
            star.setContentDescription(
                    yes
                            ? tr("Remove favorite", "Убрать из избранного")
                            : tr("Favorite", "В избранное"));
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP
                    || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                if (holding == this) {
                    holding = null;
                    a.monitor.audition = null;
                    a.monitor.invalidate();
                }
            }
            return super.dispatchTouchEvent(e);
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            if (requested
                    || !live()
                    || version != generation
                    || !isShown()
                    || c.quickReject(0, 0, getWidth(), getHeight(), Canvas.EdgeType.AA)) return;
            requested = true;
            Bitmap src = frame;
            int time = at;
            a.thumbnails.execute(
                    () -> {
                        if (version != generation || a.destroyed) return;
                        JSONObject effect = item.factory.get();
                        String load = tools.cost(effect);
                        Bitmap result = process(src, effect, 160, time);
                        a.main.post(
                                () -> {
                                    if (!live() || version != generation) return;
                                    if (result != null) {
                                        picture.setImageBitmap(result);
                                        arrive(picture, 0, a.dp(3));
                                    }
                                    int color =
                                            load.equals(TimelineGraph.load(1))
                                                    ? TEAL
                                                    : load.equals(TimelineGraph.load(2))
                                                            ? MINT
                                                            : ORANGE;
                                    cost.setTextColor(color);
                                    cost.setText(load);
                                    glyph(cost, BAR, color, 12);
                                });
                    });
        }
    }
}
