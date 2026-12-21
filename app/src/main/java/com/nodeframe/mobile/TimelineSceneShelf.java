package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.MotionScenes.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.graphics.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import org.json.JSONObject;

import java.util.*;
import java.util.concurrent.RejectedExecutionException;

/** Previews are independent snapshots. Only the add action writes to the user's edit. */
final class TimelineSceneShelf {
    private final TimelineActivity a;
    private int group;
    private boolean append, paper;
    private static final int EACH = 6;

    TimelineSceneShelf(TimelineActivity a) {
        this.a = a;
    }

    void open() {
        a.pause();
        paper = !hasPicture();
        append = false;
        browse();
    }

    private boolean hasPicture() {
        for (int i = 0; i < a.project.clips.length(); i++)
            if (track(a.project.clips.optJSONObject(i)) >= 0) return true;
        return false;
    }

    private int at() {
        return a.project.clips.length() == 0 ? 0 : append ? a.project.duration() : a.frame;
    }

    private Timeline composition(Draft d) {
        return d.build(
                a.project.data.optInt("width"), a.project.data.optInt("height"), a.project.fps);
    }

    private TextView button(String label, boolean active, Runnable onClick) {
        TextView t = a.button(label, active, onClick);
        t.setTextSize(12);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMinWidth(0);
        t.setPadding(a.dp(5), 0, a.dp(5), 0);
        return t;
    }

    private void browse() {
        a.panel(tr("Motion scenes", "Моушн-сцены"));
        String[] groups = MotionScenes.groups();
        LinearLayout row = a.layout(true);
        row.setPadding(a.dp(6), 0, a.dp(10), a.dp(4));
        a.filters = row;
        a.sidebar.addView(row, 1, new LinearLayout.LayoutParams(-1, -2));
        cell(
                a,
                row,
                button(
                        groups[group] + "  ▾",
                        true,
                        () ->
                                a.choices(
                                        tr("Collections", "Подборки"),
                                        groups,
                                        k -> {
                                            group = k;
                                            a.properties.scrollTo(0, 0);
                                            browse();
                                        })),
                36,
                4);
        cell(
                a,
                row,
                button(
                        paper ? tr("With background", "С фоном") : tr("No background", "Без фона"),
                        false,
                        () -> {
                            paper = !paper;
                            browse();
                        }),
                36,
                4);
        row.addView(
                icon(
                        a,
                        StudioIcon.Kind.FOLDER,
                        tr("My scenes", "Свои сцены"),
                        TEAL,
                        SOFT,
                        19,
                        this::saved),
                a.dp(37),
                a.dp(36));
        a.action(tr("My scenes · save & reuse", "Свои сцены · сохранить и вставить"), this::saved);
        for (int i = 0; i < EACH; i += 2) {
            LinearLayout pair = a.layout(true);
            a.row(pair, 114);
            for (int j = 0; j < 2; j++) {
                Draft draft = new Draft(ALL[group * EACH + i + j], 4 * a.project.fps, paper);
                LinearLayout card = a.layout(false);
                card.setBackground(ripple(a, SOFT, 14));
                card.setClipToOutline(true);
                card.setOnClickListener(v -> customize(draft));
                card.setContentDescription(
                        tr("Customize", "Настроить") + " · " + draft.recipe.label());
                card.addView(new Shot(composition(draft), false), -1, a.dp(73));
                LinearLayout line = a.layout(true);
                TextView name = a.text(draft.recipe.label(), 11, WHITE);
                name.setGravity(Gravity.CENTER_VERTICAL);
                name.setTypeface(MEDIUM);
                name.setPadding(a.dp(8), 0, a.dp(2), 0);
                name.setSingleLine();
                name.setEllipsize(TextUtils.TruncateAt.END);
                a.weight(line, name);
                line.addView(
                        icon(
                                a,
                                StudioIcon.Kind.PLUS,
                                tr("Insert", "Вставить") + " · " + draft.recipe.label(),
                                TEAL,
                                0,
                                20,
                                () -> insert(draft)),
                        a.dp(39),
                        a.dp(41));
                card.addView(line, -1, a.dp(41));
                cell(a, pair, card, 114, 6);
            }
        }
        a.hint(
                tr(
                        "Tap the image to edit. + inserts four seconds at the playhead. Each layer"
                                + " stays editable.",
                        "Нажми на картинку для настройки. Плюс добавит четыре секунды у курсора."
                                + " Каждый слой можно править отдельно."));
    }

    private void customize(Draft d) {
        a.panel(d.recipe.label());
        a.action(tr("‹ Scenes", "‹ Сцены"), this::browse);
        Timeline preview = composition(d);
        Shot shot = new Shot(preview, true);
        shot.setBackground(a.rounded(0xff0a0c12, 13));
        shot.setClipToOutline(true);
        shot.setOnClickListener(v -> shot.toggle());
        a.row(shot, 141);
        LinearLayout pinned = a.layout(true);
        pinned.setPadding(a.dp(7), 0, a.dp(11), a.dp(2));
        a.filters = pinned;
        a.sidebar.addView(pinned, 1, new LinearLayout.LayoutParams(-1, -2));
        pinned.addView(
                icon(
                        a,
                        StudioIcon.Kind.REWIND,
                        tr("Replay", "Повторить"),
                        MINT,
                        SOFT,
                        18,
                        () -> {
                            a.properties.smoothScrollTo(0, 0);
                            shot.restart();
                        }),
                a.dp(39),
                a.dp(37));
        cell(
                a,
                pinned,
                button(
                        tr("Add", "Добавить")
                                + "  ·  "
                                + preview.clips.length()
                                + tr(" layers", " сл."),
                        true,
                        () -> insert(d)),
                37,
                5);
        editText(d, true);
        editText(d, false);
        a.section(tr("Palette", "Палитра") + "  ·  " + THEMES[d.palette].name());
        for (int i = 0; i < THEMES.length; i += 5) {
            LinearLayout line = a.layout(true);
            for (int j = i; j < Math.min(i + 5, THEMES.length); j++) {
                int k = j;
                Theme theme = THEMES[j];
                View sample =
                        new View(a) {
                            final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);

                            @Override
                            protected void onDraw(Canvas c) {
                                float w = getWidth(),
                                        h = getHeight(),
                                        r = Math.min(w * .14f, h * .24f);
                                pen.setColor(theme.ink());
                                c.drawCircle(w * .295f, h * .5f, r, pen);
                                pen.setColor(theme.secondary());
                                c.drawCircle(w * .51f, h * .5f, r, pen);
                                pen.setColor(theme.primary());
                                c.drawCircle(w * .71f, h * .5f, r, pen);
                            }
                        };
                sample.setBackground(a.rounded(theme.base(), 10));
                sample.setContentDescription(theme.name());
                FrameLayout box = new FrameLayout(a);
                box.setBackground(ripple(a, j == d.palette ? TEAL : LINE, 12));
                box.setPadding(a.dp(2), a.dp(2), a.dp(2), a.dp(2));
                box.addView(sample, -1, -1);
                box.setOnClickListener(
                        v -> {
                            d.palette = k;
                            customize(d);
                        });
                cell(a, line, box, 38, 5);
            }
            a.row(line, 38);
        }
        String length = tr("Duration in frames", "Длина в кадрах");
        a.action(
                length + "   ·   " + d.frames + "   ·   " + a.project.time(d.frames),
                () ->
                        a.input(
                                length,
                                Integer.toString(d.frames),
                                true,
                                value -> {
                                    int n = Integer.parseInt(value);
                                    if (n < 1 || n > MAX - at()) throw invalid();
                                    d.frames = n;
                                    customize(d);
                                }));
        a.action(
                tr("Include background", "Добавить фон") + "   " + (d.paper ? "✓" : "○"),
                d.paper,
                () -> {
                    d.paper = !d.paper;
                    customize(d);
                });
        if (a.project.clips.length() > 0)
            a.action(
                    append ? tr("At the end", "В конец монтажа") : tr("At playhead", "У курсора"),
                    () -> {
                        append = !append;
                        customize(d);
                    });
        a.hint(
                tr(
                        "Tap the preview to pause. New layers sit above existing clips. Undo"
                                + " removes the whole scene in one step.",
                        "Касание ставит показ на паузу. Слои появятся над монтажом. Первое нажатие"
                                + " «Отменить» уберёт всю вставленную сцену."));
    }

    private void editText(Draft d, boolean title) {
        String label = title ? tr("Title", "Заголовок") : tr("Second line", "Подпись");
        String raw = title ? d.main : d.sub;
        TextView item =
                a.action(
                        label + "   ·   " + raw,
                        () ->
                                a.input(
                                        label,
                                        raw,
                                        false,
                                        s -> {
                                            if (s.length() > 300 || title && s.isEmpty())
                                                throw invalid();
                                            if (title) d.main = s;
                                            else d.sub = s;
                                            customize(d);
                                        }));
        item.setMaxLines(2);
        item.setEllipsize(TextUtils.TruncateAt.END);
    }

    private void insert(Draft d) {
        try {
            a.pause();
            place(composition(d), at());
        } catch (Exception e) {
            a.fail(e);
        }
    }

    private void place(Timeline scene, int frame) {
        try {
            JSONObject title = MotionScenes.insert(a.project, scene, frame);
            a.changed();
            a.select(title);
            a.seek(start(title) + len(title) / 2);
            a.strip.follow();
            if (MotionClip.graphic(title)) a.graphics.edit();
        } catch (Exception e) {
            a.fail(e);
        }
    }

    private void saved() {
        a.pause();
        a.panel(tr("My scenes", "Свои сцены"));
        a.action(tr("‹ Scenes", "‹ Сцены"), this::browse);
        a.action(
                tr("Save layers at playhead", "Сохранить слои у курсора"),
                true,
                () -> {
                    Set<String> initial = new HashSet<>();
                    for (JSONObject c : a.project.ordered())
                        if (MotionCollection.eligible(c)
                                && active(c, a.frame)
                                && a.project.enabled(track(c))) initial.add(c.optString("id"));
                    compose(initial, a.project.data.optString("name"), this::saved);
                });
        JSONObject saved = a.store.sceneLibrary();
        ArrayList<String> names = new ArrayList<>();
        for (Iterator<String> it = saved.keys(); it.hasNext(); ) names.add(it.next());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        if (names.isEmpty())
            a.hint(
                    tr(
                            "Choose graphic layers and solid colors in your edit. Your library is"
                                    + " available across Timeline projects on this phone.",
                            "Выбери графику и заливки из монтажа. Библиотека доступна во всех"
                                    + " проектах Timeline на этом телефоне."));
        for (String name : names) {
            JSONObject data = saved.optJSONObject(name);
            if (data == null) continue;
            a.action(
                    name,
                    () -> {
                        try {
                            Timeline adapted =
                                    MotionCollection.adapt(new Timeline(data), a.project);
                            showSaved(name, adapted);
                        } catch (Exception ex) {
                            a.fail(ex);
                        }
                    });
        }
    }

    private void showSaved(String name, Timeline preview) {
        a.panel(name);
        a.action(tr("‹ My scenes", "‹ Свои сцены"), this::saved);
        Shot shot = new Shot(preview, true);
        shot.setBackground(a.rounded(0xff0a0c12, 13));
        shot.setClipToOutline(true);
        shot.setOnClickListener(v -> shot.toggle());
        a.row(shot, 140);
        a.hint(
                preview.clips.length()
                        + tr(" layers   ·   ", " сл.   ·   ")
                        + preview.duration()
                        + "f   ·   "
                        + preview.fps
                        + " FPS");
        a.action(
                tr("Insert at playhead", "Вставить у курсора"),
                true,
                () -> place(preview, a.frame));
        if (a.project.clips.length() > 0)
            a.action(
                    tr("Append to edit", "Добавить в конец"),
                    () -> place(preview, a.project.duration()));
        a.action(
                        tr("Delete from library", "Удалить из библиотеки"),
                        () ->
                                a.choices(
                                        tr("Remove this preset?", "Удалить эту заготовку?"),
                                        new String[] {
                                            tr("Cancel", "Отмена"), tr("Delete", "Удалить")
                                        },
                                        i -> {
                                            if (i == 1)
                                                try {
                                                    a.store.saveScene(name, null);
                                                    saved();
                                                } catch (Exception e) {
                                                    a.fail(e);
                                                }
                                        }))
                .setTextColor(RED);
    }

    private static String label(JSONObject c) {
        return "V"
                + (track(c) + 1)
                + "   ·   "
                + c.optString("name")
                + "   ·   "
                + start(c)
                + "–"
                + (end(c) - 1);
    }

    void layers() {
        a.pause();
        JSONObject lead = a.clip();
        if (lead == null) return;
        List<JSONObject> group = MotionCollection.members(a.project, lead);
        if (group.isEmpty()) {
            a.inspect();
            return;
        }
        String name = lead.optString("sceneName");
        a.panel(name);
        a.action(tr("‹ Clip", "‹ Клип"), a::inspect);
        a.action(
                tr("Save this scene", "Сохранить эту сцену"),
                true,
                () -> {
                    Set<String> initial = new HashSet<>();
                    for (JSONObject c : group) initial.add(c.optString("id"));
                    compose(initial, name, this::layers);
                });
        a.action(
                tr("Move scene to playhead", "Сдвинуть сцену к курсору"),
                () -> {
                    if (MotionCollection.move(a.project, lead, a.frame)) {
                        a.changed();
                        a.strip.follow();
                        layers();
                    } else
                        a.message(
                                tr(
                                        "Not enough free space on the tracks",
                                        "На дорожках недостаточно места"));
                });
        a.section(tr("Select layer", "Выбор слоя"));
        for (int i = group.size() - 1; i >= 0; i--) {
            JSONObject c = group.get(i);
            a.action(
                    label(c),
                    c == lead,
                    () -> {
                        a.select(c);
                        if (MotionClip.graphic(c)) a.graphics.edit();
                    });
        }
        a.action(
                tr("Detach selected layer", "Отделить выбранный слой"),
                () -> {
                    MotionCollection.detach(lead);
                    a.changed();
                    a.inspect();
                });
    }

    private void compose(Set<String> selected, String initial, Runnable back) {
        a.pause();
        a.panel(tr("Save scene", "Сохранить сцену"));
        a.action(tr("‹ Back", "‹ Назад"), back);
        a.action(
                tr("Save selected", "Сохранить выбранные") + "   ·   " + selected.size(),
                true,
                () -> {
                    boolean any = false;
                    for (String id : selected)
                        if (MotionClip.graphic(a.project.byId(id))) {
                            any = true;
                            break;
                        }
                    if (!any) {
                        a.message(
                                tr(
                                        "Choose at least one graphic",
                                        "Выбери хотя бы один слой графики"));
                        return;
                    }
                    a.input(
                            tr("Scene name", "Название сцены"),
                            initial,
                            false,
                            name -> {
                                if (name.isEmpty() || name.length() > 90) throw invalid();
                                Timeline shot = MotionCollection.capture(a.project, selected, name);
                                Runnable write =
                                        () -> {
                                            try {
                                                a.store.saveScene(name, shot);
                                                a.message(tr("Scene saved", "Сцена сохранена"));
                                                saved();
                                            } catch (Exception ex) {
                                                a.fail(ex);
                                            }
                                        };
                                if (a.store.sceneLibrary().has(name))
                                    a.choices(
                                            tr(
                                                    "Replace saved scene?",
                                                    "Заменить сохранённую сцену?"),
                                            new String[] {
                                                tr("Cancel", "Отмена"), tr("Replace", "Заменить")
                                            },
                                            i -> {
                                                if (i == 1) write.run();
                                            });
                                else write.run();
                            });
                });
        a.hint(
                tr(
                        "Saves whole graphic and solid clips, timing, motion, blend and mattes"
                            + " between selected layers. Media, effects, nodes, drawn clip masks"
                            + " and transitions are omitted.",
                        "Сохраняются выбранные клипы графики и заливки целиком, время, движение,"
                                + " наложение и маски между выбранными слоями. Медиафайлы, эффекты,"
                                + " ноды, ручные маски клипа и переходы останутся в проекте."));
        LinearLayout row = a.layout(true);
        cell(
                a,
                row,
                button(
                        tr("All visible tracks", "Все включённые"),
                        false,
                        () -> {
                            selected.clear();
                            for (JSONObject c : a.project.ordered())
                                if (MotionCollection.eligible(c) && a.project.enabled(track(c)))
                                    selected.add(c.optString("id"));
                            compose(selected, initial, back);
                        }),
                36,
                4);
        cell(
                a,
                row,
                button(
                        tr("Clear", "Снять выбор"),
                        false,
                        () -> {
                            selected.clear();
                            compose(selected, initial, back);
                        }),
                36,
                4);
        a.row(row, 36);
        for (JSONObject c : a.project.ordered()) {
            if (!MotionCollection.eligible(c)) continue;
            String id = c.optString("id");
            boolean on = selected.contains(id);
            a.action(
                    (on ? "✓  " : "○  ") + label(c),
                    on,
                    () -> {
                        if (on) selected.remove(id);
                        else selected.add(id);
                        compose(selected, initial, back);
                    });
        }
    }

    /** At most one frame can be queued per visible card. Unmounted cards cancel their work. */
    private final class Shot extends ImageView implements Runnable {
        final Timeline sample;
        final boolean detail;
        final Rect visible = new Rect();
        final View parent = a.inspector;
        final int width, height;
        volatile boolean detached;
        boolean animate, pending;
        long began;
        int still;

        Shot(Timeline t, boolean detail) {
            super(a);
            this.sample = t;
            this.detail = detail;
            setScaleType(ScaleType.FIT_CENTER);
            int w = t.data.optInt("width"), h = t.data.optInt("height");
            float scale = (detail ? 400 : 224) / (float) Math.max(w, h);
            width = Math.max(2, Math.round(w * scale));
            height = Math.max(2, Math.round(h * scale));
            still = t.duration() / 2;
            if (detail)
                setContentDescription(tr("Play or pause scene", "Показать или остановить сцену"));
            animate = detail && TimelineUI.motion(a);
            began = android.os.SystemClock.uptimeMillis();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            detached = false;
            post(this);
        }

        @Override
        protected void onDetachedFromWindow() {
            detached = true;
            removeCallbacks(this);
            super.onDetachedFromWindow();
        }

        int cursor() {
            return (int)
                    (((android.os.SystemClock.uptimeMillis() - began) * sample.fps / 1000)
                            % sample.duration());
        }

        void toggle() {
            if (animate) {
                still = cursor();
                animate = false;
            } else {
                animate = true;
                began = android.os.SystemClock.uptimeMillis() - 1000L * still / sample.fps;
            }
            removeCallbacks(this);
            post(this);
        }

        void restart() {
            animate = true;
            began = android.os.SystemClock.uptimeMillis();
            removeCallbacks(this);
            post(this);
        }

        @Override
        public void run() {
            if (a.destroyed || detached || pending || parent != a.inspector) return;
            if (!a.started || !isShown() || !getLocalVisibleRect(visible) || a.playing) {
                postDelayed(this, 240);
                return;
            }
            int time = animate ? cursor() : still;
            pending = true;
            try {
                a.thumbnails.execute(
                        () -> {
                            Bitmap b = null;
                            try {
                                if (!a.destroyed && !detached) {
                                    try (TimelineRenderer r =
                                            new TimelineRenderer(
                                                    a,
                                                    new TimelineAudio(a),
                                                    true,
                                                    () -> a.destroyed || detached)) {
                                        b = r.render(sample, time, width, height);
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                            Bitmap frame = b;
                            a.main.post(
                                    () -> {
                                        pending = false;
                                        if (detached || a.destroyed || parent != a.inspector)
                                            return;
                                        if (frame != null) setImageBitmap(frame);
                                        if (animate && frame != null) postDelayed(this, 72);
                                        else if (!animate && time != still && frame != null)
                                            post(this);
                                    });
                        });
            } catch (RejectedExecutionException stopped) {
                pending = false;
            }
        }
    }
}
