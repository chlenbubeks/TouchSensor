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
    private static final int SAVED = MotionClip.LIBRARY.length / 8, FAVORITES = SAVED + 1;
    private int tab = MotionClip.TYPE;
    private String query = "";

    private void chooseTab(int next) {
        tab = next;
        query = "";
        a.properties.scrollTo(0, 0);
        shelf();
    }

    private boolean favorite(String id) {
        return a.getSharedPreferences("motion_favorites", 0).getBoolean(id, false);
    }

    private void star(String id) {
        boolean state = !favorite(id);
        a.getSharedPreferences("motion_favorites", 0).edit().putBoolean(id, state).apply();
        a.message(
                state
                        ? tr("Added to favorites", "В избранном")
                        : tr("Removed from favorites", "Убрано из избранного"));
        shelf();
    }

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
        String active = o.optString("ease", fallback);
        String title = tr("Easing", "Кривая");
        a.action(
                title + "   ·   " + MotionEase.label(active),
                () ->
                        MotionChooser.ease(
                                a,
                                title,
                                active,
                                false,
                                k -> {
                                    put(o, "ease", MotionEase.KEYS[k]);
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
            tr("Kinetic type", "Кинетика"),
            tr("Particles", "Частицы"),
            tr("Backgrounds", "Фоны"),
            tr("Symbols", "Символы"),
            tr("HUD", "Приборы"),
            tr("Audio", "Звук"),
            tr("Strokes", "Линии"),
            tr("Charts", "Диаграммы"),
            tr("Captions", "Подписи"),
            tr("3D", "3D"),
            tr("Saved", "Свои"),
            tr("Favorites", "Избранное")
        };
        LinearLayout header = a.layout(true);
        header.setPadding(a.dp(6), 0, a.dp(8), a.dp(4));
        a.filters = header;
        a.sidebar.addView(header, 1, new LinearLayout.LayoutParams(-1, -2));
        String title = tr("Categories", "Категории");
        String search = tr("Search", "Поиск");
        TextView cat =
                a.button(
                        groups[tab] + "  ▾", true, () -> a.choices(title, groups, this::chooseTab));
        cat.setTextSize(12);
        cat.setSingleLine();
        cat.setEllipsize(TextUtils.TruncateAt.END);
        cell(a, header, cat, 37, 4);
        TextView find =
                a.button(
                        query.isEmpty() ? search : query + "  ×",
                        !query.isEmpty(),
                        () -> {
                            if (!query.isEmpty()) {
                                chooseTab(tab);
                                return;
                            }
                            a.input(
                                    tr("Find a graphic · EN / RU", "Найти графику · EN / RU"),
                                    "",
                                    false,
                                    s -> {
                                        query = s.trim().toLowerCase(Locale.ROOT);
                                        a.properties.scrollTo(0, 0);
                                        shelf();
                                    });
                        });
        find.setTextSize(12);
        find.setSingleLine();
        find.setEllipsize(TextUtils.TruncateAt.END);
        cell(a, header, find, 37, 4);
        TextView fav = a.button("★", tab == FAVORITES, () -> chooseTab(FAVORITES));
        fav.setMinWidth(0);
        fav.setPadding(0, 0, 0, 0);
        fav.setContentDescription(groups[FAVORITES]);
        header.addView(fav, a.dp(39), a.dp(37));
        if (!query.isEmpty()) a.hint(tr("All templates", "Все шаблоны") + " · " + query);
        int count = 0;
        LinearLayout line = null;
        if (tab == SAVED && query.isEmpty()) {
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
            for (int i = 0; i < MotionClip.LIBRARY.length; i++) {
                MotionClip.Template spec = MotionClip.LIBRARY[i];
                boolean saved = favorite(spec.id());
                String label =
                        (spec.russian()
                                        + " "
                                        + spec.english()
                                        + " "
                                        + spec.id()
                                        + " "
                                        + groups[i / 8])
                                .toLowerCase(Locale.ROOT);
                if (query.isEmpty()
                        ? (tab == FAVORITES ? !saved : tab != i / 8)
                        : !label.contains(query)) continue;
                if (count++ % 2 == 0) {
                    line = a.layout(true);
                    a.row(line, 106);
                }
                cell(
                        a,
                        line,
                        card(
                                (saved ? "★  " : "") + spec.label(),
                                MotionClip.settings(spec, a.project.fps),
                                () -> place(spec, null),
                                () -> star(spec.id())),
                        103,
                        6);
            }
            if (count % 2 != 0) cell(a, line, new Space(a), 103, 6);
            if (count == 0 && !query.isEmpty()) a.hint(tr("No matches", "Ничего не найдено"));
            a.hint(
                    tr(
                            "Tap to add. Hold to toggle a favorite.",
                            "Коснись для добавления. Удерживай для избранного."));
            if (tab < SAVED && query.isEmpty()) {
                int prev = (tab + SAVED - 1) % SAVED, next = (tab + 1) % SAVED;
                pair(
                        "‹ " + groups[prev],
                        () -> chooseTab(prev),
                        groups[next] + " ›",
                        () -> chooseTab(next));
            }
            a.action(tr("Saved templates", "Свои шаблоны"), () -> chooseTab(SAVED));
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
                        if (animated && !getLocalVisibleRect(visible)) {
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
                        if (animated
                                && isAttachedToWindow()
                                && isShown()
                                && a.started
                                && !a.destroyed) postInvalidateDelayed(a.playing ? 240 : 67);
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
        int category =
                saved == null
                        ? MotionClip.index(spec.id()) / 8
                        : MotionClip.group(saved.optJSONObject("art"));
        if (category == MotionClip.BACKDROPS && a.project.clips.length() > 0) {
            a.choices(
                    tr("Background placement", "Куда добавить фон"),
                    new String[] {
                        tr("Behind the edit · V1", "Под монтаж · V1"),
                        tr("Above as overlay", "Сверху новым слоем")
                    },
                    i -> place(spec, saved, i == 0));
        } else place(spec, saved, false);
    }

    private void place(MotionClip.Template spec, JSONObject saved, boolean behind) {
        try {
            int length = a.project.fps * 4;
            if (saved == null && a.frame > MAX - length) throw invalid();
            JSONObject c =
                    saved == null
                            ? MotionClip.add(a.project, spec, a.frame, length)
                            : MotionClip.insert(a.project, saved, a.frame);
            if (behind) MotionLayers.behind(a.project, c);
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
                                    copy.remove("matteTrack");
                                    copy.remove("matteMode");
                                    MotionCollection.detach(copy);
                                    put(copy, "name", name);
                                    put(copy, "templateFps", a.project.fps);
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

    void table(){
        JSONObject art=a.clip().optJSONObject("art"),spec=art.optJSONObject("table");
        a.panel(tr("Table","Таблица"));a.action("‹ "+tr("Back","Назад"),this::edit);
        a.action(tr("Open CSV / JSON","Открыть CSV / JSON"),true,()->a.pick(TimelineActivity.TABLE));
        if(spec==null){
            a.action(tr("Try example","Пример"),()->{
                put(art,"table",obj("raw",DataTable.EXAMPLE,"step",a.project.fps/2,"loop",true));a.changed();table();
            });
            a.hint(tr("Use UTF-8. The first CSV row contains column names.","Кодировка UTF-8. В первой строке CSV — названия столбцов."));return;
        }
        DataTable data=DataTable.of(spec.optString("raw"));
        a.hint(data.rows.length+tr(" rows"," строк"));
        a.action(data.headers[data.column(spec.optInt("column"))],()->a.choices(tr("Column","Столбец"),data.headers,i->{
            put(spec,"column",i);a.changed();table();
        }));
        a.slider(tr("Frames per row","Кадров на строку"),1,300,f(spec,"step",1),v->put(spec,"step",Math.max(1,Math.round(v))));
        a.slider(tr("Offset","Сдвиг"),-100,100,f(spec,"offset",0),v->put(spec,"offset",Math.round(v)));
        toggle(spec,"loop",tr("Loop","Цикл"),false,this::table);
        if(MotionClip.group(art)==MotionClip.CHARTS){
            toggle(spec,"interpolate",tr("Interpolate values","Интерполяция"),false,this::table);
            a.slider(tr("Row window","Окно строк"),2,24,f(spec,"count",8),v->put(spec,"count",Math.round(v)));
        }
        a.action(tr("Disconnect table","Отключить таблицу"),()->{art.remove("table");a.changed();edit();});
    }
    void edit() {
        JSONObject c = a.clip();
        if (!MotionClip.graphic(c)) return;
        JSONObject g = c.optJSONObject("art");
        String id = g.optString("style");
        int group = MotionClip.group(g);
        a.panel(MotionClip.LIBRARY[MotionClip.index(id)].label());
        pair(tr("‹ Clip", "‹ Клип"), a::inspect, tr("Motion", "Движение"), a.tools::motion);
        if (c.has("sceneId"))
            a.action(
                    tr("Scene layers", "Слои сцены") + "   ·   " + c.optString("sceneName"),
                    a.scenes::layers);
        boolean type = group == 0 || group == MotionClip.TYPE;
        if(type||group==MotionClip.CHARTS||group==MotionClip.CAPTIONS)a.action(tr("Table · CSV / JSON","Таблица · CSV / JSON"),g.has("table"),this::table);
        if (type || group == MotionClip.CAPTIONS || group == 3 && !id.equals("timer")) {
            boolean suffix = id.equals("counter") || id.equals("dial");
            String title = suffix ? tr("Suffix", "Суффикс") : tr("Text", "Текст");
            a.action(
                    title + "  ·  " + g.optString("text").replace('\n', ' '),
                    true,
                    () -> textBox(g, "text", title, type));
            if (id.equals("lower")
                    || id.equals("chapter")
                    || group == MotionClip.CAPTIONS && !id.equals("subtitle"))
                a.action(
                        tr("Subtitle", "Подпись") + "  ·  " + g.optString("sub"),
                        () -> textBox(g, "sub", tr("Subtitle", "Подпись"), false));
        }
        if (group == MotionClip.INK_PATH)
            a.action(tr("Draw on the frame", "Рисовать на кадре"), true, this::draw);
        if (group == MotionClip.CHARTS)
            a.action(
                    tr("Values", "Числа") + "   ·   " + g.optString("series"),
                    true,
                    () ->
                            a.input(
                                    tr(
                                            "2–24 values separated by spaces",
                                            "2–24 числа через пробел"),
                                    g.optString("series"),
                                    false,
                                    text -> {
                                        try {
                                            MotionStudio.values(text);
                                            put(g, "series", text);
                                            a.changed();
                                            edit();
                                        } catch (IllegalArgumentException ex) {
                                            a.message(
                                                    tr(
                                                            "Use 2–24 non-negative numbers, at"
                                                                    + " least one above zero.",
                                                            "Нужно 2–24 неотрицательных числа, хотя"
                                                                    + " бы одно больше нуля."));
                                        }
                                    }));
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
        if (g.has("third")
                && Arrays.asList(
                                "terminal",
                                "banner",
                                "location",
                                "subtitle",
                                "gradient",
                                "aurora",
                                "liquid",
                                "halftone",
                                "sunset",
                                "gridFloor")
                        .contains(id))
            a.row(swatch(g, "third", tr("Third color", "Третий цвет")), 39);
        pair(
                tr("Palettes", "Палитры"),
                () -> palettes(g),
                tr("Blend", "Наложение"),
                () -> composite(this::edit));
        param(g, "size", tr("Size", "Размер"), .015f, 1.1f, .2f, this::edit);
        if (type || group == 3 || group == MotionClip.CAPTIONS) {
            option(
                    g,
                    "font",
                    tr("Font", "Шрифт"),
                    new String[] {"Black", "Sans", "Serif", "Mono", "Condensed", "Light"},
                    0,
                    this::edit);
            toggle(g, "italic", tr("Italic", "Курсив"), false, this::edit);
        }
        if (type) {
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
            if (id.equals("arcText"))
                param(g, "bend", tr("Bend", "Изгиб"), -1, 1, .72f, this::edit);
            if (!Arrays.asList("outline", "tracking", "wipe", "type", "ticker", "karaoke")
                    .contains(id))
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
        extra(g, group, id);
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
        if (group == 2
                || animates(group, id)
                || Arrays.asList("echo", "type", "wave", "tag", "callout").contains(id)) {
            param(g, "speed", tr("Speed", "Скорость"), -3, 3, 1, this::edit);
            param(g, "phase", tr("Phase", "Фаза"), 0, 1, 0, this::edit);
        }
        if (amplitude(group, id)
                || Arrays.asList(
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

    private static boolean animates(int group, String id) {
        return group == MotionClip.PARTICLES
                || group == MotionClip.BACKDROPS
                || group == MotionClip.SYMBOLS
                || group == MotionClip.HUD
                || group == MotionClip.SOUND
                || group == MotionClip.SPACE
                || Arrays.asList(
                                "ticker",
                                "arcText",
                                "scramble",
                                "terminal",
                                "dash",
                                "pearls",
                                "pulseLine")
                        .contains(id);
    }

    private static boolean amplitude(int group, String id) {
        return group == MotionClip.SOUND
                || group == MotionClip.BACKDROPS
                || group == MotionClip.SPACE && !id.equals("tunnel3")
                || Arrays.asList(
                                "fountain",
                                "firework",
                                "warp",
                                "rain",
                                "snow",
                                "confetti",
                                "ember",
                                "firefly",
                                "splittext",
                                "drop",
                                "fliptype",
                                "arcText",
                                "fan",
                                "pin",
                                "blob",
                                "heart")
                        .contains(id);
    }

    private void extra(JSONObject g, int group, String id) {
        if (group == MotionClip.PARTICLES) {
            param(g, "count", tr("Particles", "Частицы"), 2, 220, 68, this::edit);
            if (!id.equals("firefly"))
                param(g, "wind", tr("Wind", "Ветер"), -1, 1, .1f, this::edit);
            param(g, "spread", tr("Spread", "Разлёт"), .1f, 2, 1, this::edit);
            if (id.equals("fountain") || id.equals("firework"))
                param(g, "gravity", tr("Gravity", "Гравитация"), -1, 2, 1, this::edit);
            a.action(
                    tr("Randomize · seed ", "Перемешать · зерно ") + g.optInt("seed", 5),
                    () -> {
                        put(g, "seed", new Random().nextInt(100000));
                        a.changed();
                        edit();
                    });
        }
        if (group == MotionClip.SYMBOLS) {
            param(
                    g,
                    "stroke",
                    tr("Outline · 0 = fill", "Контур · 0 = заливка"),
                    0,
                    .15f,
                    0,
                    this::edit);
            if (Arrays.asList("gear", "petal", "blob").contains(id))
                param(g, "points", tr("Segments", "Сегменты"), 3, 28, 9, this::edit);
        }
        if (group == MotionClip.HUD
                || group == MotionClip.SPACE
                || group == MotionClip.SOUND
                || group == MotionClip.CHARTS && !id.equals("columns") && !id.equals("ranking"))
            param(g, "weight", tr("Thickness", "Толщина"), .1f, 3, 1, this::edit);
        if (group == MotionClip.SOUND) {
            toggle(g, "idle", tr("Idle animation", "Движение в тишине"), true, this::edit);
            param(g, "gain", tr("Audio gain", "Усиление звука"), 0, 6, 1.25f, this::edit);
            if (Arrays.asList("audioTide", "spectrumRing", "mirrorEq", "led").contains(id))
                param(g, "count", tr("Density", "Плотность"), 6, 96, 32, this::edit);
            a.hint(
                    tr(
                            "Uses the bass, mids and treble of unmuted tracks.",
                            "Использует бас, середину и высокие частоты включённых дорожек."));
        }
        if (group == MotionClip.INK_PATH) {
            param(g, "stroke", tr("Line width", "Толщина линии"), .002f, .09f, .016f, this::edit);
            if (Arrays.asList("pearls", "dash", "stitches").contains(id))
                param(g, "count", tr("Segments", "Сегменты"), 3, 100, 20, this::edit);
            param(g, "trimStart", tr("Trim start", "Начало линии"), 0, 1, 0, this::edit);
            param(g, "trim", tr("Trim end", "Конец линии"), 0, 1, 1, this::edit);
            toggle(
                    g,
                    "together",
                    tr("Draw all strokes together", "Рисовать линии одновременно"),
                    false,
                    this::edit);
            toggle(g, "backward", tr("Reverse stroke", "В обратную сторону"), false, this::edit);
        }
        if (group == MotionClip.CHARTS) {
            toggle(g, "numbers", tr("Show values", "Показать значения"), false, this::edit);
            if (id.equals("donut"))
                param(
                        g,
                        "hole",
                        tr("Hole radius", "Внутренний радиус"),
                        .05f,
                        .95f,
                        .57f,
                        this::edit);
            a.hint(
                    tr(
                            "Positive values or zero. Pie labels are percentages.",
                            "Положительные числа или ноль. У круговых диаграмм подписи в"
                                    + " процентах."));
        }
        if (group == MotionClip.SPACE) {
            if (!id.equals("tunnel3"))
                param(
                        g,
                        "tilt",
                        tr("Pitch", "Наклон"),
                        -180,
                        180,
                        id.equals("terrain3") || id.equals("galaxy3") ? -25 : 18,
                        this::edit);
            param(g, "yaw", tr("Yaw", "Поворот"), -180, 180, 20, this::edit);
            param(
                    g,
                    "perspective",
                    tr("Camera distance", "Дистанция камеры"),
                    2.7f,
                    15,
                    4,
                    this::edit);
            if (!id.equals("cube3"))
                param(g, "detail", tr("Detail", "Детализация"), .3f, 2, 1, this::edit);
        }
    }

    private void strokeLayer(JSONObject c) {
        String[] names = new String[8];
        for (int i = 0; i < 8; i++)
            names[i] = MotionClip.LIBRARY[MotionClip.INK_PATH * 8 + i].label();
        a.choices(
                tr("Create stroke layer", "Создать слой линии"),
                names,
                i -> {
                    try {
                        JSONObject layer = MotionTrace.draw(a.project, c, a.frame, i);
                        a.changed();
                        a.select(layer);
                        edit();
                    } catch (RuntimeException ex) {
                        a.fail(ex);
                    }
                });
    }

    private void followStroke(JSONObject c, Runnable reload) {
        ArrayList<JSONObject> sources = new ArrayList<>();
        for (JSONObject drawing : a.project.ordered())
            if (drawing != c
                    && MotionClip.graphic(drawing)
                    && MotionClip.group(drawing.optJSONObject("art")) == MotionClip.INK_PATH)
                sources.add(drawing);
        if (sources.isEmpty()) return;
        String label = tr("Use a drawn line as path", "Путь из нарисованной линии");
        a.action(
                label,
                () -> {
                    String[] options = new String[sources.size()];
                    for (int i = 0; i < options.length; i++) {
                        JSONObject drawing = sources.get(i);
                        options[i] =
                                "V"
                                        + (track(drawing) + 1)
                                        + "   ·   "
                                        + drawing.optString("name")
                                        + "   ·   "
                                        + start(drawing)
                                        + "f";
                    }
                    a.choices(
                            label,
                            options,
                            k -> {
                                JSONObject drawing = sources.get(k);
                                JSONArray lines =
                                        drawing.optJSONObject("art").optJSONArray("lines");
                                int n = lines == null ? 0 : lines.length();
                                java.util.function.IntConsumer use =
                                        i -> {
                                            try {
                                                put(
                                                        c,
                                                        "path",
                                                        MotionTrace.follow(
                                                                a.project, c, drawing, i, a.frame));
                                                a.changed();
                                                reload.run();
                                            } catch (RuntimeException ex) {
                                                a.message(
                                                        tr(
                                                                "Choose a visible line with a"
                                                                        + " nonzero length.",
                                                                "Выбери видимую линию ненулевой"
                                                                        + " длины."));
                                            }
                                        };
                                if (n < 2) use.accept(0);
                                else {
                                    String[] list = new String[n];
                                    for (int i = 0; i < n; i++)
                                        list[i] = tr("Stroke ", "Штрих ") + (i + 1);
                                    a.choices(label, list, use);
                                }
                            });
                });
        a.hint(
                tr(
                        "Copies the contour at the current position. Travel takes the full clip."
                                + " The two layers can be edited separately.",
                        "Копируется контур в текущем положении. Движение займёт весь клип. Дальше"
                                + " оба слоя редактируются отдельно."));
    }

    private void draw() {
        JSONObject c = a.clip();
        if (!MotionClip.graphic(c)) return;
        a.pause();
        JSONObject g = c.optJSONObject("art");
        int n = g.optJSONArray("lines") == null ? 0 : g.optJSONArray("lines").length();
        a.panel(tr("Pen", "Перо") + "  ·  " + n + " / " + MotionStroke.LIMIT);
        if (!active(c, a.frame)) a.seek(start(c));
        MotionGizmo input = new MotionGizmo(a, c, true, this::edit, this::draw, false, false);
        input.pen = true;
        a.monitor.gizmo = input;
        a.monitor.invalidate();
        pair(
                tr("‹ Graphic", "‹ Графика"),
                this::edit,
                tr("Play from start", "С начала"),
                () -> restart(c, true));
        a.hint(
                tr(
                        "Draw with one finger. Your first stroke replaces the sample. Each next"
                                + " stroke adds a line.",
                        "Рисуй одним пальцем. Первая линия заменяет образец, каждый следующий штрих"
                                + " добавляет линию."));
        if (n > 0)
            a.action(
                    tr("Undo last stroke", "Убрать последний штрих"),
                    () -> {
                        g.optJSONArray("lines").remove(n - 1);
                        a.changed();
                        draw();
                    });
        String[] names = new String[8];
        for (int i = 0; i < 8; i++)
            names[i] = MotionClip.LIBRARY[MotionClip.INK_PATH * 8 + i].label();
        a.action(
                tr("Brush", "Кисть") + " · " + names[MotionClip.index(g.optString("style")) % 8],
                () ->
                        a.choices(
                                tr("Brush", "Кисть"),
                                names,
                                i -> {
                                    put(
                                            g,
                                            "style",
                                            MotionClip.LIBRARY[MotionClip.INK_PATH * 8 + i].id());
                                    a.changed();
                                    draw();
                                }));
        toggle(g, "together", tr("Simultaneous", "Одновременно"), false, this::draw);
        a.slider(
                tr("Intro frames", "Прорисовка, кадры"),
                0,
                len(c),
                g.optInt("intro"),
                v -> put(g, "intro", Math.max(0, Math.round(v))));
        if (n > 0)
            a.action(
                    tr("Restore sample", "Вернуть образец"),
                    () -> {
                        g.remove("lines");
                        a.changed();
                        draw();
                    });
    }

    void composite(Runnable back) {
        JSONObject c = a.clip();
        if (c == null) return;
        a.panel(tr("Blend & track matte", "Наложение и маска дорожки"));
        a.action("‹ " + tr("Back", "Назад"), back);
        Runnable reload = () -> composite(back);
        String[] modes =
                AppLanguage.isRussian()
                        ? new String[] {
                            "Обычный",
                            "Сложение",
                            "Экран",
                            "Умножение",
                            "Перекрытие",
                            "Мягкий свет",
                            "Жёсткий свет",
                            "Затемнение",
                            "Осветление",
                            "Разница",
                            "Исключение",
                            "Вычитание",
                            "Деление"
                        }
                        : MotionLayers.MODES;
        String[] masks =
                AppLanguage.isRussian()
                        ? new String[] {"Альфа", "Обратная альфа", "Яркость", "Обратная яркость"}
                        : new String[] {"Alpha", "Inverted alpha", "Luma", "Inverted luma"};
        String title = tr("Blend mode", "Режим наложения");
        int mode =
                Math.max(
                        0,
                        Arrays.asList(MotionLayers.MODES).indexOf(c.optString("blend", "Normal")));
        a.action(
                title + "   ·   " + modes[mode],
                mode > 0,
                () ->
                        a.choices(
                                title,
                                modes,
                                i -> {
                                    if (i == 0) c.remove("blend");
                                    else put(c, "blend", MotionLayers.MODES[i]);
                                    a.changed();
                                    reload.run();
                                }));
        param(c, "opacity", tr("Opacity", "Непрозрачность"), 0, 1, 1, reload);
        a.section(tr("Track matte", "Маска дорожки"));
        TreeMap<Integer, String> tracks = new TreeMap<>();
        for (int i = 0; i < a.project.clips.length(); i++) {
            JSONObject other = a.project.clips.optJSONObject(i);
            if (track(other) == track(c)
                    || !MotionClip.graphic(other)
                    || end(other) <= start(c)
                    || start(other) >= end(c)) continue;
            if (MotionLayers.trackOfMask(other) >= 0) continue;
            tracks.put(track(other), "V" + (track(other) + 1) + "  ·  " + other.optString("name"));
        }
        // A matte supplies the original artwork. Prevent ambiguous mask chains.
        for (int i = 0; i < a.project.clips.length(); i++) {
            JSONObject row = a.project.clips.optJSONObject(i);
            if (end(row) <= start(c) || start(row) >= end(c)) continue;
            if (MotionLayers.trackOfMask(row) == track(c) && MotionClip.graphic(c)) tracks.clear();
            if (MotionLayers.trackOfMask(row) >= 0) tracks.remove(track(row));
        }
        int lane = MotionLayers.trackOfMask(c);
        ArrayList<Integer> ids = new ArrayList<>(tracks.keySet());
        ArrayList<String> labels = new ArrayList<>(tracks.values());
        labels.add(0, tr("Off", "Выкл."));
        a.action(
                tr("Graphic track", "Дорожка графики")
                        + "   ·   "
                        + (lane < 0 ? labels.get(0) : "V" + (lane + 1)),
                lane >= 0,
                () ->
                        a.choices(
                                tr("Matte source", "Источник маски"),
                                labels.toArray(new String[0]),
                                i -> {
                                    if (i == 0) {
                                        c.remove("matteTrack");
                                        c.remove("matteMode");
                                    } else put(c, "matteTrack", ids.get(i - 1));
                                    a.changed();
                                    reload.run();
                                }));
        if (lane >= 0) {
            int selected =
                    Math.max(
                            0,
                            Arrays.asList(MotionLayers.MATTES)
                                    .indexOf(c.optString("matteMode", "Alpha")));
            a.action(
                    masks[selected],
                    () ->
                            a.choices(
                                    tr("Matte mode", "Тип маски"),
                                    masks,
                                    i -> {
                                        put(c, "matteMode", MotionLayers.MATTES[i]);
                                        a.changed();
                                        reload.run();
                                    }));
            if (!tracks.containsKey(lane) || !a.project.enabled(lane))
                a.hint(
                        tr(
                                "No active graphics on this track.",
                                "На этой дорожке нет включённой графики."));
        }
        a.hint(
                tr(
                        "Add a graphic on another track at the same time. Its alpha or luminance"
                                + " controls this clip. The graphic itself is hidden during the"
                                + " overlap. Gaps count as transparent.",
                        "Добавь графику на другой дорожке в то же время. Прозрачность или яркость"
                            + " графики управляет клипом. В месте наложения сама графика скрыта."
                            + " Пустые участки считаются прозрачными."));
    }

    private void palettes(JSONObject art) {
        a.panel(tr("Palettes", "Палитры"));
        pair(
                tr("‹ Graphic", "‹ Графика"),
                this::edit,
                tr("Swap colors", "Поменять цвета"),
                () -> {
                    int c = art.optInt("color");
                    put(art, "color", art.optInt("accent"));
                    put(art, "accent", c);
                    a.changed();
                    edit();
                });
        String[] labels = {
            "Acid", "Orbit", "Peach", "Sky", "Wave", "Iris", "Cherry", "Print", "Sunset", "Mint",
            "Amber", "Arctic", "Lagoon", "Clay", "Candy", "Cobalt"
        };
        int[][] shades = {
            {0xffddff38, 0xff121628, 0xffa4acfc},
            {0xffa485ff, 0xff6dffff, 0xff16103c},
            {0xffffbe9f, 0xffff5c40, 0xff411957},
            {0xff183c8b, 0xff88ffff, 0xff4579dc},
            {0xff061d26, 0xff50ffbd, 0xff068f94},
            {0xff4b2cab, 0xffefb5ff, 0xff9446f1},
            {0xffff4774, 0xffffdf62, 0xff360421},
            {0xfffefdeb, 0xff25232a, 0xffb5c3cb},
            {0xff320c43, 0xffff9a43, 0xffe72287},
            {0xffb4ffd8, 0xff31806e, 0xff0a2751},
            {0xffe8850e, 0xfffff79b, 0xff501a18},
            {0xffd5efff, 0xff4a98ff, 0xff152746},
            {0xff03545a, 0xffd1ff71, 0xff03a99a},
            {0xfffd773f, 0xff664037, 0xfff6d5bd},
            {0xfffa8cb0, 0xff8adffc, 0xff371854},
            {0xff1326ff, 0xfffdff80, 0xff171543}
        };
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            int[] shade = shades[i];
            if (i % 2 == 0) {
                row = a.layout(true);
                a.row(row, 47);
            }
            TextView button =
                    a.button(
                            labels[i],
                            false,
                            () -> {
                                put(art, "color", shade[0]);
                                put(art, "accent", shade[1]);
                                if (art.has("third")) put(art, "third", shade[2]);
                                a.changed();
                                edit();
                            });
            android.graphics.drawable.GradientDrawable icon =
                    new android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                            shade);
            icon.setSize(a.dp(34), a.dp(20));
            icon.setCornerRadius(a.dp(6));
            button.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null);
            button.setCompoundDrawablePadding(a.dp(4));
            button.setTextSize(12);
            cell(a, row, button, 44, 6);
        }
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
                                                    || MotionClip.group(art) == MotionClip.TYPE
                                                    || MotionClip.group(art) == MotionClip.CAPTIONS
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

    private void applyMotion(JSONObject c, JSONObject sample) {
        try {
            MotionTransfer.paste(c, sample, a.project.fps);
            a.changed();
            a.tools.motion();
            a.message(tr("Motion applied", "Движение применено"));
        } catch (IllegalArgumentException ex) {
            a.fail(ex);
        }
    }

    private void presets() {
        JSONObject c = a.clip();
        if (c == null) return;
        a.pause();
        a.panel(tr("Motion presets", "Пресеты движения"));
        pair(
                tr("‹ Motion", "‹ Движение"),
                a.tools::motion,
                tr("From start", "С начала"),
                () -> restart(c, true));
        a.hint(
                tr(
                        "Applying replaces this clip’s movement and opacity. Timing fits the target"
                                + " clip. Media, effects and artwork stay in place.",
                        "Применение заменяет движение и непрозрачность по длине клипа. Медиа,"
                                + " эффекты и графика сохраняются."));
        JSONObject saved = a.store.motionPresets();
        a.action(
                tr("Save current motion", "Сохранить движение"),
                true,
                () ->
                        a.input(
                                tr("Preset name", "Имя пресета"),
                                c.optString("name"),
                                false,
                                name -> {
                                    if (name.isEmpty() || name.length() > 300) throw invalid();
                                    Runnable save =
                                            () -> {
                                                try {
                                                    a.store.saveMotion(
                                                            name,
                                                            MotionTransfer.capture(
                                                                    c, a.project.fps));
                                                    presets();
                                                } catch (Exception e) {
                                                    a.fail(e);
                                                }
                                            };
                                    if (saved.has(name))
                                        a.choices(
                                                tr("Replace preset?", "Заменить пресет?"),
                                                new String[] {
                                                    tr("Cancel", "Отмена"),
                                                    tr("Replace", "Заменить")
                                                },
                                                i -> {
                                                    if (i == 1) save.run();
                                                });
                                    else save.run();
                                }));
        a.action(
                tr("Copy from another clip", "Скопировать с клипа"),
                () -> {
                    ArrayList<JSONObject> sources = new ArrayList<>();
                    ArrayList<String> names = new ArrayList<>();
                    for (JSONObject source : a.project.ordered())
                        if (track(source) >= 0 && source != c) {
                            sources.add(source);
                            names.add(
                                    "V"
                                            + (track(source) + 1)
                                            + "  ·  "
                                            + a.project.time(start(source))
                                            + "  ·  "
                                            + source.optString("name"));
                        }
                    if (names.isEmpty()) {
                        a.message(tr("Add another visual clip", "Добавь ещё один визуальный клип"));
                        return;
                    }
                    a.choices(
                            tr("Copy motion from", "Взять движение с"),
                            names.toArray(new String[0]),
                            i ->
                                    applyMotion(
                                            c,
                                            MotionTransfer.capture(sources.get(i), a.project.fps)));
                });
        if (saved.length() > 0) a.section(tr("Saved", "Сохранённые"));
        ArrayList<String> names = new ArrayList<>();
        for (Iterator<String> it = saved.keys(); it.hasNext(); ) names.add(it.next());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        for (String name : names) {
            JSONObject sample = saved.optJSONObject(name);
            if (sample == null) continue;
            a.action(
                    name + "  ·  " + len(sample) + "f",
                    () ->
                            a.choices(
                                    name,
                                    new String[] {
                                        tr("Apply · fit duration", "Применить по длине"),
                                        tr("Delete preset", "Удалить пресет")
                                    },
                                    i -> {
                                        if (i == 0) applyMotion(c, sample);
                                        else
                                            a.choices(
                                                    tr(
                                                            "Delete saved motion?",
                                                            "Удалить сохранённое движение?"),
                                                    new String[] {
                                                        tr("Cancel", "Отмена"),
                                                        tr("Delete", "Удалить")
                                                    },
                                                    k -> {
                                                        if (k == 1)
                                                            try {
                                                                a.store.saveMotion(name, null);
                                                                presets();
                                                            } catch (Exception e) {
                                                                a.fail(e);
                                                            }
                                                    });
                                    }));
        }
        a.action(
                        tr("Reset clip motion", "Сбросить движение"),
                        () ->
                                a.choices(
                                        tr(
                                                "Reset motion and opacity?",
                                                "Сбросить движение и непрозрачность?"),
                                        new String[] {
                                            tr("Cancel", "Отмена"), tr("Reset", "Сбросить")
                                        },
                                        i -> {
                                            if (i == 1) {
                                                MotionTransfer.reset(c);
                                                a.changed();
                                                a.tools.motion();
                                            }
                                        }))
                .setTextColor(RED);
    }

    void motionHead(JSONObject c) {
        a.action(tr("XY pad · record gestures","Пульт XY · запись движений"),c.has("xyPad"),()->new TimelinePad(a).show());
        new WarpEditor(a,c).menu();
        pair(
                tr("Position", "На кадре"),
                () -> handles(false, a.tools::motion),
                tr("Path", "Траектория"),
                () -> handles(true, a.tools::motion));
        a.action(
                tr(
                        "Motion presets · save or copy",
                        "Пресеты движения · сохранить или взять с клипа"),
                this::presets);
        if (MotionClip.graphic(c)) a.action(tr("Edit graphic", "Настроить графику"), this::edit);
        if (!"adjust".equals(c.optString("kind")))
            a.action(
                    tr("Blend & track matte", "Наложение и маска дорожки"),
                    MotionLayers.enabled(c),
                    () -> composite(a.tools::motion));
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
                            "Бас",
                            "Орбита с зумом",
                            "Взмах",
                            "Пружина",
                            "Желе",
                            "Перекат",
                            "Плавание",
                            "Вихрь",
                            "Скольжение",
                            "Подскоки",
                            "Кувырок",
                            "Тремор",
                            "Вращение по шагам"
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
                        MotionChooser.show(
                                a,
                                title,
                                MotionChooser.Family.LOOP,
                                loops,
                                idx,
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

    private void editPoints(Runnable back) {
        JSONObject c = a.clip();
        if (c == null || c.optJSONObject("path") == null) return;
        a.pause();
        if (!active(c, a.frame)) a.seek(start(c));
        a.panel(tr("Edit points", "Правка точек"));
        pair(
                tr("‹ Path", "‹ Траектория"),
                back,
                tr("Play from start", "С начала"),
                () -> restart(c, true));
        MotionGizmo input =
                new MotionGizmo(a, c, true, back, () -> editPoints(back), guides, false);
        a.monitor.gizmo = input;
        TextView status = a.text("", 12, MINT);
        status.setPadding(a.dp(8), 0, a.dp(7), 0);
        a.row(status, 30);
        TextView smooth =
                a.action("", () -> input.setPointMode(!input.isSmooth(), input.isClosed()));
        TextView closed =
                a.action("", () -> input.setPointMode(input.isSmooth(), !input.isClosed()));
        TextView remove = a.action(tr("Delete point", "Удалить точку"), input::deletePoint);
        remove.setTextColor(RED);
        Runnable labels =
                () -> {
                    String count =
                            input.selection() < 0 ? "–" : Integer.toString(input.selection() + 1);
                    status.setText(
                            String.format(
                                    AppLanguage.locale(),
                                    tr("Point  %s / %d", "Точка  %s / %d"),
                                    count,
                                    input.pointCount()));
                    smooth.setText(
                            input.isSmooth()
                                    ? tr("✓  Smooth curve", "✓  Сглаживание")
                                    : tr("○  Smooth curve", "○  Сглаживание"));
                    closed.setText(
                            input.isClosed()
                                    ? tr("✓  Close path", "✓  Замкнуть путь")
                                    : tr("○  Close path", "○  Замкнуть путь"));
                    smooth.setSelected(input.isSmooth());
                    closed.setSelected(input.isClosed());
                    remove.setAlpha(input.selection() >= 0 && input.pointCount() > 2 ? 1 : .5f);
                };
        input.points(labels);
        labels.run();
        a.monitor.invalidate();
        a.hint(
                tr(
                        "Drag a handle. Tap empty space to insert a point on the nearest segment."
                                + " The first edit converts the path to handles.",
                        "Тяни за точки. Касание свободного места добавит точку к ближайшему"
                                + " отрезку. Путь пересчитается при первой правке."));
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
        String presetTitle = tr("Path presets", "Готовые траектории");
        a.action(
                presetTitle,
                route == null,
                () ->
                        MotionChooser.show(
                                a,
                                presetTitle,
                                MotionChooser.Family.PATH,
                                AppLanguage.isRussian() ? MotionPaths.RU : MotionPaths.EN,
                                -1,
                                g::preset));
        followStroke(c, reload);
        if (route == null) return;
        a.action(tr("Create stroke layer", "Создать слой линии"), () -> strokeLayer(c));
        a.action(tr("Edit points", "Правка точек"), true, () -> editPoints(reload));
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
                    MotionCurvePath.reverse(route);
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
