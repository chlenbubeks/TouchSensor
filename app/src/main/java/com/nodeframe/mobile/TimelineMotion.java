package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.graphics.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

import org.json.*;

import java.util.*;

/** Motion layer browser, inspector and clip-wide transform controls. */
final class TimelineMotion {
    private final TimelineActivity a;
    private int tab;
    private boolean guides = true, autoKeys;

    TimelineMotion(TimelineActivity a) {
        this.a = a;
    }

    private void pair(String first, Runnable one, String second, Runnable two) {
        LinearLayout row = a.layout(true);
        cell(a, row, a.button(first, false, one), 39, 6);
        cell(a, row, a.button(second, false, two), 39, 6);
        a.row(row, 39);
    }

    private void param(
            JSONObject o,
            String key,
            String caption,
            float lo,
            float hi,
            float d,
            Runnable reload) {
        a.tools.param(o, key, caption, lo, hi, d, reload);
    }

    private void option(
            JSONObject o, String key, String title, String[] names, int fallback, Runnable reload) {
        int index = Math.max(0, Math.min(names.length - 1, o.optInt(key, fallback)));
        a.action(
                title + "   ·   " + names[index],
                () ->
                        a.choices(
                                title,
                                names,
                                k -> {
                                    put(o, key, k);
                                    a.changed();
                                    reload.run();
                                }));
    }

    private void toggle(JSONObject o, String key, String title, boolean def, Runnable reload) {
        boolean state = o.optBoolean(key, def);
        a.action(
                title + "   " + (state ? "✓" : "○"),
                state,
                () -> {
                    put(o, key, !state);
                    a.changed();
                    reload.run();
                });
    }

    private void easing(JSONObject o, String fallback, Runnable reload) {
        String[] names =
                AppLanguage.isRussian()
                        ? new String[] {
                            "Плавно", "Ускорение", "Замедление", "Линейно", "Пружина", "Отскок"
                        }
                        : MotionRig.EASE;
        int which =
                Math.max(0, Arrays.asList(MotionRig.EASE).indexOf(o.optString("ease", fallback)));
        String title = tr("Easing", "Кривая");
        a.action(
                title + "   ·   " + names[which],
                () ->
                        a.choices(
                                title,
                                names,
                                k -> {
                                    put(o, "ease", MotionRig.EASE[k]);
                                    a.changed();
                                    reload.run();
                                }));
    }

    private void repeat(JSONObject o, Runnable reload) {
        option(
                o,
                "repeat",
                tr("Repeat", "Повтор"),
                new String[] {
                    tr("Once", "Один раз"), tr("Loop", "Цикл"), tr("Ping-pong", "Туда-обратно")
                },
                0,
                reload);
    }

    void shelf() {
        a.pause();
        a.panel(tr("Motion graphics", "Моушн-графика"));
        String[] groups = {
            tr("Titles", "Текст"),
            tr("Shapes", "Фигуры"),
            tr("Patterns", "Узоры"),
            tr("Data", "Инфо"),
            tr("Saved", "Свои")
        };
        LinearLayout header = a.layout(true);
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = a.layout(true);
        scroll.addView(tabs);
        header.addView(scroll, -1, a.dp(38));
        header.setPadding(a.dp(6), 0, a.dp(8), a.dp(4));
        a.filters = header;
        a.sidebar.addView(header, 1, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < groups.length; i++) {
            int index = i;
            TextView label =
                    a.button(
                            groups[i],
                            tab == i,
                            () -> {
                                tab = index;
                                a.properties.scrollTo(0, 0);
                                shelf();
                            });
            label.setTextSize(12);
            label.setMinHeight(0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(32));
            lp.rightMargin = a.dp(5);
            tabs.addView(label, lp);
            if (tab == i)
                scroll.post(
                        () ->
                                scroll.scrollTo(
                                        Math.max(0, label.getLeft() - scroll.getWidth() / 3), 0));
        }
        int count = 0;
        LinearLayout line = null;
        if (tab == 4) {
            JSONObject library = a.store.graphics();
            ArrayList<String> names = new ArrayList<>();
            for (Iterator<String> it = library.keys(); it.hasNext(); ) names.add(it.next());
            Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
            for (String name : names) {
                JSONObject saved = library.optJSONObject(name);
                if (saved == null || saved.optJSONObject("art") == null) continue;
                if (count++ % 2 == 0) {
                    line = a.layout(true);
                    a.row(line, 106);
                }
                cell(
                        a,
                        line,
                        card(
                                name,
                                saved.optJSONObject("art"),
                                () -> place(null, saved),
                                () ->
                                        a.choices(
                                                name,
                                                new String[] {
                                                    tr("Insert", "Вставить"),
                                                    tr("Remove template", "Удалить шаблон")
                                                },
                                                i -> {
                                                    if (i == 0) place(null, saved);
                                                    else
                                                        a.choices(
                                                                tr(
                                                                        "Remove saved template?",
                                                                        "Удалить сохранённый"
                                                                            + " шаблон?"),
                                                                new String[] {
                                                                    tr("Cancel", "Отмена"),
                                                                    tr("Remove", "Удалить")
                                                                },
                                                                k -> {
                                                                    if (k == 1)
                                                                        try {
                                                                            a.store.saveGraphic(
                                                                                    name, null);
                                                                            shelf();
                                                                        } catch (Exception e) {
                                                                            a.fail(e);
                                                                        }
                                                                });
                                                })),
                        103,
                        6);
            }
            if (count % 2 != 0) cell(a, line, new Space(a), 103, 6);
            a.hint(
                    count == 0
                            ? tr(
                                    "Save a graphic from its inspector to use it in other"
                                        + " projects.",
                                    "Сохрани графику из её настроек для других проектов.")
                            : tr(
                                    "Hold a card to manage it.",
                                    "Удерживай карточку для действий с ней."));
        } else {
            for (int i = tab * 8; i < tab * 8 + 8; i++) {
                MotionClip.Template spec = MotionClip.LIBRARY[i];
                if (i % 2 == 0) {
                    line = a.layout(true);
                    a.row(line, 106);
                }
                cell(
                        a,
                        line,
                        card(
                                spec.label(),
                                MotionClip.settings(spec, a.project.fps),
                                () -> place(spec, null),
                                null),
                        103,
                        6);
            }
            a.hint(
                    tr(
                            "Tap to add a transparent layer at the playhead.",
                            "Касание добавляет прозрачный слой в позиции курсора."));
        }
    }

    private View card(String name, JSONObject art, Runnable click, Runnable hold) {
        LinearLayout panel = a.layout(false);
        panel.setBackground(a.rounded(SURFACE, 14));
        panel.setForeground(ripple(a, 0, 14));
        panel.setClipToOutline(true);
        panel.setContentDescription(name);
        panel.setOnClickListener(v -> click.run());
        if (hold != null)
            panel.setOnLongClickListener(
                    v -> {
                        hold.run();
                        return true;
                    });
        boolean animated = TimelineUI.motion(a);
        int fps = a.project.fps;
        View preview =
                new View(a) {
                    final Rect visible = new Rect();
                    final long opened = android.os.SystemClock.uptimeMillis();

                    @Override
                    protected void onDraw(Canvas canvas) {
                        if (!getLocalVisibleRect(visible)) {
                            if (animated && isAttachedToWindow() && isShown())
                                postInvalidateDelayed(250);
                            return;
                        }
                        canvas.drawColor(0xff101520);
                        int intro = Math.max(1, art.optInt("intro", fps));
                        int span = Math.max(fps * 2, Math.min(fps * 5, intro + fps));
                        int frame =
                                animated
                                        ? (int)
                                                ((android.os.SystemClock.uptimeMillis() - opened)
                                                        * fps
                                                        / 1000
                                                        % span)
                                        : intro;
                        if (animated && intro > span)
                            frame = (int) (intro * (frame / (float) span));
                        MotionArt.tile(
                                canvas,
                                art,
                                art.optInt("delay") + frame,
                                fps,
                                getWidth(),
                                getHeight());
                        if (animated && isAttachedToWindow() && isShown())
                            postInvalidateDelayed(67);
                    }
                };
        // Restart the preview if it scrolls back into the viewport.
        panel.addView(preview, -1, a.dp(73));
        TextView label = a.text(name, 11, WHITE);
        label.setSingleLine();
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setTypeface(MEDIUM);
        label.setPadding(a.dp(8), 0, a.dp(5), 0);
        panel.addView(label, -1, a.dp(30));
        return panel;
    }

    private void place(MotionClip.Template spec, JSONObject saved) {
        try {
            int length = saved == null ? a.project.fps * 4 : len(saved);
            if (a.frame > MAX - length) throw invalid();
            JSONObject c =
                    saved == null
                            ? MotionClip.add(a.project, spec, a.frame, length)
                            : MotionClip.insert(a.project, saved, a.frame);
            a.changed();
            a.select(c);
            // Show a readable moment while preserving the insertion point on the strip.
            JSONObject art = c.optJSONObject("art");
            int sample = art.optInt("delay") + Math.max(1, art.optInt("intro", a.project.fps) - 1);
            a.seek(start(c) + Math.min(len(c) - 1, Math.min(sample, 2 * a.project.fps)));
            a.strip.follow();
            edit();
        } catch (Exception e) {
            a.fail(e);
        }
    }

    private void textBox(JSONObject art, String field, String caption, boolean multi) {
        a.pause();
        Sheet dialog = new Sheet(a, caption, true);
        EditText edit = new EditText(a);
        edit.setTextColor(WHITE);
        edit.setHintTextColor(MUTED);
        edit.setBackground(a.rounded(SOFT, 13));
        edit.setTextSize(16);
        edit.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                        | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        edit.setSingleLine(!multi);
        if (multi) edit.setMaxLines(5);
        edit.setFilters(new InputFilter[] {new InputFilter.LengthFilter(multi ? 300 : 90)});
        edit.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        edit.setPadding(a.dp(11), a.dp(7), a.dp(11), a.dp(7));
        edit.setText(art.optString(field));
        edit.setSelectAllOnFocus(true);
        dialog.add(edit, multi ? 96 : 48);
        dialog.add(
                a.button(
                        tr("Apply", "Применить"),
                        true,
                        () -> {
                            String t = edit.getText().toString();
                            if (t.split("\\n", -1).length > 5) {
                                edit.setError(tr("Up to 5 lines", "До 5 строк"));
                                return;
                            }
                            JSONObject clip = a.clip();
                            if ("text".equals(field)
                                    && multi
                                    && !t.trim().isEmpty()
                                    && MotionClip.graphic(clip)
                                    && clip.optJSONObject("art") == art) {
                                String old = art.optString(field).replace('\n', ' ').trim();
                                String current = clip.optString("name");
                                MotionClip.Template spec =
                                        MotionClip.LIBRARY[
                                                MotionClip.index(art.optString("style"))];
                                if (current.equals(old)
                                        || current.equals(spec.english())
                                        || current.equals(spec.russian()))
                                    put(clip, "name", t.replace('\n', ' ').trim());
                            }
                            put(art, field, t);
                            dialog.dismiss();
                            a.changed();
                            edit();
                        }),
                42);
        dialog.show();
        edit.requestFocus();
        edit.post(
                () -> {
                    if (dialog.isShowing())
                        a.getSystemService(InputMethodManager.class).showSoftInput(edit, 0);
                });
    }

    private TextView swatch(JSONObject art, String key, String name) {
        TextView b =
                a.button(
                        name,
                        false,
                        () ->
                                a.chooseColor(
                                        col -> {
                                            put(art, key, col);
                                            a.changed();
                                            edit();
                                        }));
        android.graphics.drawable.GradientDrawable d = a.rounded(art.optInt(key), 6);
        d.setSize(a.dp(17), a.dp(17));
        d.setStroke(a.dp(1), 0x6affffff);
        b.setCompoundDrawablesWithIntrinsicBounds(d, null, null, null);
        b.setCompoundDrawablePadding(a.dp(6));
        return b;
    }

    private void save(JSONObject c) {
        a.input(
                tr("Template name", "Имя шаблона"),
                c.optString("name"),
                false,
                name -> {
                    if (name.isEmpty()) throw invalid();
                    Runnable write =
                            () -> {
                                try {
                                    JSONObject copy = parse(c.toString());
                                    put(copy, "name", name);
                                    a.store.saveGraphic(name, copy);
                                    a.message(
                                            tr(
                                                    "Saved in Graphics → Saved",
                                                    "Сохранено в «Графика → Свои»"));
                                } catch (Exception e) {
                                    a.fail(e);
                                }
                            };
                    if (a.store.graphics().has(name))
                        a.choices(
                                tr("Replace saved graphic?", "Заменить шаблон?"),
                                new String[] {tr("Cancel", "Отмена"), tr("Replace", "Заменить")},
                                i -> {
                                    if (i == 1) write.run();
                                });
                    else write.run();
                });
    }

    void edit() {
        JSONObject c = a.clip();
        if (!MotionClip.graphic(c)) return;
        JSONObject g = c.optJSONObject("art");
        String id = g.optString("style");
        int group = MotionClip.group(g);
        a.panel(MotionClip.LIBRARY[MotionClip.index(id)].label());
        pair(tr("‹ Clip", "‹ Клип"), a::inspect, tr("Motion", "Движение"), a.tools::motion);
        if (group == 0 || group == 3 && !id.equals("timer")) {
            boolean suffix = id.equals("counter") || id.equals("dial");
            String title = suffix ? tr("Suffix", "Суффикс") : tr("Text", "Текст");
            a.action(
                    title + "  ·  " + g.optString("text").replace('\n', ' '),
                    true,
                    () -> textBox(g, "text", title, group == 0));
            if (id.equals("lower") || id.equals("chapter"))
                a.action(
                        tr("Subtitle", "Подпись") + "  ·  " + g.optString("sub"),
                        () -> textBox(g, "sub", tr("Subtitle", "Подпись"), false));
        }
        pair(
                tr("Position", "На кадре"),
                () -> handles(false, this::edit),
                tr("Path", "Траектория"),
                () -> handles(true, this::edit));
        pair(
                tr("Repeater", "Повторитель"),
                this::repeater,
                tr("Play from start", "С начала"),
                () -> restart(c, true));
        LinearLayout colors = a.layout(true);
        cell(a, colors, swatch(g, "color", tr("Color", "Цвет")), 39, 6);
        if (group != 1 || id.equals("ring") || id.equals("cross"))
            cell(a, colors, swatch(g, "accent", tr("Accent", "Акцент")), 39, 6);
        a.row(colors, 39);
        param(g, "size", tr("Size", "Размер"), .015f, 1.1f, .2f, this::edit);
        if (group == 0 || group == 3) {
            option(
                    g,
                    "font",
                    tr("Font", "Шрифт"),
                    new String[] {"Black", "Sans", "Serif", "Mono", "Condensed", "Light"},
                    0,
                    this::edit);
            toggle(g, "italic", tr("Italic", "Курсив"), false, this::edit);
        }
        if (group == 0) {
            option(
                    g,
                    "align",
                    tr("Alignment", "Выравнивание"),
                    new String[] {
                        tr("Left", "Слева"), tr("Center", "По центру"), tr("Right", "Справа")
                    },
                    1,
                    this::edit);
            param(
                    g,
                    "spacing",
                    tr("Letter spacing", "Межбуквенный интервал"),
                    -.1f,
                    .4f,
                    0,
                    this::edit);
            param(
                    g,
                    "leading",
                    tr("Line spacing", "Межстрочный интервал"),
                    .5f,
                    2,
                    1.14f,
                    this::edit);
            param(g, "stroke", tr("Outline", "Обводка"), 0, .12f, 0, this::edit);
            if (!id.equals("outline"))
                param(g, "shadow", tr("Shadow offset", "Отступ тени"), 0, .2f, 0, this::edit);
            if (!Arrays.asList("outline", "tracking", "wipe", "type").contains(id))
                param(g, "stagger", tr("Stagger", "Задержка букв"), 0, .95f, .64f, this::edit);
        } else if (group == 1) {
            if (!id.equals("cross"))
                param(
                        g,
                        "stroke",
                        tr("Stroke · 0 = fill for closed shapes", "Контур · 0 = заливка фигур"),
                        0,
                        .22f,
                        0,
                        this::edit);
            if (!id.equals("cross") && !id.equals("ring"))
                param(g, "width", tr("Width", "Ширина"), .1f, 3, 1, this::edit);
            if (id.equals("box"))
                param(g, "round", tr("Corner radius", "Скругление"), 0, 1, .33f, this::edit);
            if (id.equals("star") || id.equals("polygon"))
                param(g, "points", tr("Points", "Вершины"), 3, 24, 5, this::edit);
            if (id.equals("star"))
                param(
                        g,
                        "inset",
                        tr("Inner radius", "Внутренний радиус"),
                        .05f,
                        1,
                        .46f,
                        this::edit);
            if (id.equals("arrow"))
                param(g, "head", tr("Arrowhead", "Наконечник"), .1f, 2, 1, this::edit);
            if (id.equals("ring") || id.equals("arrow") || id.equals("underline"))
                param(g, "trim", tr("Trim end", "Длина линии"), 0, 1, 1, this::edit);
            if (id.equals("ring")) {
                param(g, "offset", tr("Start turn", "Начало оборота"), 0, 1, 0, this::edit);
                toggle(g, "tip", tr("Tip dot", "Точка на конце"), true, this::edit);
            }
        } else if (group == 2) {
            param(
                    g,
                    "count",
                    tr("Copies", "Количество"),
                    2,
                    id.equals("dots") || id.equals("ribbon") ? 32 : 96,
                    12,
                    this::edit);
            param(g, "spread", tr("Spread", "Размах"), .05f, 2, 1, this::edit);
            param(g, "weight", tr("Thickness", "Толщина"), .1f, 3, 1, this::edit);
            if (id.equals("bars"))
                a.hint(
                        tr(
                                "Bass, mids and treble add height to the moving bars.",
                                "Бас, средние и высокие частоты добавляют высоту движущимся"
                                    + " столбцам."));
        } else if (Arrays.asList("counter", "timer", "dial", "meter").contains(id)) {
            param(
                    g,
                    "from",
                    id.equals("timer") ? tr("Seconds", "Секунды") : tr("Start value", "От"),
                    0,
                    120,
                    0,
                    this::edit);
            if (!id.equals("timer"))
                param(g, "to", tr("End value", "До"), 0, 1000, 100, this::edit);
        }
        a.section(tr("Timing", "Время"));
        if (!id.equals("timer")) {
            a.slider(
                    tr("Intro frames · 0 = instant", "Появление, кадры · 0 = сразу"),
                    0,
                    Math.max(1, len(c)),
                    g.optInt("intro"),
                    v -> put(g, "intro", Math.round(v)));
            easing(g, "Smooth", this::edit);
            repeat(g, this::edit);
            auto(g, "progress", tr("Manual progress", "Прогресс вручную"), this::edit);
        }
        a.slider(
                tr("Delay, frames", "Задержка, кадры"),
                0,
                Math.max(1, len(c) - 1),
                g.optInt("delay"),
                v -> put(g, "delay", Math.round(v)));
        if (group == 2 || Arrays.asList("echo", "type", "wave", "tag", "callout").contains(id)) {
            param(g, "speed", tr("Speed", "Скорость"), -3, 3, 1, this::edit);
            param(g, "phase", tr("Phase", "Фаза"), 0, 1, 0, this::edit);
        }
        if (Arrays.asList(
                        "tracking",
                        "wave",
                        "cascade",
                        "words",
                        "echo",
                        "underline",
                        "burst",
                        "dots",
                        "bars",
                        "spiral",
                        "ribbon")
                .contains(id))
            param(g, "amount", tr("Amplitude", "Амплитуда"), 0, 2, 1, this::edit);
        a.action(
                tr("+ Layer at same start", "+ Слой с того же кадра"),
                () -> {
                    restart(c, false);
                    shelf();
                });
        a.action(tr("Save as template", "Сохранить шаблон"), () -> save(c));
        a.action(tr("Clip effects", "Эффекты клипа"), a.tools::effects);
    }

    private void restart(JSONObject c, boolean play) {
        a.pause();
        a.seek(start(c));
        a.strip.follow();
        if (play) a.toggle();
    }

    private void repeater() {
        JSONObject c = a.clip();
        if (!MotionClip.graphic(c)) return;
        JSONObject art = c.optJSONObject("art"), r = art.optJSONObject("repeater");
        String title = tr("Repeater", "Повторитель");
        a.panel(title);
        pair(
                tr("‹ Graphic", "‹ Графика"),
                this::edit,
                tr("Play from start", "С начала"),
                () -> restart(c, true));
        String[] ids = {"Row", "Grid", "Ring", "Spiral"};
        String[] names =
                AppLanguage.isRussian() ? new String[] {"Ряд", "Сетка", "Кольцо", "Спираль"} : ids;
        LinearLayout row = null;
        for (int i = 0; i < ids.length; i++) {
            int index = i;
            if (i % 2 == 0) {
                row = a.layout(true);
                a.row(row, 40);
            }
            cell(
                    a,
                    row,
                    a.button(
                            names[i],
                            r != null && ids[i].equals(r.optString("layout")),
                            () -> {
                                if (r == null) {
                                    boolean type =
                                            MotionClip.group(art) == 0
                                                    || MotionClip.group(art) == 3;
                                    put(
                                            art,
                                            "repeater",
                                            obj(
                                                    "copies",
                                                    index == 1 ? 12 : index == 0 ? 5 : 8,
                                                    "columns",
                                                    4,
                                                    "zoom",
                                                    type ? .15 : index == 0 ? .33 : .31,
                                                    "spread",
                                                    index == 0 ? .42 : .33,
                                                    "lag",
                                                    Math.min(3, a.project.fps / 12)));
                                }
                                put(child(art, "repeater"), "layout", ids[index]);
                                a.changed();
                                repeater();
                            }),
                    40,
                    6);
        }
        if (r == null) {
            a.hint(
                    tr(
                            "Choose an arrangement. All copies share one editable graphic.",
                            "Выбери расположение. Все копии меняются вместе с исходной графикой."));
            return;
        }
        a.action(
                        tr("Remove repeater", "Убрать повторитель"),
                        () -> {
                            art.remove("repeater");
                            a.changed();
                            repeater();
                        })
                .setTextColor(RED);
        String style = r.optString("layout");
        param(r, "copies", tr("Copies", "Количество"), 2, 24, 8, this::repeater);
        if (style.equals("Grid"))
            param(r, "columns", tr("Columns", "Столбцы"), 1, 24, 4, this::repeater);
        param(r, "spread", tr("Spread", "Размах"), 0, 1, .33f, this::repeater);
        param(r, "zoom", tr("Copy scale", "Масштаб копии"), .01f, 1, .34f, this::repeater);
        param(r, "endScale", tr("Last scale ×", "Последний масштаб ×"), 0, 3, 1, this::repeater);
        a.slider(
                tr("Delay per copy, frames", "Шаг задержки, кадры"),
                0,
                Math.min(120, len(c)),
                r.optInt("lag"),
                v -> put(r, "lag", Math.round(v)));
        param(r, "angle", tr("Layout angle", "Угол группы"), -360, 360, 0, this::repeater);
        param(
                r,
                "spin",
                tr("Rotation per copy", "Угол каждой копии"),
                -180,
                180,
                0,
                this::repeater);
        if (style.equals("Spiral"))
            param(r, "turns", tr("Turns", "Витки"), -4, 4, 1.5f, this::repeater);
        a.hint(
                tr(
                        "Each copy starts later by the chosen number of frames. Increase clip"
                            + " length if the last copy isn't visible.",
                        "Каждая следующая копия появляется с задержкой. Удлини клип, если последние"
                            + " копии не успевают появиться."));
    }

    private void auto(JSONObject obj, String key, String label, Runnable redraw) {
        if (!obj.has(key)) {
            a.action(
                    label,
                    () -> {
                        put(obj, key, .5f);
                        a.changed();
                        redraw.run();
                    });
            return;
        }
        param(obj, key, label, 0, 1, .5f, redraw);
        a.action(
                tr("Return to automatic progress", "Вернуть автоматический прогресс"),
                () -> {
                    obj.remove(key);
                    for (String field : new String[] {"curves", "bands"})
                        if (obj.optJSONObject(field) != null) obj.optJSONObject(field).remove(key);
                    a.changed();
                    redraw.run();
                });
    }

    void motionHead(JSONObject c) {
        pair(
                tr("Position", "На кадре"),
                () -> handles(false, a.tools::motion),
                tr("Path", "Траектория"),
                () -> handles(true, a.tools::motion));
        if (MotionClip.graphic(c)) a.action(tr("Edit graphic", "Настроить графику"), this::edit);
        String[] loops =
                AppLanguage.isRussian()
                        ? new String[] {
                            "Выкл.",
                            "Парение",
                            "Пульс",
                            "Вращение",
                            "Орбита",
                            "Качание",
                            "Прыжки",
                            "Дрейф",
                            "Дрожание",
                            "Дыхание",
                            "Маятник",
                            "Сердцебиение",
                            "Бас"
                        }
                        : MotionRig.STYLES;
        JSONObject loop = c.optJSONObject("loop");
        int idx =
                loop == null
                        ? 0
                        : Math.max(
                                0,
                                Arrays.asList(MotionRig.STYLES).indexOf(loop.optString("style")));
        String title = tr("Loop motion", "Цикл движения");
        a.action(
                title + "   ·   " + loops[idx],
                idx != 0,
                () ->
                        a.choices(
                                title,
                                loops,
                                i -> {
                                    if (i == 0) c.remove("loop");
                                    else put(child(c, "loop"), "style", MotionRig.STYLES[i]);
                                    a.changed();
                                    a.tools.motion();
                                }));
        if (idx > 0) {
            param(loop, "strength", tr("Amplitude", "Амплитуда"), -2, 2, 1, a.tools::motion);
            if (idx != 12) {
                param(loop, "rate", tr("Cycles/s", "Циклов/с"), -3, 3, .65f, a.tools::motion);
                param(loop, "phase", tr("Phase", "Фаза"), 0, 1, 0, a.tools::motion);
            } else a.hint(tr("Requires an audible audio track.", "Нужна включённая аудиодорожка."));
        }
    }

    void motionDetails(JSONObject c) {
        a.section(tr("Pivot & stretch", "Опорная точка и растяжение"));
        param(c, "anchorX", tr("Pivot X", "Ось X"), 0, 1, .5f, a.tools::motion);
        param(c, "anchorY", tr("Pivot Y", "Ось Y"), 0, 1, .5f, a.tools::motion);
        param(c, "scaleX", tr("Scale X", "Масштаб X"), -2, 2, 1, a.tools::motion);
        param(c, "scaleY", tr("Scale Y", "Масштаб Y"), -2, 2, 1, a.tools::motion);
        a.section(tr("Motion trail", "Шлейф движения"));
        a.hint(
                tr(
                        "Copies the current image at earlier positions. More copies increase render"
                            + " time.",
                        "Повторяет текущий кадр в прошлых позициях. Больше копий увеличивает время"
                            + " рендера."));
        param(c, "trail", tr("Copies", "Копии"), 0, 8, 0, a.tools::motion);
        a.slider(
                tr("Spacing, frames", "Интервал, кадры"),
                1,
                24,
                c.optInt("trailLag", 2),
                v -> put(c, "trailLag", Math.round(v)));
        a.slider(
                tr("Opacity per copy", "Яркость копии"),
                0,
                .95f,
                f(c, "trailFade", .68f),
                v -> put(c, "trailFade", v));
    }

    void handles(boolean path, Runnable back) {
        JSONObject c = a.clip();
        if (c == null) return;
        a.pause();
        if (!active(c, a.frame)) a.seek(start(c));
        a.panel(path ? tr("Motion path", "Траектория") : tr("On canvas", "На кадре"));
        a.action("‹ " + tr("Back", "Назад"), back);
        Runnable reload = () -> handles(path, back);
        MotionGizmo g = new MotionGizmo(a, c, path, back, reload, guides, autoKeys);
        a.monitor.gizmo = g;
        a.monitor.invalidate();
        if (!path) {
            a.hint(
                    tr(
                            "Drag to move. Pinch and twist to scale and rotate. Existing keys are"
                                + " edited at the playhead.",
                            "Тяни для перемещения. Двумя пальцами меняй масштаб и угол. Для кривых"
                                + " меняется ключ в позиции курсора."));
            a.action(
                    tr("Auto key", "Автоключ") + "  " + (autoKeys ? "✓" : "○"),
                    autoKeys,
                    () -> {
                        autoKeys = !autoKeys;
                        reload.run();
                    });
            a.action(
                    tr("Key position, scale and rotation", "Ключ позиции, масштаба и угла"),
                    g::keyNow);
            a.action(
                    tr("Guides and snap", "Направляющие и привязка") + "  " + (guides ? "✓" : "○"),
                    guides,
                    () -> {
                        guides = !guides;
                        reload.run();
                    });
            a.action(tr("Center offsets", "Обнулить смещение"), g::reset);
            a.action(tr("Draw a path", "Нарисовать путь"), () -> handles(true, back));
            return;
        }
        a.hint(
                tr(
                        "Draw a route on the picture. The clip pivot travels from the blue point to"
                            + " the orange point. A new stroke replaces the path.",
                        "Нарисуй путь на кадре. Опорная точка пройдёт от голубой метки к оранжевой."
                            + " Новый штрих заменит траекторию."));
        JSONObject route = c.optJSONObject("path");
        if (route == null) {
            a.action(tr("Try a curve", "Дуга"), () -> g.preset(0));
            a.action(tr("Try a circle", "Окружность"), () -> g.preset(1));
            a.action(tr("Try a figure eight", "Восьмёрка"), () -> g.preset(2));
            return;
        }
        a.action(
                        tr("Remove path", "Удалить путь"),
                        () -> {
                            c.remove("path");
                            a.changed();
                            reload.run();
                        })
                .setTextColor(RED);
        a.action(
                tr("Reverse direction", "Развернуть путь"),
                () -> {
                    JSONArray xy = route.optJSONArray("xy"), rev = new JSONArray();
                    for (int i = xy.length() - 2; i >= 0; i -= 2) {
                        rev.put(xy.opt(i));
                        rev.put(xy.opt(i + 1));
                    }
                    put(route, "xy", rev);
                    a.changed();
                    reload.run();
                });
        toggle(route, "orient", tr("Follow tangent", "Поворот по пути"), false, reload);
        a.slider(
                tr("Travel, frames", "Путь, кадров"),
                1,
                Math.max(2, len(c)),
                route.optInt("frames"),
                v -> put(route, "frames", Math.max(1, Math.round(v))));
        easing(route, "Linear", reload);
        repeat(route, reload);
        auto(route, "progress", tr("Manual progress", "Прогресс вручную"), reload);
    }
}
