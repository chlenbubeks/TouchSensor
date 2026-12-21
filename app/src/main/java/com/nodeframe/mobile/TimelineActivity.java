package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import org.json.*;

import java.io.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public final class TimelineActivity extends Activity {
    static final int BG = 0xff0e1115,
            PANEL = 0xff171b22,
            SOFT = 0xff252b34,
            WHITE = 0xffeff6fa,
            MINT = 0xff90ebce,
            MUTED = 0xffadb9c6,
            INK = 0xff0e2c25,
            RED = 0xffffa5ad;
    static final int MEDIA = 104, AUDIO = 105, LUT = 106, MP4 = 107, REPLACE = 108;
    Timeline project;
    TimelineStore store;
    TimelineStrip strip;
    TimelineAudio sound;
    TimelineRenderer renderer;
    TimelineMonitor monitor;
    TimelineTools tools;
    LinearLayout stack, body, column, inspector, topbar;
    HorizontalScrollView toolbar;
    ScrollView properties;
    View vertical, divider;
    TextView clock, play, progress, undo, redo, title;
    final Handler main = new Handler(Looper.getMainLooper());
    final ExecutorService worker = Executors.newSingleThreadExecutor(),
            io = Executors.newSingleThreadExecutor();
    final ArrayDeque<String> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    String projectId, selected = "", current, lastError = "", pendingClip;
    int frame, lane, requestedWidth = 640, revision, exportBitrate = 12;
    long epoch, job;
    float panelRatio = .35f, stripRatio = .36f;
    volatile int playback;
    volatile boolean destroyed;
    boolean playing, rendering, repeat, full, snap, started, hevc, noAudio, needsSave;
    Timeline exportProject;
    ImageView exportPreview;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        projectId = getIntent().getStringExtra("timeline");
        store = new TimelineStore(this);
        try {
            project = store.load(projectId);
        } catch (Exception e) {
            fail(e);
            finish();
            return;
        }
        current = project.data.toString();
        if (saved != null) {
            frame = saved.getInt("frame");
            selected = saved.getString("selected", "");
            pendingClip = saved.getString("pending");
            lane = saved.getInt("lane");
            job = saved.getLong("job");
            hevc = saved.getBoolean("hevc");
            noAudio = saved.getBoolean("silent");
            exportBitrate = saved.getInt("mbps", 12);
        }
        frame = Math.min(frame, project.duration() - 1);
        sound = new TimelineAudio(this);
        tools = new TimelineTools(this);
        build();
        immersive();
        loadAudio();
    }

    void immersive() {
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) immersive();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("frame", frame);
        b.putString("selected", selected);
        b.putString("pending", pendingClip);
        b.putInt("lane", lane);
        b.putLong("job", job);
        b.putBoolean("hevc", hevc);
        b.putBoolean("silent", noAudio);
        b.putInt("mbps", exportBitrate);
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (project != null) {
            request();
            main.post(poll);
        }
    }

    @Override
    protected void onStop() {
        started = false;
        pause();
        main.removeCallbacks(poll);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        worker.execute(
                () -> {
                    if (renderer != null) renderer.close();
                });
        worker.shutdown();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (full) {
            fullscreen();
            return;
        }
        if (monitor != null && monitor.mode != 0) {
            monitor.mode = 0;
            monitor.invalidate();
            return;
        }
        if (properties != null && properties.getVisibility() == View.VISIBLE) {
            closePanel();
            return;
        }
        if (needsSave) {
            choices(
                    tr("Unsaved changes", "Изменения не сохранены"),
                    new String[] {
                        tr("Retry", "Повторить"), tr("Leave without saving", "Выйти без сохранения")
                    },
                    i -> {
                        if (i == 0) save();
                        else finish();
                    });
            return;
        }
        super.onBackPressed();
    }

    int dp(float n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    LinearLayout layout(boolean row) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (row) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    GradientDrawable rounded(int color, int corner) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(corner));
        return d;
    }

    TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    TextView button(String s, boolean active, Runnable r) {
        TextView v = text(s, 13, active ? INK : WHITE);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(dp(11), 0, dp(11), 0);
        v.setMinWidth(dp(36));
        v.setMinHeight(dp(36));
        v.setBackground(rounded(active ? MINT : SOFT, 14));
        v.setOnClickListener(
                q -> {
                    q.setAlpha(.72f);
                    q.animate().alpha(1).setDuration(140);
                    r.run();
                });
        return v;
    }

    void weight(LinearLayout row, View v) {
        row.addView(v, new LinearLayout.LayoutParams(0, -1, 1));
    }

    TextView item(LinearLayout row, String name, boolean main, Runnable action) {
        TextView v = button(name, main, action);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(35));
        p.setMargins(0, 0, dp(5), 0);
        row.addView(v, p);
        return v;
    }

    private void build() {
        column = layout(false);
        column.setBackgroundColor(BG);
        topbar = layout(true);
        topbar.setPadding(dp(6), 0, dp(2), 0);
        item(
                        topbar,
                        "‹",
                        false,
                        () -> {
                            pause();
                            if (full) fullscreen();
                            closePanel();
                            onBackPressed();
                        })
                .setTextSize(23);
        title = text("", 14, WHITE);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(5), 0, dp(4), 0);
        title.setOnClickListener(v -> settings());
        weight(topbar, title);
        undo = item(topbar, "↶", false, () -> undo(false));
        redo = item(topbar, "↷", false, () -> undo(true));
        undo.setTextSize(19);
        redo.setTextSize(19);
        item(topbar, tr("History", "История"), false, this::history);
        item(topbar, "•••", false, this::settings);
        item(topbar, tr("Export", "Экспорт"), true, this::exportMenu);
        column.addView(topbar, -1, dp(44));
        progress = text("", 12, MINT);
        progress.setGravity(Gravity.CENTER);
        progress.setBackgroundColor(0xff1e3733);
        progress.setVisibility(View.GONE);
        progress.setOnClickListener(v -> showExport());
        column.addView(progress, -1, dp(27));
        body = layout(true);
        column.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        stack = layout(false);
        weight(body, stack);
        monitor = new TimelineMonitor(this);
        stack.addView(monitor, new LinearLayout.LayoutParams(-1, 0, 1));
        divider = new View(this);
        divider.setBackgroundColor(0xff36404b);
        stack.addView(divider, -1, dp(8));
        toolbar = new HorizontalScrollView(this);
        toolbar.setHorizontalScrollBarEnabled(false);
        LinearLayout buttons = layout(true);
        buttons.setPadding(dp(5), 0, dp(3), 0);
        toolbar.addView(buttons);
        item(buttons, "＋", true, this::addMedia).setTextSize(20);
        play = item(buttons, "▶", false, this::toggle);
        clock =
                item(
                        buttons,
                        "00:00:00",
                        false,
                        () -> {
                            pause();
                            seek(0);
                            strip.follow();
                        });
        clock.setTypeface(Typeface.MONOSPACE);
        item(buttons, tr("Split", "Разрез"), false, this::split);
        item(buttons, "◇", false, () -> markerAt(frame)).setTextSize(19);
        item(
                buttons,
                tr("Effects", "Эффекты"),
                false,
                () -> {
                    if (visual()) tools.effects();
                });
        item(
                buttons,
                tr("Transition", "Переход"),
                false,
                () -> {
                    if (visual()) tools.transitions();
                });
        item(
                buttons,
                tr("Color", "Цвет"),
                false,
                () -> {
                    if (visual()) tools.color();
                });
        item(
                buttons,
                tr("Motion", "Движение"),
                false,
                () -> {
                    if (visual()) tools.motion();
                });
        item(
                buttons,
                "Nodes",
                false,
                () -> {
                    if (visual()) tools.clipGraph();
                });
        item(
                buttons,
                tr("Mask", "Маска"),
                false,
                () -> {
                    if (visual()) tools.mask();
                });
        item(buttons, tr("Markers", "Маркеры"), false, this::markers);
        item(buttons, tr("Tracks", "Дорожки"), false, this::tracks);
        stack.addView(toolbar, -1, dp(43));
        strip = new TimelineStrip(this);
        stack.addView(strip, -1, dp(119));
        vertical = new View(this);
        vertical.setBackgroundColor(0xff303842);
        body.addView(vertical, dp(8), -1);
        properties = new ScrollView(this);
        properties.setBackgroundColor(PANEL);
        body.addView(properties, dp(248), -1);
        closePanel();
        divider.setContentDescription(tr("Timeline height", "Высота таймлайна"));
        vertical.setContentDescription(tr("Inspector width", "Ширина инспектора"));
        divider.setOnTouchListener(
                (v, e) -> {
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                    int[] origin = new int[2];
                    stack.getLocationOnScreen(origin);
                    stripRatio =
                            Math.max(
                                    .18f,
                                    Math.min(
                                            .67f,
                                            1
                                                    - (e.getRawY() - origin[1] + dp(46))
                                                            / Math.max(1, stack.getHeight())));
                    resize();
                    return true;
                });
        vertical.setOnTouchListener(
                (v, e) -> {
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                    int[] origin = new int[2];
                    body.getLocationOnScreen(origin);
                    panelRatio =
                            Math.max(
                                    .24f,
                                    Math.min(
                                            .65f,
                                            1
                                                    - (e.getRawX() - origin[0])
                                                            / Math.max(1, body.getWidth())));
                    resize();
                    return true;
                });
        body.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> {
                    if (r - l != or - ol || b - t != ob - ot) resize();
                });
        if (Build.VERSION.SDK_INT >= 30)
            column.setOnApplyWindowInsetsListener(
                    (v, insets) -> {
                        android.graphics.Insets pad =
                                insets.getInsets(WindowInsets.Type.displayCutout());
                        v.setPadding(pad.left, pad.top, pad.right, pad.bottom);
                        return insets;
                    });
        setContentView(column);
        refresh();
        strip.post(
                () -> {
                    strip.show(lane);
                    strip.follow();
                });
    }

    void resize() {
        if (body.getWidth() == 0) return;
        int h = Math.max(dp(54), Math.round(body.getHeight() * stripRatio));
        int w =
                Math.min(
                        body.getWidth() * 2 / 3,
                        Math.max(dp(212), Math.round(body.getWidth() * panelRatio)));
        if (strip.getLayoutParams().height != h) {
            strip.getLayoutParams().height = h;
            strip.requestLayout();
        }
        if (properties.getLayoutParams().width != w) {
            properties.getLayoutParams().width = w;
            properties.requestLayout();
        }
    }

    void fullscreen() {
        if (!full) closePanel();
        full = !full;
        for (View v : new View[] {topbar, divider, toolbar, strip})
            v.setVisibility(full ? View.GONE : View.VISIBLE);
        requestedWidth = full ? 1080 : 640;
        request();
    }

    void panel(String caption) {
        exportPreview = null;
        monitor.mode = 0;
        monitor.invalidate();
        vertical.setVisibility(View.VISIBLE);
        properties.setVisibility(View.VISIBLE);
        inspector = layout(false);
        inspector.setPadding(dp(9), dp(8), dp(9), dp(14));
        properties.removeAllViews();
        properties.addView(inspector);
        properties.scrollTo(0, 0);
        LinearLayout header = layout(true);
        TextView label = text(caption, 15, WHITE);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        weight(header, label);
        header.addView(button("×", false, this::closePanel), dp(36), dp(36));
        inspector.addView(header, -1, dp(42));
    }

    void closePanel() {
        exportPreview = null;
        monitor.mode = 0;
        monitor.invalidate();
        vertical.setVisibility(View.GONE);
        properties.setVisibility(View.GONE);
        properties.removeAllViews();
    }

    void row(View v, int height) {
        LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(-1, height < 0 ? -2 : dp(height));
        p.setMargins(0, dp(6), 0, 0);
        inspector.addView(v, p);
    }

    TextView action(String name, Runnable r) {
        return action(name, false, r);
    }

    TextView action(String name, boolean active, Runnable r) {
        TextView v = button(name, active, r);
        v.setSingleLine(false);
        v.setMaxLines(2);
        v.setMinHeight(dp(40));
        row(v, -1);
        return v;
    }

    void hint(String s) {
        row(text(s, 12, MUTED), -1);
    }

    void slider(String name, float lo, float hi, float initial, Consumer<Float> change) {
        TextView label = text(name + "  " + num(initial), 12, WHITE);
        row(label, -1);
        label.setTag(initial);
        SeekBar b = new SeekBar(this);
        b.setMax(1000);
        b.setProgress(Math.round((initial - lo) * 1000 / (hi - lo)));
        b.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar s, int p, boolean user) {
                        if (!user) return;
                        float v = lo + (hi - lo) * p / 1000f;
                        label.setTag(v);
                        label.setText(String.format(Locale.ROOT, "%s  %s", name, num(v)));
                        change.accept(v);
                        edited();
                    }

                    public void onStartTrackingTouch(SeekBar b) {}

                    public void onStopTrackingTouch(SeekBar b) {
                        changed();
                    }
                });
        label.setOnClickListener(
                v ->
                        input(
                                name,
                                num((Float) label.getTag()),
                                true,
                                val -> {
                                    float n = Float.parseFloat(val.replace(',', '.'));
                                    if (!Float.isFinite(n)) throw invalid();
                                    change.accept(n);
                                    label.setTag(n);
                                    label.setText(
                                            String.format(Locale.ROOT, "%s  %s", name, num(n)));
                                    b.setProgress(Math.round((n - lo) * 1000 / (hi - lo)));
                                    changed();
                                }));
        row(b, 31);
    }

    static String num(float f) {
        return String.format(Locale.ROOT, "%.3f", f).replaceFirst("\\.?0+$", "");
    }

    void choices(String name, String[] options, IntConsumer choose) {
        if (destroyed || isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setItems(
                        options,
                        (d, i) -> {
                            try {
                                choose.accept(i);
                            } catch (RuntimeException e) {
                                fail(e);
                            }
                        })
                .setNegativeButton(tr("Cancel", "Отмена"), null)
                .show();
    }

    void input(String name, String original, boolean number, Consumer<String> apply) {
        EditText t = new EditText(this);
        t.setSingleLine();
        t.setText(original);
        t.selectAll();
        if (number)
            t.setInputType(
                    InputType.TYPE_CLASS_NUMBER
                            | InputType.TYPE_NUMBER_FLAG_DECIMAL
                            | InputType.TYPE_NUMBER_FLAG_SIGNED);
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setView(t)
                .setNegativeButton(tr("Cancel", "Отмена"), null)
                .setPositiveButton(
                        "OK",
                        (d, i) -> {
                            try {
                                apply.accept(t.getText().toString().trim());
                            } catch (RuntimeException e) {
                                fail(e);
                            }
                        })
                .show();
    }

    void message(String s) {
        if (!destroyed) Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    void fail(Throwable e) {
        message(
                e.getMessage() == null
                        ? tr("Cannot complete action", "Не удалось выполнить действие")
                        : e.getMessage());
    }

    JSONObject clip() {
        return project.byId(selected);
    }

    void deselect() {
        selected = "";
        closePanel();
        strip.invalidate();
    }

    void select(JSONObject c) {
        if (c == null) {
            deselect();
            return;
        }
        pause();
        selected = c.optString("id");
        lane = track(c);
        if (!active(c, frame)) seek(start(c));
        strip.show(lane);
        strip.follow();
        inspect();
    }

    boolean visual() {
        if (clip() == null || track(clip()) < 0) {
            message(tr("Select a picture clip", "Выбери видеоклип или фото"));
            return false;
        }
        return true;
    }

    void refresh() {
        title.setText(
                String.format(Locale.ROOT, "Timeline  ·  %s", project.data.optString("name")));
        undo.setEnabled(!past.isEmpty());
        redo.setEnabled(!future.isEmpty());
        undo.setAlpha(past.isEmpty() ? .4f : 1);
        redo.setAlpha(future.isEmpty() ? .4f : 1);
        clock.setText(project.time(frame));
        strip.invalidate();
        request();
    }

    void edited() {
        revision++;
        strip.invalidate();
        request();
    }

    void changed() {
        project.updateBeats();
        String next = project.data.toString();
        if (!next.equals(current)) {
            if (past.size() >= 40) past.removeFirst();
            past.addLast(current);
            future.clear();
            current = next;
            save();
        }
        revision++;
        frame = Math.min(frame, project.duration() - 1);
        refresh();
    }

    void save() {
        try {
            store.save(projectId, current);
            needsSave = false;
        } catch (IOException e) {
            needsSave = true;
            message(tr("Could not save project", "Не удалось сохранить проект"));
        }
    }

    void undo(boolean forward) {
        ArrayDeque<String> src = forward ? future : past, dst = forward ? past : future;
        if (src.isEmpty()) return;
        pause();
        dst.addLast(current);
        current = src.removeLast();
        project = new Timeline(current);
        revision++;
        frame = Math.min(frame, project.duration() - 1);
        lane = Math.max(-project.audio(), Math.min(lane, project.video() - 1));
        save();
        closePanel();
        loadAudio();
        refresh();
    }

    void history() {
        pause();
        List<File> files = store.history(projectId);
        String[] names = new String[files.size()];
        DateFormat df = new java.text.SimpleDateFormat("dd MMM · HH:mm:ss", AppLanguage.locale());
        for (int i = 0; i < names.length; i++)
            names[i] =
                    (i == 0 ? tr("Current", "Сейчас") : "−" + i)
                            + "   "
                            + df.format(new Date(files.get(i).lastModified()));
        choices(
                tr("Restore a version", "Восстановить версию"),
                names,
                i -> {
                    try {
                        project = new Timeline(TimelineStore.read(files.get(i)));
                        deselect();
                        lane = 0;
                        changed();
                        loadAudio();
                    } catch (IOException | IllegalArgumentException e) {
                        fail(e);
                    }
                });
    }

    void seek(int at) {
        frame = Math.max(0, Math.min(at, project.duration() - 1));
        clock.setText(project.time(frame));
        strip.invalidate();
        request();
    }

    void pause() {
        playing = false;
        playback++;
        main.removeCallbacks(tick);
        if (play != null) play.setText("▶");
    }

    void toggle() {
        if (playing) {
            pause();
            return;
        }
        if (project.clips.length() == 0) {
            addMedia();
            return;
        }
        if (frame >= project.duration() - 1) frame = 0;
        playing = true;
        play.setText("Ⅱ");
        epoch = SystemClock.uptimeMillis() - 1000L * frame / project.fps;
        int rev = ++playback, at = frame;
        Timeline snap = new Timeline(project.data.toString());
        new Thread(() -> sound.play(snap, at, () -> destroyed || rev != playback), "Timeline-sound")
                .start();
        main.post(tick);
    }

    final Runnable tick =
            new Runnable() {
                public void run() {
                    if (!playing || destroyed) return;
                    int pos = (int) ((SystemClock.uptimeMillis() - epoch) * project.fps / 1000);
                    if (pos >= project.duration()) {
                        seek(project.duration() - 1);
                        pause();
                        return;
                    }
                    if (frame != pos) {
                        seek(pos);
                        strip.follow();
                    }
                    main.postDelayed(this, Math.max(8, 500 / project.fps));
                }
            };
    int modelRevision = -1;
    Timeline frozen;

    void request() {
        if (!started || destroyed) return;
        if (rendering) {
            repeat = true;
            return;
        }
        if (modelRevision != revision) {
            frozen = new Timeline(project.data.toString());
            modelRevision = revision;
        }
        rendering = true;
        repeat = false;
        int at = frame, rev = revision;
        Timeline snapshot = frozen;
        int[] size = snapshot.settings().previewSize(requestedWidth);
        worker.execute(
                () -> {
                    Bitmap result = null;
                    String issue = "";
                    try {
                        if (renderer == null)
                            renderer = new TimelineRenderer(this, sound, false, () -> destroyed);
                        result = renderer.render(snapshot, at, size[0], size[1]);
                    } catch (Exception ex) {
                        issue =
                                ex.getMessage() == null
                                        ? tr("Preview error", "Ошибка предпросмотра")
                                        : ex.getMessage();
                    }
                    Bitmap rendered = result;
                    String error = issue;
                    main.post(
                            () -> {
                                if (destroyed) return;
                                rendering = false;
                                if (rev == revision) {
                                    if (!error.isEmpty() && !lastError.equals(error))
                                        message(error);
                                    lastError = error;
                                    monitor.picture = rendered;
                                    monitor.invalidate();
                                }
                                if (repeat) request();
                            });
                });
    }

    void addMedia() {
        pause();
        choices(
                tr("Add to timeline", "Добавить на таймлайн"),
                new String[] {
                    tr("Video or photo", "Видео или фото"),
                            tr("Audio from music or video", "Звук из музыки или видео"),
                    tr("Adjustment layer", "Корректирующий слой"), tr("Solid color", "Заливка"),
                    tr("New video track", "Новая видеодорожка"),
                            tr("New audio track", "Новая аудиодорожка")
                },
                i -> {
                    if (i < 2) {
                        pick(i == 0 ? MEDIA : AUDIO);
                        return;
                    }
                    if (i >= 4) {
                        addLane(i == 5);
                        return;
                    }
                    int track = i == 2 ? Math.max(1, lane) : Math.max(0, lane);
                    if (track >= project.video()) put(project.data, "videoTracks", track + 1);
                    int frames = i == 2 ? Math.max(1, project.duration() - frame) : project.fps * 4;
                    if (frames == 1) frames = project.fps * 4;
                    int pos = project.free(null, track, frame, frames);
                    JSONObject c =
                            project.add(
                                    i == 2 ? "adjust" : "solid",
                                    i == 2 ? tr("Adjustment", "Коррекция") : tr("Solid", "Заливка"),
                                    "",
                                    track,
                                    pos,
                                    frames);
                    changed();
                    select(c);
                });
    }

    void addLane(boolean audio) {
        if (audio) {
            lane = -project.audio() - 1;
            put(project.data, "audioTracks", -lane);
        } else {
            lane = project.video();
            put(project.data, "videoTracks", lane + 1);
        }
        deselect();
        changed();
        strip.show(lane);
    }

    void tracks() {
        choices(
                tr("Tracks", "Дорожки"),
                new String[] {
                    tr("+ Video", "+ Видео"),
                    tr("+ Audio", "+ Звук"),
                    tr("Fit timeline", "Весь таймлайн"),
                    tr("Snapping", "Привязка") + (snap ? " ✓" : "")
                },
                i -> {
                    if (i < 2) addLane(i == 1);
                    else if (i == 2) strip.fit();
                    else snap = !snap;
                });
    }

    void pick(int code) {
        pause();
        pendingClip = selected;
        Intent i =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                        .setType("*/*");
        if (code != LUT) {
            boolean a = code == AUDIO || code == REPLACE && clip() != null && track(clip()) < 0;
            i.putExtra(
                    Intent.EXTRA_MIME_TYPES, new String[] {a ? "audio/*" : "image/*", "video/*"});
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, code != REPLACE);
        }
        startActivityForResult(i, code);
    }

    void loadAudio() {
        for (JSONObject c : project.ordered()) if (track(c) < 0 && sound.get(c) == null) decode(c);
    }

    void decode(JSONObject c) {
        JSONObject copy = parse(c.toString());
        io.execute(
                () -> {
                    try {
                        sound.load(copy, () -> destroyed);
                        main.post(
                                () -> {
                                    if (!destroyed) {
                                        strip.invalidate();
                                        request();
                                    }
                                });
                    } catch (Exception e) {
                        main.post(() -> fail(e));
                    }
                });
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (code == MP4) {
            if (uri != null) startExport(uri);
            return;
        }
        if (code == LUT) {
            if (uri != null) importLut(uri, pendingClip);
            return;
        }
        List<Uri> items = new ArrayList<>();
        if (data.getClipData() != null)
            for (int i = 0; i < data.getClipData().getItemCount(); i++)
                items.add(data.getClipData().getItemAt(i).getUri());
        else if (uri != null) items.add(uri);
        JSONObject replace = code == REPLACE ? project.byId(pendingClip) : null;
        if (code == REPLACE && replace == null) return;
        boolean a = code == AUDIO || replace != null && track(replace) < 0;
        int target = a ? Math.min(lane, -1) : Math.max(lane, 0), pos = frame;
        for (Uri u : items)
            try {
                if (u == null || !"content".equals(u.getScheme())) continue;
                try {
                    getContentResolver()
                            .takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException e) {
                    message(
                            tr(
                                    "Temporary file access only",
                                    "Файл доступен только на время сеанса"));
                }
                String name = tr("Clip", "Клип");
                try (Cursor cur =
                        getContentResolver()
                                .query(
                                        u,
                                        new String[] {OpenableColumns.DISPLAY_NAME},
                                        null,
                                        null,
                                        null)) {
                    if (cur != null && cur.moveToFirst()) name = cur.getString(0);
                }
                String mime = getContentResolver().getType(u);
                boolean photo = !a && mime != null && mime.startsWith("image/");
                int frames = project.fps * 5;
                boolean hasAudio = false;
                if (!photo) {
                    MediaMetadataRetriever m = new MediaMetadataRetriever();
                    try {
                        m.setDataSource(this, u);
                        hasAudio =
                                "yes"
                                        .equalsIgnoreCase(
                                                m.extractMetadata(
                                                        MediaMetadataRetriever
                                                                .METADATA_KEY_HAS_AUDIO));
                        if (a && !hasAudio)
                            throw new IOException(tr("No audio track", "В файле нет звука"));
                        long ms =
                                Long.parseLong(
                                        m.extractMetadata(
                                                MediaMetadataRetriever.METADATA_KEY_DURATION));
                        frames = (int) Math.min(MAX, Math.max(1, (ms * project.fps + 999) / 1000));
                    } finally {
                        m.release();
                    }
                }
                String kind = photo ? "image" : a ? "audio" : "video";
                JSONObject c;
                if (replace != null) {
                    c = replace;
                    put(c, "kind", kind);
                    put(c, "name", name);
                    put(c, "uri", u.toString());
                    put(c, "in", 0);
                    put(c, "sourceFrames", frames);
                    c.remove("freeze");
                    put(c, "frames", Math.min(len(c), frames));
                } else {
                    pos = project.free(null, target, pos, frames);
                    c = project.add(kind, name, u.toString(), target, pos, frames);
                    pos = end(c);
                }
                if (!a) put(c, "hasAudio", hasAudio);
                if (a) decode(c);
                changed();
                select(c);
            } catch (Exception e) {
                fail(e);
            }
    }

    void importLut(Uri uri, String id) {
        io.execute(
                () -> {
                    String ref = TimelineStore.uid();
                    File f = new File(getFilesDir(), ref + ".cube");
                    try {
                        try (InputStream in = getContentResolver().openInputStream(uri);
                                FileOutputStream out = new FileOutputStream(f)) {
                            byte[] bytes = new byte[32768];
                            int size = 0;
                            for (int count; (count = in.read(bytes)) >= 0; ) {
                                if ((size += count) > 24 * 1024 * 1024) throw invalid();
                                out.write(bytes, 0, count);
                            }
                        }
                        try (Reader r = new FileReader(f)) {
                            new TimelineGrade.Cube(r);
                        }
                        main.post(
                                () -> {
                                    JSONObject c = project.byId(id);
                                    if (c == null || destroyed) return;
                                    put(child(c, "colorGrade"), "lut", ref);
                                    changed();
                                    if (clip() == c) tools.color();
                                });
                    } catch (Exception e) {
                        f.delete();
                        main.post(
                                () ->
                                        message(
                                                tr(
                                                        "Expected a 3D .cube LUT (2–65)",
                                                        "Нужен файл .cube с трёхмерной LUT"
                                                            + " (2–65)")));
                    }
                });
    }

    void split() {
        pause();
        JSONObject c = clip();
        if (c == null || frame <= start(c) || frame >= end(c)) {
            message(
                    tr(
                            "Position the playhead inside the clip",
                            "Поставь курсор внутри выбранного клипа"));
            return;
        }
        JSONObject tail = project.split(c, frame);
        changed();
        select(tail);
    }

    void contextMenu() {
        choices(
                clip().optString("name"),
                new String[] {
                    tr("Split here", "Разрезать здесь"),
                    tr("Duplicate", "Дублировать"),
                    tr("Trim start to playhead", "Обрезать до курсора"),
                    tr("Trim end to playhead", "Обрезать после курсора"),
                    tr("Reverse", "Реверс"),
                    tr("Freeze frame", "Стоп-кадр"),
                    tr("Rename", "Переименовать"),
                    tr("Remove", "Удалить")
                },
                this::editClip);
    }

    void editClip(int i) {
        JSONObject c = clip();
        if (c == null) return;
        pause();
        switch (i) {
            case 0:
                split();
                return;
            case 1:
                JSONObject next =
                        project.duplicate(c, project.free(null, track(c), end(c), len(c)));
                changed();
                select(next);
                return;
            case 2:
                if (active(c, frame)) trim(c, frame, end(c));
                break;
            case 3:
                if (active(c, frame)) trim(c, start(c), frame + 1);
                break;
            case 4:
                put(c, "reverse", !c.optBoolean("reverse"));
                break;
            case 5:
                if (!c.optString("kind").equals("video")) {
                    message(tr("Select a video", "Выбери видео"));
                    return;
                }
                if (c.has("freeze")) c.remove("freeze");
                else put(c, "freeze", source(c, frame));
                break;
            case 6:
                input(
                        tr("Clip name", "Имя клипа"),
                        c.optString("name"),
                        false,
                        name -> {
                            put(c, "name", name);
                            changed();
                            inspect();
                        });
                return;
            case 7:
                project.clips.remove(project.index(c));
                deselect();
                changed();
                return;
        }
        changed();
        inspect();
    }

    void inspect() {
        JSONObject c = clip();
        if (c == null) return;
        panel(c.optString("name"));
        action(tr("Remove", "Удалить"), () -> editClip(7)).setTextColor(RED);
        action(tr("Edit clip", "Правка клипа") + "  ·  " + project.time(len(c)), this::contextMenu);
        action(
                tr("Start", "Начало") + "  ·  " + start(c),
                () ->
                        input(
                                tr("Start frame", "Начальный кадр"),
                                "" + start(c),
                                true,
                                s -> {
                                    int at = Integer.parseInt(s);
                                    if (at < 0
                                            || at > MAX - len(c)
                                            || project.free(c, track(c), at, len(c)) != at)
                                        throw invalid();
                                    put(c, "start", at);
                                    changed();
                                    select(c);
                                }));
        action(
                tr("Length", "Длина") + "  ·  " + len(c),
                () ->
                        input(
                                tr("Frames", "Кадры"),
                                "" + len(c),
                                true,
                                s -> {
                                    int n = Integer.parseInt(s);
                                    if (n < 1
                                            || n > MAX - start(c)
                                            || project.free(c, track(c), start(c), n) != start(c))
                                        throw invalid();
                                    boolean finite =
                                            c.optString("kind").equals("video") || track(c) < 0;
                                    if (finite
                                            && !c.has("freeze")
                                            && n + c.optInt("in") > c.optInt("sourceFrames"))
                                        throw invalid();
                                    if (n < len(c)) trim(c, start(c), start(c) + n);
                                    else put(c, "frames", n);
                                    changed();
                                    inspect();
                                }));
        if (track(c) < 0) {
            action(tr("Find beats", "Найти биты"), true, this::findBeats);
            slider(
                    tr("Volume", "Громкость"),
                    0,
                    2,
                    f(c, "gain", 1),
                    v -> put(c, "gain", Math.max(0, v)));
        } else {
            if (c.optString("kind").equals("solid"))
                action(
                        tr("Fill color", "Цвет заливки"),
                        () ->
                                chooseColor(
                                        x -> {
                                            put(c, "color", x);
                                            changed();
                                        }));
            action(tr("Effects", "Эффекты"), true, tools::effects);
            action(tr("Clip nodes", "Ноды клипа"), tools::clipGraph);
            action(tr("Transition", "Переход"), tools::transitions);
            action(tr("Color", "Цвет"), tools::color);
            action(tr("Motion & curves", "Движение и кривые"), tools::motion);
            action(tr("Mask & tracking", "Маска и трекинг"), tools::mask);
            if (!c.optString("uri").isEmpty()) {
                action(
                        c.optBoolean("fit") ? tr("Fit", "Вписать") : tr("Fill", "Заполнить"),
                        () -> {
                            put(c, "fit", !c.optBoolean("fit"));
                            changed();
                            inspect();
                        });
            }
            if (c.optString("kind").equals("video")
                    && c.optBoolean("hasAudio", true)
                    && !c.has("freeze"))
                action(
                        tr("Extract audio", "Извлечь звук"),
                        () -> {
                            int target = -1;
                            while (target >= -project.audio()
                                    && project.free(null, target, start(c), len(c)) != start(c))
                                target--;
                            if (target < -project.audio())
                                put(project.data, "audioTracks", -target);
                            JSONObject a =
                                    project.add(
                                            "audio",
                                            c.optString("name"),
                                            c.optString("uri"),
                                            target,
                                            start(c),
                                            len(c));
                            put(a, "in", c.optInt("in"));
                            put(a, "reverse", c.optBoolean("reverse"));
                            put(a, "sourceFrames", c.optInt("sourceFrames", len(c)));
                            decode(a);
                            changed();
                            select(a);
                        });
        }
        if (!c.optString("uri").isEmpty())
            action(tr("Replace file", "Заменить файл"), () -> pick(REPLACE));
        hint(
                tr(
                        "Hold a clip for quick edits. Drag its edges to trim.",
                        "Удерживай клип для меню. Тяни за края для обрезки."));
    }

    void findBeats() {
        JSONObject c = clip();
        if (c == null || track(c) >= 0) return;
        if (sound.get(c) == null) {
            message(tr("Audio is loading", "Звук ещё загружается"));
            return;
        }
        pause();
        List<Integer> positions = sound.get(c).beats(c, project.fps);
        String id = c.optString("id");
        for (int i = project.markers.length() - 1; i >= 0; i--)
            if (id.equals(project.markers.optJSONObject(i).optString("source")))
                project.markers.remove(i);
        for (int at : positions)
            project.markers.put(
                    obj(
                            "at",
                            at,
                            "name",
                            "Beat",
                            "beat",
                            true,
                            "source",
                            id,
                            "sampleFrame",
                            source(c, at),
                            "color",
                            0xffbbadff));
        changed();
        message(tr("Beat markers", "Маркеров битов") + " · " + positions.size());
    }

    void chooseColor(IntConsumer use) {
        int[] colors = {
            0xff8ee9c9,
            0xffffb56b,
            0xffa7baff,
            0xfffa869e,
            0xffcd9eff,
            0xfff9df70,
            0xffffffff,
            0xff000000
        };
        choices(
                tr("Color", "Цвет"),
                new String[] {
                    tr("Mint", "Мята"),
                    tr("Orange", "Оранжевый"),
                    tr("Blue", "Синий"),
                    tr("Red", "Красный"),
                    tr("Violet", "Фиолетовый"),
                    tr("Yellow", "Жёлтый"),
                    tr("White", "Белый"),
                    tr("Black", "Чёрный")
                },
                i -> use.accept(colors[i]));
    }

    void markerAt(int at) {
        pause();
        input(
                tr("Marker name", "Подпись маркера"),
                "M" + (project.markers.length() + 1),
                false,
                s ->
                        chooseColor(
                                color -> {
                                    project.marker(at, s, color);
                                    changed();
                                }));
    }

    void marker(JSONObject m) {
        choices(
                m.optString("name"),
                new String[] {tr("Rename", "Имя"), tr("Color", "Цвет"), tr("Remove", "Удалить")},
                i -> {
                    if (i == 0)
                        input(
                                tr("Marker name", "Имя маркера"),
                                m.optString("name"),
                                false,
                                v -> {
                                    put(m, "name", v);
                                    m.remove("beat");
                                    changed();
                                });
                    else if (i == 1)
                        chooseColor(
                                color -> {
                                    put(m, "color", color);
                                    changed();
                                });
                    else {
                        for (int k = 0; k < project.markers.length(); k++)
                            if (project.markers.opt(k) == m) project.markers.remove(k);
                        changed();
                    }
                });
    }

    void markers() {
        pause();
        panel(tr("Markers", "Маркеры"));
        action(tr("Add here", "Добавить здесь"), true, () -> markerAt(frame));
        action(
                tr("Remove beats", "Убрать биты"),
                () -> {
                    for (int i = project.markers.length() - 1; i >= 0; i--)
                        if (project.markers.optJSONObject(i).optBoolean("beat"))
                            project.markers.remove(i);
                    changed();
                    markers();
                });
        ArrayList<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < project.markers.length(); i++)
            list.add(project.markers.optJSONObject(i));
        list.sort(Comparator.comparingInt(o -> o.optInt("at")));
        for (JSONObject m : list) {
            TextView b =
                    action(
                            project.time(m.optInt("at")) + " · " + m.optString("name"),
                            () -> {
                                seek(m.optInt("at"));
                                strip.follow();
                                marker(m);
                            });
            b.setTextColor(m.optInt("color"));
        }
    }

    void settings() {
        panel("Timeline");
        action(
                project.data.optString("name"),
                () ->
                        input(
                                tr("Project name", "Имя проекта"),
                                project.data.optString("name"),
                                false,
                                s -> {
                                    if (!s.isEmpty()) put(project.data, "name", s);
                                    changed();
                                    settings();
                                }));
        ProjectSettings format = project.settings();
        action(
                format.width + " × " + format.height + " · " + project.fps + " FPS",
                () ->
                        input(
                                tr("Width × height", "Ширина × высота"),
                                format.width + "x" + format.height,
                                false,
                                s -> {
                                    String[] size = s.toLowerCase(Locale.ROOT).split("[x×]");
                                    if (size.length != 2) throw invalid();
                                    int w = Integer.parseInt(size[0].trim()),
                                            h = Integer.parseInt(size[1].trim());
                                    new Timeline("test", w, h, project.fps);
                                    put(project.data, "width", w);
                                    put(project.data, "height", h);
                                    changed();
                                    settings();
                                }));
        action(
                tr("Proxy", "Прокси")
                        + " · "
                        + (project.data.optInt("proxy") == 0
                                ? tr("Off", "Выкл.")
                                : project.data.optInt("proxy") + " px"),
                () -> {
                    choices(
                            tr("Proxy · long edge", "Прокси · длинная сторона"),
                            new String[] {tr("Off", "Выкл."), "360 px", "540 px", "720 px"},
                            i -> {
                                put(project.data, "proxy", new int[] {0, 360, 540, 720}[i]);
                                changed();
                                settings();
                            });
                });
        hint(
                tr(
                        "Proxy frames are saved during playback. Export uses the original files.",
                        "Прокси-кадры сохраняются при просмотре. Экспорт читает оригиналы."));
        action(
                tr("Snap clips", "Привязка клипов"),
                snap,
                () -> {
                    snap = !snap;
                    settings();
                });
        action(tr("Tracks", "Дорожки"), this::tracks);
        action(tr("Markers", "Маркеры"), this::markers);
        action(tr("Project history", "История проекта"), this::history);
        hint(
                tr(
                        "Drag dividers to resize panels. Double tap the picture for full screen.",
                        "Тяни разделители для изменения панелей. Дважды коснись картинки для"
                            + " полного экрана."));
    }

    void exportMenu() {
        pause();
        if (ExportService.isRunning()) {
            showExport();
            return;
        }
        panel(tr("Video export", "Экспорт видео"));
        ProjectSettings ps = project.settings();
        hint(
                ps.width
                        + " × "
                        + ps.height
                        + " · "
                        + ps.frameRate
                        + " FPS · "
                        + project.time(project.duration()));
        action(
                hevc ? "H.265 / HEVC" : "H.264 / AVC",
                () -> {
                    hevc = !hevc;
                    exportMenu();
                });
        action(
                exportBitrate + " Mbps",
                () ->
                        input(
                                "Mbps",
                                String.valueOf(exportBitrate),
                                true,
                                v -> {
                                    int rate = Integer.parseInt(v);
                                    if (rate < 1 || rate > 500) throw invalid();
                                    exportBitrate = rate;
                                    exportMenu();
                                }));
        action(
                (noAudio ? "" : "✓ ") + tr("Audio tracks", "Аудиодорожки"),
                !noAudio,
                () -> {
                    noAudio = !noAudio;
                    exportMenu();
                });
        action(
                tr("Export MP4", "Экспорт MP4"),
                true,
                () -> {
                    if (project.clips.length() == 0) {
                        message(tr("Add media first", "Сначала добавь медиа"));
                        return;
                    }
                    if (Build.VERSION.SDK_INT >= 33
                            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                                    != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(
                                new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 150);
                    } else destination();
                });
        hint(
                tr(
                        "Video clips are silent. Use Extract audio to include the soundtrack.",
                        "Видеоклипы без звука. Чтобы добавить дорожку, нажми «Извлечь звук»."));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 150) destination();
    }

    void destination() {
        if (ExportService.isRunning()) return;
        exportProject = new Timeline(project.data.toString());
        ExportFolder folder = new ExportFolder(this);
        Uri tree = folder.tree();
        String file =
                ExportFolder.filename(
                        project.data.optString("name"), false, System.currentTimeMillis());
        if (tree == null) askDestination(file);
        else
            io.execute(
                    () -> {
                        try {
                            Uri target = folder.create(tree, file);
                            main.post(
                                    () -> {
                                        if (!destroyed && !isFinishing()) startExport(target);
                                    });
                        } catch (Exception e) {
                            main.post(
                                    () -> {
                                        if (!destroyed) askDestination(file);
                                    });
                        }
                    });
    }

    void askDestination(String name) {
        startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("video/mp4")
                        .putExtra(Intent.EXTRA_TITLE, name),
                MP4);
    }

    void startExport(Uri uri) {
        Timeline snap =
                exportProject == null ? new Timeline(project.data.toString()) : exportProject;
        exportProject = null;
        ExportSettings options =
                new ExportSettings(
                        snap.data.optInt("width"),
                        snap.data.optInt("height"),
                        snap.fps,
                        hevc ? ExportSettings.Codec.H265 : ExportSettings.Codec.H264,
                        exportBitrate * 1000000,
                        !noAudio,
                        5000,
                        true,
                        true,
                        true);
        try {
            job = ExportService.startTimeline(this, snap, uri, options);
            showExport();
        } catch (RuntimeException ex) {
            fail(ex);
        }
    }

    void showExport() {
        ExportService.Snapshot state = ExportService.snapshot();
        if (state.state != ExportService.State.RUNNING) return;
        panel(tr("Export in progress", "Идёт экспорт"));
        exportPreview = new ImageView(this);
        exportPreview.setContentDescription(tr("Rendered frame", "Кадр экспорта"));
        exportPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        exportPreview.setImageBitmap(state.preview);
        row(exportPreview, 102);
        action(tr("Cancel export", "Отменить экспорт"), this::cancelExport).setTextColor(RED);
        hint(
                tr(
                        "You can keep editing or leave the app.",
                        "Можно продолжать монтаж или свернуть приложение."));
    }

    void cancelExport() {
        if (ExportService.isRunning())
            choices(
                    tr("Export in progress", "Идёт экспорт"),
                    new String[] {tr("Cancel export", "Отменить экспорт")},
                    i -> ExportService.cancel(this));
    }

    final Runnable poll =
            new Runnable() {
                public void run() {
                    if (!started || destroyed) return;
                    ExportService.Snapshot s = ExportService.snapshot();
                    if (s.state == ExportService.State.RUNNING) {
                        progress.setVisibility(View.VISIBLE);
                        if (exportPreview != null && s.preview != null)
                            exportPreview.setImageBitmap(s.preview);
                        progress.setText(
                                String.format(
                                        Locale.ROOT,
                                        "MP4   %d%%    ·    %d / %d%s     › %s",
                                        Math.max(0, s.progress),
                                        s.frame,
                                        s.totalFrames,
                                        (s.estimatedRemainingMs < 0
                                                ? ""
                                                : "    ·    ≈ "
                                                        + (s.estimatedRemainingMs / 1000)
                                                        + tr(" s", " с")),
                                        tr("Details", "Детали")));
                    } else {
                        progress.setVisibility(View.GONE);
                        if (exportPreview != null) closePanel();
                        if (job != 0 && s.jobId == job && s.message != null) {
                            message(s.message);
                            job = 0;
                        }
                    }
                    main.postDelayed(this, 300);
                }
            };
}
