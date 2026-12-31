package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineUI.*;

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
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import org.json.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public final class TimelineActivity extends Activity {
    private final DebugTools.Gesture debugGesture=new DebugTools.Gesture();
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
        debugGesture.observe(event);
        return super.dispatchTouchEvent(event);
    }

    static final int BG = 0xff0b0e14,
            PANEL = 0xff151a23,
            SOFT = 0xff222a38,
            WHITE = 0xfff4f6fb,
            MINT = 0xff7ceac5,
            MUTED = 0xffaab7cc,
            INK = 0xff082c25,
            RED = 0xffffa1ae;
    LinearLayout dock, sidebar, panelHead;
    View filters;
    TimelineGallery gallery;
    final ExecutorService thumbnails = Executors.newSingleThreadExecutor();
    final ArrayList<Runnable> playheadUpdates = new ArrayList<>();

    void releaseFilters() {
        playheadUpdates.clear();
        gallery = null;
        if (monitor != null) monitor.gizmo = null;
        if(monitor!=null&&monitor.warp!=null){monitor.warp=null;request();}
        if(monitor!=null&&monitor.focus!=null){
            monitor.focus.finish();
            monitor.focus=null;
            request();
        }
        if (filters != null) {
            sidebar.removeView(filters);
            filters = null;
        }
        if (monitor != null && monitor.region != null) {
            monitor.region = null;
            request();
        }
        if (monitor != null) monitor.audition = null;
    }

    String panelTitle;
    ProgressBar meter;
    TextView meta, snapButton,rotationLabel,historyKey,exportKey,finder;
    
    private int barSize=-1;
    static final int MEDIA = 104, AUDIO = 105, LUT = 106, MP4 = 107, REPLACE = 108;
    Timeline project;
    TimelineStore store;
    TimelineStrip strip;
    TimelineAudio sound;
    TimelineRenderer renderer;
    TimelineMonitor monitor;
    ViewerSurface viewer;
    boolean copyOriginal=true;
    TimelineTools tools;
    final EditLab lab=new EditLab(this);
    final ClipSpeedPanel clipSpeed = new ClipSpeedPanel(this);
    final CutWorkspace cut = new CutWorkspace(this);
    CutRotation rotation;
    TimelinePreview preview;
    private final PreviewPace pace = new PreviewPace();
    private boolean adaptive = true, parallel = true;
    static final int LAYER_MEDIA=118, FILL_SLOT=119;
    private int mediaReview;
    void rotateWorkspace(){
        RenderTrace.event("timeline.rotate");
        rotation.manual();
        boolean resume=playing;
        cut.set(!cut.active);
        if(resume&&!playing)toggle();
    }
    private CutLoop playbackLoop;
    private BeatClock musicClock;
    BeatPanel beatPanel;
    final TimelineMotion graphics = new TimelineMotion(this);
    final TimelineSceneShelf scenes = new TimelineSceneShelf(this);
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
    int frame, lane, requestedWidth = 640, revision, exportBitrate = 12, playbackStart;
    long epoch, job;
    float panelRatio = .35f, stripRatio = .36f;
    volatile int playback;
    volatile boolean destroyed;
    boolean playing, rendering, repeat, full, snap, started, hevc, noAudio, needsSave;
    Timeline exportProject;
    private DeliveryPanel deliveryPanel;
    private TextView deliveryStatus;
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
        SharedPreferences prefs = getSharedPreferences("timeline-layout", MODE_PRIVATE);
        rotation=new CutRotation(this,prefs.getBoolean("auto-rotate",true));
        adaptive=prefs.getBoolean("adaptive",true);
        parallel=prefs.getBoolean("fast-export",true);
        snap = prefs.getBoolean("snap", false);
        panelRatio = prefs.getFloat("panel", .36f);
        stripRatio = prefs.getFloat("strip", .36f);
        if (saved != null) {
            frame = saved.getInt("frame");
            selected = saved.getString("selected", "");
            pendingClip = saved.getString("pending");
            lane = saved.getInt("lane");
            job = saved.getLong("job");
            hevc = saved.getBoolean("hevc");
            noAudio = saved.getBoolean("silent");
            exportBitrate = saved.getInt("mbps", 12);
            copyOriginal=saved.getBoolean("copyVideo",true);
        }
        frame = Math.min(frame, project.duration() - 1);
        sound = new TimelineAudio(this);
        preview = new TimelinePreview(this, prefs);
        tools = new TimelineTools(this);
        build();
        cut.restore(saved);
        if(saved==null&&getIntent().getBooleanExtra("cut_edit",false)){
            rotation.manual();
            if(getIntent().getBooleanExtra("beat_deck",false)) cut.deck.index=2;
            cut.set(true);
        }
        immersive();
        if(saved==null)reviewSources(false);
        loadAudio();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (column == null) return;
        immersive();
        column.requestApplyInsets();
        column.post(() -> {
            if (destroyed) return;
            resize();
            strip.follow();
            request();
        });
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
        cut.save(b);
        b.putInt("frame", frame);
        b.putString("selected", selected);
        b.putString("pending", pendingClip);
        b.putInt("lane", lane);
        b.putLong("job", job);
        b.putBoolean("hevc", hevc);
        b.putBoolean("silent", noAudio);
        b.putInt("mbps", exportBitrate);
        b.putBoolean("copyVideo",copyOriginal);
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        if (project != null) {
            rotation.start();
            request();
            main.post(poll);
        }
    }

    @Override
    protected void onStop() {
        started = false;
        if(beatPanel!=null)beatPanel.dismiss();
        if(rotation!=null)rotation.stop();
        getSharedPreferences("timeline-layout", MODE_PRIVATE)
                .edit()
                .putBoolean("snap", snap)
                .putFloat("panel", panelRatio)
                .putFloat("strip", stripRatio)
                .apply();
        if (strip != null) strip.film.idle();
        pause();
        main.removeCallbacks(poll);
        super.onStop();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (preview != null && !destroyed) {
            preview.interrupt();
            worker.execute(preview::trim);
        }
    }

    @Override
    protected void onDestroy() {
        if(scripts!=null)scripts.dismiss();
        if(deliveryPanel!=null)deliveryPanel.close();
        destroyed = true;
        if (strip != null) strip.film.close();
        main.removeCallbacksAndMessages(null);
        thumbnails.shutdownNow();
        io.shutdownNow();
        worker.execute(
                () -> {
                    if (viewer != null) viewer.closeBridge();
                    if (preview != null) preview.close();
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
        if(monitor!=null&&monitor.focus!=null){monitor.focus.back.run();return;}
        if(monitor!=null&&monitor.warp!=null){monitor.warp.back();return;}
        if (monitor != null && monitor.gizmo != null) {
            monitor.gizmo.back.run();
            return;
        }
        if (monitor != null && monitor.region != null) {
            monitor.region.back.run();
            return;
        }
        if (monitor != null && monitor.mode != 0) {
            monitor.mode = 0;
            monitor.invalidate();
            return;
        }
        if (sidebar != null && sidebar.getVisibility() == View.VISIBLE) {
            closePanel();
            return;
        }
        if (cut.active) {
            rotateWorkspace();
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
        t.setIncludeFontPadding(false);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    TextView button(String s, boolean active, Runnable r) {
        TextView v = text(s, 13, active ? INK : WHITE);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTypeface(MEDIUM);
        v.setPadding(dp(9), 0, dp(9), 0);
        v.setMinWidth(dp(36));
        v.setMinHeight(dp(36));
        v.setBackground(ripple(this, active ? MINT : SOFT, 10));
        v.setOnClickListener(q -> r.run());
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

    private TextView control(
            LinearLayout parent,
            StudioIcon.Kind icon,
            String description,
            int w,
            int tone,
            int base,
            Runnable run) {
        TextView v = TimelineUI.icon(this, icon, description, tone, base, 19, run);
        parent.addView(v, dp(w), dp(36));
        return v;
    }

    private void playIcon() {
        if (play == null) return;
        cut.transportState();
        play.setContentDescription(playing ? tr("Pause", "Пауза") : tr("Play", "Пуск"));
        drawIcon(this, play, playing ? PAUSE : PLAY, MINT, TINT, 17);
    }

    void step(int delta) {
        pause();
        seek(frame + delta);
        strip.follow();
    }

    void visualAction(Runnable action) {
        if (clip() == null || track(clip()) < 0 || !active(clip(), frame)) {
            JSONObject target = null;
            for (JSONObject c : project.ordered())
                if (track(c) >= 0 && active(c, frame) && project.enabled(track(c))) {
                    target = c;
                    if (track(c) == lane) break;
                }
            if (target != null) {
                selected = target.optString("id");
                lane = track(target);
                strip.show(lane);
            }
        }
        if (visual()) action.run();
    }

    void snapState() {
        if (snapButton == null) return;
        drawIcon(this, snapButton, SNAP, snap ? MINT : MUTED, snap ? TINT : 0, 18);
        snapButton.setSelected(snap);
    }

    private void build() {
        column = layout(false);
        column.setBackgroundColor(BG);
        topbar = layout(true);
        topbar.setPadding(dp(3), 0, dp(7), 0);
        topbar.setBackgroundColor(PANEL);
        control(
                topbar,
                BACK,
                tr("Projects", "Проекты"),
                39,
                WHITE,
                0,
                () -> {
                    pause();
                    closePanel();
                    onBackPressed();
                });
        LinearLayout identity = layout(false);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        identity.setBackground(ripple(this, 0, 10));
        identity.setPadding(dp(5), 0, dp(3), 0);
        title = text("", 14, WHITE);
        title.setTypeface(MEDIUM);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setIncludeFontPadding(false);
        identity.addView(title, -1, dp(19));
        meta = text("", 10, MUTED);
        meta.setSingleLine();
        meta.setIncludeFontPadding(false);
        identity.addView(meta, -1, dp(14));
        progress = text("", 10, MINT);
        progress.setSingleLine();
        progress.setIncludeFontPadding(false);
        progress.setVisibility(View.GONE);
        identity.addView(progress, -1, dp(14));
        identity.setOnClickListener(
                v -> {
                    if (ExportService.isRunning()) showExport();
                    else settings();
                });
        weight(topbar, identity);
        preview.button(topbar);
        TextView portrait = button(tr("Rotate","Поворот"), false, this::rotateWorkspace);
        portrait.setTypeface(MEDIUM);
        portrait.setTextColor(TEAL);
        portrait.setTextSize(12);
        portrait.setBackground(ripple(this, 0xff17342f, 12));
        portrait.setContentDescription(tr("Rotate","Поворот"));
        portrait.setOnLongClickListener(v->{settings();return true;});
        glyph(portrait, ROTATE, TEAL, 17);
        topbar.addView(portrait, -2, dp(35));
        rotationLabel=portrait;
        undo = control(topbar, UNDO, tr("Undo", "Отменить"), 37, WHITE, 0, () -> undo(false));
        redo = control(topbar, REDO, tr("Redo", "Повторить"), 37, WHITE, 0, () -> undo(true));
        rule(this, topbar);
        historyKey=control(topbar, HISTORY, tr("History", "История"), 38, WHITE, 0, this::history);
        undo.setOnLongClickListener(v->{history();return true;});
        control(topbar, SETTINGS, tr("Settings", "Настройки"), 38, WHITE, 0, this::settings);
        topbar.addView(new Space(this), dp(6), 1);
        TextView export = button(tr("Export", "Экспорт"), true, this::exportMenu);
        glyph(export, EXPORT, INK, 16);
        export.setMinHeight(0);
        export.setTextSize(12);
        exportKey=export;
        topbar.addView(export, -2, dp(35));
        column.addView(topbar, -1, dp(42));
        meter = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        meter.setMax(100);
        meter.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        meter.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(LINE));
        meter.setVisibility(View.GONE);
        column.addView(meter, -1, dp(3));
        body = layout(true);
        column.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        stack = layout(false);
        weight(body, stack);
        monitor = new TimelineMonitor(this);
        viewer=new ViewerSurface(this,monitor);
        stack.addView(viewer.layer, new LinearLayout.LayoutParams(-1, 0, 1));
        divider = grip(false);
        stack.addView(divider, -1, dp(10));
        dock = layout(true);
        dock.setPadding(dp(6), 0, dp(3), 0);
        dock.setBackgroundColor(PANEL);
        control(dock, PLUS, tr("Add", "Добавить"), 38, INK, MINT, this::addMedia);
        dock.addView(new Space(this), dp(5), 1);
        play = control(dock, PLAY, tr("Play", "Пуск"), 36, WHITE, SOFT, this::toggle);
        play.setOnLongClickListener(v -> { preview.prepareAndPlay(); return true; });
        playIcon();
        clock = text("00:00:00", 11, WHITE);
        clock.setTypeface(Typeface.MONOSPACE);
        clock.setGravity(Gravity.CENTER);
        clock.setSingleLine();
        clock.setBackground(ripple(this, 0, 9));
        clock.setOnClickListener(
                v -> {
                    pause();
                    seek(0);
                    strip.follow();
                });
        clock.setOnLongClickListener(
                v -> {
                    pause();
                    input(
                            tr("Go to frame", "Перейти к кадру"),
                            Integer.toString(frame),
                            true,
                            s -> {
                                seek(Integer.parseInt(s));
                                strip.follow();
                            });
                    return true;
                });
        dock.addView(clock, dp(70), dp(37));
        rule(this, dock);
        toolbar = new HorizontalScrollView(this);
        toolbar.setHorizontalScrollBarEnabled(false);
        toolbar.setFadingEdgeLength(dp(10));
        toolbar.setHorizontalFadingEdgeEnabled(true);
        LinearLayout buttons = layout(true);

        toolbar.addView(buttons);
        tool(this, buttons, SPLIT, tr("Split", "Разрез"), WHITE, this::split);
        tool(this, buttons, VELOCITY, tr("Speed", "Скорость"), TEAL, clipSpeed::show);
        tool(this, buttons, OVERLAY, tr("Graphics", "Графика"), LILAC, graphics::shelf);
        tool(this, buttons, MAGIC, tr("Scenes", "Сцены"), TEAL, scenes::open);
        tool(
                this,
                buttons,
                SPARK,
                tr("Effects", "Эффекты"),
                MINT,
                () -> visualAction(tools::effects));
        tool(
                this,
                buttons,
                TRANSITION,
                tr("Transition", "Переход"),
                WHITE,
                () -> visualAction(tools::transitions));
        tool(this, buttons, WHEELS, tr("Color", "Цвет"), WHITE, () -> visualAction(tools::color));
        tool(
                this,
                buttons,
                MOTION,
                tr("Motion", "Движение"),
                WHITE,
                () -> visualAction(tools::motion));
        tool(this, buttons, BRAND, "Nodes", WHITE, () -> visualAction(tools::clipGraph));
        tool(this, buttons, MASK, tr("Mask", "Маска"), WHITE, () -> visualAction(tools::mask));
        tool(this, buttons, MARKER, tr("Marker", "Метка"), WHITE, () -> markerAt(frame))
                .setOnLongClickListener(
                        v -> {
                            markers();
                            return true;
                        });
        tool(this, buttons, LAYERS, tr("Tracks", "Дорожки"), WHITE, this::tracks);
        tool(
                this,
                buttons,
                SLIDERS,
                tr("Clip", "Клип"),
                WHITE,
                () -> {
                    if (clip() != null) inspect();
                    else visualAction(this::inspect);
                });
        tool(this, buttons, REWIND, tr("Back 1", "−1 кадр"), MUTED, () -> step(-1));
        tool(this, buttons, ADVANCE, tr("Next 1", "+1 кадр"), MUTED, () -> step(1));
        tool(this, buttons, HISTORY, tr("Markers", "Метки"), MUTED, this::markers);
        weight(dock, toolbar);
        finder=control(dock,SEARCH,tr("Find a tool","Найти инструмент"),38,MUTED,0,
                ()->ToolFinder.open(this,buttons));
        snapButton =
                control(
                        dock,
                        SNAP,
                        tr("Snap", "Привязка"),
                        35,
                        MUTED,
                        0,
                        () -> {
                            snap = !snap;
                            snapState();
                            if (TimelineUI.motion(this))
                                snapButton.performHapticFeedback(
                                        HapticFeedbackConstants.VIRTUAL_KEY);
                        });
        snapState();
        control(dock, FIT, tr("Full screen", "На весь экран"), 35, MUTED, 0, this::fullscreen);
        stack.addView(dock, -1, dp(43));
        strip = new TimelineStrip(this);
        stack.addView(strip, -1, dp(117));
        vertical = grip(true);
        body.addView(vertical, dp(11), -1);
        sidebar = layout(false);
        sidebar.setBackgroundColor(PANEL);
        body.addView(sidebar, dp(280), -1);
        panelHead = layout(true);
        panelHead.setPadding(dp(9), 0, dp(7), 0);
        sidebar.addView(panelHead, -1, dp(42));
        properties = new ScrollView(this);
        properties.setVerticalScrollBarEnabled(false);
        sidebar.addView(properties, new LinearLayout.LayoutParams(-1, 0, 1));
        cut.build();
        closePanel();
        divider.setContentDescription(tr("Timeline height", "Высота таймлайна"));
        vertical.setContentDescription(tr("Inspector width", "Ширина инспектора"));
        View.OnTouchListener drag =
                new View.OnTouchListener() {
                    float origin, value;

                    public boolean onTouch(View v, MotionEvent e) {
                        boolean side = v == vertical;
                        float coordinate = side ? e.getRawX() : e.getRawY();
                        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                            origin = coordinate;
                            value = side ? sidebar.getWidth() : strip.getHeight();
                            v.setPressed(true);
                        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                            float px = value + origin - coordinate;
                            if (cut.active) {
                                if (!side) cut.dragHeight(px);
                            } else if (side)
                                panelRatio =
                                        Math.max(
                                                .23f,
                                                Math.min(.58f, px / Math.max(1, body.getWidth())));
                            else
                                stripRatio =
                                        Math.max(
                                                .15f,
                                                Math.min(.62f, px / Math.max(1, body.getHeight())));
                            resize();
                        } else {
                            if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                            v.setPressed(false);
                        }
                        return true;
                    }
                };
        divider.setOnTouchListener(drag);
        vertical.setOnTouchListener(drag);
        body.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> {
                    if (r - l != or - ol || b - t != ob - ot) body.post(this::resize);
                });
        if (Build.VERSION.SDK_INT >= 28)column.setOnApplyWindowInsetsListener((v,insets)->{
            int left=0,top=0,right=0,bottom=0;
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets pad=insets.getInsets(WindowInsets.Type.displayCutout()
                        |(cut.active?WindowInsets.Type.systemBars():0));
                left=pad.left;top=pad.top;right=pad.right;bottom=pad.bottom;
                if(cut.active&&!full)
                    bottom=Math.max(bottom,insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom);
            } else if (insets.getDisplayCutout()!=null){
                DisplayCutout pad=insets.getDisplayCutout();
                left=pad.getSafeInsetLeft();top=pad.getSafeInsetTop();
                right=pad.getSafeInsetRight();bottom=pad.getSafeInsetBottom();
            }
            v.setPadding(left,top,right,bottom);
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

    View grip(boolean side) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(ripple(this, side ? PANEL : BG, 4));
        View thumb = new View(this);
        thumb.setBackground(rounded(0xff65748c, 3));
        f.addView(
                thumb,
                new FrameLayout.LayoutParams(dp(side ? 3 : 38), dp(side ? 38 : 3), Gravity.CENTER));
        return f;
    }

    void resize() {
        if (body.getWidth() == 0 || body.getHeight() == 0) return;
        int height = body.getHeight(), width = body.getWidth();
        if (cut.active) {
            cut.resize(width,height);
            return;
        }
        float density=getResources().getDisplayMetrics().density;
        int h=dp(StudioLayout.timelineTracks(Math.round(height/density),stripRatio,43));
        int w=dp(StudioLayout.panelWidth(Math.round(width/density),panelRatio));
        int modeKey=width<dp(410)?0:width<dp(565)?1:2;
        if(barSize!=modeKey){
            barSize=modeKey;
            boolean text=modeKey==2;
            rotationLabel.setText(text?tr("Rotate","Поворот"):"");
            rotationLabel.setCompoundDrawablePadding(text?dp(6):0);
            historyKey.setVisibility(modeKey==0?View.GONE:View.VISIBLE);
            exportKey.setText(modeKey==0?"":tr("Export","Экспорт"));
            exportKey.setCompoundDrawablePadding(modeKey==0?0:dp(6));
            StudioSurfaces.describe(exportKey,tr("Export","Экспорт"));
        }
        if (strip.getLayoutParams().height != h) {
            strip.getLayoutParams().height = h;
            strip.requestLayout();
        }
        if (sidebar.getLayoutParams().width != w) {
            sidebar.getLayoutParams().width = w;
            sidebar.requestLayout();
        }
        int space = width - (sidebar.getVisibility() == View.VISIBLE ? w + dp(11) : 0);
        int mode = space < dp(396) ? View.GONE : View.VISIBLE;
        boolean narrow=space<dp(260);
        snapButton.setVisibility(narrow?View.GONE:View.VISIBLE);
        toolbar.setVisibility(narrow?View.GONE:View.VISIBLE);
        finder.setVisibility(View.VISIBLE);
        if (clock.getVisibility() != mode) clock.setVisibility(mode);
    }

    void fullscreen() {
        if (!full) closePanel();
        full = !full;
        cut.visibility();
        column.requestApplyInsets();
        requestedWidth = full ? 1080 : 640;
        if (full) meter.setVisibility(View.GONE);
        if (!full) strip.post(strip::follow);
        request();
    }

    void panel(String caption) {
        DebugTools.action("timeline.panel.open");
        if(cut.active&&cut.deck.moving)cut.deck.endMove();
        releaseFilters();
        if (full) fullscreen();
        exportPreview = null;
        monitor.mode = 0;
        monitor.invalidate();
        boolean opening = sidebar.getVisibility() != View.VISIBLE;
        int position = !opening && caption.equals(panelTitle) ? properties.getScrollY() : 0;
        panelTitle = caption;
        vertical.setVisibility(cut.active ? View.GONE : View.VISIBLE);
        sidebar.setVisibility(View.VISIBLE);
        resize();
        inspector = layout(false);
        inspector.setPadding(dp(7), 0, dp(8), dp(12));
        properties.removeAllViews();
        properties.addView(inspector);
        properties.scrollTo(0, 0);
        if (position > 0) {
            LinearLayout active = inspector;
            properties.post(
                    () -> {
                        if (active == inspector) properties.scrollTo(0, position);
                    });
        }
        panelHead.removeAllViews();
        TextView label = text(caption, 15, WHITE);
        label.setTypeface(MEDIUM);
        label.setSingleLine();
        label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        weight(panelHead, label);
        control(panelHead, CLOSE, tr("Close", "Закрыть"), 36, MUTED, 0, this::closePanel);
        if (opening) {
            if (cut.active) arrive(sidebar, 0, dp(22));
            else arrive(sidebar, dp(26), 0);
            strip.post(strip::follow);
        } else if (position == 0) arrive(inspector, 0, dp(7));
    }

    void closePanel() {
        releaseFilters();
        exportPreview = null;
        panelTitle = null;
        monitor.mode = 0;
        monitor.invalidate();
        vertical.setVisibility(View.GONE);
        sidebar.setVisibility(View.GONE);
        properties.removeAllViews();
        resize();
        if (cut.active) cut.panelClosed();
    }

    void section(String name) {
        TextView v = text(name.toUpperCase(AppLanguage.locale()), 10, MUTED);
        v.setLetterSpacing(.075f);
        v.setTypeface(MEDIUM);
        v.setPadding(dp(7), dp(7), 0, 0);
        row(v, 25);
    }

    void row(View v, int height) {
        LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(-1, height < 0 ? -2 : dp(height));
        p.setMargins(0, dp(3), 0, 0);
        inspector.addView(v, p);
    }

    TextView action(String name, Runnable r) {
        return action(name, false, r);
    }

    TextView action(String name, boolean active, Runnable r) {
        TextView v = TimelineUI.action(this, name, active, r);
        if (name.startsWith("‹ ")) {
            TextView arrow = TimelineUI.icon(this, BACK, name.substring(2), MINT, 0, 19, r);
            panelHead.addView(arrow, 0, new LinearLayout.LayoutParams(dp(33), dp(36)));
            return v;
        }
        row(v, -1);
        return v;
    }

    void hint(String s) {
        TextView v = text(s, 11, MUTED);
        v.setPadding(dp(6), dp(3), dp(4), dp(3));
        v.setLineSpacing(dp(1), 1.03f);
        row(v, -1);
    }

    Consumer<Float> slider(String name, float lo, float hi, float initial, Consumer<Float> change) {
        return slider(name, lo, hi, initial, change, null, false, null, false, false);
    }

    Consumer<Float> frameSlider(int last, int initial, Consumer<Float> seekFrame) {
        return slider(
                tr("Frame", "Кадр"), 0, last, initial, seekFrame, null, false, null, false, true);
    }

    Consumer<Float> slider(
            String name,
            float lo,
            float hi,
            float initial,
            Consumer<Float> change,
            Runnable keys,
            boolean keyed,
            Runnable audio,
            boolean bound,
            boolean scrub) {
        return slider(name,lo,hi,initial,change,keys,keyed,audio,bound,scrub,false);
    }

    void integerSlider(String name,int lo,int hi,int current,IntConsumer change) {
        slider(name,lo,hi,current,n->change.accept(Math.round(n)),null,false,null,false,false,true);
    }

    private Consumer<Float> slider(
            String name, float lo, float hi, float initial, Consumer<Float> change,
            Runnable keys, boolean keyed, Runnable audio, boolean bound, boolean scrub, boolean integer) {
        LinearLayout box = layout(false);
        box.setBackground(rounded(SURFACE, 10));
        box.setPadding(dp(9), dp(2), dp(5), dp(1));
        LinearLayout header = layout(true);
        TextView label = text(name, 12, WHITE);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setTypeface(MEDIUM);
        weight(header, label);
        TextView value = text(num(initial), 12, MINT);
        value.setTypeface(Typeface.MONOSPACE);
        value.setGravity(Gravity.CENTER);
        value.setSingleLine(true);
        value.setMinWidth(dp(48));
        value.setMaxWidth(dp(85));
        value.setPadding(dp(5), 0, dp(5), 0);
        value.setTag(initial);
        value.setBackground(ripple(this, 0xff131821, 8));
        header.addView(value, -2, dp(28));
        if (keys != null) {
            control(
                    header,
                    KEY,
                    tr("Keyframes", "Ключи"),
                    33,
                    keyed ? MINT : MUTED,
                    keyed ? TINT : 0,
                    keys);
            control(
                    header,
                    StudioIcon.Kind.AUDIO,
                    tr("Audio", "Звук"),
                    33,
                    bound ? TEAL : MUTED,
                    bound ? 0xff16403e : 0,
                    audio);
        }
        box.addView(header, -1, dp(keys==null&&audio==null?31:35));
        SeekBar b = new SeekBar(this);
        if (scrub && hi == 0) b.setEnabled(false);
        b.setContentDescription(name);
        b.setMax(1000);
        b.setPadding(dp(7), 0, dp(11), 0);
        b.setSplitTrack(false);
        GradientDrawable thumb = rounded(MINT, 10);
        thumb.setSize(dp(13), dp(13));
        thumb.setStroke(dp(2), 0xffd9fff3);
        b.setThumb(thumb);
        b.setThumbOffset(dp(6));
        b.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        b.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff465265));
        float span = hi == lo ? 1 : hi - lo;
        b.setProgress(Math.round((initial - lo) * 1000 / span));
        b.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar bar, int p, boolean user) {
                        if (!user) return;
                        float v = lo + span * p / 1000f;
                        if (scrub||integer) v = Math.round(v);
                        value.setTag(v);
                        value.setText(num(v));
                        change.accept(v);
                        if (!scrub) edited();
                    }

                    public void onStartTrackingTouch(SeekBar bar) {
                        if (scrub) pause();
                    }

                    public void onStopTrackingTouch(SeekBar bar) {
                        if (!scrub) changed();
                    }
                });
        View.OnClickListener edit =
                v ->
                        input(
                                name,
                                num((Float) value.getTag()),
                                true,
                                s -> {
                                    float n = Float.parseFloat(s.replace(',', '.'));
                                    if (!Float.isFinite(n)) throw invalid();
                                    if (scrub) {
                                        pause();
                                        n = Math.round(Math.max(lo, Math.min(hi, n)));
                                    }
                                    if(integer) n=Math.round(Math.max(lo,Math.min(hi,n)));
                                    change.accept(n);
                                    value.setTag(n);
                                    value.setText(num(n));
                                    b.setProgress(Math.round((n - lo) * 1000 / span));
                                    if (!scrub) changed();
                                });
        label.setOnClickListener(edit);
        value.setOnClickListener(edit);
        box.addView(b, -1, dp(26));
        row(box, -1);
        return n -> {
            if (b.isPressed() || n.equals(value.getTag())) return;
            value.setTag(n);
            value.setText(num(n));
            b.setProgress(Math.round((n - lo) * 1000 / span));
        };
    }

    static String num(float f) {
        return String.format(Locale.ROOT, "%.3f", f).replaceFirst("\\.?0+$", "");
    }

    void choices(String name, String[] options, IntConsumer choose) {
        if (!destroyed && !isFinishing())
            new TimelineUI.Sheet(this, name, false).choices(options, choose, null);
    }

    void tiles(String title, StudioIcon.Kind[] icons, String[] options, IntConsumer select) {
        if (!destroyed && !isFinishing())
            new TimelineUI.Sheet(this, title, false).choices(options, select, icons);
    }

    void input(String name, String original, boolean number, Consumer<String> apply) {
        TimelineUI.input(this, name, original, number, apply);
    }

    void message(String s) {
        if (!destroyed) Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    void fail(Throwable e) {
        RenderTrace.error("timeline.failed",e);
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
        if(RenderTrace.recording())RenderTrace.event("timeline.select track="+lane+" start="+start(c)+" frames="+len(c));
        if (!active(c, frame)) seek(start(c));
        strip.show(lane);
        strip.follow();
        if (cut.active) {
            closePanel();
            cut.selected();
        } else inspect();
    }

    boolean visual() {
        if (clip() == null || track(clip()) < 0) {
            message(tr("Select a picture clip", "Выбери видеоклип или фото"));
            return false;
        }
        return true;
    }

    void refresh() {
        title.setText(project.data.optString("name"));
        meta.setText(
                String.format(
                        Locale.ROOT,
                        "%d × %d  ·  %d FPS  ·  %s",
                        project.data.optInt("width"),
                        project.data.optInt("height"),
                        project.fps,
                        project.time(project.duration())));
        snapState();
        undo.setEnabled(!past.isEmpty());
        redo.setEnabled(!future.isEmpty());
        undo.setAlpha(past.isEmpty() ? .4f : 1);
        redo.setAlpha(future.isEmpty() ? .4f : 1);
        clock.setText(project.time(frame));
        cut.refresh();
        strip.invalidate();
        request();
    }

    private BeatGrid displayBeats;
    private Timeline gridProject;
    BeatGrid displayBeats(){
        if(displayBeats==null||gridProject!=project){
            displayBeats=new BeatGrid(project);
            gridProject=project;
        }
        return displayBeats;
    }

    void edited() {
        if(!pendingEdit)RenderTrace.event("timeline.edit.start");
        Retime.dirty(clip());
        lab.sync();
        pendingEdit = true;
        revision++;
        strip.invalidate();
        request();
    }

    void changed() {
        displayBeats=null;
        Retime.dirty(clip());
        lab.sync();
        pendingEdit = false;
        LayerMotion.cleanup(project);
        project.updateBeats();
        String next = project.data.toString();
        if (!next.equals(current)) {
            if(RenderTrace.recording())DebugTools.action("timeline.commit #"+frame+" lane="+lane+
                    " clips="+project.clips.length()+" revision="+revision);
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
            RenderTrace.error("timeline.save",e);
            needsSave = true;
            message(tr("Could not save project", "Не удалось сохранить проект"));
        }
    }

    void undo(boolean forward) {
        RenderTrace.event(forward?"timeline.redo":"timeline.undo");
        if(cut.hasPendingTaps())pause();
        ArrayDeque<String> src = forward ? future : past, dst = forward ? past : future;
        if (src.isEmpty()) return;
        pause();
        dst.addLast(current);
        current = src.removeLast();
        project = new Timeline(current);
        pendingEdit = false;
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
        TimelineHistory.show(this);
    }

    void seek(int at) {
        if(RenderTrace.recording()&&!playing)RenderTrace.event("timeline.seek #"+at);
        frame = Math.max(0, Math.min(at, previewLength() - 1));
        clock.setText(project.time(frame));
        cut.position();
        if(cut.active&&!playing)cut.deck.settled();
        for (Runnable update : playheadUpdates) update.run();
        strip.invalidate();
        request();
    }

    void pause() {
        if(playing && RenderTrace.recording()) RenderTrace.event("timeline.pause #"+frame);
        if (preview != null) preview.interrupt();
        boolean restorePreview = playing;
        if(preview!=null)preview.preparedPlayback=false;
        // A paused monitor may never request another frame (fixed quality, background or
        // export panel). Release the codec on its owner without waiting on the UI thread.
        if (playing && !destroyed) {
            worker.execute(() -> {
                viewer.closeBridge();
                if (renderer != null) renderer.video.streaming(false);
            });
        }
        playing = false;
        playback++;
        cut.flushTaps();
        main.removeCallbacks(tick);
        playIcon();
        if (strip != null) strip.invalidate();
        if (gallery != null) gallery.observe(monitor.picture, frame);
        if(cut.active)cut.deck.settled();
        if(restorePreview)request();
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
        playbackLoop = cut.loopForPlayback();
        RenderTrace.playBoundary();
        if(RenderTrace.recording())RenderTrace.event("timeline.play #"+frame+" fps="+project.fps+
                " size="+project.data.optInt("width")+"x"+project.data.optInt("height")+
                " quality="+preview.choice+" adaptive="+adaptive+" cached="+preview.preparedPlayback+
                " cut="+cut.active+" clips="+project.clips.length());
        if (playbackLoop != null && !playbackLoop.contains(frame)) {
            seek(playbackLoop.first());
            strip.follow();
        } else if (playbackLoop == null && frame >= project.duration() - 1) {
            seek(0);
            strip.follow();
        }
        preview.interrupt();
        playing = true;
        lengthRevision = -1;
        pace.reset(requestedWidth);
        playIcon();
        int rev = ++playback, at = frame;
        Timeline snap = new Timeline(project.data.toString());
        playbackStart = at;
        epoch = SystemClock.uptimeMillis();
        CutLoop range = playbackLoop;
        BeatClock clock = musicClock = new BeatClock();
        new Thread(() -> sound.play(snap, at, range, () -> destroyed || rev != playback, clock), "Timeline-sound")
                .start();
        main.post(tick);
    }

    int beatFrame(long eventTime) {
        if (musicClock == null) return playbackFrame(eventTime);
        int elapsed = musicClock.read(0, project.fps, eventTime, -1);
        if (elapsed < 0) return playbackFrame(eventTime);
        return playbackLoop == null ? playbackStart + elapsed : playbackLoop.frame(playbackStart, elapsed);
    }

    int playbackFrame() {
        return playbackFrame(SystemClock.uptimeMillis());
    }

    int playbackFrame(long uptime) {
        long elapsed = Math.max(0, uptime - epoch) * project.fps / 1000;
        return playbackLoop == null ? (int) Math.min(MAX, playbackStart + elapsed)
                : playbackLoop.frame(playbackStart, elapsed);
    }

    final Runnable tick =
            new Runnable() {
                public void run() {
                    if (!playing || destroyed) return;
                    int pos = playbackFrame();
                    if (pos >= previewLength()) {
                        seek(previewLength() - 1);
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
    boolean pendingEdit;
    private volatile int modelRevision = -1;
    private Timeline frozen; // Only accessed by the serial preview worker.
    private ProjectSettings frozenSettings;
    private int lengthRevision = -1, runningLength;

    int previewLength() {
        if (!playing) return project.duration();
        if (lengthRevision != revision) {
            runningLength=project.duration();
            lengthRevision=revision;
        }
        return runningLength;
    }

    // All accesses to the frozen document and renderer are serialized on worker.
    Timeline previewDocument(String model, int rev) {
        if (modelRevision != rev || frozen == null) {
            frozen = new Timeline(model);
            frozenSettings = frozen.settings();
            modelRevision = rev;
        }
        if (renderer == null)
            renderer = new TimelineRenderer(this, sound, false, () -> destroyed);
        return frozen;
    }

    private int traceCoalesced;
    void request() {
        if (!started || destroyed) return;
        PreviewProfile quality = preview.demand();
        if (rendering) {
            repeat = true;
            if(RenderTrace.recording()) traceCoalesced++;
            return;
        }
        rendering = true;
        repeat = false;
        int at = frame, rev = revision, previewWidth = requestedWidth;
        boolean playRequest=playing;
        CutLoop loop = playing ? playbackLoop : null;
        int playGeneration=playback;
        boolean normalMonitor = monitor.mode == 0 && monitor.gizmo == null;
        boolean auto = quality.divisor() == 0;
        int displayEdge = auto ? pace.edge(previewWidth, adaptive && playing) : quality.edge();
        // Serialize on the UI thread only for an in-progress edit. The last committed
        // document already has an immutable JSON snapshot shared with undo and storage.
        String model =
                modelRevision == rev ? null : pendingEdit ? project.data.toString() : current;
        TimelineRegion editing = monitor.region;
        CutFocus aim=monitor.focus;
        WarpEditor warp = monitor.warp;
        String solo=warp==null?"":warp.solo();
        Surface sink=playRequest && normalMonitor && editing==null && aim==null && warp==null
                && monitor.audition==null ? viewer.output(quality,displayEdge) : null;
        boolean preferGpu=sink!=null && !preview.preparedPlayback && project.data.optInt("proxy")==0;
        long submitted=RenderTrace.tick();
        int frameRate=project.fps;
        int skippedRequests=traceCoalesced;
        traceCoalesced=0;
        worker.execute(
                () -> {
                    long renderStart=System.nanoTime();
                    RenderTrace.Frame trace=RenderTrace.begin(playRequest?"play":"seek",at,quality.width(),quality.height(),frameRate);
                    if(trace!=null) {
                        trace.queued(submitted);
                        if(skippedRequests>0)RenderTrace.flag("coalesced="+skippedRequests);
                        RenderTrace.flag("quality="+quality.divisor());
                    }
                    Bitmap result = null;
                    String issue = "";
                    boolean cached = false, direct=false, disk=!preferGpu;
                    try {
                        Timeline snapshot = previewDocument(model, rev);
                        renderer.videoLoadNanos = 0;
                        RenderTrace.span("snapshot",trace==null?0:trace.start);
                        int[] size = auto ? frozenSettings.previewSize(displayEdge)
                                : new int[] {quality.width(), quality.height()};
                        if(trace!=null)trace.size(size[0],size[1]);
                        if (normalMonitor && editing == null && aim == null && warp == null
                                && (playRequest || !auto || previewWidth == 640)) {
                            // Keep prepared playback and RAM hits instant. During ordinary
                            // playback let the decoder stream before reading full JPEGs from disk.
                            long lookup=RenderTrace.tick();
                            result=preferGpu?preview.resident(quality,at):preview.read(quality,at);
                            RenderTrace.span("cacheLookup",lookup);
                            if(result==null && sink!=null)
                                direct=viewer.drawMovie(sink,renderer,snapshot,at,size[0],size[1]);
                            if(result==null && !direct && preferGpu){
                                disk=true;
                                lookup=RenderTrace.tick();
                                result=preview.read(quality,at);
                                RenderTrace.span("cacheLookup",lookup);
                            }
                            cached=result!=null;
                        }
                        if (result == null && !direct) {
                            // Viewer setup, direct-output rejection and disk cache probes
                            // do not scale with compositor resolution.
                            renderStart=System.nanoTime();
                            renderer.video.streaming(playRequest && renderer.options.mode!=EngineOptions.COMPATIBLE);
                            JSONObject focus = editing == null ? null : snapshot.byId(editing.clipId);
                            JSONObject isolated=solo.isEmpty()?null:snapshot.byId(solo);
                            JSONObject focused=aim==null?null:snapshot.byId(aim.clipId);
                            if(focused!=null&&active(focused,at)&&(!aim.crop||!"adjust".equals(focused.optString("kind")))){
                                result=aim.crop
                                        ? renderer.reframe(snapshot,focused,at,size[0],size[1])
                                        : renderer.effectInput(snapshot,focused,at,aim.stage,size[0],size[1]);
                            }else if(isolated!=null&&active(isolated,at)){
                                renderer.video.beginPicture();
                                result=renderer.sourceFrame(isolated,at,snapshot.fps,size[0],size[1],0);
                            }else if (focus != null
                                    && active(focus, at)) {
                                result =
                                        renderer.effectInput(
                                                snapshot, focus, at, editing.index, size[0], size[1]);
                            } else result = renderer.preview(snapshot, at, size[0], size[1], loop);
                        }
                    } catch (OutOfMemoryError memory) {
                        preview.trim();
                        RenderTrace.error("preview.oom",memory);
                        EngineOptions.Frames.clearAll();
                        issue = tr("Choose a smaller preview size", "Уменьши разрешение предпросмотра");
                    } catch (Exception ex) {
                        if (destroyed && (ex instanceof java.io.InterruptedIOException
                                || ex instanceof java.util.concurrent.CancellationException)) {
                            RenderTrace.end(trace,"cancelled");
                            return;
                        }
                        RenderTrace.error("preview.failed",ex);
                        issue =
                                ex.getMessage() == null
                                        ? tr("Preview error", "Ошибка предпросмотра")
                                        : ex.getMessage();
                    }
                    long nanos=System.nanoTime()-renderStart;
                    long videoLoad=renderer==null ? 0 : renderer.videoLoadNanos;
                    RenderTrace.end(trace,!issue.isEmpty()?"error":cached?"cached":direct?"direct":"bitmap");
                    Bitmap rendered = result;
                    boolean reused = cached, sent=direct, prefetch=disk;
                    CutFraming framing=aim!=null&&aim.crop&&renderer!=null?renderer.lastFraming:null;
                    String error = issue;
                    main.post(
                            () -> {
                                if (destroyed) return;
                                rendering = false;
                                boolean displayed=false;
                                if (started && rev == revision && preview.current(quality)
                                        && editing == monitor.region && warp==monitor.warp && aim==monitor.focus
                                        && previewWidth == requestedWidth
                                        && (!playRequest || playing && playback == playGeneration)
                                        && (playing || at == frame)) {
                                    if(auto && !reused && playRequest && adaptive && playing && rendered != null)
                                        pace.rendered(previewWidth,project.fps,nanos,videoLoad);
                                    if (!error.isEmpty() && !lastError.equals(error))
                                        message(error);
                                    lastError = error;
                                    if(framing!=null&&rendered!=null){
                                        aim.overflowX=Math.max(0,framing.width()/rendered.getWidth()-1);
                                        aim.overflowY=Math.max(0,framing.height()/rendered.getHeight()-1);
                                    }
                                    monitor.direct = sent && viewer.current(sink);
                                    displayed=(!sent && rendered!=null)||monitor.direct;
                                    if (!sent) {
                                        monitor.picture = rendered;
                                        cut.picture(rendered, at);
                                    } else if (!monitor.direct) repeat=true;
                                    if (gallery != null && !playing && at == frame)
                                        gallery.observe(rendered, at);
                                    monitor.invalidate();
                                    if (reused && prefetch && playing && playRequest && !repeat)
                                        preview.prefetch(quality, at, loop, playGeneration);
                                }
                                RenderTrace.delivery(trace,displayed);
                                if (repeat || !preview.current(quality)) request();
                                else preview.schedule();
                            });
                });
    }

    void addMedia() {
        RenderTrace.event("timeline.media.menu");
        pause();
        tiles(
                tr("Add to timeline", "Добавить на таймлайн"),
                new StudioIcon.Kind[] {
                    CLIP, StudioIcon.Kind.AUDIO, OVERLAY, LAYERS, SWATCH, MONTAGE, MUSIC, MAGIC, COPY
                },
                new String[] {
                    tr("Video or photo", "Видео или фото"),
                    tr("Audio from music or video", "Звук из музыки или видео"),
                    tr("Motion graphics", "Моушн-графика"),
                    tr("Adjustment layer", "Корректирующий слой"),
                    tr("Solid color", "Заливка"),
                    tr("New video track", "Новая видеодорожка"),
                    tr("New audio track", "Новая аудиодорожка"),
                    tr("Motion scenes", "Моушн-сцены"),
                    tr("Stack files as layers","Файлы по слоям")
                },
                i -> {
                    if(i==8){pick(LAYER_MEDIA);return;}
                    if (i == 7) {
                        scenes.open();
                        return;
                    }
                    if (i < 2) {
                        pick(i == 0 ? MEDIA : AUDIO);
                        return;
                    }
                    if (i == 2) {
                        graphics.shelf();
                        return;
                    }
                    i--;
                    if (i >= 4) {
                        addLane(i == 5);
                        return;
                    }
                    int frames = i == 2 ? Math.max(1, project.duration() - frame) : project.fps * 4;
                    if (frames == 1) frames = project.fps * 4;
                    int track=i==2 ? TrackStack.above(project,frame,frames,false) : Math.max(0,lane);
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

    void layers(){
        pause();
        JSONObject c=clip();
        String[] choices={tr("Stack photos or videos","Фото и видео по слоям"),
             tr("Adjustment above","Коррекция поверх"),
             tr("New video track","Добавить видеослой"),
             tr("New audio track","Добавить аудиослой"),
             tr("Jump to layer","К слою по номеру"),
             tr("Duplicate above","Копия на новом слое"),
             tr("Move to new layer","Перенести на новый слой")};
        choices(tr("Layers","Слои")+" · V"+project.video()+"  A"+project.audio(),
            c==null?java.util.Arrays.copyOf(choices,5):choices, i->cut.panels.tryRun(()->{
                switch(i){
                    case 0 -> pick(LAYER_MEDIA);
                    case 1 -> {
                        CutLoop loop=cut.loopForPlayback();
                        int begin=loop==null?frame:loop.first();
                        int until=loop!=null?loop.end():project.duration();
                        if(until<=begin+1)until=begin+project.fps*4;
                        JSONObject q=TrackStack.adjustment(project,begin,until);
                        changed();select(q);
                    }
                    case 2,3 -> addLane(i==3);
                    case 4 -> input(tr("Layer · V1, A1…","Слой · V1, A1…"),lane<0?"A"+(-lane):"V"+(lane+1),false,v->{
                        String value=v.toUpperCase(Locale.ROOT).trim();
                        if(!value.matches("[AV]?[1-9][0-9]{0,7}"))throw invalid();
                        int number=Integer.parseInt(value.replaceAll("[AV]",""));
                        int chosen=value.startsWith("A")?-number:number-1;
                        if(chosen< -project.audio() || chosen>=project.video())throw invalid();
                        deselect();lane=chosen; strip.show(lane);
                    });
                    case 5,6 -> {
                        JSONObject next=TrackStack.lift(project,c,i==5);changed();select(next);
                    }
                }
            }));
    }

    void tracks() {
        choices(
                tr("Tracks", "Дорожки"),
                new String[] {
                    tr("+ Video", "+ Видео"),
                    tr("+ Audio", "+ Звук"),
                    tr("Fit timeline", "Весь таймлайн"),
                    tr("Snapping", "Привязка") + (snap ? " ✓" : ""),
                    tr("Audio mixer","Аудиомикшер"),
                    tr("Layers","Слои")
                },
                i -> {
                    if (i==5)layers();
                    else if (i < 2) addLane(i == 1);
                    else if (i == 2) strip.fit();
                    else if(i==4)new SoundPanel(this).show();
                    else {
                        snap = !snap;
                        snapState();
                    }
                });
    }

    static final int TABLE=109,GRAPH_TABLE=110;
    private java.util.function.Consumer<String> graphTable;
    void pickGraphTable(java.util.function.Consumer<String> receive){
        graphTable=receive;
        pick(GRAPH_TABLE);
    }
    void reviewSources(boolean manual){
        Timeline origin=project;
        int ticket=++mediaReview;
        List<ProjectMedia.Slot> sources=ProjectMedia.slots(origin);
        if(sources.isEmpty()){
            column.post(()->{
                if(destroyed||isFinishing()||origin!=project||ticket!=mediaReview||!ProjectMedia.slots(project).isEmpty())return;
                tiles(tr("Add media","Добавить медиа"),
                        new StudioIcon.Kind[]{CLIP, MUSIC, CLOSE},
                        new String[]{tr("Video or photo","Видео или фото"),tr("Audio","Звук"),tr("Skip","Пропустить")},
                        i->{if(i<2) pick(i==0?MEDIA:AUDIO,true,null);});
            });
            return;
        }
        io.execute(()->{
            List<ProjectMedia.Slot> missing=ProjectMedia.missing(sources,path->ProjectMedia.readable(this,path));
            main.post(()->{
                if(destroyed||isFinishing()||origin!=project||ticket!=mediaReview)return;
                List<String> names=new ArrayList<>();
                List<JSONObject> targets=new ArrayList<>();
                for(ProjectMedia.Slot item:missing){
                    JSONObject c=project.byId(item.id());
                    if(c!=null&&c.optString("uri","").equals(item.uri())){
                        names.add(item.label());targets.add(c);
                    }
                }
                if(names.isEmpty()){
                    if(manual)message(tr("All media available","Все файлы на месте"));
                    return;
                }
                pause();
                names.add(tr("Later","Позже"));
                choices(tr("Template media","Медиа шаблона")+" · "+targets.size(),names.toArray(new String[0]),
                        i->{if(i<targets.size())pick(FILL_SLOT,true,targets.get(i));});
            });
        });
    }

    void fillSlot(JSONObject clip){pick(FILL_SLOT,true,clip);}
    void pick(int code) { pick(code,false,null); }
    private void pick(int code,boolean template,JSONObject slot) {
        if(RenderTrace.recording())RenderTrace.event("timeline.media.pick code="+code+" template="+template);
        pause();
        ++mediaReview;
        pendingClip = slot==null?selected:slot.optString("id");
        Intent i =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                        .setType("*/*");
        if (code != LUT&&code!=TABLE&&code!=GRAPH_TABLE) {
            boolean a = code == AUDIO || code == REPLACE && clip() != null && track(clip()) < 0
                    || slot!=null&&track(slot)<0;
            i.putExtra(
                    Intent.EXTRA_MIME_TYPES, new String[] {a ? "audio/*" : "image/*", "video/*", "application/mxf", "application/octet-stream"});
            boolean single=template||code==REPLACE;
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,!single);
            int kind=a?GalleryIndex.SOUND:GalleryIndex.VISUAL;
            String title=slot==null?(a?tr("Audio","Звук"):tr("Video or photo","Видео или фото"))
                    :slot.optString("name",tr("Template media","Медиа шаблона"));
            DeviceGallery.launch(this,code,kind,single?1:0,title,i,template,project.fps,slot==null?0:len(slot));
            return;
        }
        startActivityForResult(i, code);
    }

    void loadAudio() {
        for (JSONObject c : project.ordered()) if (track(c) < 0 && !c.optString("uri").isEmpty() && sound.get(c) == null) decode(c);
    }

    int preparingAudio;

    void decode(JSONObject c) {
        JSONObject copy = parse(c.toString());
        preparingAudio++;
        io.execute(
                () -> {
                    try {
                        sound.load(copy, () -> destroyed);
                        main.post(
                                () -> {
                                    preparingAudio--;
                                    if (!destroyed) {
                                        strip.invalidate();
                                        if(cut.active)cut.deck.rhythm.invalidate();
                                        request();
                                    }
                                });
                    } catch (Exception e) {
                        main.post(() -> {
                            preparingAudio--;
                            if (!destroyed) {
                                preview.interrupt();
                                fail(e);
                            }
                        });
                    }
                });
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if(DebugMenu.result(this,code,result,data))return;
        if(RenderTrace.recording()) RenderTrace.event("picker.result code="+code+" ok="+(result==RESULT_OK));
        if (scripts!=null && scripts.result(code,result,data)) return;
        if(code==DeliveryPanel.FOLDER){
            if(deliveryPanel!=null)deliveryPanel.picked(result==RESULT_OK&&data!=null?data.getData():null,data==null?0:data.getFlags());
            return;
        }
        if(code==GRAPH_TABLE){
            var receive=graphTable;
            graphTable=null;
            Uri file=result==RESULT_OK&&data!=null?data.getData():null;
            if(receive!=null&&file!=null)io.execute(()->{
                try{
                    String raw=DataTable.load(this,file);
                    main.post(()->{if(!destroyed)receive.accept(raw);});
                }catch(Exception ex){main.post(()->{if(!destroyed)fail(ex);});}
            });
            return;
        }
        if (result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if(code==ArchiveTransfer.PACK){
            if(uri!=null)new ArchiveTransfer(this,uri,projectId,true,null);
            return;
        }
        if(code==TABLE){
            JSONObject target=project.byId(pendingClip);
            if(uri!=null&&MotionClip.graphic(target))io.execute(()->{
                try{
                    String text=DataTable.load(this,uri);
                    main.post(()->{
                        if(destroyed||project.byId(target.optString("id"))!=target)return;
                        put(target.optJSONObject("art"),"table",obj("raw",text,"step",Math.max(1,project.fps/2)));
                        changed();if(clip()==target)graphics.table();
                    });
                }catch(Exception ex){main.post(()->{if(!destroyed)fail(ex);});}
            });
            return;
        }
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
        if(code!=FILL_SLOT&&code!=REPLACE&&code!=MEDIA&&code!=AUDIO&&code!=LAYER_MEDIA)return;
        boolean filling=code==FILL_SLOT;
        JSONObject replace = code==REPLACE||filling ? project.byId(pendingClip):null;
        if((code==REPLACE||filling)&&replace==null)return;
        boolean audio=code==AUDIO||replace!=null&&track(replace)<0;
        TemplateRange range=TemplateTrim.selection(data);
        Timeline owner=project;
        int at=frame,channel=lane;
        for(Uri u:items)if(u!=null&&!DeviceGallery.storeUri(u)){
            try{getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(SecurityException e){message(tr("Temporary file access only","Временный доступ к файлу"));}
        }
        if(items.size()>1)message(tr("Reading media · ","Импорт · ")+items.size());
        io.execute(()->{
            List<Incoming> batch=new ArrayList<>();
            int failed=0;
            Exception last=null;
            for(Uri u:items){
                if(destroyed)return;
                try{
                    if(u==null||!"content".equals(u.getScheme()))throw invalid();
                    batch.add(inspectMedia(u,audio,owner.fps));
                    if(replace!=null)break;
                }catch(Exception e){last=e;failed++;}
            }
            Exception problem=last;
            int count=failed;
            main.post(()->{
                if(destroyed||isFinishing()||project!=owner||replace!=null&&project.index(replace)<0)return;
                if(count>0)fail(problem);
                if(batch.isEmpty()){if(filling)reviewSources(false);return;}
                placeMedia(batch,replace,filling,range,audio,code==LAYER_MEDIA,at,channel);
            });
        });
    }

    private record Incoming(Uri uri,String name,int frames,boolean photo,boolean sound){}
    private Incoming inspectMedia(Uri u,boolean a,int fps)throws Exception{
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
                if(name==null)name=tr("Clip","Клип");
                String mime = getContentResolver().getType(u);
                boolean photo = !a && mime != null && mime.startsWith("image/");
                int frames = fps * 5;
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
                        if(!a&&!"yes".equalsIgnoreCase(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)))
                            throw new IllegalArgumentException(tr("Select video or photo","Выбери видео или фото"));
                        if (a && !hasAudio)
                            throw new IllegalArgumentException(tr("No audio track", "В файле нет звука"));
                        long ms =
                                Long.parseLong(
                                        m.extractMetadata(
                                                MediaMetadataRetriever.METADATA_KEY_DURATION));
                        frames = (int) Math.min(MAX, Math.max(1, (ms * fps + 999) / 1000));
                    } catch (RuntimeException error) {
                        if (EngineOptions.current.decoder == EngineOptions.SYSTEM) throw error;
                        long audioMs = SoftwareAudio.duration(this, u);
                        hasAudio = audioMs >= 0;
                        if (a) {
                            if (audioMs <= 0) throw error;
                            frames = (int)Math.min(MAX, Math.max(1, Math.ceil(audioMs * (double)fps / 1000)));
                        } else try (SoftwareVideo v = SoftwareVideo.open(this, u)) {
                            if (v == null || v.duration <= 0) throw error;
                            frames = (int)Math.min(MAX, Math.max(1, (v.duration * (long)fps + 999) / 1000));
                        }
                    } finally {
                        m.release();
                    }
                }

        return new Incoming(u,name,frames,photo,hasAudio);
    }

    private void placeMedia(List<Incoming> batch,JSONObject replace,boolean filling,TemplateRange range,
            boolean audio,boolean stack,int at,int channel){
        int target=audio?Math.min(channel,-1):Math.max(channel,0),pos=at;
        JSONObject last=null;
        pause();
        for(Incoming media:batch){
            try{
                String kind=media.photo?"image":audio?"audio":"video";
                int frames=media.frames;
                String uri=media.uri.toString();
                JSONObject c;
                if(replace!=null){
                    c=replace;
                    if(filling&&range!=null&&!media.photo){
                        range.apply(c,project.fps,frames);
                    }else if(!filling||media.photo){
                        c.remove(Retime.FIELD);c.remove("freeze");put(c,"in",0);
                        put(c,"sourceFrames",media.photo?Math.max(frames,len(c)):frames);
                        if(!filling)put(c,"frames",Math.min(len(c),frames));
                    }else{
                        put(c,"sourceFrames",frames);
                    }
                    if(!filling&&!uri.equals(c.optString("uri")))CutBeats.clear(project,c,true,true);
                    put(c,"kind",kind);put(c,"name",media.name);put(c,"uri",uri);
                }else{
                    int from=range==null||media.photo?0:Math.min(frames-1,range.startFrame(project.fps));
                    int length=range==null||media.photo?frames:Math.min(frames-from,range.frames(project.fps));
                    if(stack)target=TrackStack.above(project,at,length,false);
                    else pos=project.free(null,target,pos,length);
                    c=project.add(kind,media.name,uri,target,pos,length);
                    put(c,"sourceFrames",frames);put(c,"in",from);
                    if(!stack)pos=end(c);
                }
                if(!audio)put(c,"hasAudio",!media.photo&&media.sound);
                if(filling)CutBeats.relink(project,c);
                if(range!=null&&!media.photo)put(c,"templateTrim",true);
                else c.remove("templateTrim");
                if(audio)decode(c);
                last=c;
            }catch(Exception e){fail(e);}
        }
        if(last!=null){
            changed();select(last);
            if(cut.active&&audio)cut.deck.openMusic(last);
        }
        if(filling)reviewSources(false);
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
        tiles(
                clip().optString("name"),
                new StudioIcon.Kind[] {SPLIT, COPY, REWIND, ADVANCE, UNDO, TOP, SLIDERS, TRASH},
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
        if(RenderTrace.recording()) RenderTrace.event("timeline.clip.action "+i);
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
                Retime.reverse(c);
                break;
            case 5:
                if (!c.optString("kind").equals("video") && !MotionClip.graphic(c)) {
                    message(tr("Select a video or graphic", "Выбери видео или графику"));
                    return;
                }
                if (c.has("freeze")) c.remove("freeze");
                else
                    put(
                            c,
                            "freeze",
                            MotionClip.graphic(c)
                                    ? Math.max(0, MotionClip.time(c, frame))
                                    : source(c, frame));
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
        control(panelHead, TRASH, tr("Remove", "Удалить"), 36, RED, 0, () -> editClip(7));
        TextView close = (TextView) panelHead.getChildAt(1);
        panelHead.removeView(close);
        panelHead.addView(close);
        if (MotionCollection.eligible(c) && c.has("sceneId"))
            action(
                    tr("Scene layers", "Слои сцены") + "   ·   " + c.optString("sceneName"),
                    scenes::layers);
        if (MotionClip.graphic(c)) {
            TextView edit = action(tr("Edit graphic", "Настроить графику"), true, graphics::edit);
            glyph(edit, OVERLAY, INK, 18);
        }
        TextView quick =
                action(
                        tr("Edit clip", "Правка клипа") + "  ·  " + project.time(len(c)),
                        this::contextMenu);
        glyph(quick, SLIDERS, MINT, 17);
        if (ClipSpeed.supported(c)) {
            TextView rate = action(tr("Speed", "Скорость") + "  ·  "
                    + ClipSpeedPanel.label(ClipSpeed.rate(c)), clipSpeed::show);
            glyph(rate, VELOCITY, TEAL, 18);
        }
        if (track(c) >= 0) {
            LinearLayout visual = layout(true), color = layout(true), advanced = layout(true);
            cell(
                    this,
                    visual,
                    tile(this, SPARK, tr("Effects", "Эффекты"), MINT, tools::effects),
                    62,
                    6);
            cell(
                    this,
                    visual,
                    tile(this, TRANSITION, tr("Transition", "Переход"), LILAC, tools::transitions),
                    62,
                    6);
            cell(this, color, tile(this, WHEELS, tr("Color", "Цвет"), TEAL, tools::color), 62, 6);
            cell(
                    this,
                    color,
                    tile(this, MOTION, tr("Motion", "Движение"), ORANGE, tools::motion),
                    62,
                    6);
            cell(
                    this,
                    advanced,
                    tile(this, BRAND, tr("Clip nodes", "Ноды клипа"), MINT, tools::clipGraph),
                    62,
                    6);
            cell(
                    this,
                    advanced,
                    tile(this, MASK, tr("Mask & track", "Маска и трек"), LILAC, tools::mask),
                    62,
                    6);
            row(visual, 62);
            row(color, 62);
            row(advanced, 62);
            if (!"adjust".equals(c.optString("kind")))
                action(
                        tr("Blend & track matte", "Наложение и маска дорожки"),
                        MotionLayers.enabled(c),
                        () -> graphics.composite(this::inspect));
        }
        section(tr("Timing", "Время"));
        if(("video".equals(c.optString("kind"))||track(c)<0)&&!c.has("freeze"))
            action(tr("Speed curve","Скорость по кривой"),c.has(Retime.FIELD),lab::speed);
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
                                    project.resizeRight(c, Integer.parseInt(s));
                                    changed();
                                    inspect();
                                }));
        section(tr("Source", "Источник"));
        if (track(c) < 0) {
            action(tr("Auto beats", "Автобиты"), true, () -> cut.panels.detect(c));
            action(tr("Record beats · 3–2–1", "Запись битов · 3–2–1"), () -> cut.panels.record(c));
            action(tr("Audio mixer","Аудиомикшер"),()->new SoundPanel(this).show());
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
                            extractAudio(c);
                        });
        }
        if (!c.optString("uri").isEmpty())
            action(tr("Replace file", "Заменить файл"), () -> pick(REPLACE));
        else if(ProjectMedia.vacant(c))
            action(tr("Fill template slot","Заполнить шаблон"),()->pick(FILL_SLOT,true,c));
        hint(
                tr(
                        "Hold a clip for quick edits. Drag its edges to trim.",
                        "Удерживай клип для меню. Тяни за края для обрезки."));
    }

    void extractAudio(JSONObject c) {
        if(project.index(c)<0 || !CutBeats.isMusic(c) || track(c)<0)return;
        pause();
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
        if(c.has(Retime.FIELD)){
            put(a,Retime.FIELD,parse(c.optString(Retime.FIELD)));
            put(a,"timeOffset",c.optInt("timeOffset"));
        }
        put(a, "sourceFrames", c.optInt("sourceFrames", len(c)));
        decode(a);
        changed();
        select(a);
        if(cut.active)cut.deck.openMusic(a);
    }

    void installBeats(JSONObject c, List<Integer> positions) {
        int count=CutBeats.install(project,c,positions);
        changed();
        message(tr("Beat markers", "Маркеров битов") + " · " + count);
    }

    void chooseColor(IntConsumer use) {
        TimelineUI.palette(this, use);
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

    private void markerChanged() {
        changed();
        if (tr("Markers","Маркеры").equals(panelTitle)) markers();
    }

    void moveMarker(JSONObject marker, int at) {
        if(at==marker.optInt("at"))return;
        if(!CutBeats.reposition(project, marker, at)){
            message(tr("Outside the clip or frame already used","За краем клипа или кадр занят"));
            return;
        }
        markerChanged();
        seek(at);
        strip.follow();
    }

    void marker(JSONObject m) {
        pause();
        int at=m.optInt("at");
        choices(m.optString("name")+"  ·  "+project.time(at),
            new String[]{
                tr("Move to frame","Перенести на кадр")+"  ·  "+at,
                tr("−1 frame","−1 кадр"),tr("+1 frame","+1 кадр"),
                tr("Rename","Имя"), tr("Color","Цвет"), tr("Remove","Удалить")
            }, i->{
                switch(i){
                    case 0 -> input(tr("Marker frame","Кадр маркера"),""+at,true,
                        v->moveMarker(m,Integer.parseInt(v)));
                    case 1,2 -> moveMarker(m,at+(i==1?-1:1));
                    case 3 -> input(tr("Marker name","Имя маркера"),m.optString("name"),false,v->{
                        put(m,"name",v);
                        CutBeats.keep(m);
                        markerChanged();
                    });
                    case 4 -> chooseColor(color->{
                        CutBeats.keep(m);
                        put(m,"color",color);
                        markerChanged();
                    });
                    case 5 -> {
                        for(int k=project.markers.length()-1;k>=0;k--)
                            if(project.markers.opt(k)==m) project.markers.remove(k);
                        markerChanged();
                    }
                }
            });
    }

    void markers() {
        pause();
        panel(tr("Markers", "Маркеры"));
        cut.panels.pair(tr("Auto beats","Автобиты"),true,cut.panels::detect,
                tr("Tap 3·2·1","Запись 3·2·1"),false,cut.panels::record);
        action(tr("Beat grid · Tap BPM", "Сетка тактов · Темп"),project.data.has("beatGrid"),lab::tempo);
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

    ScriptWindow scripts;

    private void openScripts(){
        pause();
        closePanel();
        int rev=revision;
        scripts=new ScriptWindow(this,new ScriptWork(this,null,project,project.settings(),frame,selected,
                null,selected,null,false,0,0,monitor.picture,(g,updated,id)->{
            if(rev!=revision||isFinishing()||isDestroyed())return;
            project=updated;
            selected=id;
            changed();
        }));
        scripts.setOnDismissListener(d->scripts=null);
        scripts.show();
    }

    void settings() {
        panel("Timeline");
        action(DebugMenu.title(),RenderTrace.recording(),()->DebugMenu.open(this,false));
        action(tr("Scripting · Python","Скрипты · Python"),true,this::openScripts);
        action(tr("Check template media","Проверить медиа шаблона"),()->reviewSources(true));
        action(tr("Rotate","Поворот")+" · "+(cut.active?"Timeline":"Cut Edit"), true,this::rotateWorkspace);
        if(rotation.canDetectOrientation()){
            action((rotation.enabled()?"✓ ":"")+tr("Auto-rotate editor","Автоповорот редактора"),rotation.enabled(),()->{rotation.toggle();settings();});
            hint(tr("Turn your phone to switch layouts. Close the inspector to rotate. Output size stays fixed.",
                "Поверни телефон для смены режима. Если открыта панель, сначала закрой её. Формат видео сохранится."));
        }
        action(tr("Preview", "Предпросмотр") + " · " + TimelinePreview.name(preview.choice),
                true, preview::show);
        action((adaptive?"✓ ":"")+tr("Adaptive preview", "Адаптивный просмотр"),adaptive,()->{
            adaptive=!adaptive;
            getSharedPreferences("timeline-layout",0).edit().putBoolean("adaptive",adaptive).apply();
            pace.reset(requestedWidth);settings();request();
        });
        hint(tr("Auto can lower detail during live playback. Selected fractions stay fixed. Hold Play to cache first.",
                "В «Авто» качество подстраивается во время воспроизведения. Выбранная доля остаётся постоянной. Удерживай ▶ для просчёта."));
        action(ArchiveTransfer.title(),()->{
            pause();changed();if(!needsSave)ArchiveTransfer.choose(this,project.data.optString("name"));
        });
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
                    snapState();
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
        RenderTrace.event("timeline.export.menu");
        for(JSONObject slot:project.ordered()){
            if(ProjectMedia.vacant(slot)&&project.enabled(track(slot))){
                reviewSources(true);
                return;
            }
        }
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
                                    copyOriginal=false;
                                    exportMenu();
                                }));
        if (EngineOptions.direct() && parallel) {
            action((copyOriginal ? "✓ " : "") + tr("Reuse unchanged video · original bitrate",
                    "Без перекодирования · исходный битрейт"),copyOriginal,()->{
                copyOriginal=!copyOriginal;
                exportMenu();
            });
        }
        action(
                (noAudio ? "" : "✓ ") + tr("Audio tracks", "Аудиодорожки"),
                !noAudio,
                () -> {
                    noAudio = !noAudio;
                    exportMenu();
                });
        if(EngineOptions.effective().mode!=EngineOptions.COMPATIBLE && EngineOptions.effective().decoder!=EngineOptions.SOFTWARE){
            action((parallel?"✓ ":"")+tr("Parallel video export","Параллельный экспорт"),parallel,()->{
                parallel=!parallel;
                getSharedPreferences("timeline-layout",0).edit().putBoolean("fast-export",parallel).apply();
                exportMenu();
            });
            hint(tr("Reads the next MP4 or MOV frame while effects render. Uses extra RAM.",
                    "Читает следующий кадр MP4 или MOV во время обработки эффектов. Занимает больше памяти."));
        }
        action(DeliveryPanel.label(),()->{
            if(project.clips.length()==0){message(tr("Add media first","Сначала добавь медиа"));return;}
            if(deliveryPanel!=null)deliveryPanel.close();
            deliveryPanel=new DeliveryPanel(this,false,id->{job=id;showExport();});
            deliveryPanel.open(projectId,project.data.optString("name"),project.settings(),deliveryOptions(project),
                project.data.toString(),null,frame,monitor.picture);
        });
        hint(DeliveryPanel.hint());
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
        ExportSettings options=deliveryOptions(snap);
        try {
            job = ExportService.startTimeline(this, snap, uri, options);
            showExport();
        } catch (RuntimeException ex) {
            fail(ex);
        }
    }

    private ExportSettings deliveryOptions(Timeline snap){
        return new ExportSettings(
                        snap.data.optInt("width"),
                        snap.data.optInt("height"),
                        snap.fps,
                        hevc ? ExportSettings.Codec.H265 : ExportSettings.Codec.H264,
                        exportBitrate * 1000000,
                        !noAudio,
                        5000,
                        true,
                        true,
                        parallel,parallel && copyOriginal);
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
        deliveryStatus=new TextView(this);
        deliveryStatus.setTextColor(MINT);deliveryStatus.setTextSize(13);
        deliveryStatus.setText(state.message==null?"":state.message);
        row(deliveryStatus,32);
        action(DebugMenu.title(),RenderTrace.recording(),()->DebugMenu.open(this,false));
        if(ExportService.canPause())action(tr("Pause & keep parts","Пауза с сохранением частей"),()->ExportService.pause(this));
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
                        meta.setVisibility(View.GONE);
                        progress.setVisibility(View.VISIBLE);
                        meter.setVisibility(full ? View.GONE : View.VISIBLE);
                        meter.setProgress(Math.max(0, s.progress));
                        if(exportPreview!=null&&deliveryStatus!=null){
                            deliveryStatus.setText(s.message==null?"":s.message);
                            deliveryStatus.setVisibility(s.message==null?View.GONE:View.VISIBLE);
                        }
                        if (exportPreview != null && s.preview != null)
                            exportPreview.setImageBitmap(s.preview);
                        if(s.phase==ExportProgress.Phase.ENCODING && s.frame==0 && s.message!=null)
                            progress.setText(String.format(Locale.ROOT,"%d%%   ·   %s",Math.max(0,s.progress),s.message));
                        else progress.setText(
                                String.format(
                                        Locale.ROOT,
                                        "%d%%   ·   %d / %d%s   › %s",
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
                        meta.setVisibility(View.VISIBLE);
                        meter.setVisibility(View.GONE);
                        progress.setVisibility(View.GONE);
                        if (exportPreview != null) closePanel();
                        if (job != 0 && s.jobId == job && s.message != null) {
                            message(s.message);
                            job = 0;
                        }
                    }
                    cut.exportState(s);
                    preview.schedule();
                    main.postDelayed(this, 300);
                }
            };
}
