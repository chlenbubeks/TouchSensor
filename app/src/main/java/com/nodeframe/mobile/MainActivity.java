package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.app.Activity;
import android.app.Dialog;
import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.DigitsKeyListener;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageButton;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

public final class MainActivity extends Activity implements GraphEditor.Listener {
    private final DebugTools.Gesture debugGesture=new DebugTools.Gesture();
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
        debugGesture.observe(event);
        return super.dispatchTouchEvent(event);
    }

    private static final int PICK_MEDIA = 20;
    private static final int EMPTY_VIDEO=50, EMPTY_PHOTO=51, EMPTY_SOUND=52;
    private volatile int mediaReview;
    private static final int CREATE_EXPORT = 21;
    private static final int CAMERA_REQUEST = 22;
    private static final int MICROPHONE_REQUEST = 23;
    private static final int CREATE_RECORDING = 24;
    private static final int IMPORT_PROJECT = 25;
    private static final int SHARE_PROJECT = 26;
    private static final int IMPORT_PLUGIN = 27;
    private static final int IMPORT_PLUGIN_TREE = 28;
    private static final int SHARE_PLUGIN = 29;
    private static final int NOTIFICATIONS_REQUEST = 30;
    private static final int SCREEN_CONSENT = 31;
    private static final int OVERLAY_PERMISSION = 32;
    private static final int SCREEN_NOTIFICATIONS_REQUEST = 33;
    private static final int PICK_EXPORT_FOLDER = 34;
    private static final int PICK_MONTAGE = 35;
    private static final int TIMELINE_EDITOR = 36, PICK_TABLE=37, PICK_GLB=38;
    private Dialog montageImport;
    private ExportFolder exportFolder;
    private DeliveryPanel deliveryPanel;
    private DeliveryPanel deliveryPanel(){
        if(deliveryPanel!=null)deliveryPanel.close();
        return deliveryPanel=new DeliveryPanel(this,light,id->{
            observedExportId=id;
            openExportProgress();
        });
    }
    private void specialExport(ExportSettings options){
        flushLiveChanges();
        int[] dims=projectSettings.previewSize(640);
        Bitmap image=null;
        try{if(outputVisible)image=preview.captureFrame(dims[0],dims[1]);}
        catch(RuntimeException | OutOfMemoryError ignored){}
        deliveryPanel().open(openProjectId,projectStore.current().name,projectSettings,options,document.toJson(),
                document.previewId(),(int)preview.currentTimelineFrame(),image);
    }
    private Dialog preparingMp4;
    private boolean choosingFolder;
    static final String LIGHT = "light_theme";
    private static final String GRID = "show_grid";
    private static final String SHOW_OUTPUT_ON_START = "show_output_on_start";
    private static final int MENU = 0;
    private static final int OUTPUT = 1;
    private static final int ADD = 2;
    private static final long LIVE_RENDER_DELAY_MS = 110;
    private static String transformParameterLabel(int index) {
        return switch (index) {
            case 0 -> tr("Scale", "Масштаб");
            case 1 -> tr("Rotation, °", "Поворот, °");
            case 2 -> "X";
            case 3 -> "Y";
            case 4 -> tr("Scale X", "Масштаб X");
            case 5 -> tr("Scale Y", "Масштаб Y");
            case 6 -> tr("Pivot X", "Опорная точка X");
            case 7 -> tr("Pivot Y", "Опорная точка Y");
            default -> throw new IndexOutOfBoundsException(Integer.toString(index));
        };
    }
    private static final float[] TRANSFORM_MIN = {0, -180, -1, -1, -3, -3, 0, 0};
    private static final float[] TRANSFORM_MAX = {3, 180, 1, 1, 3, 3, 1, 1};
    private static final float[] TRANSFORM_STEP = {.01f, 1, .01f, .01f, .01f, .01f, .01f, .01f};
    private static final int[] BLOB_SETTINGS_ORDER = {10, 0, 1, 11, 4, 12, 3, 13, 14, 9, 2, 8, 5, 6, 7, 15};
    private static final float[] UI_SCALES = {.75f, .9f, 1f, 1.15f, 1.3f, 1.5f};
    private static final int[] PREVIEW_RATES = {0, 5, 10, 15, 24, 30, 48, 60, 90, 120};
    private static final int[] OUTPUT_WIDTHS = {0, -1, -2, -3, -4, -8, 320, 480, 720, 960, 1280};
    private static final int[] CARD_WIDTHS = {0, 96, 160, 240, 320, 480};
    private static final int DEFAULT_RECORDING_RATE = 60;
    private static final List<GraphDocument.Type> GEO_MENU_ORDER = Collections.unmodifiableList(Arrays.asList(
            GraphDocument.Type.GEO_BOX, GraphDocument.Type.GEO_SPHERE, GraphDocument.Type.GEO_TRANSFORM,
            GraphDocument.Type.GEO_GLB,GraphDocument.Type.GEO_FIELD,
            GraphDocument.Type.GEO_MERGE, GraphDocument.Type.GEO_SWITCH, GraphDocument.Type.GEO_COPY,
            GraphDocument.Type.GEO_MIRROR, GraphDocument.Type.GEO_ALIGN, GraphDocument.Type.GEO_COLOR,
            GraphDocument.Type.GEO_NULL, GraphDocument.Type.GEO_PLANE, GraphDocument.Type.GEO_CYLINDER,
            GraphDocument.Type.GEO_TORUS,
            GraphDocument.Type.GEO_TWIST, GraphDocument.Type.GEO_BEND, GraphDocument.Type.GEO_TAPER,
            GraphDocument.Type.GEO_SHEAR, GraphDocument.Type.GEO_SPHERIZE,
            GraphDocument.Type.GEO_SUBDIVIDE, GraphDocument.Type.GEO_WELD, GraphDocument.Type.GEO_FLAT_NORMALS,
            GraphDocument.Type.GEO_REVERSE, GraphDocument.Type.GEO_TRIANGLE_FILTER,
            GraphDocument.Type.GEO_GRID, GraphDocument.Type.GEO_DISK, GraphDocument.Type.GEO_CONE,
            GraphDocument.Type.GEO_CAPSULE, GraphDocument.Type.GEO_ICOSPHERE, GraphDocument.Type.GEO_SUPERELLIPSOID));

    private enum ScreenRequest { CAPTURE, GRAB, OUTPUT, LIVE_APP, SNAPSHOT, TEST }
    private static final int BOTTOM_RESERVE = 62;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable liveRefresh = this::applyLiveChanges;
    private final Runnable exportProgressTick = this::showExportProgress;
    private final Runnable recordingTick = this::updateRecordingPanel;
    private final Runnable timelineTick = this::updateTimeline;
    private final Runnable screenStatusListener = this::updateScreenStatuses;
    private final Runnable networkStatusTick = this::updateNetworkStatuses;
    private final Set<String> activeNetworkNodes = new HashSet<>();
    private long visibleScreenStillGeneration;
    private long visibleNetworkGeneration;
    private GraphDocument document;
    private SharedPreferences preferences;
    private ProjectStore projectStore;
    private ProjectSettings projectSettings;
    private PluginStore pluginStore;
    private String openProjectId;
    private String openProjectName;
    private int homeTab;
    private FrameLayout home;
    private final Map<View, Integer> editorAccessibility = new HashMap<>();
    private LinearLayout timeline;
    private SeekBar timelineSeek;
    private TextView timelinePosition;
    private ImageButton timelinePlay;
    private boolean scrubbing;
    private boolean playAfterScrub;
    private String pendingJsonFile,archiveProject;
    private boolean archiveTimeline;
    private String pendingScreenProject;
    private String pendingScreenOutput;
    private ScreenRequest pendingScreenAction;
    private String screenOutputId;
    private boolean screenPreviewRevealed;
    private boolean screenSystemRequest;
    private boolean editorResumed;
    private long observedExportId;
    private Map<String, GraphHistory> histories = new HashMap<>();
    private GraphHistory history;
    private String liveHistoryKey;
    private GraphEditor editor;
    private NodePreviews nodePreviews;
    private VideoPreview preview;
    private LiveRecording recorder;
    private LinearLayout recordingPanel;
    private TextView recordingClock;
    private TextView recordingAction;
    private ImageButton recordingOptions;
    private ImageButton recordingClose;
    private boolean awaitingRecordingFile;
    private boolean finishingRecording;
    private LiveInputs liveInputs;
    private String cameraNodeId;
    private String microphoneNodeId;
    private final String[] inspectorIds = new String[2];
    private final ScrollView[] inspectors = new ScrollView[2];
    private final LinearLayout[] inspectorFrames = new LinearLayout[2];
    private final KeyframeGraph[] curvePreviews = new KeyframeGraph[2];
    private final StepPads[] stepPads = new StepPads[2];
    private KeyframeSheet keyframeSheet;
    private MontageEditor montageEditor;
    private final LinearLayout[] inspectorInputs = new LinearLayout[2];
    private final TextView[] inspectorMediaNames = new TextView[2];
    private final TextView[] inspectorScreenStatuses = new TextView[2];
    private final TextView[] inspectorGrabStatuses = new TextView[2];
    private final TextView[] inspectorNetworkStatuses = new TextView[2];
    private final TextView[] inspectorNetworkControls = new TextView[2];
    private int nextInspector;
    private LinearLayout historyBar;
    private ImageButton undoButton;
    private ImageButton redoButton;
    private FrameLayout workspace;
    private LinearLayout outputPanel;
    private AutoCompleteTextView outputName;
    private TextView outputApply;
    private TextView outputResize;
    private TextView turboOutputNotice;
    private EdgeButton menuButton;
    private EdgeButton outputButton;
    private EdgeButton addButton;
    private FrameLayout menuOverlay;
    private Dialog settingsDialog;
    private Dialog nodeHelpDialog;
    private Dialog exportDialog;
    private TextView exportProgress;
    private TextView exportEstimate;
    private ProgressBar exportProgressBar;
    private TextView exportBadge;
    private TextView homeExportBadge;
    private ImageView exportPreview;
    private TextView exportPreviewFrame;
    private Bitmap shownExportPreview;
    private String pendingMediaId;
    private String pendingExportId;
    private boolean light;
    private boolean showGrid;
    private boolean motion;
    private boolean outputVisible;
    private boolean switchingProject;
    private boolean reopenLanguageSettings;
    private boolean liveRefreshPending;
    private boolean showThumbnails;
    private boolean exportCardsSuspended;
    private boolean turboOutputSuspended;
    private float uiScale = 1;
    private int renderMode;
    private int previewRate;
    private int previewWidth;
    private int cardRate;
    private int cardWidth;
    private String[] knownOutputNames;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.wrap(base));
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("projects", MODE_PRIVATE);
        exportFolder = new ExportFolder(this);
        projectStore = new ProjectStore(this);
        pluginStore = new PluginStore(this);
        ProjectStore.Project project = projectStore.current();
        openProjectId = project.id;
        openProjectName = project.name;
        projectSettings = project.settings;
        document = project.document();
        Object retained = getLastNonConfigurationInstance();
        if (retained instanceof Map) histories = (Map<String, GraphHistory>) retained;
        history = histories.computeIfAbsent(openProjectId, id -> new GraphHistory(document));
        liveInputs = LiveInputs.shared(this);
        light = preferences.getBoolean(LIGHT, false);
        showGrid = preferences.getBoolean(GRID, true);
        motion = preferences.getBoolean("motion", true);
        showThumbnails = preferences.getBoolean("show_thumbnails", true);
        uiScale = preferences.getFloat("ui_scale", 1);
        renderMode = preferences.getInt("render_mode", 0);
        previewRate = preferences.getInt("output_fps_limit", renderMode == 3
                ? preferences.getInt("preview_fps", DEFAULT_RECORDING_RATE) : 0);
        previewWidth = preferences.getInt("output_render_width", 0);
        cardRate = preferences.getInt("card_fps_limit", 30);
        cardWidth = preferences.getInt("card_render_width", 0);
        outputVisible = state == null ? preferences.getBoolean(SHOW_OUTPUT_ON_START, false)
                : state.getBoolean("output_visible");
        if (state != null) {
            pendingMediaId = state.getString("pending_media");
            pendingExportId = state.getString("pending_export");
            awaitingRecordingFile = state.getBoolean("awaiting_recording_file");
            cameraNodeId = state.getString("active_camera_node");
            microphoneNodeId = state.getString("active_microphone_node");
            homeTab = state.getInt("home_tab");
            pendingJsonFile = state.getString("pending_json");
            archiveProject=state.getString("archive_id");archiveTimeline=state.getBoolean("archive_timeline");
            pendingScreenProject = state.getString("pending_screen_project");
            pendingScreenOutput = state.getString("pending_screen_output");
            String screenAction = state.getString("pending_screen_action");
            if (screenAction != null) pendingScreenAction = ScreenRequest.valueOf(screenAction);
            screenOutputId = state.getString("screen_output");
            screenPreviewRevealed = state.getBoolean("screen_preview_revealed");
            screenSystemRequest = pendingScreenProject != null && pendingScreenAction != null;
            if (!screenSystemRequest) clearScreenRequest();
        }

        buildWorkspace();
        applyProjectTimeline(true);
        if (state != null) {
            preview.seekToFrame(state.getLong("timeline_frame"));
            preview.setTimelinePlaying(state.getBoolean("timeline_playing", true));
        }
        editor.selectNode(project.selectedNodeId);
        refreshGraph();
        applyAppearance();
        showOutput(outputVisible, false);
        if (state != null) {
            restoreInspectorIds(state.getStringArray("inspected_nodes"));
            if (state.getBoolean("show_recording_panel")) openRecordingPanel();
        }
        if (state == null || state.getBoolean("home_open")) showHome();
        if (state != null) {
            float[] viewport = state.getFloatArray("editor_viewport");
            if (viewport != null && openProjectId.equals(state.getString("viewport_project"))) {
                editor.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                                        int oldLeft, int oldTop, int oldRight, int oldBottom) {
                        editor.removeOnLayoutChangeListener(this);
                        editor.restoreViewport(viewport);
                    }
                });
            }
            if (state.getBoolean("reopen_language_settings")) workspace.post(this::showPreferences);
        }
    }

    private void buildWorkspace() {
        workspace = new FrameLayout(this);
        workspace.setFocusableInTouchMode(true);
        workspace.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            } else if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                android.view.DisplayCutout safe = insets.getDisplayCutout();
                view.setPadding(safe.getSafeInsetLeft(), safe.getSafeInsetTop(),
                        safe.getSafeInsetRight(), safe.getSafeInsetBottom());
            }
            return insets;
        });

        editor = new GraphEditor(this, document, this);
        editor.setInterfaceScale(uiScale);
        workspace.addView(editor, new FrameLayout.LayoutParams(-1, -1));
        nodePreviews = new NodePreviews(this, () -> {
            editor.invalidate();
            for (StepPads pads : stepPads) if (pads != null) pads.syncPlayback();
            if (keyframeSheet != null && keyframeSheet.output != null) keyframeSheet.output.invalidate();
        });
        nodePreviews.setFrameRate(cardRate);
        nodePreviews.setRenderWidth(cardWidth);
        if (showThumbnails) editor.setPreviewProvider(nodePreviews);

        outputPanel = column();
        outputPanel.setPadding(dp(7), dp(7), dp(7), dp(2));
        outputPanel.setElevation(dp(4));
        outputPanel.setClipToOutline(true);
        outputPanel.setClickable(true);

        LinearLayout outputFields = row();
        outputFields.setGravity(Gravity.CENTER_VERTICAL);
        outputName = new AutoCompleteTextView(this);
        outputName.setSingleLine(true);
        outputName.setThreshold(1);
        outputName.setHint(tr("Node name", "Имя ноды"));
        outputName.setContentDescription(tr("Output node name", "Имя ноды для вывода"));
        outputName.setTextSize(14 * uiScale);
        outputName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        outputName.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        outputName.setSelectAllOnFocus(true);
        outputName.setOnEditorActionListener((field, action, event) -> {
            if (action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_DONE) {
                selectOutputFromName();
                return true;
            }
            return false;
        });
        outputName.setOnItemClickListener((parent, view, position, id) -> selectOutputFromName());
        outputFields.addView(outputName, new LinearLayout.LayoutParams(0, dp(40), 1));
        outputApply = label(tr("Show", "Показать"), 13, true);
        outputApply.setGravity(Gravity.CENTER);
        outputApply.setPadding(dp(11), 0, dp(11), 0);
        outputApply.setFocusable(true);
        outputApply.setOnClickListener(view -> selectOutputFromName());
        LinearLayout.LayoutParams applySize = new LinearLayout.LayoutParams(-2, dp(40));
        applySize.leftMargin = dp(6);
        outputFields.addView(outputApply, applySize);
        outputPanel.addView(outputFields, new LinearLayout.LayoutParams(-1, -2));
        preview = new VideoPreview(this);
        preview.setRenderMode(renderMode);
        preview.setFrameRate(previewRate);
        preview.setRenderWidth(previewWidth);
        nodePreviews.setTimelineClock(preview::currentTimelineFrame, () -> projectSettings.frameRate,
                preview::isTimelinePlaying);
        LinearLayout.LayoutParams previewSize = new LinearLayout.LayoutParams(-1, 0, 1);
        previewSize.topMargin = dp(7);
        outputPanel.addView(preview, previewSize);
        turboOutputNotice = label(tr("Output preview paused during Turbo export",
                "Предпросмотр приостановлен на время турбоэкспорта"), 13, true);
        turboOutputNotice.setGravity(Gravity.CENTER);
        turboOutputNotice.setPadding(dp(8), 0, dp(8), 0);
        turboOutputNotice.setVisibility(View.GONE);
        turboOutputNotice.setOnClickListener(view -> openExportProgress());
        LinearLayout.LayoutParams noticeSize = new LinearLayout.LayoutParams(-1, 0, 1);
        noticeSize.topMargin = dp(7);
        outputPanel.addView(turboOutputNotice, noticeSize);
        outputResize = label("↙", 18, true);
        outputResize.setGravity(Gravity.CENTER);
        outputResize.setContentDescription(tr("Drag the corner to resize the output window",
                "Размер окна вывода. Потяни за угол"));
        outputResize.setOnTouchListener(new View.OnTouchListener() {
            private float x;
            private float y;
            private int width;
            private int height;

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = event.getRawX(); y = event.getRawY();
                        width = outputPanel.getWidth(); height = outputPanel.getHeight();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        resizeOutput(width + Math.round(x - event.getRawX()),
                                height + Math.round(event.getRawY() - y));
                        return true;
                    case MotionEvent.ACTION_UP:
                        view.performClick();
                        preferences.edit().putFloat("output_width", outputPanel.getWidth() / (float) outputMaxWidth())
                                .putFloat("output_height", outputPanel.getHeight() / (float) outputMaxHeight()).apply();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                    default:
                        return false;
                }
            }
        });
        outputPanel.addView(outputResize, new LinearLayout.LayoutParams(dp(44), dp(30)));
        FrameLayout.LayoutParams panelSize = new FrameLayout.LayoutParams(dp(250), dp(180),
                Gravity.TOP | Gravity.RIGHT);
        panelSize.topMargin = dp(55);
        panelSize.rightMargin = dp(8);
        workspace.addView(outputPanel, panelSize);
        workspace.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                resizeOutput(Math.round(outputMaxWidth() * preferences.getFloat("output_width", .52f)),
                        Math.round(outputMaxHeight() * preferences.getFloat("output_height", .99f)));
            }
        });

        menuButton = corner(MENU, tr("Menu", "Меню"), Gravity.TOP | Gravity.LEFT, this::showMenu);
        outputButton = corner(OUTPUT, tr("Open output", "Открыть вывод"), Gravity.TOP | Gravity.RIGHT,
                () -> showOutput(!outputVisible, true));
        addButton = corner(ADD, tr("Add node", "Добавить ноду"), Gravity.BOTTOM | Gravity.RIGHT, this::showNodeMenu);
        addHistoryButtons();
        buildTimeline();
        exportBadge = button("", false, false, this::openExportProgress);
        exportBadge.setVisibility(View.GONE);
        exportBadge.setElevation(dp(9));
        exportBadge.setSingleLine(true);
        exportBadge.setEllipsize(TextUtils.TruncateAt.END);
        exportBadge.setMaxWidth(dp(248));
        FrameLayout.LayoutParams exportBadgeSize = new FrameLayout.LayoutParams(-2, dp(36),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        exportBadgeSize.topMargin = dp(12);
        workspace.addView(exportBadge, exportBadgeSize);

        recorder = new LiveRecording(this);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        setContentView(workspace);
        workspace.requestApplyInsets();
        hideSystemBars();
    }

    private void addHistoryButtons() {
        historyBar = row();
        historyBar.setElevation(dp(3));
        historyBar.setPadding(dp(2), dp(2), dp(2), dp(2));
        undoButton = iconButton(StudioIcon.Kind.UNDO, tr("Undo", "Отменить действие (Undo)"), () -> restoreHistory(false));
        redoButton = iconButton(StudioIcon.Kind.REDO, tr("Redo", "Повторить действие (Redo)"), () -> restoreHistory(true));
        historyBar.addView(undoButton, new LinearLayout.LayoutParams(dp(43), dp(39)));
        historyBar.addView(redoButton, new LinearLayout.LayoutParams(dp(43), dp(39)));
        FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);
        size.setMargins(dp(8), 0, 0, dp(8));
        workspace.addView(historyBar, size);
        updateHistoryButtons();
    }

    private void updateHistoryButtons() {
        undoButton.setEnabled(history.canUndo());
        redoButton.setEnabled(history.canRedo());
        undoButton.setAlpha(history.canUndo() ? 1 : .43f);
        redoButton.setAlpha(history.canRedo() ? 1 : .43f);
    }

    private int outputMaxWidth() {
        return Math.max(1, workspace.getWidth() - workspace.getPaddingLeft() - workspace.getPaddingRight() - dp(24));
    }

    private int outputMaxHeight() {
        return Math.max(1, workspace.getHeight() - workspace.getPaddingTop() - workspace.getPaddingBottom()
                - dp(61 + BOTTOM_RESERVE));
    }

    private FrameLayout.LayoutParams bottomCenterArea() {
        FrameLayout.LayoutParams area = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        area.setMargins(dp(104), 0, dp(57), dp(8));
        return area;
    }

    private void resizeOutput(int width, int height) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) outputPanel.getLayoutParams();
        int newWidth = Math.min(outputMaxWidth(), Math.max(dp(200), width));
        int newHeight = Math.min(outputMaxHeight(), Math.max(dp(155), height));
        if (params.width != newWidth || params.height != newHeight) {
            params.width = newWidth;
            params.height = newHeight;
            outputPanel.setLayoutParams(params);
        }
    }

    private EdgeButton corner(int kind, String description, int gravity, Runnable action) {
        EdgeButton button = new EdgeButton(kind);
        button.setContentDescription(description);
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        button.setElevation(dp(3));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(43), dp(43), gravity);
        params.setMargins(dp(8), dp(8), dp(8), dp(8));
        workspace.addView(button, params);
        return button;
    }

    private void applyAppearance() {
        workspace.setBackgroundColor(palette().background());
        editor.setAppearance(light, showGrid);
        preview.setAppearance(light);
        outputPanel.setBackground(card());
        historyBar.setBackground(controlSurface());
        for (ImageButton button : Arrays.asList(undoButton, redoButton)) {
            button.setImageTintList(ColorStateList.valueOf(textColor()));
            button.setBackground(ripple(Color.TRANSPARENT, 0, 14));
        }
        styleField(outputName);
        outputResize.setTextColor(mutedColor());
        outputName.setDropDownBackgroundDrawable(card());
        styleButton(outputApply, true, false);
        styleButton(turboOutputNotice, false, false);
        styleButton(exportBadge, false, false);
        if (recordingPanel != null) {
            recordingPanel.setBackground(card());
            recordingClock.setTextColor(textColor());
            for (ImageButton button : Arrays.asList(recordingOptions, recordingClose)) {
                button.setImageTintList(ColorStateList.valueOf(textColor()));
                button.setBackground(ripple(palette().surfaceContainer(), 0, 12));
            }
            styleButton(recordingAction, !recorder.isRunning() && !awaitingRecordingFile && !finishingRecording,
                    recorder.isRunning() && !finishingRecording);
            updateRecordingPanel();
        }
        if (timeline != null) {
            timeline.setBackground(controlSurface());
            timelinePosition.setTextColor(textColor());
            timelinePosition.setBackground(ripple(palette().surfaceContainer(), 0, 16));
            timelinePlay.setBackground(ripple(accentColor(), 0, 12));
            updateTransportIcon(preview.isTimelinePlaying());
            timelineSeek.setProgressTintList(ColorStateList.valueOf(accentColor()));
            StudioSurfaces.scrub(timelineSeek,accentColor(),borderColor(),palette().surface());
            timelineSeek.setProgressBackgroundTintList(ColorStateList.valueOf(borderColor()));
        }
        if (home != null) renderHome();
        for (EdgeButton button : Arrays.asList(menuButton, outputButton, addButton)) button.updateAppearance();
    }

    private void hideSystemBars() {
        if (isDestroyed()) return;
        getWindow().setBackgroundDrawable(new ColorDrawable(palette().background()));
        hideSystemBars(getWindow());
    }

    private void hideSystemBars(Window window) {
        if (window == null) return;
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        View decor = window.peekDecorView();
        if (decor == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            if (!decor.isAttachedToWindow()) return;
            WindowInsetsController controller = decor.getWindowInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(light ? lightBars : 0, lightBars);
                controller.hide(WindowInsets.Type.systemBars());
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            if (light) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            hideSystemBars();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        editorResumed = true;
        syncGyro();
        updateScreenForeground();
        hideSystemBars();
    }

    @Override
    protected void onPause() {
        editorResumed = false;
        PhoneMotion.INSTANCE.watch(this,false);
        updateScreenForeground();
        super.onPause();
    }

    @Override
    public void onMultiWindowModeChanged(boolean inMultiWindow, Configuration configuration) {
        super.onMultiWindowModeChanged(inMultiWindow, configuration);
        updateScreenForeground();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPictureInPicture, Configuration configuration) {
        super.onPictureInPictureModeChanged(inPictureInPicture, configuration);
        updateScreenForeground();
    }

    private void updateScreenForeground() {
        ScreenSessionService.setEditorForeground(editorResumed && !isInMultiWindowMode()
                && (Build.VERSION.SDK_INT < 26 || !isInPictureInPictureMode()));
    }

    private void showOutput(boolean visible, boolean animate) {
        RenderTrace.event(visible?"graph.output.show":"graph.output.hide");
        if (!visible && recorder.isRunning() && !finishingRecording) {
            toast(tr("The output window is recording", "Окно вывода используется для записи"));
            return;
        }
        outputVisible = visible;
        outputPanel.animate().cancel();
        if (!visible) {
            if (outputName.hasFocus()) {
                hideKeyboard(outputName);
                workspace.requestFocus();
            }
            if (animate && motionEnabled() && outputPanel.isShown()) {
                outputPanel.animate().alpha(0f).translationX(dp(22)).setDuration(145)
                        .withEndAction(() -> {
                            if (!outputVisible) outputPanel.setVisibility(View.GONE);
                        }).start();
            } else outputPanel.setVisibility(View.GONE);
        } else {
            syncOutputName();
            outputPanel.setVisibility(View.VISIBLE);
            if (animate) {
                reveal(outputPanel, 24, 0);
            } else {
                outputPanel.setTranslationX(0);
                outputPanel.setAlpha(1f);
            }
        }
        preview.setActive(visible && !turboOutputSuspended);
        outputButton.setContentDescription(visible ? tr("Close output", "Закрыть вывод")
                : tr("Open output", "Открыть вывод"));
        outputButton.updateAppearance();
    }

    private void syncOutputName() {
        String name = document.previewName();
        outputName.setText(name == null ? "" : name, false);
        outputName.setError(null);
    }

    private void selectOutputFromName() {
        String requested = outputName.getText().toString();
        if (!document.setPreviewByName(requested)) {
            outputName.setError(tr("No node has that name", "Нода с таким именем не найдена"));
            return;
        }
        outputName.dismissDropDown();
        hideKeyboard(outputName);
        workspace.requestFocus();
        syncOutputName();
        onGraphChanged();
    }

    private void hideKeyboard(View field) {
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
        }
    }

    private ScriptWindow scripts;
    private void openScripts(GraphDocument.Node node) {
        flushLiveChanges();
        boolean resume=preview.isTimelinePlaying();
        preview.setTimelinePlaying(false);
        int[] dims=projectSettings.previewSize(480);
        Bitmap snapshot=null;
        try{if(outputVisible)snapshot=preview.captureFrame(dims[0],dims[1]);}
        catch(RuntimeException|OutOfMemoryError ignored){}
        GraphDocument before=document;
        scripts=new ScriptWindow(this,new ScriptWork(this,document,null,projectSettings,
                (int)preview.currentTimelineFrame(),editor.getSelectedNodeId(),node==null?null:node.id,
                null,null,false,editor.centerWorldX(),editor.centerWorldY(),snapshot,(changed,t,id)->{
            if(document!=before||isFinishing()||isDestroyed())return;
            String[] opened=inspectorIds.clone();
            switchingProject=true;
            document=changed;
            editor.setDocument(document,node==null);
            editor.selectNode(id);
            switchingProject=false;
            restoreInspectorIds(opened);
            onGraphChanged();
            if(node==null && document.find(id)!=null && document.find(id).type==GraphDocument.Type.MATH_PYTHON)
                showInspector(document.find(id),0);
        }));
        scripts.setOnDismissListener(d->{
            scripts=null;
            if(!isDestroyed()&&!isFinishing())preview.setTimelinePlaying(resume);
        });
        scripts.show();
    }

    private void showMenu() {
        LinearLayout menu = popupContent();
        TextView name = label(openProjectName, 16, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(dp(11), dp(6), dp(11), 0);
        addRow(menu, name, 0, -2);
        TextView format = label(projectSettings.width + " × " + projectSettings.height + "  ·  "
                + projectSettings.frameRate + " FPS", 12, false);
        format.setTextColor(mutedColor());
        format.setPadding(dp(11), 0, dp(11), dp(8));
        addRow(menu, format, 3, -2);
        menuItem(menu, StudioIcon.Kind.HOME, tr("Home", "Стартовое меню"), this::showHome);
        menuItem(menu,StudioIcon.Kind.INFO,DebugMenu.title(),()->DebugMenu.open(this,light));
        menuItem(menu, StudioIcon.Kind.PLUGINS, tr("Scripting · Python","Скрипты · Python"), ()->openScripts(null));
        menuItem(menu, StudioIcon.Kind.SLIDERS, tr("Project settings", "Настройки проекта"), this::showProjectSettings);
        menuItem(menu,StudioIcon.Kind.IMPORT,tr("Template media","Медиа шаблона"),()->findUnavailableProjectMedia(true));
        menuItem(menu,StudioIcon.Kind.FOLDER,ArchiveTransfer.title(),()->{
            flushLiveChanges();packProject(openProjectId,projectStore.current().name,false);
        });
        menuItem(menu, StudioIcon.Kind.EXPORT, tr("Export video", "Экспорт видео"), this::beginExport);
        menuItem(menu, StudioIcon.Kind.RECORD, tr("Record output", "Запись вывода"), this::openRecordingPanel);
        if (Build.VERSION.SDK_INT >= 26) {
            menuItem(menu, StudioIcon.Kind.OVERLAY, tr("Test overlay", "Проверить слой"), () -> requestScreen(ScreenRequest.TEST, null));
        }
        if (ScreenSessionService.isRunning()) {
            menuItem(menu, StudioIcon.Kind.CLOSE, tr("Stop screen session", "Остановить экранную сессию"),
                    () -> ScreenSessionService.stop(this));
        }
        menuItem(menu, StudioIcon.Kind.THEME, tr("Theme", "Тема"), this::showThemeMenu);
        menuItem(menu, StudioIcon.Kind.PREVIEW, tr("Preview", "Предпросмотр"), this::showPreviewSettings);
        menuItem(menu, StudioIcon.Kind.SETTINGS, tr("Settings", "Настройки"), this::showPreferences);
        menuItem(menu, StudioIcon.Kind.FIT, tr("Fit graph", "Показать весь граф"), editor::fitGraph);
        showPopup(menu, false);
    }

    private void showHome() {
        RenderTrace.event("home.open");
        if (recorder.isRunning()) {
            toast(tr("Stop recording the output first", "Сначала завершите запись вывода"));
            return;
        }
        flushLiveChanges();
        dismissSettings();
        closePopup();
        closeInspector(0);
        closeInspector(1);
        mediaReview++;
        if (home == null) {
            preview.setTimelinePlaying(false);
            preview.setActive(false);
            stopLiveDevices();
            stopNetworkNodes();
            nodePreviews.setDocument(new GraphDocument());
            for (int index = 0; index < workspace.getChildCount(); index++) {
                View child = workspace.getChildAt(index);
                editorAccessibility.put(child, child.getImportantForAccessibility());
                child.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            home = new FrameLayout(this);
            home.setClickable(true);
            home.setFocusableInTouchMode(true);
            home.setElevation(dp(20));
            workspace.addView(home, new FrameLayout.LayoutParams(-1, -1));
            home.requestFocus();
        }
        renderHome();
    }

    private void renderHome() {
        home.removeAllViews();
        home.setBackgroundColor(palette().background());
        LinearLayout content = column();
        int width = Math.round(getResources().getConfiguration().screenWidthDp / uiScale);
        int safe = workspace.getWidth() - workspace.getPaddingLeft() - workspace.getPaddingRight();
        if (safe > 0) width = Math.min(width, Math.round(100f * safe / dp(100)));
        float font = Math.max(1f, getResources().getConfiguration().fontScale);
        int space = (int) (width / font);
        content.setPadding(dp(width > 780 ? 18 : 10), dp(6), dp(width > 780 ? 18 : 10), 0);
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        boolean stacked = space < 468;
        TextView title = label(stacked || space >= 625 ? "TouchSensor" : "", 19, true);
        title.setCompoundDrawablePadding(dp(7));
        title.setCompoundDrawablesRelative(new StudioIcon(StudioIcon.Kind.BRAND, accentColor(), dp(27)),null,null,null);
        title.setContentDescription("TouchSensor");
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        header.addView(title,new LinearLayout.LayoutParams(stacked?0:-2,dp(42),stacked?1:0));
        LinearLayout navigation = homeNavigation(space);
        if(!stacked){
            LinearLayout.LayoutParams nav = new LinearLayout.LayoutParams(0,-2,1);
            nav.setMargins(dp(10),0,dp(10),0);
            header.addView(navigation,nav);
        }
        String resume = tr("Open editor", "В редактор");
        if(space >= 740 || stacked){
            TextView editorButton = button(resume, false, false, this::enterEditor);
            leading(editorButton, StudioIcon.Kind.PLAY, accentColor());
            header.addView(editorButton,-2,dp(40));
        }else header.addView(iconButton(StudioIcon.Kind.PLAY,resume,this::enterEditor),dp(41),dp(40));
        addRow(content, header, 0, -2);
        if(stacked)addRow(content,navigation,3,-2);
        LinearLayout pane = column();
        LinearLayout.LayoutParams bodyPlacement = new LinearLayout.LayoutParams(-1, 0, 1);
        bodyPlacement.topMargin = dp(6);
        content.addView(pane,bodyPlacement);

        homeExportBadge = button("", false, false, this::openExportProgress);
        homeExportBadge.setVisibility(View.GONE);
        addRow(pane, homeExportBadge, 0, homeTouchSize());
        updateExportBadge(homeExportBadge, ExportService.snapshot());
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout page = column();
        page.setPadding(0, 0, 0, dp(12));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        pane.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (homeTab == 0) fillHomeProjects(page);
        else if (homeTab == 1) fillHomePlugins(page);
        else if (homeTab == 3) {
            ProjectShelf examples = new ProjectShelf(this,false,true);
            addRow(page, examples, 0, -2);
            fillExamples(examples);
        } else {
            ProjectShelf options = new ProjectShelf(this,false,false);
            addRow(page, options, 0, -2);
            addHomeEntry(options, StudioIcon.Kind.SETTINGS, tr("App settings", "Настройки приложения"),
                    tr("Language, scale, animations and grid", "Язык, масштаб, анимации и сетка"),
                    false, this::showPreferences, null, null);
            addHomeEntry(options, StudioIcon.Kind.SPARK, tr("Rendering engine", "Движок рендера"),
                    tr("Vulkan, video decoder and frame cache", "Vulkan, декодер видео и кэш кадров"),
                    false, this::showEngineSettings, null, null);
            addHomeEntry(options,StudioIcon.Kind.INFO,DebugMenu.title(),
                    tr("Frame times, effects and activity log","Время кадра, эффекты и журнал действий"),
                    false,()->DebugMenu.open(this,light),null,null);
            addFolderSetting(options);
            addHomeEntry(options, StudioIcon.Kind.FOLDER, tr("Archive storage", "Медиа из архивов"),
                    tr("Review local copies and free unused space", "Проверить локальные копии и освободить место"),
                    false, () -> archiveStorage(null), null, null);
            addHomeEntry(options, StudioIcon.Kind.PREVIEW, tr("Preview", "Предпросмотр"),
                    tr("Output and node card rendering", "Настройки вывода и карточек нод"),
                    false, this::showPreviewSettings, null, null);
            addHomeEntry(options, StudioIcon.Kind.THEME, light ? tr("Use dark theme", "Включить тёмную тему")
                            : tr("Use light theme", "Включить светлую тему"), null,
                    false, () -> setLight(!light), null, null);
            addHomeEntry(options, StudioIcon.Kind.BRAND, tr("Credits", "Об авторах"),
                    "TouchSensor " + getString(R.string.build_version), false, this::showCredits, null, null);
        }
        home.addView(content, new FrameLayout.LayoutParams(-1, -1));
        reveal(pane, 0, 12);
    }

    private LinearLayout homeNavigation(int available) {
        LinearLayout rail = row();
        rail.setGravity(Gravity.CENTER);
        rail.setBackground(shape(palette().surface(),0,13));
        rail.setPadding(dp(3),dp(3),dp(3),dp(3));
        StudioIcon.Kind[] icons = {StudioIcon.Kind.PROJECTS, StudioIcon.Kind.GRID,
                StudioIcon.Kind.PLUGINS, StudioIcon.Kind.SETTINGS};
        String[] titles = {tr("Projects","Проекты"), tr("Examples","Примеры"),
                tr("Plugins","Плагины"),tr("Settings","Настройки")};
        int[] ids={0,3,1,2};
        for(int i=0;i<ids.length;i++){
            int tab=ids[i];
            boolean selected=tab==homeTab;
            Runnable select=()->{
                if (homeTab == tab) return;
                if(getCurrentFocus()!=null)hideKeyboard(getCurrentFocus());
                homeTab=tab;
                renderHome();
            };
            if(available<338) {
                ImageButton b=iconButton(icons[i],titles[i],select);
                b.setSelected(selected);
                b.setImageTintList(ColorStateList.valueOf(selected?accentColor():mutedColor()));
                b.setBackground(ripple(selected?palette().primaryContainer():0,0,10));
                addWeighted(rail,b,dp(39),0);
                continue;
            }
            TextView tabButton=button(titles[i],false,false,select);
            tabButton.setSingleLine();
            tabButton.setEllipsize(TextUtils.TruncateAt.END);
            tabButton.setTextSize((available<540?12:13)*uiScale);
            tabButton.setSelected(selected);
            tabButton.setBackground(ripple(selected?palette().primaryContainer():0,0,10));
            tabButton.setTextColor(selected?palette().onPrimaryContainer():mutedColor());
            tabButton.setPadding(dp(3),0,dp(3),0);
            if(available>=806)leading(tabButton,icons[i],selected?accentColor():mutedColor());
            addWeighted(rail,tabButton,dp(38),0);
        }
        return rail;
    }

    private void createAction(LinearLayout actions, boolean film, Runnable run){
        String name=film?"Timeline":"Nodes";
        TextView b=button(name,false,false,run);
        int ink=film?TouchSensorTheme.family(GraphDocument.Category.TOP,light):accentColor();
        b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        b.setTextSize(14*uiScale);
        b.setTextColor(ink);
        b.setSingleLine();
        b.setPadding(dp(11),0,dp(3),0);
        leading(b, StudioIcon.Kind.PLUS,ink);
        b.setContentDescription(tr("Create ","Создать ")+name);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(palette().ripple()),
                new StudioSurfaces.Blueprint(film,light,dp(12)),shape(Color.WHITE,0,12)));
        addWeighted(actions,b,dp(48),film?6:0);
    }

    private void projectFiles() {
        dismissSettings();
        LinearLayout sheet = dialogContent(tr("Open project","Открыть проект"));
        addHomeEntry(sheet, StudioIcon.Kind.IMPORT,tr("Project file","Файл проекта"),"JSON",false,()->{
            dismissSettings();openDocument(IMPORT_PROJECT, "application/json", false);
        },null,null);
        addHomeEntry(sheet, StudioIcon.Kind.FOLDER,tr("Project archive","Архив проекта"),
                tr("ZIP · media, LUTs and plug-ins","ZIP · медиа, LUT и плагины"),false,()->{
            dismissSettings();ArchiveTransfer.open(this);
        },null,null);
        settingsDialog=showDialog(sheet);
    }

    private void fillHomeProjects(LinearLayout page) {
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER_VERTICAL);
        createAction(actions,false,this::showCreateProject);
        createAction(actions,true,() ->
                showProjectForm("Timeline", ProjectSettings.DEFAULT, true, true, (name, settings) -> {
                    String title = name.trim().isEmpty() ? "Timeline " + (new TimelineStore(this).projects().size()+1) : name.trim();
                    newTimeline(new Timeline(title, settings.width, settings.height, settings.frameRate));
                }));
        boolean stack=getResources().getConfiguration().screenWidthDp<430*uiScale;
        addRow(page,actions,0,-2);
        if(stack){actions=row();addRow(page,actions,5,-2);}
        StudioIcon.Kind[] glyphs={StudioIcon.Kind.IMPORT,StudioIcon.Kind.MONTAGE,StudioIcon.Kind.EXPORT};
        String[] names={tr("Open","Открыть"),tr("Montage","Монтаж"),tr("Exports","Экспорты")};
        String[] help={tr("Open JSON or ZIP","Открыть JSON или ZIP"),tr("New montage","Новый монтаж"),
                tr("Paused exports","Прерванные экспорты")};
        Runnable[] run={this::projectFiles,this::pickMontage,()->deliveryPanel().history()};
        boolean labels=stack || getResources().getConfiguration().screenWidthDp>=708*uiScale;
        for(int i=0;i<names.length;i++){
            View v;
            if(labels){
                TextView action=button(names[i],false,false,run[i]);
                action.setTextSize(12*uiScale);
                action.setPadding(dp(4),0,dp(4),0);
                if(!stack)leading(action,glyphs[i],mutedColor());
                v=action;
            }else v=iconButton(glyphs[i],help[i],run[i]);
            StudioSurfaces.describe(v,help[i]);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(stack?0:dp(labels?108:45),dp(stack?39:48),stack?1:0);
            lp.leftMargin=stack&&i==0?0:dp(6);
            actions.addView(v,lp);
        }
        ProjectShelf content=new ProjectShelf(this,true,true);
        addRow(page,content,3,-2);
        for (TimelineStore.Entry item : new TimelineStore(this).projects()) {
            addHomeEntry(content, StudioIcon.Kind.MONTAGE, item.name(),
                    "Timeline · " + item.fps() + " FPS · " + item.frames() + tr(" frames", " кадр."),
                    false, () -> openTimeline(item.id()), tr("Project actions", "Действия проекта"),
                    () -> timelineActions(item));
        }
        String current = projectStore.current().id;
        for (ProjectStore.Project project : projectStore.projects()) {
            boolean active = project.id.equals(current);
            ProjectSettings settings = project.settings;
            String format = settings.width + " × " + settings.height + " · " + settings.frameRate + " FPS";
            String detail = "Nodes · " + format;
            addHomeEntry(content, StudioIcon.Kind.PROJECTS, project.name, detail, active, () -> {
                        if (projectStore.select(project.id)) enterEditor();
                    }, tr("Project actions · ", "Действия проекта · ") + project.name,
                    () -> showProjectActions(project));
        }
    }

    private void fillExamples(LinearLayout content) {
        addHomeEntry(content, StudioIcon.Kind.SPARK, "Python · Phase  /  Nodes",
                tr("Six channels · 3D rotation · baked", "Шесть каналов · вращение 3D · Bake"),
                false, ()->openMotionExample("python-phase"),null,null);
        addHomeEntry(content, StudioIcon.Kind.PULSE, "Python · Pulse  /  Timeline",
                tr("Animated title · beat markers · zoom and shake", "Титр · маркеры битов · зум и тряска"),
                false, ()->openMotionExample("python-pulse"),null,null);
        addHomeEntry(content, StudioIcon.Kind.MONTAGE, "Match Cut · Timeline",
                tr("Template · 3 shots and an audio track","Шаблон · 3 плана и звуковая дорожка"),
                false, ()->openMotionExample("match-cut"),null,null);
        addHomeEntry(content, StudioIcon.Kind.PULSE, "Pulse Cut · Cut Edit",
                tr("6 shots · tap the drum track · Jugg & Drag", "6 клипов · разметка ударов · Jugg и Drag"),
                false, () -> openPortableExample("pulse-cut"), null, null);
        addHomeEntry(content, StudioIcon.Kind.PHONE, "Sunset Line · Cut Edit",
                tr("Portrait · 4 shots · beats, velocity and transitions",
                        "Вертикальный монтаж · 4 плана · биты, скорость и стыки"),
                false, () -> openPortableExample("sunset-line"), null, null);
        addHomeEntry(content, StudioIcon.Kind.SPARK, "Phase Array · Nodes",
                tr("XY pad · CSV palette · two 3D fields", "Пульт XY · палитра CSV · два поля 3D"),
                false, () -> openMotionExample("phase-array"), null, null);
        addHomeEntry(content, StudioIcon.Kind.SPARK, "Gyro Knot · Nodes",
                tr("Textured GLB · switch Tilt to Live to rotate", "Текстура GLB · включи Live в Tilt для поворота"),
                false, () -> openPortableExample("gyro-knot"), null, null);
        addHomeEntry(content, StudioIcon.Kind.SPARK, "First Light · Nodes",
                tr("3D mountain range · animated camera · sunset palette",
                        "Горы в 3D · движение камеры · палитра заката"),
                false, () -> openPortableExample("first-light"), null, null);
        addHomeEntry(content, StudioIcon.Kind.MOTION, "North Ridge · Timeline",
                tr("Video included · speed curve · data overlay",
                        "Видео внутри · кривая скорости · плашка с данными"),
                false, () -> openPortableExample("north-ridge"), null, null);
        addHomeEntry(content, StudioIcon.Kind.SPARK, "Ridge Line · Nodes",
                tr("CSV chart · transparent title · export a PNG sequence",
                        "График CSV · прозрачный титр · экспорт серии PNG"),
                false, () -> openMotionExample("ridge-line"), null, null);
        addHomeEntry(content, StudioIcon.Kind.MOTION, "Signal Relay · Timeline",
                tr("Type · parented layers · linked effects · mesh", "Буквы · привязка слоёв · связанные эффекты · сетка"),
                false, () -> openMotionExample("signal-relay"), null, null);
        addHomeEntry(content, StudioIcon.Kind.SPARK, "Chroma Drift · Nodes",
                tr("Animated noise · palettes · try Vulkan FP16", "Анимация шума · палитры · попробуй Vulkan FP16"),
                false, () -> openMotionExample("chroma-drift"), null, null);
        addHomeEntry(content, StudioIcon.Kind.MOTION, "Motion Lab · Timeline",
                tr("12 scenes · mattes · strokes · 3D", "12 сцен · маски · линии · 3D"),
                false, () -> openMotionExample("motion-lab"), null, null);
        addHomeEntry(content, StudioIcon.Kind.MOTION, "Kinetic · Timeline",
                tr("Animated titles · paths · motion trails", "Анимированные титры · траектории · шлейфы"),
                false, () -> openMotionExample("kinetic"), null, null);
        addHomeEntry(content, StudioIcon.Kind.SPARK, "Focus Lab · Timeline",
                tr("6 shots · 14 effects · animated regions", "6 клипов · 14 эффектов · анимация областей"),
                false, () -> openMotionExample("focus-lab"), null, null);
        addHomeEntry(content, StudioIcon.Kind.SPARK, "Signal Bloom · Timeline",
                tr("9 effects · 8 editable transitions", "9 эффектов · 8 переходов на нодах"),
                false, () -> openMotionExample("signal-bloom"), null, null);
        addHomeEntry(content, StudioIcon.Kind.MONTAGE, "Tidal Shift · Timeline",
                tr("3 clips · node transitions · adjustment layer", "3 клипа · переходы через ноды · корректирующий слой"),
                false, () -> openMotionExample("tidal-shift"), null, null);
        addHomeEntry(content, StudioIcon.Kind.MONTAGE, "Prism Cut",
                tr("Edit an animated sequence with transitions", "Монтаж анимации с переходами"),
                false, () -> openMotionExample("prism-cut"), null, null);
        addHomeEntry(content, StudioIcon.Kind.KEY,"Orbit",tr("Keyframes","Ключевые кадры"),false,
                () -> openMotionExample("keyframe-orbit"), null,null);
        addHomeEntry(content, StudioIcon.Kind.SPARK,"Pulse Garden",tr("Particles","Частицы"),false,
                () -> openMotionExample("pulse-garden"),null,null);
        addHomeEntry(content, StudioIcon.Kind.EXPORT,tr("Save sample JSON","Сохранить пример JSON"),"Gradient composite",false,
                () -> saveProjectExample("gradient-composite"),null,null);
        addHomeEntry(content, StudioIcon.Kind.EXPORT,tr("Save 3D sample JSON","Сохранить 3D-пример JSON"),"3D scene",false,
                () -> saveProjectExample("geometry-scene"),null,null);
    }

    private void archiveStorage(String removeId) {
        if (ExportService.isRunning() || ScreenSessionService.isRunning() || (recorder != null && recorder.isRunning())) {
            toast(tr("Finish recording or exporting first", "Сначала заверши запись или экспорт"));
            return;
        }
        List<String> revisions = new java.util.ArrayList<>();
        for (GraphHistory h : histories.values()) h.collectSnapshots(revisions);
        for (Object value : preferences.getAll().values()) if (value instanceof String text) revisions.add(text);
        if (pendingJsonFile != null) revisions.add(pendingJsonFile);
        String title = tr("Archive storage", "Медиа из архивов");
        StudioDialog busy = prompt().icon(StudioIcon.Kind.FOLDER).setTitle(title)
                .setMessage(tr("Checking saved projects, versions and paused exports…",
                        "Проверяю проекты, сохранённые версии и приостановленные экспорты…")).create();
        busy.setCancelable(removeId == null);
        showImmersive(busy);
        Thread worker = new Thread(() -> {
            try {
                File files = getFilesDir(), jobs = RenderJournal.root(this);
                boolean removed = removeId != null && !isDestroyed() && !isFinishing()
                        && !ExportService.isRunning() && ArchiveStorage.remove(files, jobs, revisions, removeId);
                List<ArchiveStorage.Pack> list = ArchiveStorage.scan(files, jobs, revisions);
                runOnUiThread(() -> {
                    if (isDestroyed() || !busy.isShowing()) return;
                    busy.dismiss();
                    if (removeId != null) toast(removed ? tr("Local copy removed", "Локальная копия удалена")
                            : tr("Already removed or back in use", "Копия уже удалена или используется"));
                    long total = 0, available = 0;
                    String[] rows = new String[list.size()];
                    for (int i = 0; i < list.size(); i++) {
                        ArchiveStorage.Pack item = list.get(i);
                        total += item.bytes();
                        if (!item.referenced()) available += item.bytes();
                        rows[i] = item.name() + " · " + formatStorage(item.bytes())
                                + (item.referenced() ? tr(" · in use", " · используется") : tr(" · unused", " · свободно"));
                    }
                    String details = list.isEmpty() ? tr("No imported media.", "Нет импортированных файлов.")
                            : String.format(AppLanguage.locale(), tr("Imported %1$s. Up to %2$s can be freed. Tap an unused copy to review it.",
                                "Занято %1$s. Можно освободить до %2$s. Выбери неиспользуемую копию."),formatStorage(total),formatStorage(available));
                    showImmersive(prompt().setTitle(title).setMessage(details)
                            .setNegativeButton(tr("Close", "Закрыть"), null)
                            .setItems(rows, (dialog, pos) -> {
                                ArchiveStorage.Pack p = list.get(pos);
                                if (p.referenced()) {
                                    toast(tr("A project, version, preset or export uses these files",
                                            "Эти файлы нужны проекту, версии, пресету или экспорту"));
                                    return;
                                }
                                showImmersive(prompt().destructive().setTitle(p.name() + " · " + formatStorage(p.bytes()))
                                        .setMessage(tr("Remove this local copy? Original files and ZIPs stay intact. JSON files outside the app may need to be relinked.",
                                                "Удалить локальную копию? Исходники и ZIP сохранятся. Для JSON вне приложения может потребоваться новая привязка."))
                                        .setNegativeButton(tr("Cancel", "Отмена"), null)
                                        .setPositiveButton(tr("Remove", "Удалить"), (d, key) -> archiveStorage(p.id())).create());
                            }).icon(StudioIcon.Kind.FOLDER).create());
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || !busy.isShowing()) return;
                    busy.dismiss();
                    toast(tr("Could not check archive storage", "Не удалось проверить хранилище архивов"));
                });
            }
        }, "TouchSensor-storage");
        busy.setOnCancelListener(d -> worker.interrupt());
        worker.start();
    }

    private String formatStorage(long n) {
        return android.text.format.Formatter.formatShortFileSize(this, n);
    }

    private void addHomeAction(LinearLayout actions, StudioIcon.Kind icon, String title, boolean primary, Runnable action) {
        TextView control = button(title, primary, false, action);
        if (getResources().getConfiguration().screenWidthDp > 610 * uiScale) {
            leading(control, icon, primary ? palette().onPrimary() : accentColor());
        }
        control.setMinHeight(homeTouchSize());
        control.setPadding(dp(8), dp(6), dp(8), dp(6));
        addWeighted(actions, control, -2, actions.getChildCount() == 0 ? 0 : 6);
    }

    private void addHomeEntry(LinearLayout page, StudioIcon.Kind icon, String title, String detail,
                              boolean selected, Runnable open,
                              String moreDescription, Runnable more) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        int color = switch (icon) {
            case MONTAGE, CLIP, PHONE, PREVIEW -> TouchSensorTheme.family(GraphDocument.Category.TOP,light);
            case PLUGINS, KEY, SPARK, MAGIC -> TouchSensorTheme.family(GraphDocument.Category.AUDIO,light);
            case FOLDER, THEME, MOTION -> TouchSensorTheme.family(GraphDocument.Category.GEO,light);
            default -> accentColor();
        };
        item.setBackground(shape(palette().surface(), selected ? accentColor() : 0, 12));
        item.setSelected(selected);
        LinearLayout entry = row();
        entry.setGravity(Gravity.CENTER_VERTICAL);
        entry.setPadding(dp(9), dp(7), dp(5), dp(7));
        entry.setMinimumHeight(homeTouchSize());
        entry.setBackground(ripple(Color.TRANSPARENT, 0, 16));
        entry.setFocusable(true);
        entry.setSelected(selected);
        entry.setOnClickListener(view -> {
            if(getCurrentFocus() instanceof EditText) hideKeyboard(getCurrentFocus());
            open.run();
        });
        if(more!=null)entry.setOnLongClickListener(v->{more.run();return true;});
        entry.setContentDescription(detail == null ? title : title + ". " + detail);
        android.widget.ImageView tile = new android.widget.ImageView(this);
        tile.setImageDrawable(new StudioIcon(icon, color, dp(21)));
        tile.setBackground(shape((color&0xffffff)|0x1b000000, 0, 10));
        tile.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        entry.addView(tile, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout primary = column();
        primary.setPadding(dp(9), 0, dp(4), 0);
        TextView name = label(title, 14, true);
        if (selected) name.setTextColor(palette().onPrimaryContainer());
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addRow(primary, name, 0, -2);
        if (detail != null) {
            TextView subtitle = label(detail, 11, false);
            subtitle.setTextColor(mutedColor());
            subtitle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addRow(primary, subtitle, 2, -2);
        }
        entry.addView(primary, new LinearLayout.LayoutParams(0, -2, 1));
        if (more == null) {
            android.widget.ImageView next = new android.widget.ImageView(this);
            next.setImageDrawable(new StudioIcon(StudioIcon.Kind.NEXT, mutedColor(), dp(18)));
            entry.addView(next, new LinearLayout.LayoutParams(dp(22), dp(22)));
        }
        item.addView(entry, new LinearLayout.LayoutParams(0, -2, 1));
        if (more != null) {
            ImageButton extra = iconButton(StudioIcon.Kind.MORE, moreDescription, more);
            extra.setBackground(ripple(Color.TRANSPARENT, 0, 24));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(homeTouchSize(), homeTouchSize());
            size.setMarginEnd(dp(4));
            item.addView(extra, size);
        }
        if (page instanceof ProjectShelf library) {
            int type = icon == StudioIcon.Kind.MONTAGE ? ProjectShelf.FILM : ProjectShelf.NODE;
            library.addItem(item, type, title + " " + (detail == null ? "" : detail), entry::performClick);
        } else addRow(page, item, page.getChildCount() == 0 ? 0 : 5, -2);
    }

    private int homeTouchSize() {
        return Math.max(dp(46), dp(48 / uiScale));
    }

    private void packProject(String id,String name,boolean timeline){
        archiveProject=id;archiveTimeline=timeline;
        dismissSettings();ArchiveTransfer.choose(this,name);
    }
    private void showProjectActions(ProjectStore.Project project) {
        LinearLayout content = dialogContent(project.name);
        addRow(content, button(tr("Open", "Открыть"), true, false, () -> {
            if (projectStore.select(project.id)) enterEditor();
        }), 8, dp(42));
        addRow(content, button(tr("Duplicate", "Дублировать"), false, false, () -> {
            projectStore.duplicate(project.id);
            dismissSettings();
            renderHome();
        }), 6, dp(42));
        addRow(content,button(tr("Use as template","Использовать как шаблон"),false,false,()->{
            try{
                GraphDocument graph=project.document();
                ProjectMedia.clear(graph);
                projectStore.importProject(TextProject.write(project.name+tr(" · Template"," · Шаблон"),
                        project.selectedNodeId,graph,project.settings));
                enterEditor();
            }catch(RuntimeException e){toast(tr("Cannot create template","Не удалось создать шаблон"));}
        }),5,dp(42));
        addRow(content,button(ArchiveTransfer.title(),false,false,()->packProject(project.id,project.name,false)),6,dp(42));
        addRow(content, button(tr("Save .touchsensor.json…", "Сохранить .touchsensor.json…"), false, false, () ->
                chooseJsonDestination(SHARE_PROJECT, project.name, projectStore.exportProject(project.id))), 6, dp(42));
        addRow(content, button(tr("Delete…", "Удалить…"), false, true, () -> showImmersive(prompt().destructive()
                .setTitle(String.format(tr("Delete “%s”?", "Удалить «%s»?"), project.name))
                .setNegativeButton(tr("Cancel", "Отмена"), null)
                .setPositiveButton(tr("Delete", "Удалить"), (dialog, which) -> {
                    projectStore.delete(project.id);
                    histories.remove(project.id);
                    dismissSettings();
                    renderHome();
                }).create())), 6, dp(42));
        dismissSettings();
        settingsDialog = showDialog(content);
    }

    private void openTimeline(String id) {
        RenderTrace.event("timeline.open");
        dismissSettings();
        startActivityForResult(new Intent(this, TimelineActivity.class).putExtra("timeline", id), TIMELINE_EDITOR);
    }

    private void newTimeline(Timeline project) {
        RenderTrace.event("timeline.create");
        String id = TimelineStore.uid();
        try {
            new TimelineStore(this).save(id, project.data.toString());
            openTimeline(id);
        } catch (IOException e) { toast(tr("Cannot save project", "Не удалось сохранить проект")); }
    }

    private void timelineActions(TimelineStore.Entry item) {
        TimelineStore store = new TimelineStore(this);
        try {
            Timeline value = store.load(item.id());
            LinearLayout content = dialogContent(item.name());
            addRow(content, button(tr("Open", "Открыть"), true, false, () -> openTimeline(item.id())), 6, dp(42));
            addRow(content, button(tr("Duplicate", "Дублировать"), false, false, () -> {
                Timeline.put(value.data, "name", item.name() + tr(" copy", " копия"));
                newTimeline(value);
            }), 6, dp(42));
            addRow(content,button(tr("Use as template","Использовать как шаблон"),false,false,()->{
                Timeline copy=ProjectMedia.template(value);
                newTimeline(copy);
            }),5,dp(42));
            addRow(content,button(ArchiveTransfer.title(),false,false,()->packProject(item.id(),item.name(),true)),6,dp(42));
            addRow(content, button(tr("Save JSON", "Сохранить JSON"), false, false, () -> {
                try { chooseJsonDestination(SHARE_PROJECT, item.name(), value.data.toString(2)); }
                catch (org.json.JSONException e) { toast(e.getMessage()); }
            }), 6, dp(42));
            addRow(content, button(tr("Delete…", "Удалить…"), false, true, () -> showImmersive(prompt().destructive()
                    .setTitle(tr("Delete project and its history?", "Удалить проект и его историю?"))
                    .setNegativeButton(tr("Cancel", "Отмена"), null)
                    .setPositiveButton(tr("Delete", "Удалить"), (d, which) -> {
                        store.delete(item.id()); dismissSettings(); renderHome();
                    }).create())), 6, dp(42));
            dismissSettings();
            settingsDialog = showDialog(content);
        } catch (IOException e) { toast(e.getMessage()); }
    }

    private void showCreateProject() {
        showProjectForm(tr("New project", "Новый проект"), ProjectSettings.DEFAULT, true, (name, settings) -> {
            projectStore.create(name, settings);
            enterEditor();
        });
    }

    private void showProjectSettings() {
        showProjectForm(tr("Project settings", "Настройки проекта"), projectSettings, false, (name, settings) -> {
            projectStore.saveSettings(openProjectId, settings);
            projectSettings = settings;
            applyProjectTimeline(false);
        });
    }

    private void showProjectForm(String title, ProjectSettings initial, boolean create,
                                 BiConsumer<String, ProjectSettings> save) {
        showProjectForm(title, initial, create, false, save);
    }

    private void showProjectForm(String title, ProjectSettings initial, boolean create, boolean timeline,
                                 BiConsumer<String, ProjectSettings> save) {
        dismissSettings();
        LinearLayout content = dialogContent(title);
        String projectName = tr("Project name", "Название проекта");
        String frameRate = tr("Target FPS", "Целевой FPS");
        String length = tr("Duration", "Длительность");
        EditText name = input(projectName, "", false);
        if (create) addField(content, projectName, name);
        EditText width = exportNumber(tr("Width", "Ширина"), initial.width, "");
        EditText height = exportNumber(tr("Height", "Высота"), initial.height, "");
        addFieldPair(content, tr("Width, px", "Ширина, px"), width, tr("Height, px", "Высота, px"), height);
        EditText fps = exportNumber(frameRate, initial.frameRate, "");
        addField(content, frameRate, fps);
        EditText duration = input(length, initial.durationText(), true);
        TextView converted = label("", 12, false);
        ProjectSettings.DurationUnit[] unit = {initial.durationUnit};
        ProjectSettings[] draft = {initial};
        Runnable update = () -> {
            try {
                ProjectSettings value = readProjectSettings(width, height, fps, unit[0], duration, draft[0]);
                draft[0] = value;
                ProjectSettings.DurationUnit other = unit[0] == ProjectSettings.DurationUnit.FRAMES
                        ? ProjectSettings.DurationUnit.SECONDS : ProjectSettings.DurationUnit.FRAMES;
                String format = other == ProjectSettings.DurationUnit.FRAMES ? tr("%s fr.", "%s кадр.") : tr("%s s", "%s с");
                converted.setText(String.format(AppLanguage.locale(), format, value.withDurationUnit(other).durationText()));
            } catch (IllegalArgumentException invalid) {
                converted.setText("");
            }
        };
        if (!timeline) addChoiceProperty(content, tr("Duration units", "Единицы длительности"),
                new String[]{tr("Frames", "Кадры"), tr("Seconds", "Секунды")},
                initial.durationUnit == ProjectSettings.DurationUnit.FRAMES ? 0 : 1, choice -> {
            ProjectSettings.DurationUnit requested = choice == 0
                    ? ProjectSettings.DurationUnit.FRAMES : ProjectSettings.DurationUnit.SECONDS;
            if (requested == unit[0]) return;
            try {
                ProjectSettings value = readProjectSettings(width, height, fps, unit[0], duration, draft[0]);
                unit[0] = requested;
                draft[0] = value.withDurationUnit(requested);
                duration.setText(draft[0].durationText());
            } catch (IllegalArgumentException invalid) {
                unit[0] = requested;
                update.run();
            }
        });
        if (!timeline) {
            addField(content, length, duration);
            addRow(content, converted, 4, -2);
        } else addRow(content, label(tr("Duration follows the last clip.", "Длительность определяется последним клипом."), 13, false), 8, -2);
        for (EditText field : Arrays.asList(width, height, fps, duration)) watchText(field, text -> update.run());
        update.run();
        TextView saveButton = button(create ? tr("Create", "Создать") : tr("Save", "Сохранить"), true, false, () -> {
            try {
                ProjectSettings value = readProjectSettings(width, height, fps, unit[0], duration, draft[0]);
                hideKeyboard(duration);
                dismissSettings();
                save.accept(name.getText().toString(), value);
            } catch (IllegalArgumentException invalid) {
                toast(invalid.getMessage() == null ? tr("Check the project settings", "Проверьте настройки проекта")
                        : invalid.getMessage());
            }
        });
        settingsDialog = showDialog(content, saveButton);
    }

    private ProjectSettings readProjectSettings(EditText width, EditText height, EditText fps,
                                                ProjectSettings.DurationUnit unit, EditText duration,
                                                ProjectSettings previous) {
        int w = optionalInteger(width);
        int h = optionalInteger(height);
        int rate = optionalInteger(fps);
        String length = normalizedNumber(duration.getText().toString());
        if (previous.frameRate == rate && previous.durationUnit == unit && previous.durationText().equals(length)) {
            return previous.withResolution(w, h);
        }
        return new ProjectSettings(w, h, rate, unit, length);
    }

    private void enterEditor() {
        dismissSettings();
        if (home != null) {
            if(getCurrentFocus() instanceof EditText) hideKeyboard(getCurrentFocus());
            dismissSurface(home, 0, -8);
            home = null;
            homeExportBadge = null;
            editorAccessibility.forEach(View::setImportantForAccessibility);
            editorAccessibility.clear();
        }
        openCurrentProject();
        findUnavailableProjectMedia();
        syncGyro();
        reveal(editor, 0, 10);
        reveal(timeline, 0, 16);
        showOutput(outputVisible, false);
        preview.setTimelinePlaying(true);
        nodePreviews.updateTimelinePosition();
        updateTimeline();
    }

    private void buildTimeline() {
        timeline = row();
        timeline.setGravity(Gravity.CENTER_VERTICAL);
        timeline.setPadding(dp(4), dp(4), dp(4), dp(4));
        timeline.setElevation(dp(3));
        timelinePlay = iconButton(StudioIcon.Kind.PLAY, tr("Play timeline", "Запустить таймлайн"), () -> {
            preview.setTimelinePlaying(!preview.isTimelinePlaying());
            nodePreviews.updateTimelinePosition();
            updateTimeline();
        });
        timeline.addView(timelinePlay, new LinearLayout.LayoutParams(dp(42), dp(35)));
        timelineSeek = new SeekBar(this);
        timelineSeek.setContentDescription(tr("Timeline position in frames", "Позиция таймлайна в кадрах"));
        timeline.addView(timelineSeek, new LinearLayout.LayoutParams(0, dp(35), 1));
        timelineSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                scrubbing = true;
                playAfterScrub = preview.isTimelinePlaying();
                preview.setTimelinePlaying(false);
            }

            @Override public void onProgressChanged(SeekBar bar, int frame, boolean fromUser) {
                if (fromUser) {
                    preview.seekToFrame(frame);
                    nodePreviews.updateTimelinePosition();
                    updateTimeline();
                }
            }

            @Override public void onStopTrackingTouch(SeekBar bar) {
                scrubbing = false;
                preview.setTimelinePlaying(playAfterScrub);
                nodePreviews.updateTimelinePosition();
                updateTimeline();
            }
        });
        timelinePosition = label("", 11, true);
        timelinePosition.setTypeface(Typeface.MONOSPACE);
        timelinePosition.setGravity(Gravity.CENTER);
        timelinePosition.setMinWidth(dp(64));
        timelinePosition.setMaxWidth(dp(96));
        timelinePosition.setSingleLine(true);
        timelinePosition.setEllipsize(TextUtils.TruncateAt.END);
        timelinePosition.setPadding(dp(5), 0, dp(5), 0);
        timelinePosition.setFocusable(true);
        timelinePosition.setContentDescription(tr("Go to a timeline frame", "Перейти к кадру таймлайна"));
        timelinePosition.setOnClickListener(view -> showTimelinePosition());
        timeline.addView(timelinePosition, new LinearLayout.LayoutParams(-2, dp(32)));
        workspace.addView(timeline, bottomCenterArea());
    }

    private void showTimelinePosition() {
        dismissSettings();
        LinearLayout content = dialogContent(tr("Go to frame", "Перейти к кадру"));
        String frameLabel = tr("Frame number", "Номер кадра");
        EditText frame = input(frameLabel, Long.toString(preview.currentTimelineFrame() + 1), true);
        addField(content, frameLabel, frame);
        addRow(content, button(tr("Go", "Перейти"), true, false, () -> {
            try {
                long target = Long.parseLong(frame.getText().toString().trim());
                if (target < 1 || target > projectSettings.durationFrames()) {
                    frame.setError(tr("Frame is outside the timeline", "Кадр вне таймлайна"));
                    return;
                }
                hideKeyboard(frame);
                dismissSettings();
                preview.seekToFrame(target - 1);
                nodePreviews.updateTimelinePosition();
                updateTimeline();
            } catch (NumberFormatException error) {
                frame.setError(tr("Enter a whole frame number", "Введите целый номер кадра"));
            }
        }), 7, dp(42));
        settingsDialog = showDialog(content);
    }

    private void applyProjectTimeline(boolean reset) {
        preview.setTimeline(projectSettings.frameRate, projectSettings.durationFrames());
        preview.setProjectCanvas(projectSettings.width, projectSettings.height);
        nodePreviews.setProjectCanvas(projectSettings);
        timelineSeek.setMax((int) projectSettings.durationFrames() - 1);
        if (reset) preview.seekToFrame(0);
        nodePreviews.updateTimelinePosition();
        updateTimeline();
    }

    private void updateTransportIcon(boolean playing) {
        timelinePlay.setSelected(playing);
        timelinePlay.setImageDrawable(new StudioIcon(playing ? StudioIcon.Kind.PAUSE : StudioIcon.Kind.PLAY,
                palette().onPrimary(), dp(17)));
        timelinePlay.setContentDescription(playing ? tr("Pause timeline", "Пауза таймлайна")
                : tr("Play timeline", "Запустить таймлайн"));
    }

    private void updateTimeline() {
        handler.removeCallbacks(timelineTick);
        if (timeline == null || home != null) return;
        long frame = preview.currentTimelineFrame();
        if (!scrubbing && frame != timelineSeek.getProgress()) timelineSeek.setProgress((int) frame);
        for (KeyframeGraph graph : curvePreviews) {
            if (graph != null) graph.update((int) frame, (int) projectSettings.durationFrames());
        }
        for(GestureSurface surface:padViews)if(surface!=null)surface.invalidate();
        if (keyframeSheet != null && preview.isTimelinePlaying()) keyframeSheet.sync((int) frame);
        String position = (frame + 1) + " / " + projectSettings.durationFrames();
        if (!position.contentEquals(timelinePosition.getText())) timelinePosition.setText(position);
        boolean playing = preview.isTimelinePlaying();
        if (timelinePlay.isSelected() != playing) {
            updateTransportIcon(playing);
            if (motionEnabled()) {
                timelinePlay.setScaleX(.86f);
                timelinePlay.setScaleY(.86f);
                timelinePlay.animate().scaleX(1).scaleY(1).setDuration(140).start();
            }
            nodePreviews.updateTimelinePosition();
        }
        timeline.setVisibility(recordingPanel == null ? View.VISIBLE : View.GONE);
        handler.postDelayed(timelineTick, 100);
    }

    private void fillHomePlugins(LinearLayout content) {
        LinearLayout actions = row();
        addHomeAction(actions, StudioIcon.Kind.NEW, tr("From template", "Из шаблона"), true, this::showPluginTemplateForm);
        addHomeAction(actions, StudioIcon.Kind.IMPORT, tr("Import JSON", "Импорт JSON"), false,
                () -> openDocument(IMPORT_PLUGIN, "application/json", false));
        addHomeAction(actions, StudioIcon.Kind.FOLDER, tr("Import folder", "Импорт папки"), false,
                () -> openDocument(IMPORT_PLUGIN_TREE, null, true));
        addRow(content, actions, 0, -2);
        ProjectShelf plugins=new ProjectShelf(this,false,false);
        addRow(content,plugins,6,-2);
        for (NodePlugin plugin : pluginStore.plugins()) {
            String detail = String.format(AppLanguage.locale(),
                    tr("Inputs %1$d · Parameters %2$d", "Входы %1$d · Параметры %2$d"),
                    plugin.inputCount(), plugin.parameters().size());
            addHomeEntry(plugins, StudioIcon.Kind.PLUGINS, plugin.displayName(), detail, false, () -> showPluginForm(plugin), null, null);
        }
    }

    private void showPluginTemplateForm() {
        dismissSettings();
        LinearLayout content = dialogContent(tr("Plugin from template", "Плагин из шаблона"));
        EditText name = input(tr("Plugin name", "Название плагина"), "", false);
        addField(content, tr("Name", "Название"), name);
        int[] template = {0};
        addChoiceProperty(content, tr("Template", "Шаблон"), new String[]{tr("Generator", "Генератор"),
                    tr("Color correction", "Цветокоррекция"), tr("Mixer", "Микшер")},
                template[0], selected -> template[0] = selected);
        addRow(content, button(tr("Create", "Создать"), true, false, () -> {
            try {
                NodePlugin plugin = NodePlugin.template(name.getText().toString().trim(), template[0]);
                pluginStore.save(plugin);
                hideKeyboard(name);
                renderHome();
                showPluginForm(plugin);
            } catch (IOException | IllegalArgumentException invalid) {
                toast(tr("Could not create the plugin. Check the name.",
                        "Не удалось создать плагин. Проверьте название."));
            }
        }), 8, dp(42));
        settingsDialog = showDialog(content);
    }

    private void showPluginForm(NodePlugin plugin) {
        dismissSettings();
        LinearLayout content = dialogContent(plugin.displayName());
        boolean userPlugin = pluginStore.isUserPlugin(plugin.id());
        String nameLabel = tr("Name", "Название");
        EditText name = input(nameLabel, plugin.name(), false);
        if (userPlugin) addField(content, nameLabel, name);
        EditText shader = new EditText(this);
        shader.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        shader.setTypeface(Typeface.MONOSPACE);
        shader.setTextSize(12 * uiScale);
        shader.setText(plugin.fragment());
        shader.setGravity(Gravity.TOP);
        styleField(shader);
        addRow(content, label(pluginShaderGuide(plugin), 11, false), 7, -2);
        addRow(content, shader, 4, dp(145));
        addRow(content, button(userPlugin ? tr("Save changes", "Сохранить изменения")
                : tr("Save GLSL", "Сохранить GLSL"), true, false, () -> {
            try {
                pluginStore.save(plugin.withName(name.getText().toString()).withFragment(shader.getText().toString()));
                hideKeyboard(shader);
                dismissSettings();
                renderHome();
            } catch (IOException | IllegalArgumentException error) {
                toast(error.getMessage() == null ? tr("Could not save the plugin", "Не удалось сохранить плагин")
                        : error.getMessage());
            }
        }), 8, dp(42));
        addRow(content, button(tr("Save JSON…", "Сохранить JSON…"), false, false, () -> {
            try {
                NodePlugin draft = plugin.withName(name.getText().toString()).withFragment(shader.getText().toString());
                chooseJsonDestination(SHARE_PLUGIN, draft.name(), draft.toJsonString());
            } catch (IllegalArgumentException error) {
                toast(tr("Check the name and GLSL code", "Проверьте название и GLSL-код"));
            }
        }), 5, dp(42));
        if (userPlugin) {
            addRow(content, button(tr("Delete plugin…", "Удалить плагин…"), false, true, () -> showImmersive(prompt().destructive()
                    .setTitle(String.format(tr("Delete “%s”?", "Удалить «%s»?"), plugin.displayName()))
                    .setNegativeButton(tr("Cancel", "Отмена"), null)
                    .setPositiveButton(tr("Delete", "Удалить"), (dialog, which) -> {
                        try {
                            pluginStore.delete(plugin.id());
                            dismissSettings();
                            renderHome();
                        } catch (IOException error) {
                            toast(tr("Could not delete the plugin", "Не удалось удалить плагин"));
                        }
                    }).create())), 5, dp(42));
        }
        settingsDialog = showDialog(content);
    }

    private void openCurrentProject() {
        RenderTrace.event("graph.open");
        ProjectStore.Project project = projectStore.current();
        if (!project.id.equals(openProjectId)) {
            if (ScreenSessionService.isRunning()) ScreenSessionService.stop(this);
            ScreenStillFrames.clearAll();
            stopNetworkNodes();
        }
        closeInspector(0);
        closeInspector(1);
        stopLiveDevices();
        switchingProject = true;
        openProjectId = project.id;
        openProjectName = project.name;
        projectSettings = project.settings;
        document = project.document();
        history = histories.computeIfAbsent(openProjectId, id -> new GraphHistory(document));
        editor.setDocument(document);
        editor.selectNode(project.selectedNodeId);
        switchingProject = false;
        if (outputName.hasFocus()) {
            hideKeyboard(outputName);
            workspace.requestFocus();
        }
        preview.setRenderPlan(null);
        applyProjectTimeline(true);
        updateHistoryButtons();
        refreshGraph();
    }

    private void showThemeMenu() {
        LinearLayout menu = popupContent();
        menuItem(menu, light ? StudioIcon.Kind.THEME : StudioIcon.Kind.CHECK, tr("Dark", "Тёмная"), () -> setLight(false));
        menuItem(menu, light ? StudioIcon.Kind.CHECK : StudioIcon.Kind.THEME, tr("Light", "Светлая"), () -> setLight(true));
        showPopup(menu, false);
    }

    private void setLight(boolean enabled) {
        light = enabled;
        preferences.edit().putBoolean(LIGHT, enabled).apply();
        applyAppearance();
        restoreInspectorIds(inspectorIds.clone());
    }

    private void addFolderSetting(LinearLayout parent) {
        String subtitle = exportFolder.tree() == null
                ? tr("Ask each time · export and recording", "Спрашивать каждый раз · экспорт и запись")
                : exportFolder.name();
        addHomeEntry(parent, StudioIcon.Kind.FOLDER, tr("Export folder", "Папка экспорта"), subtitle,
                false, this::manageExportFolder, null, null);
    }

    private boolean canChangeFolder() {
        if (choosingFolder || preparingMp4 != null || ExportService.isRunning()
                || recorder.isRunning() || awaitingRecordingFile || finishingRecording) {
            toast(tr("Wait for the current save to finish", "Дождись окончания сохранения"));
            return false;
        }
        return true;
    }

    private void manageExportFolder() {
        if (!canChangeFolder()) return;
        Uri previous = exportFolder.tree();
        if (previous == null) {
            pickExportFolder();
            return;
        }
        showImmersive(prompt().icon(StudioIcon.Kind.FOLDER).setTitle(tr("Export folder", "Папка экспорта"))
                .setMessage(exportFolder.name() + "\n\n" + tr("MP4 exports and recordings are saved here automatically.",
                        "Сюда автоматически сохраняются экспортированные MP4 и записи вывода."))
                .setNegativeButton(tr("Ask each time", "Каждый раз"), (dialog, which) -> {
                    if (!canChangeFolder()) return;
                    exportFolder.clear(previous);
                    refreshFolderSetting();
                })
                .setPositiveButton(tr("Change folder", "Сменить папку"), (dialog, which) -> pickExportFolder()).create());
    }

    private void pickExportFolder() {
        if (!canChangeFolder()) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(ExportFolder.ACCESS | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= 26 && exportFolder.tree() != null) {
            picker.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, exportFolder.tree());
        }
        try {
            startActivityForResult(picker, PICK_EXPORT_FOLDER);
        } catch (android.content.ActivityNotFoundException error) {
            toast(tr("No folder picker is available", "Системный выбор папки недоступен"));
        }
    }

    private void saveExportFolder(Uri uri, int flags) {
        if (!canChangeFolder()) return;
        choosingFolder = true;
        new Thread(() -> {
            boolean saved;
            try {
                exportFolder.remember(uri, flags);
                saved = true;
            } catch (IOException | RuntimeException error) {
                Log.w("TouchSensorExport", "Unable to save directory grant", error);
                saved = false;
            }
            boolean success = saved;
            handler.post(() -> {
                choosingFolder = false;
                if (isDestroyed() || isFinishing()) return;
                if (success) refreshFolderSetting();
                toast(success ? tr("Export folder · ", "Папка экспорта · ") + exportFolder.name()
                        : tr("Choose a folder that allows saving files", "Выбери папку с доступом для записи файлов"));
            });
        }, "TouchSensor-save-folder").start();
    }

    private void refreshFolderSetting() {
        if (home != null && homeTab == 2) renderHome();
        if (settingsDialog != null && settingsDialog.isShowing() && preferencesPanel == settingsDialog) showPreferences();
    }

    private Dialog preferencesPanel;

    private void showPreferences() {
        RenderTrace.event("settings.app");
        dismissSettings();
        LinearLayout content = dialogContent(tr("Settings", "Настройки"));
        addFolderSetting(content);
        addChoiceProperty(content, tr("Language", "Язык"), new String[]{"English", "Русский"},
                AppLanguage.isRussian() ? 1 : 0, this::changeLanguage);
        String[] scales = {"75%", "90%", "100%", "115%", "130%", "150%"};
        int selected = 2;
        for (int index = 0; index < UI_SCALES.length; index++) {
            if (UI_SCALES[index] == uiScale) selected = index;
        }
        addChoiceProperty(content, tr("Interface scale", "Масштаб интерфейса"), scales, selected, choice -> {
            float newScale = UI_SCALES[choice];
            if (newScale != uiScale && !recorder.isRunning()) {
                flushLiveChanges();
                preferences.edit().putFloat("ui_scale", newScale).apply();
                recreate();
            }
        });
        addRow(content, button(tr("Rendering engine", "Движок рендера"), false, false,
                this::showEngineSettings), 8, dp(43));
        addRow(content,button(DebugMenu.title(),false,false,()->DebugMenu.open(this,light)),8,dp(43));
        addRow(content, button(tr("Preview settings", "Настройки предпросмотра"), false, false,
                this::showPreviewSettings), 8, dp(43));
        setting(content, tr("Interface animations", "Анимации интерфейса"), motion, (button, checked) -> {
            motion = checked;
            preferences.edit().putBoolean("motion", checked).apply();
            if (settingsDialog != null && settingsDialog.getWindow() != null) {
                settingsDialog.getWindow().setWindowAnimations(motionEnabled() ? R.style.PanelMotion : 0);
            }
        });
        setting(content, tr("Show grid", "Показывать сетку"), showGrid, (button, checked) -> {
            showGrid = checked;
            preferences.edit().putBoolean(GRID, checked).apply();
            editor.setAppearance(light, checked);
        });
        setting(content, tr("Open output on startup", "Открывать вывод при запуске"),
                preferences.getBoolean(SHOW_OUTPUT_ON_START, false), (button, checked) ->
                        preferences.edit().putBoolean(SHOW_OUTPUT_ON_START, checked).apply());
        addRow(content, button(tr("Credits", "Об авторах"), false, false, this::showCredits), 8, dp(43));
        settingsDialog = showDialog(content);
        preferencesPanel = settingsDialog;
        preferencesPanel.setOnDismissListener(dialog -> {
            if (preferencesPanel == dialog) preferencesPanel = null;
            hideSystemBars();
        });
    }

    private void showEngineSettings() {
        RenderTrace.event("settings.engine");
        dismissSettings();
        LinearLayout content = dialogContent(tr("Rendering engine", "Движок рендера"));
        EngineOptions current = EngineOptions.current;
        int[] next = {current.mode, current.decoder, current.cache, current.surfaces ? 1 : 0, EngineOptions.directVideo ? 1 : 0};
        addChoiceProperty(content, tr("Effects", "Эффекты"), new String[]{
                tr("Auto · Vulkan + CPU", "Авто · Vulkan + CPU"),
                tr("High precision · Vulkan FP16", "Высокая точность · Vulkan FP16"),
                tr("Compatibility · CPU", "Совместимость · CPU")}, current.mode, v -> next[0] = v);
        addRow(content, label(tr("Auto preserves 8-bit rounding. FP16 keeps fractional colors between supported effects. Other operations use the standard renderer.",
                "Авто сохраняет округление до 8 бит. FP16 хранит дробные значения цвета между совместимыми эффектами. Остальные операции выполнит обычный рендер."), 12, false), 5, -2);
        addChoiceProperty(content, tr("Video and Timeline audio", "Видео и звук Timeline"), new String[]{
                tr("Auto · Android + FFmpeg", "Авто · Android + FFmpeg"),
                tr("Android only", "Только Android"), "FFmpeg 7.1.6"}, current.decoder, v -> next[1] = v);
        addRow(content, label(tr("FFmpeg reads local clips including ProRes, DNxHD and FFV1. Auto prefers Android for video and FFmpeg for stereo Timeline audio.",
                "FFmpeg читает локальные файлы, включая ProRes, DNxHD и FFV1. В авторежиме для видео первым используется Android, для стереозвука Timeline — FFmpeg."), 12, false), 5, -2);
        setting(content, tr("Direct video · preview and export", "Прямое видео · просмотр и экспорт"),
                EngineOptions.directVideo, (v, checked) -> next[4] = checked ? 1 : 0);
        addRow(content, label(tr("Auto keeps plain SDR video on the GPU. Disable if your decoder shows incorrect colors or orientation.",
                "В авторежиме обычные SDR-клипы остаются на GPU. Отключи при ошибках цвета или поворота."), 12, false), 4, -2);
        setting(content, tr("GPU export for node effects · beta", "GPU-экспорт эффектов нод · бета"),
                current.surfaces, (view, checked) -> next[3] = checked ? 1 : 0);
        addRow(content, label(tr("Auto + optimized export only. One SDR video with matching timing and size can pass through Android surfaces. Color rounding may differ.",
                "Для авторежима и оптимизированного экспорта. Один SDR-ролик с тем же размером и таймингом можно передать через Android Surface. Округление цветов может отличаться."), 12, false), 4, -2);
        String[] cache = new String[EngineOptions.CACHE_MB.length];
        cache[0] = tr("Off", "Выкл.");
        for (int i = 1; i < cache.length; i++) cache[i] = EngineOptions.CACHE_MB[i] + tr(" MB", " МБ");
        addChoiceProperty(content, tr("Frame cache limit", "Лимит кэша кадров"), cache, current.cache, v -> next[2] = v);
        addRow(content, label(tr("The cache uses at most one sixth of the app heap. Changes restart the editor.",
                "Кэш занимает до одной шестой лимита памяти приложения. Настройки применятся с перезапуском редактора."), 12, false), 5, -2);
        addRow(content, button(tr("Apply", "Применить"), true, false, () -> {
            if (current.mode == next[0] && current.decoder == next[1] && current.cache == next[2] && current.surfaces == (next[3] != 0) && EngineOptions.directVideo == (next[4] != 0)) {
                dismissSettings();
                return;
            }
            if (ExportService.isRunning() || preparingMp4 != null || recorder.isRunning()
                    || finishingRecording || awaitingRecordingFile) {
                toast(tr("Finish recording or exporting first", "Сначала заверши запись или экспорт"));
                return;
            }
            flushLiveChanges();
            preferences.edit().putInt("pipeline", next[0]).putInt("decoder", next[1])
                    .putInt("framesMB", next[2]).putBoolean("directSurfaces", next[3] != 0).putBoolean("videoSurfaces",next[4]!=0).apply();
            EngineOptions.load(this);
            dismissSettings();
            recreate();
        }), 9, dp(44));
        addRow(content, label(tr("This session", "За текущий сеанс"), 14, true), 16, -2);
        TextView report = label("", 12, false);
        addRow(content, report, 5, -2);
        Runnable refresh = () -> report.setText(EngineProbe.counters());
        refresh.run();
        addRow(content, button(tr("Refresh counters", "Обновить счётчики"), false, false, refresh), 8, dp(42));
        addRow(content, button(tr("Clear frame cache", "Очистить кэш кадров"), false, false, () -> {
            EngineOptions.Frames.clearAll();
            refresh.run();
        }), 6, dp(42));
        TextView measurements = label(tr("Level → Invert → Blur · median of five frames, including transfers. Use the FP16 option above to test FP16.",
                "Level → Invert → Blur · медиана пяти кадров с учётом передачи данных. Для проверки FP16 выбери этот режим выше."), 12, false);
        addRow(content, measurements, 12, -2);
        addRow(content, button(tr("Compare CPU and Vulkan", "Сравнить CPU и Vulkan"), false, false, () -> {
            if (ExportService.isRunning() || preparingMp4 != null || recorder.isRunning()
                    || finishingRecording || awaitingRecordingFile) {
                toast(tr("Finish recording or exporting first", "Сначала заверши запись или экспорт"));
                return;
            }
            if (!EngineProbe.running.compareAndSet(false, true)) {
                toast(tr("Test in progress", "Идёт проверка"));
                return;
            }
            boolean exact = next[0] != EngineOptions.PRECISION;
            measurements.setText(tr("Comparing pixels and frame times…", "Сравниваю пиксели и время обработки кадров…"));
            new Thread(() -> {
                EngineProbe.Result result = null;
                try {
                    result = EngineProbe.compare(exact);
                } catch (RuntimeException | LinkageError | OutOfMemoryError unavailable) {
                    android.util.Log.w("TouchSensor", "Engine comparison unavailable", unavailable);
                } finally {
                    EngineProbe.running.set(false);
                }
                String message = result == null
                        ? tr("Vulkan is unavailable for this test. The CPU renderer is available.",
                             "Для этой проверки Vulkan недоступен. Можно использовать CPU.")
                        : result.summary();
                runOnUiThread(() -> {
                    if (!isDestroyed() && measurements.isAttachedToWindow()) {
                        measurements.setText(message);
                        refresh.run();
                    }
                });
            }, "TouchSensor-engine-test").start();
        }), 8, dp(44));
        settingsDialog = showDialog(content);
    }

    private void showCredits() {
        LinearLayout content = column();
        LinearLayout banner = column();
        banner.setBackground(new SignalBanner());
        banner.setPadding(dp(16), dp(15), dp(16), dp(15));
        TextView name = label("TouchSensor", 23, true);
        name.setTextColor(0xfff0fff9);
        addRow(banner, name, 0, -2);
        TextView version = label(tr("Version ", "Версия ") + getString(R.string.build_version), 12, false);
        version.setTextColor(0xff8de5c4);
        addRow(banner, version, 5, -2);
        addRow(content, banner, 0, -2);
        addCredit(content, tr("Creator", "Автор проекта"), "chlenbubeks", StudioIcon.Kind.BRAND);
        addCredit(content, tr("Development assistance", "Помощь в разработке"), "OpenAI Codex", StudioIcon.Kind.SPARK);
        addCredit(content, tr("Video decoding", "Декодирование видео"), "FFmpeg 7.1.6 · LGPL 2.1+", StudioIcon.Kind.PREVIEW);
        addRow(content, button(tr("FFmpeg license", "Лицензия FFmpeg"), false, false, () -> {
            try (java.io.BufferedReader input = new java.io.BufferedReader(new java.io.InputStreamReader(
                    getAssets().open("licenses/FFmpeg-LGPL-2.1.txt"), java.nio.charset.StandardCharsets.UTF_8))) {
                StringBuilder text = new StringBuilder("FFmpeg 7.1.6 · https://ffmpeg.org\n\n");
                String line;
                while ((line = input.readLine()) != null) text.append(line).append('\n');
                showImmersive(prompt().setTitle("LGPL 2.1").setMessage(text.toString())
                        .setNegativeButton(tr("Close", "Закрыть"), null).create());
            } catch (java.io.IOException error) { toast(error.getMessage()); }
        }), 6, dp(42));
        showImmersive(prompt().icon(StudioIcon.Kind.BRAND).setTitle(tr("Credits", "Об авторах"))
                .setView(content).create());
    }

    private void addCredit(LinearLayout parent, String role, String name, StudioIcon.Kind icon) {
        LinearLayout entry = column();
        entry.setBackground(shape(palette().surfaceContainer(), 0, 10));
        entry.setPadding(dp(14), dp(10), dp(14), dp(11));
        TextView subtitle = label(role, 12, false);
        subtitle.setTextColor(mutedColor());
        addRow(entry, subtitle, 0, -2);
        TextView person = label(name, 16, true);
        leading(person, icon, accentColor());
        addRow(entry, person, 4, -2);
        addRow(parent, entry, 7, -2);
    }

    private void changeLanguage(int choice) {
        if (AppLanguage.isRussian() == (choice == 1)) return;
        if (recorder.isRunning() || finishingRecording || awaitingRecordingFile) {
            toast(tr("Finish recording before changing the language", "Заверши запись перед сменой языка"));
            showPreferences();
            return;
        }
        flushLiveChanges();
        reopenLanguageSettings = true;
        AppLanguage.setRussian(this, choice == 1);
        ScreenSessionService.refreshLanguage();
        ExportService.refreshLanguage();
        recreate();
    }

    private void showPreviewSettings() {
        RenderTrace.event("settings.preview");
        dismissSettings();
        LinearLayout content = dialogContent(tr("Preview", "Предпросмотр"));
        addRow(content, label(tr("Output window", "Окно вывода"), 13, true), 12, -2);
        addChoiceProperty(content, tr("Render mode", "Режим рендера"),
                new String[]{tr("Auto", "Авто"), tr("Smooth", "Плавность"), tr("Detail", "Детали"),
                        tr("Frame by frame", "Покадрово")}, renderMode, choice -> {
                    if (renderMode == choice) return;
                    renderMode = choice;
                    preferences.edit().putInt("render_mode", choice).apply();
                    preview.setRenderMode(choice);
                });
        addPreviewChoice(content, tr("Output FPS limit", "Ограничитель FPS вывода"), PREVIEW_RATES, previewRate,
                tr("Unlimited", "Без ограничения"), " FPS", rate -> {
            if (rate != previewRate) {
                previewRate = rate;
                preferences.edit().putInt("output_fps_limit", rate).apply();
                preview.setFrameRate(rate);
            }
        });
        addPreviewChoice(content, tr("Output resolution", "Разрешение вывода"), OUTPUT_WIDTHS, previewWidth,
                tr("Auto", "Авто"), " px", width -> {
            if (width == previewWidth) return;
            previewWidth = width;
            preferences.edit().putInt("output_render_width", width).apply();
            preview.setRenderWidth(width);
        });
        addRow(content, label(tr("Node cards", "Карточки нод"), 13, true), 13, -2);
        setting(content, tr("Show node previews", "Превью на карточках нод"), showThumbnails, (button, checked) -> {
            showThumbnails = checked;
            preferences.edit().putBoolean("show_thumbnails", checked).apply();
            editor.setPreviewProvider(checked && !exportCardsSuspended ? nodePreviews : null);
            nodePreviews.setDocument(checked ? document : new GraphDocument());
        });
        addPreviewChoice(content, tr("Node preview FPS limit", "Ограничитель FPS карточек"), PREVIEW_RATES, cardRate,
                tr("Unlimited", "Без ограничения"), " FPS", rate -> {
            if (rate == cardRate) return;
            cardRate = rate;
            preferences.edit().putInt("card_fps_limit", rate).apply();
            nodePreviews.setFrameRate(rate);
        });
        addPreviewChoice(content, tr("Node preview maximum edge", "Максимальная сторона превью карточек"), CARD_WIDTHS, cardWidth,
                tr("Auto", "Авто"), " px", width -> {
            if (width == cardWidth) return;
            cardWidth = width;
            preferences.edit().putInt("card_render_width", width).apply();
            nodePreviews.setRenderWidth(width);
        });
        settingsDialog = showDialog(content);
    }

    private void addPreviewChoice(LinearLayout content, String title, int[] values, int current,
                                  String automatic, String units, Consumer<Integer> update) {
        String[] labels = new String[values.length];
        int selected = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] < 0) {
                int divisor = -values[i];
                int[] size = PreviewProfile.output(projectSettings.width, projectSettings.height, divisor);
                labels[i] = TimelinePreview.name(divisor) + " · " + size[0] + "×" + size[1];
            } else labels[i] = values[i] == 0 ? automatic : values[i] + units;
            if (values[i] == current) selected = i;
        }
        addChoiceProperty(content, title, labels, selected, position -> update.accept(values[position]));
    }

    Switch setting(LinearLayout parent, String title, boolean checked,
                           CompoundButton.OnCheckedChangeListener listener) {
        Switch control = new Switch(this);
        control.setText(title);
        control.setTextSize(14 * uiScale);
        control.setTextColor(textColor());
        control.setChecked(checked);
        control.setShowText(false);
        control.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        control.setSwitchPadding(dp(10));
        control.setSwitchMinWidth(dp(41));
        int[][] states = {{android.R.attr.state_checked}, {}};
        control.setThumbTintList(new ColorStateList(states, new int[]{accentColor(), mutedColor()}));
        control.setTrackTintList(new ColorStateList(states, new int[]{
                light ? 0xff9bdfc9 : 0xff367462, borderColor()}));
        control.setOnCheckedChangeListener(listener);
        control.setMinHeight(dp(47));
        control.setPadding(dp(11), dp(6), dp(11), dp(6));
        control.setBackground(ripple(palette().surfaceContainer(), 0, 12));
        addRow(parent, control, 5, -2);
        return control;
    }

    private LinearLayout popupContent() {
        LinearLayout content = column();
        content.setPadding(dp(8), dp(8), dp(8), dp(8));
        return content;
    }

    private void menuItem(LinearLayout parent, StudioIcon.Kind icon, String title, Runnable action) {
        TextView option = button(title, false, false, () -> {
            closePopup();
            action.run();
        });
        option.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        leading(option, icon, accentColor());
        option.setBackground(ripple(icon == StudioIcon.Kind.EXPORT ? palette().primaryContainer()
                : Color.TRANSPARENT, 0, 12));
        option.setMinHeight(dp(40));
        option.setPadding(dp(11), dp(6), dp(11), dp(6));
        addRow(parent, option, 1, -2);
    }

    private void showPopup(LinearLayout content, boolean fromBottom) {
        showPopup(content, fromBottom, 263);
    }

    private void showPopup(LinearLayout content, boolean fromBottom, int width) {
        closePopup();
        FrameLayout overlay = new FrameLayout(this);
        overlay.setElevation(dp(12));
        overlay.setOnClickListener(view -> closePopup());
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        content.setClickable(true);
        ScrollView scroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int limit = Math.max(dp(70), workspace.getHeight() - dp(73));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        scroll.setBackground(card());
        scroll.setClipToOutline(true);
        scroll.setElevation(dp(6));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        int gravity = fromBottom ? Gravity.BOTTOM | Gravity.RIGHT : Gravity.TOP | Gravity.LEFT;
        FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(dp(width), -2, gravity);
        size.setMargins(dp(12), fromBottom ? 0 : dp(61), dp(12), fromBottom ? dp(61) : 0);
        overlay.addView(scroll, size);
        workspace.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        menuOverlay = overlay;
        reveal(scroll, fromBottom ? 10 : -10, fromBottom ? 16 : -16);
    }

    private void closePopup() {
        if (menuOverlay != null) {
            dismissSurface(menuOverlay, -9, -12);
            menuOverlay = null;
        }
    }

    private void showNodeMenu() {
        RenderTrace.event("graph.nodeBrowser");
        dismissSettings();
        LinearLayout content = dialogContent(tr("Nodes", "Ноды"), this::dismissSettings);
        View header = content.getChildAt(0);
        GraphDocument.Category[] categories = GraphDocument.Category.values();
        List<GraphDocument.Type> allTypes = Arrays.asList(GraphDocument.Type.values());
        int[] selection = {0};
        Set<String> favorites=new HashSet<>(preferences.getStringSet("node_favorites",Collections.emptySet()));
        LinearLayout tabs = row();
        TextView[] categoryButtons = new TextView[categories.length];
        addRow(content, tabs, 5, dp(38));
        EditText search = input(tr("Search all nodes", "Поиск по всем нодам"), "", false);
        search.setHint(tr("Search all nodes", "Поиск по всем нодам"));
        leading(search, StudioIcon.Kind.SEARCH, mutedColor());
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        int searchPadding = content.getPaddingTop();
        int bottomPadding = content.getPaddingBottom();
        addRow(content, search, 5, dp(42));
        LinearLayout list = column();
        ScrollView results = dialogScroll(list);
        LinearLayout.LayoutParams resultsSize = new LinearLayout.LayoutParams(-1, 0, 1f);
        resultsSize.topMargin = dp(4);
        content.addView(results, resultsSize);
        FrameLayout searchPanel = new FrameLayout(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int height = MeasureSpec.getSize(heightSpec);
                boolean compact = height < dp(137);
                header.setVisibility(height >= dp(183) ? View.VISIBLE : View.GONE);
                tabs.setVisibility(compact ? View.GONE : View.VISIBLE);
                int paddingTop = compact ? 0 : searchPadding;
                int paddingBottom = compact ? 0 : bottomPadding;
                if (content.getPaddingTop() != paddingTop) {
                    content.setPadding(content.getPaddingLeft(), paddingTop, content.getPaddingRight(), paddingBottom);
                }
                search.getLayoutParams().height = compact ? dp(34 / uiScale) : dp(42);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        searchPanel.addView(content, new FrameLayout.LayoutParams(-1, -1));
        Consumer<String> filter = query -> {
            list.removeAllViews();
            String normalized = nodeSearchKey(query).replace("blocktrack", "blobtrack");
            boolean searching = !normalized.isEmpty();
            boolean pinned=selection[0]<0;
            GraphDocument.Category selected = categories[Math.max(0,selection[0])];
            List<GraphDocument.Type> types = !searching && selected == GraphDocument.Category.GEO
                    ? GEO_MENU_ORDER : allTypes;
            for (GraphDocument.Type type : types) {
                if (type == GraphDocument.Type.PLUGIN) continue;
                if(pinned&&!favorites.contains(type.name()))continue;
                if (!searching && !pinned && type.category() != selected) continue;
                if (!matchesNodeSearch(normalized, type.searchNames())) continue;
                String name = searching ? type.displayName() + " · " + type.category().name() : type.displayName();
                addNodeMenuRow(list, type.category(), name, NodeHelp.description(type), search, type.name(),favorites,pinned, () -> {
                    hideKeyboard(search);
                    dismissSettings();
                    addNode(type);
                });
            }
            if (searching || selected == GraphDocument.Category.TOP) {
                for (NodePlugin plugin : pluginStore.plugins()) {
                    if(pinned&&!favorites.contains("plugin/"+plugin.name()))continue;
                    if (!matchesNodeSearch(normalized, plugin.name(), plugin.displayName(), "plugin", "плагин")) continue;
                    addNodeMenuRow(list, GraphDocument.Category.TOP, plugin.displayName(), pluginHelp(plugin), search, "plugin/"+plugin.name(),favorites,pinned, () -> {
                        hideKeyboard(search);
                        dismissSettings();
                        addNode(GraphDocument.Type.PLUGIN, plugin);
                    });
                }
            }
            if (list.getChildCount() == 0) {
                emptyNodes(list,pinned&&!searching);
            }
            results.scrollTo(0, 0);
        };
        ImageButton stars=iconButton(StudioIcon.Kind.STAR,tr("Favorites","Избранное"),()->{});
        stars.setImageTintList(ColorStateList.valueOf(mutedColor()));
        stars.setOnClickListener(v->{
            selection[0]=-1;
            for(int i=0;i<categories.length;i++)styleCategory(categoryButtons[i],categories[i],false);
            stars.setSelected(true);
            stars.setImageTintList(ColorStateList.valueOf(accentColor()));
            stars.setBackground(ripple(palette().primaryContainer(),0,10));
            if(search.length()==0)filter.accept("");else search.setText("");
            reveal(results,0,5);
        });
        for (int index = 0; index < categories.length; index++) {
            int tab = index;
            GraphDocument.Category category = categories[index];
            TextView choice = button(category.name(), index == 0, false, () -> {
                int direction = Integer.compare(tab, selection[0]);
                selection[0] = tab;
                stars.setSelected(false);
                stars.setBackground(ripple(palette().surfaceContainer(),0,10));
                stars.setImageTintList(ColorStateList.valueOf(mutedColor()));
                for (int i = 0; i < categoryButtons.length; i++) {
                    styleCategory(categoryButtons[i], categories[i], i == tab);
                }
                if (search.length() == 0) filter.accept("");
                else search.setText("");
                if (direction != 0) reveal(results, direction * 18, 0);
            });
            choice.setPadding(0, 0, 0, 0);
            choice.setSingleLine(true);
            choice.setEllipsize(TextUtils.TruncateAt.END);
            styleCategory(choice, category, index == 0);
            if (category == GraphDocument.Category.GEO) {
                choice.setContentDescription(tr("GEO · 3D geometry nodes", "GEO · Ноды 3D-геометрии"));
            }
            categoryButtons[index] = choice;
            addWeighted(tabs, choice, -1, index == 0 ? 0 : 5);
        }
        LinearLayout.LayoutParams starSize=new LinearLayout.LayoutParams(dp(40),-1);
        starSize.leftMargin=dp(4);
        tabs.addView(stars,starSize);
        watchText(search, filter);
        search.setOnEditorActionListener((field, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            if (list.getChildCount() == 1 && list.getChildAt(0).getTag() instanceof View choice) {
                choice.performClick();
            } else {
                hideKeyboard(search);
            }
            return true;
        });
        filter.accept("");
        settingsDialog = showPanelDialog(searchPanel, true);
    }

    private void styleCategory(TextView tab, GraphDocument.Category category, boolean selected) {
        int tint = TouchSensorTheme.family(category, light);
        tab.setSelected(selected);
        tab.setBackground(ripple(selected ? tint : palette().surfaceContainer(), 0, 12));
        tab.setTextColor(selected ? (light ? Color.WHITE : palette().background()) : mutedColor());
    }

    private void emptyNodes(LinearLayout list,boolean favorites) {
        TextView note=label(favorites?tr("Tap a star beside a node to keep it here.",
                "Нажми звезду рядом с нодой, чтобы добавить её сюда."):tr("No results","Ничего не найдено"),13,false);
        note.setTextColor(mutedColor());
        note.setGravity(Gravity.CENTER);
        addRow(list,note,14,-2);
    }

    private void addNodeMenuRow(LinearLayout list, GraphDocument.Category category, String title,
                                String description, EditText search, String id,Set<String> favorites,
                                boolean pinned, Runnable add) {
        int tint = TouchSensorTheme.family(category, light);
        LinearLayout entry = column();
        entry.setBackground(shape(palette().surfaceContainer(), 0, 14));
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        int size = Math.max(dp(40), dp(42 / uiScale));
        TextView choice = button(title, false, false, add);
        leading(choice, StudioIcon.Kind.valueOf(category.name()), tint);
        choice.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        choice.setSingleLine(true);
        choice.setEllipsize(TextUtils.TruncateAt.END);
        choice.setBackground(ripple(Color.TRANSPARENT, 0, 14));
        item.addView(choice, new LinearLayout.LayoutParams(0, -1, 1));
        entry.setTag(choice);
        String about = String.format(AppLanguage.locale(), tr("About %s", "О ноде %s"), title);
        TextView help = label("?", 17, true);
        help.setGravity(Gravity.CENTER);
        help.setFocusable(true);
        help.setTextColor(tint);
        help.setBackground(ripple(Color.TRANSPARENT, 0, 22));
        help.setContentDescription(about);
        help.setOnClickListener(view -> {
            if (entry.getChildCount() > 1) {
                entry.removeViewAt(1);
                help.setText("?");
                help.setContentDescription(about);
                help.setSelected(false);
                return;
            }
            hideKeyboard(search);
            TextView text = label(description, 13, false);
            text.setTextColor(mutedColor());
            text.setLineSpacing(dp(3), 1);
            text.setPadding(dp(12), 0, dp(12), dp(13));
            help.setText("×");
            help.setContentDescription(tr("Hide description · ", "Скрыть описание · ") + title);
            help.setSelected(true);
            addRow(entry, text, 0, -2);
            reveal(text, 0, -6);
            entry.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View row, int l, int t, int r, int b,
                                                     int oldL, int oldT, int oldR, int oldB) {
                    row.removeOnLayoutChangeListener(this);
                    if (text.getParent() != null) row.requestRectangleOnScreen(
                            new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight()), !motionEnabled());
                }
            });
        });
        ImageButton star=iconButton(StudioIcon.Kind.STAR,title,()->{});
        Runnable update=()->{
            boolean on=favorites.contains(id);
            star.setSelected(on);
            star.setImageTintList(ColorStateList.valueOf(on?accentColor():mutedColor()));
            star.setAlpha(on?1:.72f);
            star.setBackground(ripple(on?palette().primaryContainer():0,0,10));
            StudioSurfaces.describe(star,(on?tr("Unpin ","Убрать из избранного · "):
                    tr("Favorite ","В избранное · "))+title);
        };
        update.run();
        star.setOnClickListener(v->{
            if(!favorites.add(id))favorites.remove(id);
            preferences.edit().putStringSet("node_favorites",new HashSet<>(favorites)).apply();
            update.run();
            if(pinned&&!favorites.contains(id)){
                list.removeView(entry);
                if(list.getChildCount()==0)emptyNodes(list,true);
            }
        });
        item.addView(star,new LinearLayout.LayoutParams(size,-1));
        item.addView(help, new LinearLayout.LayoutParams(size, -1));
        addRow(entry, item, 0, size);
        addRow(list, entry, 3, -2);
    }

    private void showNodeHelp(String title, String description, View search) {
        if (nodeHelpDialog != null) return;
        hideKeyboard(search);
        StudioDialog help = prompt().setTitle(title).setMessage(description)
                .setPositiveButton(tr("Close", "Закрыть"), null).create();
        Window window = help.getWindow();
        if (window != null) window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        showImmersive(help);
        nodeHelpDialog = help;
        help.setOnDismissListener(dialog -> {
            if (nodeHelpDialog == dialog) nodeHelpDialog = null;
            hideSystemBars();
        });
    }

    private static String pluginHelp(NodePlugin plugin) {
        return switch (plugin.id()) {
            case "touchsensor-color-flow" -> tr("Generates a moving color wave without an input.",
                    "Создаёт движущуюся цветовую волну без входного изображения.");
            case "touchsensor-image-gain" -> tr("Changes the brightness of an image and can invert its colors.",
                    "Меняет яркость изображения и может инвертировать его цвета.");
            case "touchsensor-texture-mixer" -> tr("Blends two input images using the selected blend mode.",
                    "Смешивает два изображения в выбранном режиме наложения.");
            default -> String.format(AppLanguage.locale(),
                    tr("Runs a custom GLSL shader. Image inputs: %1$d. Parameters: %2$d.",
                            "Выполняет пользовательский шейдер GLSL. Входов для изображений: %1$d. Параметров: %2$d."),
                    plugin.inputCount(), plugin.parameters().size());
        };
    }

    private static String nodeSearchKey(String source) {
        return source.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static boolean matchesNodeSearch(String query, String... names) {
        if (query.isEmpty()) return true;
        for (String name : names) {
            if (nodeSearchKey(name).contains(query)) return true;
        }
        return false;
    }

    private void addNode(GraphDocument.Type type) {
        addNode(type, null);
    }

    private void addNode(GraphDocument.Type type, NodePlugin plugin) {
        GraphDocument.Node node=insertNode(type,plugin);
        if (type.isMediaFile()) pickMedia(node);
    }

    private GraphDocument.Node insertNode(GraphDocument.Type type, NodePlugin plugin) {
        if(RenderTrace.recording())RenderTrace.event("graph.add "+type.name());
        flushLiveChanges();
        GraphDocument.Node anchor = type.isEffect() ? document.find(editor.getSelectedNodeId()) : null;
        float x = editor.centerWorldX() - GraphEditor.NODE_WIDTH / 2f;
        float y = editor.centerWorldY() - GraphEditor.NODE_HEIGHT / 2f;
        if (anchor != null) {
            x = anchor.x + GraphEditor.NODE_WIDTH + 46;
            y = anchor.y;
        }
        y = freeNodeY(x, y);
        GraphDocument.Node node = plugin == null ? document.add(type, x, y) : document.addPlugin(plugin, x, y);
        if (type == GraphDocument.Type.TOP_MONTAGE) {
            node.setMontage(Montage.single((int) projectSettings.durationFrames()));
            if (anchor != null) document.connect(anchor.id, node.id, 0);
        }
        if (type == GraphDocument.Type.MATH_ANIMATION) {
            node.setCurve(AnimationCurve.pulse((int) projectSettings.durationFrames()));
        }
        editor.selectNode(node.id);
        if ((!node.hasInput() || type == GraphDocument.Type.MATH_ANIMATION
                || type == GraphDocument.Type.MATH_SEQUENCER || type == GraphDocument.Type.TOP_PARTICLES)
                && type != GraphDocument.Type.SELECT && !document.resolvePreview().available()) {
            document.setPreview(node.id);
        }
        onGraphChanged();
        if (type == GraphDocument.Type.DEVICE_IN || type == GraphDocument.Type.AUDIO_IN) startLiveDevice(node);
        revealNewNode(node);
        if (type == GraphDocument.Type.TOP_MONTAGE) editNode(node);
        return node;
    }

    private float freeNodeY(float x, float y) {
        for (int attempts = 0; attempts <= document.nodes().size(); attempts++) {
            boolean occupied = false;
            for (GraphDocument.Node other : document.nodes()) {
                if (Math.abs(other.x - x) < GraphEditor.NODE_WIDTH + 36
                        && Math.abs(other.y - y) < GraphEditor.NODE_HEIGHT + 22) {
                    occupied = true;
                    break;
                }
            }
            if (!occupied) break;
            y += GraphEditor.NODE_HEIGHT + 30;
        }
        return y;
    }

    private void revealNewNode(GraphDocument.Node node) {
        int end = editor.getRight();
        int left = inspectors[0] == null ? 0 : Math.max(0, inspectorFrames[0].getRight() - editor.getLeft());
        int rightInspector = inspectors[1] == null ? 0 : Math.max(0, end - inspectorFrames[1].getLeft());
        int outputWidth = outputVisible ? ((FrameLayout.LayoutParams) outputPanel.getLayoutParams()).width + dp(12) : 0;
        int right = Math.max(rightInspector, outputWidth);
        int minimum = Math.min(dp(128), editor.getWidth() / 3);
        if (editor.getWidth() - left - right < minimum && inspectors[1] != null) {
            closeInspector(1);
            right = outputWidth;
        }
        if (editor.getWidth() - left - right < minimum && inspectors[0] != null) {
            closeInspector(0);
            left = 0;
        }
        if (editor.getWidth() - left - right < minimum && outputVisible && !recorder.isRunning()) {
            resizeOutput(Math.max(dp(200), editor.getWidth() / 2), outputPanel.getHeight());
            right = ((FrameLayout.LayoutParams) outputPanel.getLayoutParams()).width + dp(12);
        }
        editor.revealNode(node, left, dp(55), right, dp(BOTTOM_RESERVE));
    }

    @Override
    public void onSelectionChanged(String id) {
        if (!switchingProject) {
            projectStore.save(openProjectId, document, id);
        }
    }

    @Override public void onWireTapped(String source,String target,int port){
        GraphDocument.Node src=document.find(source),dest=document.find(target);
        if(src==null||dest==null)return;
        dismissSettings();
        LinearLayout body=dialogContent(src.name()+"  →  "+dest.name()+"  ·  "+(port+1),this::dismissSettings);
        WireViewer view=new WireViewer(this,nodePreviews,src);
        body.addView(view,new LinearLayout.LayoutParams(-1,0,1f));
        int count=src.type.signalChannelCount();
        LinearLayout channels=row();
        TextView[] tabs = new TextView[count == 0 ? 2 : count];
        for (int i=0; i<tabs.length; i++) {
            int axis=i;
            String label = count==0 ? (i==0?"RGBA":tr("Alpha","Альфа"))
                    : BindingChannelMenu.channelName(src.type, i);
            String shortLabel = label.startsWith("chan") ? "ch"+(i+1)
                    : label.equals("milliseconds") ? "ms" : label.equals("seconds") ? "s" : label;
            tabs[i]=button(shortLabel,i==0,false,()->{
                if (count==0) view.alpha=axis==1;
                else view.channel=axis;
                for (int k=0; k<tabs.length; k++) {
                    styleButton(tabs[k],k==axis,false);
                    tabs[k].setSelected(k==axis);
                }
                view.invalidate();
            });
            tabs[i].setSelected(i==0);
            tabs[i].setPadding(dp(2),0,dp(2),0);
            tabs[i].setSingleLine(true);
            if (count>0) {
                tabs[i].setContentDescription(BindingChannelMenu.channelDescription(src.type,i));
                tabs[i].setTextSize((count>=6?11:13)*uiScale);
            }
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,dp(42),1);
            if (i>0) cell.leftMargin=dp(2);
            channels.addView(tabs[i],cell);
        }
        addRow(body,channels,6,dp(42));
        if(!showThumbnails)nodePreviews.setDocument(document,source);
        nodePreviews.focusOutput(source);nodePreviews.setRenderWidth(count==0?720:180);
        nodePreviews.setFrameRate(30);
        Dialog d=showPanelDialog(body,true,false);settingsDialog=d;
        d.setOnDismissListener(ignored->{
            nodePreviews.focusOutput(null);nodePreviews.setRenderWidth(cardWidth);nodePreviews.setFrameRate(cardRate);
            if(!showThumbnails)nodePreviews.setDocument(new GraphDocument());
            if(settingsDialog==d)settingsDialog=null;
            hideSystemBars();
        });
    }

    @Override
    public void onNodeTapped(String id) {
        flushLiveChanges();
        GraphDocument.Node node = document.find(id);
        if (node != null) {
            editNode(node);
        }
    }

    @Override
    public void onGraphChanged() {
        handler.removeCallbacks(liveRefresh);
        liveRefreshPending = false;
        liveHistoryKey = null;
        recordGraph(null);
    }

    private void applyLiveChanges() {
        handler.removeCallbacks(liveRefresh);
        liveRefreshPending = false;
        String mergeKey = liveHistoryKey;
        liveHistoryKey = null;
        recordGraph(mergeKey);
    }

    private void recordGraph(String mergeKey) { recordGraph(mergeKey, null); }

    private void recordGraph(String mergeKey, ProjectSettings previousSettings) {
        if(RenderTrace.recording() && mergeKey==null) DebugTools.action("graph.commit nodes="+document.nodes().size());
        history.record(document.toJson(), mergeKey, previousSettings, projectSettings);
        updateHistoryButtons();
        projectStore.save(openProjectId, document, editor.getSelectedNodeId());
        reconcileLiveDevices();
        refreshGraph();
    }

    private void restoreHistory(boolean redo) {
        RenderTrace.event(redo?"graph.redo":"graph.undo");
        flushLiveChanges();
        history.finishEdit();
        ProjectSettings targetSettings = history.settingsForStep(redo, projectSettings);
        String revision = redo ? history.redo() : history.undo();
        if (revision == null) return;
        if (!targetSettings.equals(projectSettings)) {
            projectSettings = targetSettings;
            projectStore.saveSettings(openProjectId, projectSettings);
            applyProjectTimeline(false);
        }
        stopNetworkNodes();
        ScreenSessionService.cancelFrameGrab(this, null);
        String selected = editor.getSelectedNodeId();
        String[] opened = inspectorIds.clone();
        switchingProject = true;
        document = GraphDocument.fromJson(revision);
        editor.setDocument(document, false);
        editor.selectNode(selected);
        switchingProject = false;
        restoreInspectorIds(opened);
        updateHistoryButtons();
        projectStore.save(openProjectId, document, editor.getSelectedNodeId());
        reconcileLiveDevices();
        refreshGraph();
    }

    private void scheduleLiveChange(String key) {
        liveHistoryKey = key;
        if (!liveRefreshPending) {
            liveRefreshPending = true;
            handler.postDelayed(liveRefresh, LIVE_RENDER_DELAY_MS);
        }
    }

    private void flushLiveChanges() {
        if (liveRefreshPending) {
            applyLiveChanges();
        }
    }

    @Override
    public void onConnectionRejected(String reason) {
        toast(reason);
    }

    private void refreshGraph() {
        GraphDocument.Node screenOutput = document.find(ScreenSessionService.overlayOutputId());
        if (screenOutput != null && screenOutput.type == GraphDocument.Type.SCREEN_OUT) {
            ScreenSessionService.updateOverlayOpacity(screenOutput.id, screenOutput.value(0));
        }
        editor.refresh();
        Set<String> screenGrabs = new HashSet<>();
        for (GraphDocument.Node node : document.nodes()) {
            if (node.type == GraphDocument.Type.TOP_SCREEN_GRAB) screenGrabs.add(node.id);
        }
        ScreenStillFrames.retain(screenGrabs);
        refreshScreenStillSources();
        if (showThumbnails) nodePreviews.setDocument(document);
        preview.setRenderPlan(document.resolvePreview());
        GraphDocument.AudioRoute audio = document.resolveAudioRoute();
        preview.setAudioOutput(audio == null ? null : Uri.parse(audio.uri),
                audio == null ? 1f : audio.gain, audio != null && audio.muted,
                audio == null ? 1f : audio.speed);
        for (int panel = 0; panel < inspectorInputs.length; panel++) refreshInspectorInputs(panel);
        String[] names = new String[document.nodes().size()];
        for (int index = 0; index < names.length; index++) {
            names[index] = document.nodes().get(index).name();
        }
        if (!Arrays.equals(names, knownOutputNames)) {
            knownOutputNames = names;
            outputName.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_dropdown_item_1line, names) {
                @Override
                public View getView(int position, View convertView, ViewGroup parent) {
                    TextView item = (TextView) super.getView(position, convertView, parent);
                    item.setTextColor(textColor());
                    return item;
                }
            });
        }
        if (!outputName.hasFocus()) {
            syncOutputName();
        }
    }

    private void editNode(GraphDocument.Node node) {
        for (int index = 0; index < inspectorIds.length; index++) {
            if (node.id.equals(inspectorIds[index])) return;
        }
        int slot = inspectorIds[0] == null ? 0 : inspectorIds[1] == null ? 1 : nextInspector;
        showInspector(node, slot);
        nextInspector = 1 - slot;
    }

    private void closeInspector(int slot) {
        flushLiveChanges();
        if (inspectorFrames[slot] != null) dismissSurface(inspectorFrames[slot], slot == 0 ? -20 : 20, 0);
        inspectorFrames[slot]=null;
        inspectors[slot] = null;
        curvePreviews[slot] = null;
        stepPads[slot] = null;
        padViews[slot] = null;
        inspectorInputs[slot] = null;
        inspectorIds[slot] = null;
        inspectorMediaNames[slot] = null;
        inspectorScreenStatuses[slot] = null;
        inspectorGrabStatuses[slot] = null;
        inspectorNetworkStatuses[slot] = null;
        inspectorNetworkControls[slot] = null;
        editor.setInspectedNodes(inspectorIds[0], inspectorIds[1]);
    }

    private void restoreInspectorIds(String[] ids) {
        if (ids == null) return;
        for (int index = 0; index < inspectorIds.length; index++) {
            closeInspector(index);
            if (index < ids.length) {
                GraphDocument.Node node = document.find(ids[index]);
                if (node != null) showInspector(node, index);
            }
        }
    }

    private void showInspector(GraphDocument.Node node, int panel) {
        if(RenderTrace.recording() && node!=null) RenderTrace.event("graph.inspect "+node.type.name()+" inspector="+panel);
        closeInspector(panel);
        String title = node.plugin() == null ? node.type.displayName() : node.plugin().displayName();
        boolean geometry = node.type.category() == GraphDocument.Category.GEO;
        LinearLayout content = dialogContent(title, () -> closeInspector(panel), node.type.category());
        Runnable deleteNode = () -> {
            if (isNetworkNode(node.type)) stopNetworkNode(node.id);
            if (node.type == GraphDocument.Type.TOP_SCREEN_GRAB) ScreenSessionService.cancelFrameGrab(this, node.id);
            closeInspector(panel);
            if(RenderTrace.recording()) RenderTrace.event("graph.remove "+node.type.name());
            document.remove(node.id);
            editor.selectNode(null);
            onGraphChanged();
        };
        LinearLayout chrome=column();
        LinearLayout header=(LinearLayout)content.getChildAt(0);
        content.removeView(header);
        header.setPadding(dp(6),dp(3),dp(5),dp(3));
        TextView nodeHeading=(TextView)header.getChildAt(0);
        nodeHeading.setTextSize(14*uiScale);
        nodeHeading.setPadding(dp(7),0,dp(2),0);
        nodeHeading.setMaxLines(1);
        nodeHeading.setTextColor(TouchSensorTheme.family(node.type.category(),light));
        nodeHeading.setCompoundDrawablesRelative(null,null,null,null);
        ImageButton trash=iconButton(StudioIcon.Kind.TRASH,tr("Delete","Удалить"),deleteNode);
        trash.setImageTintList(ColorStateList.valueOf(palette().onErrorContainer()));
        trash.setBackground(ripple(palette().errorContainer(),0,10));
        header.addView(trash,0,new LinearLayout.LayoutParams(dp(39),dp(38)));
        header.setBackgroundColor(palette().surface());
        chrome.addView(header,-1,-2);
        View rule=new View(this);
        rule.setBackgroundColor(borderColor());
        chrome.addView(rule,-1,Math.max(1,dp(.65f)));
        content.setPadding(dp(10),0,dp(10),dp(10));

        if(node.type==GraphDocument.Type.MATH_PYTHON){
            String mode=node.take!=null?"Bake  ·  "+node.take.frames:Python.allowed(node.text)?"Live":tr("Locked","Выключено");
            addRow(content,button("Python   /   "+mode+"    ›",true,false,()->openScripts(node)),6,dp(43));
            Python.Trace trace=Python.trace(node.id);
            synchronized(trace){
                String note=node.take!=null?tr("Open Live to change saved signals","Открой Live для изменения сигнала"):
                        String.format(java.util.Locale.ROOT,"chan1 … chan6   ·   %.2f ms",trace.ms);
                if(node.take==null&&!trace.message.isEmpty())note+="\n"+trace.message;
                TextView status=label(note,12,false);
                status.setMaxLines(5);status.setTextColor(mutedColor());
                addRow(content,status,4,-2);
            }
        }
        if(node.type==GraphDocument.Type.MATH_TABLE||node.type==GraphDocument.Type.TOP_TABLE){
            GraphDocument.Node input=document.find(node.inputId);
            boolean linked=node.type==GraphDocument.Type.TOP_TABLE&&input!=null&&input.type==GraphDocument.Type.MATH_TABLE;
            DataTable table=DataTable.of(linked?input.text:node.text);
            String summary=(linked?input.name():node.text.isEmpty()?tr("Example","Пример"):tr("Embedded","В проекте"))+" · "+table.rows.length+" × "+table.headers.length;
            addRow(content,label(summary,12,false),5,-2);
            if(!linked)addRow(content,button(tr("Open CSV / JSON","Открыть CSV / JSON"),true,false,()->{
                pendingMediaId=node.id;
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK_TABLE);
            }),6,dp(43));
            String name=linked&&node.value(0)<0?tr("Follow input","Следовать за входом"):table.headers[table.column(node.value(0))];
            addRow(content,button(name,false,false,()->{
                showImmersive(prompt().setTitle(tr("Column","Столбец")).setItems(table.headers,(dlg,index)->{
                    updateParameter(node,0,index);flushLiveChanges();showInspector(node,panel);
                }).setNegativeButton(tr("Cancel","Отмена"),null).create());
            }),6,dp(42));
            addRow(content,label(NodeHelp.description(node.type),12,false),5,-2);
        }
        if(node.type==GraphDocument.Type.GEO_GLB){
            if(node.uri!=null)addRow(content,label(node.label==null?"GLB":node.label,13,false),6,-2);
            addRow(content,button(tr("Open GLB model","Открыть модель GLB"),true,false,
                    () -> pickMedia(node)),6,dp(44));
            if(node.uri!=null)addRow(content,button(tr("Select object by name","Выбрать объект по имени"),false,false,()->openGlb(node,Uri.parse(node.uri),false)),6,dp(42));
            addRow(content,label(NodeHelp.description(node.type),12,false),7,-2);
        }
        if(node.type==GraphDocument.Type.MATH_GYRO){
            syncGyro();
            boolean live=node.value(0)>=.5f;
            addRow(content,label(live&&!PhoneMotion.INSTANCE.available()?tr("Orientation sensor unavailable. Use fixed values.","Датчик недоступен. Используй фиксированные углы."):NodeHelp.description(node.type),12,false),6,-2);
            addRow(content,button(tr("Zero all gyro nodes","Обнулить все гироскопы"),true,false,()->{
                toast(PhoneMotion.INSTANCE.zero()?tr("Zero set","Ноль установлен"):tr("Enable a motion sensor first","Сначала включи датчик"));
            }),6,dp(41));
            addRow(content,button(tr("Freeze angles for export","Зафиксировать углы для экспорта"),false,false,()->{
                if(node.binding(0)!=null||node.binding(3)!=null||node.binding(4)!=null||node.binding(5)!=null){
                    toast(tr("Unlink Live sensor and Fixed angles first","Сначала убери привязки с датчика и фиксированных углов"));
                    return;
                }
                if(!PhoneMotion.INSTANCE.freeze(node)){
                    toast(tr("Enable Live sensor and wait for a reading","Включи датчик и дождись первого отсчёта"));
                    return;
                }
                onGraphChanged();showInspector(node,panel);
            }),6,dp(41));
            addRow(content,button(tr("Bind to 3D camera","Привязать к камере 3D"),false,false,()->{
                java.util.ArrayList<GraphDocument.Node> targets=new java.util.ArrayList<>();
                for(GraphDocument.Node target:document.nodes())if(target.type==GraphDocument.Type.GEO_RENDER
                        &&target.binding(1)==null&&target.binding(2)==null&&document.canBindFrom(target.id,node.id))targets.add(target);
                if(targets.isEmpty()){toast(tr("Add a Render 3D with unbound camera X/Y","Добавь Render 3D со свободными X и Y камеры"));return;}
                String[] options=new String[targets.size()];for(int i=0;i<options.length;i++)options[i]=targets.get(i).name();
                showImmersive(prompt().setTitle(tr("Camera X/Y","Камера X/Y")).setItems(options,(dlg,i)->{
                    GraphDocument.Node target=targets.get(i);
                    for(int slot=1;slot<=2;slot++){
                        document.bindParameter(target.id,slot,node.id,slot==1?"roll":"pitch");
                        target.setBindingGain(slot,slot==1?.08f:-.08f);target.setBindingOffset(slot,target.value(slot));
                    }
                    onGraphChanged();toast(target.name());
                }).setNegativeButton(tr("Cancel","Отмена"),null).create());
            }),6,dp(41));
        }
        if(node.type==GraphDocument.Type.MATH_PAD)new GraphPad(node,panel,content);
        if (node.type == GraphDocument.Type.MATH_SEQUENCER) {
            stepPads[panel] = new StepPads(node, content);
        }
        if (node.type == GraphDocument.Type.TOP_PARTICLES) {
            addRow(content, button(tr("Particle presets…", "Шаблоны частиц…"), true, false, () -> {
                String[] presets = {tr("Vortex", "Вихрь"), tr("Fireworks", "Фейерверк"),
                        tr("Snow", "Снег"), tr("Fountain", "Фонтан")};
                showImmersive(prompt().setTitle(tr("Presets keep your bindings", "Привязки сохранятся"))
                        .setItems(presets, (dialog, choice) -> {
                            flushLiveChanges();
                            ParticleField.applyPreset(node, choice);
                            onGraphChanged();
                            showInspector(node, panel);
                        }).setNegativeButton(tr("Cancel", "Отмена"), null).create());
            }), 7, dp(42));
        }

        if (node.type == GraphDocument.Type.TOP_MONTAGE) {
            TextView edit = button(tr("Edit montage", "Править монтаж"), true, false, () -> openMontage(node));
            leading(edit, StudioIcon.Kind.MONTAGE, palette().onPrimary());
            addRow(content, edit, 6, dp(44));
            Montage cut = node.montage();
            TextView info = label(String.format(AppLanguage.locale(), tr("%d clips · %d frames · %.2f s", "Фрагментов %d · %d кадр. · %.2f с"),
                    cut.size(), cut.frames, cut.frames / (double) projectSettings.frameRate), 12, false);
            info.setTextColor(mutedColor());
            addRow(content, info, 7, -2);
        }
        if (node.type == GraphDocument.Type.MATH_ANIMATION) {
            KeyframeGraph graph = new KeyframeGraph(this, node, palette(), dp(10) / 10f, null);
            curvePreviews[panel] = graph;
            graph.update((int) preview.currentTimelineFrame(), (int) projectSettings.durationFrames());
            graph.setBackground(shape(inputColor(), 0, 14));
            graph.setContentDescription(tr("Open keyframe editor", "Открыть редактор ключей"));
            graph.setOnClickListener(v -> openKeyframes(node));
            addRow(content, graph, 7, dp(99));
            addRow(content, button(tr("◆  Edit keyframes", "◆  Править ключи"), true, false,
                    () -> openKeyframes(node)), 6, dp(41));
        }

        EditText name = input(tr("Node name", "Имя ноды"), node.name(), false);
        name.setHint(tr("Node name","Имя ноды"));
        addRow(content,name,6,dp(38));
        watchText(name, value -> {
            if (value.trim().isEmpty()) {
                name.setError(null);
                return;
            }
            String error = document.renameError(node.id, value);
            name.setError(error);
            if (error == null && !node.name().equals(value.trim()) && document.renameNode(node.id, value)) {
                for (ScrollView inspector : inspectors) syncBindingFields(inspector);
                scheduleLiveChange(node.id + ":name");
            }
        });
        if (node.type == GraphDocument.Type.AUDIO_OUT) {
            addRow(content, button(tr("Use for audio output", "На аудиовыход"), node.id.equals(document.audioOutputId()), false, () -> {
                document.setAudioOutput(node.id);
                onGraphChanged();
                showInspector(node, panel);
            }), 7, dp(40));
            TextView guide = label(tr("Connect Audio File In directly or through Audio Analyze.", "Подключите Audio File напрямую или через Audio Analyze."), 12, false);
            guide.setTextColor(mutedColor());
            addRow(content, guide, 8, -2);
        } else {
            addRow(content, button(tr("Show in output", "На вывод"), false, false, () -> {
                document.setPreview(node.id);
                onGraphChanged();
                showOutput(true, !outputVisible);
            }), 7, dp(40));
        }
        if (node.type == GraphDocument.Type.TOP_MOVIE_FILE_OUT) {
            addRow(content, button(tr("Export MP4…", "Экспорт MP4…"), true, false,
                    () -> beginExport(node.id)), 6, dp(42));
        }
        if (node.type == GraphDocument.Type.TOP_SCREEN_GRAB) addFrameGrabActions(content, node, panel);
        if (isNetworkNode(node.type)) addNetworkActions(content, node, panel);
        if (node.type == GraphDocument.Type.SCREEN_OUT) {
            float percent = Math.max(0f, Math.min(1f, node.value(0))) * 100f;
            addNumericProperty(content, tr("Overlay opacity, %", "Непрозрачность слоя, %"), Math.round(percent), 0, 100, 1,
                    value -> updateParameter(node, 0, Math.max(0f, Math.min(100f, value)) / 100f), null, 0);
        }
        if (node.type == GraphDocument.Type.SCREEN_IN || node.type == GraphDocument.Type.SCREEN_OUT) {
            addScreenActions(content, node, panel);
        }
        if (node.type == GraphDocument.Type.SELECT || node.type == GraphDocument.Type.FEEDBACK) {
            addSelectSource(content, node);
        }
        if (node.type == GraphDocument.Type.TEXT || node.type == GraphDocument.Type.GLSL
                || node.type == GraphDocument.Type.TOP_GLSL_MULTI
                || node.type == GraphDocument.Type.PLUGIN) {
            addNodeText(content, node);
        }
        if (node.type == GraphDocument.Type.DEVICE_IN || node.type == GraphDocument.Type.AUDIO_IN) {
            addRow(content, button(node.type == GraphDocument.Type.DEVICE_IN ? tr("Enable camera", "Включить камеру") : tr("Enable microphone", "Включить микрофон"),
                    false, false, () -> startLiveDevice(node)), 7, dp(40));
            addRow(content, button(node.type == GraphDocument.Type.DEVICE_IN ? tr("Disable camera", "Выключить камеру") : tr("Disable microphone", "Выключить микрофон"),
                    false, false, () -> {
                        if (node.type == GraphDocument.Type.DEVICE_IN) {
                            cameraNodeId = null;
                            liveInputs.disableCamera();
                        } else {
                            microphoneNodeId = null;
                            liveInputs.disableMicrophone();
                        }
                    }), 5, dp(38));
        }
        String ports = inputGuide(node.type);
        if (node.type == GraphDocument.Type.COMPOSITE) {
            ports = tr("Over places input 1 on top of input 2. The fixed layer sets the size.", "Over накладывает вход 1 поверх входа 2. Фиксированный слой задаёт размер.");
            if (node.value(12) >= .5f) {
                addRow(content, button(tr("Use TouchDesigner blending", "Перейти на смешивание TouchDesigner"), false, false, () -> {
                    node.setValue(4, 0f);
                    node.setValue(12, 0f);
                    onGraphChanged();
                    showInspector(node, panel);
                }), 7, dp(42));
            }
        }
        if (ports != null) {
            TextView guide = label(ports, 12, false);
            guide.setTextColor(mutedColor());
            addRow(content, guide, 8, -2);
        }
        if (geometry || node.type == GraphDocument.Type.GEO_RENDER || isNetworkNode(node.type)
                || node.type == GraphDocument.Type.MATH_SEQUENCER || node.type == GraphDocument.Type.TOP_PARTICLES
                || node.type == GraphDocument.Type.TOP_GLSL_MULTI
                || node.type == GraphDocument.Type.TOP_MOVIE_FILE_OUT || node.type == GraphDocument.Type.TOP_SCREEN_GRAB) {
            addRow(content, button(tr("Node help", "Справка о ноде"), false, false,
                    () -> showNodeHelp(title, NodeHelp.description(node.type), name)), 7, dp(36));
        } else {
            boolean screenNode = node.type == GraphDocument.Type.SCREEN_IN || node.type == GraphDocument.Type.SCREEN_OUT || node.type==GraphDocument.Type.MATH_GYRO;
            addRow(content, button(screenNode ? tr("Android help ↗", "Справка Android ↗") : tr("Derivative help ↗", "Справка Derivative ↗"), false, false, () -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(NodeReference.url(node.type))));
                } catch (android.content.ActivityNotFoundException unavailable) {
                    toast(tr("No app can open this link", "Не найдено приложение для открытия ссылки"));
                }
            }), 7, dp(36));
        }
        if (node.type == GraphDocument.Type.TRANSFORM) {
            float[] defaults = {node.scale, node.rotation, node.offsetX, node.offsetY,
                    node.scaleX, node.scaleY, node.pivotX, node.pivotY};
            for (int index = 0; index < defaults.length; index++) {
                int slot = index;
                addNumericProperty(content, transformParameterLabel(index), defaults[index],
                        TRANSFORM_MIN[index], TRANSFORM_MAX[index], TRANSFORM_STEP[index],
                        value -> updateParameter(node, slot, value), node, slot);
            }
            addChoiceProperty(content, tr("Filtering", "Фильтрация"), new String[]{tr("Nearest", "Ближайший пиксель"), tr("Linear", "Линейная")},
                    node.sampling >= .5f ? 1 : 0, choice -> {
                if (node.sampling != choice) updateParameter(node, 8, choice);
            });
            addDiscreteBinding(content, tr("Filtering", "Фильтрация"), node, 8);
            addTransformChoice(content, node, tr("Transform order", "Порядок преобразований"), node.transformOrder, 9,
                    new String[]{tr("Scale → Rotate → Translate", "Масштаб → Поворот → Смещение"), tr("Scale → Translate → Rotate", "Масштаб → Смещение → Поворот"),
                            tr("Rotate → Scale → Translate", "Поворот → Масштаб → Смещение"), tr("Rotate → Translate → Scale", "Поворот → Смещение → Масштаб"),
                            tr("Translate → Scale → Rotate", "Смещение → Масштаб → Поворот"), tr("Translate → Rotate → Scale", "Смещение → Поворот → Масштаб")});
            String[] units = {tr("Fraction of image", "Доля изображения"), tr("Pixels", "Пиксели")};
            addTransformChoice(content, node, tr("Translation units", "Единицы смещения"), node.translateUnit, 10, units);
            addTransformChoice(content, node, tr("Pivot units", "Единицы опорной точки"), node.pivotUnit, 11, units);
            addNumericProperty(content, tr("Grow / shrink, px", "Увеличение / уменьшение, px"), node.growPixels, -256, 256, 1,
                    value -> updateParameter(node, 12, value), node, 12);
            addTransformChoice(content, node, tr("Outside edges", "За краями"), node.transformExtend, 13,
                    new String[]{tr("Zero", "Прозрачность"), tr("Hold", "Крайний пиксель"), tr("Repeat", "Повтор"), tr("Mirror", "Отражение")});
            String[] colors = {tr("Background R", "Фон R"), tr("Background G", "Фон G"), tr("Background B", "Фон B"), tr("Background A", "Фон A")};
            float[] background = {node.backgroundR, node.backgroundG, node.backgroundB, node.backgroundA};
            for (int index = 0; index < colors.length; index++) {
                int slot = 14 + index;
                addNumericProperty(content, colors[index], background[index], 0, 1, .01f,
                        value -> updateParameter(node, slot, value), node, slot);
            }
        } else if (node.type==GraphDocument.Type.MATH_PYTHON) {
            int index=0;
            if(node.take==null)for(Python.Param p:Python.params(node.text)){
                int slot=index++;
                addNumericProperty(content,p.key(),node.value(slot),p.min(),p.max(),Math.max(.0001f,(p.max()-p.min())/400),
                        value->updateParameter(node,slot,value),node,slot);
            }
        } else if (node.type != GraphDocument.Type.SCREEN_OUT && !node.parameters().isEmpty()) {
            List<GraphDocument.Parameter> parameters = node.parameters();
            LinearLayout section = content;
            for (int index = 0; index < parameters.size(); index++) {
                if (node.type == GraphDocument.Type.MATH_SEQUENCER && index >= Rhythm.FIRST_STEP) break;
                int slot = node.type == GraphDocument.Type.BLOB_TRACK && index < BLOB_SETTINGS_ORDER.length
                        ? BLOB_SETTINGS_ORDER[index] : index;
                if (node.type == GraphDocument.Type.COMPOSITE && slot == 12) continue;
                if (node.type == GraphDocument.Type.TOP_PARTICLES) {
                    String heading = switch (index) {
                        case 0 -> tr("Emitter and time", "Источник и время");
                        case 6 -> tr("Position and motion", "Позиция и движение");
                        case 17 -> tr("Shape and trail", "Форма и след");
                        case 24 -> tr("Color over life", "Цвет за время жизни");
                        case 30 -> tr("Input response", "Реакция на вход");
                        default -> null;
                    };
                    if (heading != null) section = addParameterSection(content, heading, index == 0);
                }
                addMetaProperty(section, parameters.get(slot), node.value(slot),
                        value -> updateParameter(node, slot, value),
                        node.supportsBinding(slot) ? node : null, slot);
            }
        }

        if (node.type.isMediaFile()) {
            TextView file = label(node.label, 13, false);
            file.setTextColor(mutedColor());
            file.setSingleLine(true);
            file.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            file.setVisibility(node.label == null ? View.GONE : View.VISIBLE);
            inspectorMediaNames[panel] = file;
            addRow(content, file, 8, -2);
            String browse = node.type == GraphDocument.Type.VIDEO ? tr("Choose video file", "Выбрать видеофайл")
                    : node.type == GraphDocument.Type.IMAGE ? tr("Choose PNG or JPG", "Выбрать PNG или JPG") : tr("Choose audio or video", "Выбрать аудио или видео");
            TextView choose = button(browse, false, false, () -> pickMedia(node));
            addRow(content, choose, 8, dp(40));
        }

        LinearLayout inputs = column();
        for (int port = 0; port < node.inputCount(); port++) {
            int slot = port;
            TextView disconnect = button("", false, false, () -> {
                if(RenderTrace.recording()) RenderTrace.event("graph.disconnect "+node.type.name()+" port="+slot);
                if (document.disconnect(node.id, slot)) onGraphChanged();
            });
            disconnect.setMaxLines(2);
            disconnect.setEllipsize(TextUtils.TruncateAt.END);
            addRow(inputs, disconnect, 6, dp(42));
        }
        addRow(content, inputs, 0, -2);

        TextView commonToggle = button(tr("Common settings  ›", "Общие настройки  ›"), false, false, () -> { });
        LinearLayout common = column();
        common.setVisibility(View.GONE);
        commonToggle.setOnClickListener(view -> {
            boolean show = common.getVisibility() != View.VISIBLE;
            common.setVisibility(show ? View.VISIBLE : View.GONE);
            commonToggle.setText(show ? tr("Common settings  ▾", "Общие настройки  ▾") : tr("Common settings  ›", "Общие настройки  ›"));
        });
        addRow(content, commonToggle, 11, dp(41));
        int commonCount = geometry ? 1 : GraphDocument.COMMON.size();
        for (int index = 0; index < commonCount; index++) {
            int slot = index;
            addMetaProperty(common, GraphDocument.COMMON.get(index), node.common(index), value -> {
                node.setCommon(slot, value);
                scheduleLiveChange(node.id + ":common:" + slot);
            }, null, -1);
        }
        addRow(content, common, 0, -2);

        addRow(content, button(tr("Duplicate node", "Дублировать ноду"), false, false, () -> {
            flushLiveChanges();
            if(RenderTrace.recording()) RenderTrace.event("graph.duplicate "+node.type.name());
            GraphDocument.Node copy = document.duplicate(node.id, node.x,
                    freeNodeY(node.x, node.y + GraphEditor.NODE_HEIGHT + 30));
            if (copy == null) return;
            editor.selectNode(copy.id);
            onGraphChanged();
            revealNewNode(copy);
            showInspector(copy, panel);
            toast(tr("Created ", "Создана копия ") + copy.name());
        }), 7, dp(42));
        addRow(content, button(tr("Reset parameters", "Сбросить параметры"), false, false, () -> {
            if (isNetworkNode(node.type)) stopNetworkNode(node.id);
            node.resetParameters();
            if (node.type == GraphDocument.Type.MATH_ANIMATION) {
                node.setCurve(AnimationCurve.pulse((int) projectSettings.durationFrames()));
            }
            onGraphChanged();
            showInspector(node, panel);
        }), 7, dp(42));
        ScrollView scroll=dialogScroll(content);
        chrome.setBackground(card());
        chrome.setElevation(dp(5));
        chrome.setClipToOutline(true);
        chrome.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout.LayoutParams area = new FrameLayout.LayoutParams(inspectorPanelWidth(), -1,
                Gravity.TOP | (panel == 0 ? Gravity.LEFT : Gravity.RIGHT));
        area.setMargins(dp(8),dp(55),dp(8),dp(55));
        workspace.addView(chrome,area);
        reveal(chrome,panel == 0 ? -15 : 15,0);
        inspectorFrames[panel]=chrome;
        inspectors[panel] = scroll;
        inspectorIds[panel] = node.id;
        inspectorInputs[panel] = inputs;
        refreshInspectorInputs(panel);
        if (isNetworkNode(node.type)) updateNetworkStatuses();
        if (node.type == GraphDocument.Type.TOP_SCREEN_GRAB) updateScreenStatuses();
        editor.setInspectedNodes(inspectorIds[0], inspectorIds[1]);
    }

    private int inspectorPanelWidth() {
        float d=getResources().getDisplayMetrics().density;
        int px=workspace.getWidth()-workspace.getPaddingLeft()-workspace.getPaddingRight();
        int width=px>0?Math.round(px/d):getResources().getConfiguration().screenWidthDp;
        return Math.round(d*StudioLayout.inspector(width,uiScale));
    }

    private void refreshInspectorInputs(int panel) {
        LinearLayout inputs = inspectorInputs[panel];
        if (inputs == null) return;
        GraphDocument.Node node = document.find(inspectorIds[panel]);
        if (node == null) return;
        for (int port = 0; port < inputs.getChildCount(); port++) {
            TextView disconnect = (TextView) inputs.getChildAt(port);
            GraphDocument.Node upstream = document.find(node.input(port));
            disconnect.setVisibility(upstream == null ? View.GONE : View.VISIBLE);
            if (upstream == null) continue;
            String inputName = node.type == GraphDocument.Type.PLUGIN || node.type == GraphDocument.Type.GEO_RENDER
                    || node.type == GraphDocument.Type.TOP_GLSL_MULTI
                    ? node.inputLabel(port)
                    : Integer.toString(node.type == GraphDocument.Type.COMPOSITE ? port + 1 : port);
            String label = tr("Disconnect input ", "Отключить вход ") + inputName + " · " + upstream.name();
            if (!label.contentEquals(disconnect.getText())) disconnect.setText(label);
        }
    }

    private static String inputGuide(GraphDocument.Type type) {
        switch (type) {
            case MATH_BEAT: return tr("Send beats to Step Sequencer. Bind phase, pulse, count, bar or accent with ƒ.",
                    "Подключи выход к секвенсору. Через ƒ доступны beats, phase, pulse, count, bar и accent.");
            case MATH_SEQUENCER: return tr("Connect Beat to override local BPM. Bind value, index, phase, gate, raw or cycle.",
                    "Подключи Beat для внешнего темпа. Для привязок есть value, index, phase, gate, raw и cycle.");
            case TOP_PARTICLES: return tr("Optional MATH or AUDIO input controls size and brightness. Set time scale to 0 to drive phase via ƒ.",
                    "Вход MATH или AUDIO влияет на размер и яркость. Для управления фазой через ƒ задай скорость времени 0.");
            case MATH_ANIMATION: return tr("Bind chan1 to a parameter via ƒ. Connect MATH or AUDIO to control the curve position instead of the timeline.",
                    "Привяжи chan1 к параметру через ƒ. Подключи MATH или AUDIO, чтобы управлять позицией по входу вместо таймлайна.");
            case CHANNEL_SHUFFLE: return tr("0 · Primary texture   1 · Secondary texture",
                    "0 · Основная текстура   1 · Дополнительная текстура");
            case MATH_LOGIC: case MATH_COMPARE: return tr("0 · A   1 · B", "0 · A   1 · B");
            case MATH_MIX: return tr("0 · A   1 · B   2 · Mix amount", "0 · A   1 · B   2 · Доля смешивания");
            case MATH_TIMELINE: return tr("Channels: seconds, frame (starts at 0), phase, milliseconds",
                    "Каналы: seconds, frame (с нуля), phase, milliseconds");
            case DISPLACE: return tr("0 · Image   1 · Displacement map", "0 · Изображение   1 · Карта смещения");
            case LOOKUP: return tr("0 · Image   1 · Color lookup table", "0 · Изображение   1 · Таблица цветов");
            case LUMA_BLUR: return tr("0 · Image   1 · Blur map", "0 · Изображение   1 · Карта размытия");
            case MATTE: return tr("0 · Foreground   1 · Background   2 · Mask. With two inputs, input 1 acts as the mask.", "0 · Передний план   1 · Фон   2 · Маска. С двумя входами второй используется как маска.");
            case TIME_MACHINE: return tr("0 · Image or Texture 3D   1 · Delay map", "0 · Изображение или Texture 3D   1 · Карта задержки");
            case FEEDBACK: return tr("0 · New frame   1 · Initial frame", "0 · Новый кадр   1 · Начальный кадр");
            case SWITCH: return tr("Indices 0–3 select the matching input", "Входы 0–3 соответствуют индексу");
            case TEXTURE_3D: return tr("Input frames stack along the Z axis. Choose a slice plane and position.", "Входные кадры складываются по оси Z. Выбери плоскость и положение среза.");
            case TOP_GLSL_MULTI: return tr("Inputs 0–7 use samplers uTexture0–uTexture7.",
                    "Входам 0–7 соответствуют семплеры uTexture0–uTexture7.");
            case TOP_MOVIE_FILE_OUT: return tr("Connect a TOP image. Export uses the project resolution, FPS, and timeline.",
                    "Подключи изображение TOP. Экспорт использует разрешение, FPS и таймлайн проекта.");
            case AUDIO_BAND: case GEO_FIELD: return NodeHelp.description(type);
            case GEO_TRANSFORM: return tr("Connect a GEO mesh to transform it in 3D.",
                    "Подключи меш GEO, чтобы изменить его в 3D.");
            case GEO_MERGE: return tr("Connect up to four GEO meshes to combine them. Unconnected inputs are ignored.",
                    "Подключи до четырёх мешей GEO, чтобы объединить их. Свободные входы пропускаются.");
            case GEO_SWITCH: return tr("Connect up to four GEO meshes. The index selects one input from 0 to 3.",
                    "Подключи до четырёх мешей GEO. Индекс выбирает один вход от 0 до 3.");
            case GEO_RENDER: return tr("Connect a GEO mesh on the left. The right output is a TOP image that you can connect to effects or export as video.",
                    "Подключи меш GEO слева. Справа выходит изображение TOP, к которому можно применить эффекты или экспортировать его в видео.");
            case AUDIO_COUNT: return tr("0 · Signal   1 · Reset   2 · Count step", "0 · Сигнал   1 · Сброс   2 · Шаг счёта");
            case LFO: case AUDIO_LFO: return tr("0 · Frequency offset in octaves   1 · Phase reset", "0 · Смещение частоты в октавах   1 · Сброс фазы");
            case VIDEO: return tr("Timeline follows the project. Sequential uses Speed and Cue. Specify Index shows the selected position.", "Timeline следует за проектом. Sequential использует скорость и Cue. Specify Index показывает выбранную позицию.");
            default: return null;
        }
    }

    private void addTransformChoice(LinearLayout content, GraphDocument.Node node, String label,
                                    float value, int index, String[] choices) {
        int initial = Math.max(0, Math.min(choices.length - 1, Math.round(value)));
        int[] current = {initial};
        addChoiceProperty(content, label, choices, initial, choice -> {
            if (current[0] == choice) return;
            current[0] = choice;
            updateParameter(node, index, choice);
        });
        addDiscreteBinding(content, label, node, index);
    }

    private LinearLayout addParameterSection(LinearLayout content, String heading, boolean open) {
        LinearLayout body = column();
        TextView header = button(heading + (open ? "  ▾" : "  ›"), false, false, () -> { });
        body.setVisibility(open ? View.VISIBLE : View.GONE);
        header.setOnClickListener(v -> {
            boolean expand = body.getVisibility() != View.VISIBLE;
            body.setVisibility(expand ? View.VISIBLE : View.GONE);
            if (expand) reveal(body, 0, -7);
            String title = heading + (expand ? "  ▾" : "  ›");
            header.setText(title);
        });
        addRow(content, header, 8, dp(41));
        addRow(content, body, 0, -2);
        return body;
    }

    private void addMetaProperty(LinearLayout content, GraphDocument.Parameter parameter, float value,
                                 Consumer<Float> update, GraphDocument.Node node, int index) {
        String title = parameter.label();
        String[] choices = parameter.choices();
        if (choices.length == 0) {
            addNumericProperty(content, title, value, parameter.min, parameter.max,
                    parameter.step, update, node, index);
            return;
        }
        if (parameter.isToggle()) {
            setting(content, title, value >= .5f, (button, checked) -> update.accept(checked ? 1f : 0f));
        } else {
            int initial = Math.max(0, Math.min(choices.length - 1, Math.round(value)));
            int[] current = {initial};
            addChoiceProperty(content, title, choices, initial, choice -> {
                if (choice != current[0]) {
                    current[0] = choice;
                    update.accept(choice.floatValue());
                }
            });
        }
        if (node != null && node.type != GraphDocument.Type.DEVICE_IN && node.type != GraphDocument.Type.AUDIO_OUT) {
            addDiscreteBinding(content, title, node, index);
        }
    }

    private void addDiscreteBinding(LinearLayout content, String title, GraphDocument.Node node, int index) {
        LinearLayout expanded = column();
        expanded.setVisibility(View.GONE);
        TextView binding = button(tr("ƒ  Binding", "ƒ  Привязка"), node.binding(index) != null, false, () -> { });
        binding.setContentDescription(tr("Binding · ", "Привязка · ") + title);
        binding.setOnClickListener(view -> {
            boolean open = expanded.getVisibility() != View.VISIBLE;
            if (open && expanded.getChildCount() == 0) addBindingEditor(expanded, node, index);
            expanded.setVisibility(open ? View.VISIBLE : View.GONE);
            if (open) reveal(expanded, 0, -7);
            binding.setText(open ? tr("Collapse binding", "Свернуть привязку") : tr("ƒ  Binding", "ƒ  Привязка"));
            styleButton(binding, node.binding(index) != null, false);
        });
        addRow(content, binding, 4, dp(34));
        addRow(content, expanded, 3, -2);
    }

    private void addNumericProperty(LinearLayout content, String title, float value, float min, float max,
                                    float step, Consumer<Float> update, GraphDocument.Node node, int index) {
        TextView caption = label(title, 12, false);
        caption.setTextColor(mutedColor());
        addRow(content, caption, 6, -2);
        LinearLayout controls = row();
        controls.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        boolean separateSlider = inspectorPanelWidth() < dp(229);
        SeekBar slider = new SeekBar(this);
        slider.setContentDescription(title + tr(" · slider", " · ползунок"));
        int steps = Math.max(1, Math.min(2000, Math.round((max - min) / step)));
        slider.setMax(steps);
        slider.setProgress(Math.max(0, Math.min(steps, Math.round((value - min) / (max - min) * steps))));
        StudioSurfaces.scrub(slider,accentColor(),borderColor(),palette().surface());
        slider.setPadding(dp(7),0,dp(12),0);
        EditText field = input(title, number(value), true);
        field.setGravity(Gravity.CENTER);
        field.setTypeface(Typeface.MONOSPACE);
        field.setPadding(dp(4),0,dp(4),0);
        if (separateSlider) addRow(content, slider, 2, dp(42));
        else controls.addView(slider, new LinearLayout.LayoutParams(0, dp(38), 1));
        LinearLayout.LayoutParams fieldSize = separateSlider ? new LinearLayout.LayoutParams(0, dp(38), 1)
                : new LinearLayout.LayoutParams(dp(74), dp(38));
        controls.addView(field, fieldSize);
        LinearLayout expanded = column();
        expanded.setVisibility(View.GONE);
        TextView expand = button(node == null ? "↗" : "ƒ", node != null && node.binding(index) != null,
                false, () -> { });
        expand.setContentDescription((node == null ? tr("Expand value · ", "Развернуть значение · ") : tr("Value and binding · ", "Значение и привязка · ")) + title);
        expand.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams expandSize = new LinearLayout.LayoutParams(dp(37), dp(38));
        expandSize.leftMargin = dp(5);
        controls.addView(expand, expandSize);
        expand.setOnClickListener(view -> {
            if (expanded.getVisibility() != View.VISIBLE) {
                if (node != null && expanded.getChildCount() == 0) addBindingEditor(expanded, node, index);
                controls.removeView(field);
                expanded.addView(field, 0, new LinearLayout.LayoutParams(-1, dp(47)));
                field.setTextSize(19 * uiScale);
                expanded.setVisibility(View.VISIBLE);
                reveal(expanded, 0, -7);
                expand.setText("↙");
            } else {
                expanded.removeView(field);
                controls.addView(field, controls.indexOfChild(expand), fieldSize);
                field.setTextSize(14 * uiScale);
                expanded.setVisibility(View.GONE);
                expand.setText(node == null ? "↗" : "ƒ");
                styleButton(expand, node != null && node.binding(index) != null, false);
                expand.setPadding(0, 0, 0, 0);
            }
        });
        int decimalPlaces = Math.max(0, new BigDecimal(Float.toString(step)).stripTrailingZeros().scale());
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
                if (!fromUser) return;
                double raw = min + (max - min) * (position / (double) steps);
                String text = BigDecimal.valueOf(raw).setScale(decimalPlaces, RoundingMode.HALF_UP)
                        .stripTrailingZeros().toPlainString();
                if (!text.contentEquals(field.getText())) field.setText(text);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        watchText(field, text -> {
            try {
                float entered = Float.parseFloat(normalizedNumber(text));
                if (Float.isFinite(entered)) {
                    slider.setProgress(Math.max(0, Math.min(steps, Math.round((entered - min) / (max - min) * steps))));
                    update.accept(entered);
                }
            } catch (NumberFormatException intermediate) {
                // An incomplete number leaves the last rendered value in place.
            }
        });
        addRow(content, controls, 0, -2);
        addRow(content, expanded, 4, -2);
        if (node != null && ((node.type == GraphDocument.Type.MATH_BEAT && index == 0)
                || (node.type == GraphDocument.Type.MATH_SEQUENCER && index == 2))) {
            Rhythm.Taps taps = new Rhythm.Taps();
            TextView tap = button(tr("Tap tempo", "Настучать темп"), true, false, () -> { });
            tap.setOnClickListener(v -> {
                if (node.binding(index) != null || (node.type == GraphDocument.Type.MATH_SEQUENCER
                        && node.input(0) != null)) {
                    toast(tr("The tempo is controlled by a binding or input", "Темп задан привязкой или входом"));
                    return;
                }
                float bpm = taps.tap(android.os.SystemClock.elapsedRealtime());
                if (bpm <= 0) {
                    tap.setText(tr("Tap again…", "Нажми ещё раз…"));
                    return;
                }
                field.setText(number(bpm));
                tap.setText(String.format(AppLanguage.locale(), tr("Tap · %.1f BPM", "Темп · %.1f BPM"), bpm));
            });
            addRow(content, tap, 5, dp(43));
        }
    }

    /** A pad toggles its level. Holding it opens the usual precise number and binding editor. */
    private final GestureSurface[] padViews = new GestureSurface[2];
    private final class GraphPad implements GestureSurface.Host {
        final GraphDocument.Node pad;
        final int panel;
        final String[] choices={tr("Live · set value","Пульт · задать значение"),tr("Record gesture","Запись движения"),tr("Punch one bar","Перезапись такта")};
        int mode,start,stop;
        PadTake take;
        float lastX,lastY;
        boolean blocked;
        GraphPad(GraphDocument.Node pad,int panel,LinearLayout content){
            this.pad=pad;this.panel=panel;
            mode=padRecordModes.getOrDefault(pad.id,0);
            GestureSurface surface=new GestureSurface(MainActivity.this,this,mode!=0);
            padViews[panel]=surface;
            addRow(content,surface,7,dp(176));
            addRow(content,button(choices[mode],mode!=0,false,()->showImmersive(prompt().setTitle(tr("Touch behavior","При касании"))
                .setItems(choices,(d,i)->{padRecordModes.put(pad.id,i);showInspector(pad,panel);})
                .setNegativeButton(tr("Cancel","Отмена"),null).create())),6,dp(42));
            addRow(content,label(mode==0?tr("Each axis can control many nodes. Edit ranges on each binding.",
                    "Каждую ось можно связать с несколькими нодами. Диапазоны настраиваются отдельно."):
                tr("Hold and drag to record. Release to finish. A bar is four beats, starting at frame 1.",
                    "Удерживай и веди палец для записи. Отпусти для завершения. Такт — четыре доли, начало с кадра 1."),12,false),6,-2);
            for(int i=0;i<2;i++){
                int axis=i;
                addRow(content,button((axis==0?"X":"Y")+tr("  →  Bind parameter","  →  Привязать параметр"),false,false,()->target(axis)),5,dp(40));
                GraphDocument.Node animation=document.boundAnimation(pad,i);
                if(animation!=null)addRow(content,button("◆  "+(i==0?"X":"Y")+" · "+animation.name(),false,false,()->openKeyframes(animation)),4,dp(38));
            }
        }
        int frame(){return (int)preview.currentTimelineFrame();}
        @Override public boolean playing(){return preview.isTimelinePlaying();}
        @Override public float read(int axis){
            GraphDocument.Node anim=document.boundAnimation(pad,axis);
            return anim==null ? pad.value(axis) : anim.curve().sample(frame(),
                    Math.round(anim.value(0)), Math.round(anim.value(1)));
        }
        @Override public void down(float x,float y){
            blocked = !document.canRecordPad(pad);
            if (blocked) {
                toast(tr("Use a separate unscaled animation for each axis or disconnect the expressions.",
                         "Для каждой оси нужна отдельная анимация без усиления. Можно отвязать выражения."));
                return;
            }
            flushLiveChanges();preview.setTimelinePlaying(false);
            start=frame();stop=(int)projectSettings.durationFrames();
            if(mode==2){
                int[] bounds=PadTake.measure(start,0,pad.value(2),projectSettings.frameRate,0,stop);
                start=bounds[0];stop=bounds[1];preview.seekToFrame(start);
            }
            take=new PadTake(start,stop);
            lastX=lastY=Float.NaN;
            if(mode!=0)preview.setTimelinePlaying(true);
            move(start,x,y);
        }
        private void move(int at,float x,float y){
            take.sample(at,x,y);
            if(x!=lastX||y!=lastY){
                pad.padOverride=new float[]{x,y};lastX=x;lastY=y;
                if(showThumbnails)nodePreviews.setDocument(document);
                preview.setRenderPlan(document.resolvePreview());
            }
        }
        @Override public boolean hold(float x,float y){
            if(blocked)return false;
            int f=frame();
            if(mode!=0&&(f<start||f>=stop||f<take.last()))return false;
            move(f,x,y);return true;
        }
        @Override public void up(float x,float y,boolean cancel){
            if(blocked||take==null)return;
            pad.padOverride=null;
            if(document.find(pad.id)!=pad)return;
            preview.setTimelinePlaying(false);
            if(cancel){refreshGraph();return;}
            if(mode!=0&&frame()>=take.last()&&frame()<stop)take.sample(frame(),x,y);
            else take.sample(take.last(),x,y);
            for(int axis=0;axis<2;axis++){
                float v=axis==0?x:y;
                GraphDocument.Node anim=document.boundAnimation(pad,axis);
                if(anim==null&&mode!=0)anim=document.animateParameter(pad,axis,0,pad.x-320,pad.y+axis*190);
                if(anim==null)pad.setValue(axis,v);
                else if(mode==0)anim.setCurve(anim.curve().put(new AnimationCurve.Key(start,v,AnimationCurve.Shape.SMOOTH)));
                else anim.setCurve(take.splice(anim.curve(),axis,(int)projectSettings.durationFrames(),mode==2));
            }
            preview.seekToFrame(take.last());
            onGraphChanged();updateTimeline();showInspector(pad,panel);
        }
        void target(int axis){
            java.util.ArrayList<GraphDocument.Node> targets=new java.util.ArrayList<>();
            for(GraphDocument.Node n:document.nodes())if(document.canBindFrom(n.id,pad.id)&&n.supportsBinding(0))targets.add(n);
            if(targets.isEmpty()){toast(tr("Add a node with a parameter first","Добавь ноду с параметром"));return;}
            String[] names=new String[targets.size()];
            for(int i=0;i<names.length;i++)names[i]=targets.get(i).name();
            showImmersive(prompt().setTitle(tr("Target node","Целевая нода")).setItems(names,(dlg,i)->parameters(axis,targets.get(i)))
                .setNegativeButton(tr("Cancel","Отмена"),null).create());
        }
        void parameters(int axis,GraphDocument.Node dest){
            boolean transform=dest.type==GraphDocument.Type.TRANSFORM;
            String[] names=new String[transform?8:dest.parameters().size()];
            for(int i=0;i<names.length;i++)names[i]=(transform?transformParameterLabel(i):dest.parameters().get(i).label())+(dest.binding(i)==null?"":"  · ƒ");
            showImmersive(prompt().setTitle(dest.name()).setItems(names,(dlg,i)->{
                float low=transform?TRANSFORM_MIN[i]:dest.parameters().get(i).min;
                float high=transform?TRANSFORM_MAX[i]:dest.parameters().get(i).max;
                LinearLayout form=column();
                String left=axis==0?tr("Left","Слева"):tr("Bottom","Внизу"),right=axis==0?tr("Right","Справа"):tr("Top","Вверху");
                EditText from=input(left,Float.toString(low),true),to=input(right,Float.toString(high),true);
                addField(form,left,from);addField(form,right,to);
                showImmersive(prompt().setTitle(names[i]).setView(form)
                    .setPositiveButton(dest.binding(i)==null?tr("Bind","Связать"):tr("Replace binding","Заменить связь"),(confirm,button)->{
                        try{
                            float lo=Float.parseFloat(from.getText().toString().replace(',','.')),hi=Float.parseFloat(to.getText().toString().replace(',','.'));
                            if(!Float.isFinite(hi-lo)||!document.bindParameter(dest.id,i,pad.id,axis==0?"x":"y"))throw new IllegalArgumentException();
                            dest.setBindingGain(i,hi-lo);dest.setBindingOffset(i,lo);onGraphChanged();
                            for(int slot=0;slot<2;slot++)if(dest.id.equals(inspectorIds[slot]))showInspector(dest,slot);
                            toast(dest.name()+" · "+names[i]);
                        }catch(IllegalArgumentException e){toast(tr("Check range and connections","Проверь диапазон и связи"));}
                    }).setNegativeButton(tr("Cancel","Отмена"),null).create());
            }).setNegativeButton(tr("Cancel","Отмена"),null).create());
        }
    }
    private final Map<String,Integer> padRecordModes=new HashMap<>();

    private final class StepPads {
        private final GraphDocument.Node node;
        private final TextView[] pads = new TextView[Rhythm.STEPS];
        private final float[] previous = new float[Rhythm.STEPS];
        private final LinearLayout details = column();
        private int editing = -1;
        private int playing = -1;

        StepPads(GraphDocument.Node source, LinearLayout content) {
            node = source;
            TextView hint = label(tr("Tap to toggle. Hold a step to edit its level or binding.",
                    "Касание включает шаг. Удерживай для правки значения или привязки."), 12, false);
            hint.setTextColor(mutedColor());
            addRow(content, hint, 5, -2);
            for (int start = 0; start < pads.length; start += 4) {
                LinearLayout line = row();
                for (int column = 0; column < 4; column++) {
                    int i = start + column;
                    previous[i] = 1;
                    TextView pad = button("", false, false, () -> toggle(i));
                    pad.setPadding(0, dp(3), 0, dp(2));
                    pad.setCompoundDrawablePadding(dp(4));
                    pad.setSingleLine(true);
                    pad.setOnLongClickListener(v -> {
                        edit(i);
                        return true;
                    });
                    pads[i] = pad;
                    addWeighted(line, pad, dp(43), column == 0 ? 0 : 5);
                    paint(i);
                }
                addRow(content, line, 5, -2);
            }
            addRow(content, details, 0, -2);
            addRow(content, button(tr("Pattern presets…", "Шаблоны шагов…"), false, false,
                    this::presets), 6, dp(39));
            syncPlayback();
        }

        private void paint(int i) {
            int slot = Rhythm.FIRST_STEP + i;
            float level = node.value(slot);
            boolean bound = node.binding(slot) != null;
            boolean on = bound || level != 0;
            TextView pad = pads[i];
            TouchSensorTheme.Palette colors = palette();
            int fill = i == playing ? colors.primary() : on ? colors.primaryContainer() : colors.surfaceContainer();
            int ink = i == playing ? colors.onPrimary() : on ? colors.onPrimaryContainer() : mutedColor();
            pad.setTextColor(ink);
            boolean inPattern = node.binding(0) != null || i < Math.max(1, Math.round(node.value(0)));
            pad.setAlpha(inPattern ? 1f : .4f);
            pad.setText(String.format(AppLanguage.locale(), bound ? "%d ƒ" : "%02d", i + 1));
            pad.setBackground(ripple(fill, i == editing ? colors.primary() : 0, 12));
            float intensity = bound ? 1f : Math.min(1, Math.abs(level));
            GradientDrawable bar = shape(on ? ink : borderColor(), 0, 2);
            bar.setBounds(0, 0, dp(4 + 19 * intensity), dp(3));
            pad.setCompoundDrawables(null, null, null, bar);
            pad.setContentDescription(node.parameters().get(slot).label() + " · "
                    + (bound ? node.binding(slot) : number(level)));
        }

        void syncPlayback() {
            NodePreviews.Frame frame = showThumbnails && !exportCardsSuspended
                    ? nodePreviews.getPreview(node.id) : null;
            int step = frame == null ? -1 : frame.activeStep;
            if (playing == step) return;
            int old = playing;
            playing = step;
            if (old >= 0) paint(old);
            if (playing >= 0) paint(playing);
        }

        void refreshLength() {
            for (int i = 0; i < pads.length; i++) paint(i);
        }

        private void toggle(int i) {
            int slot = Rhythm.FIRST_STEP + i;
            if (node.binding(slot) != null) {
                edit(i);
                return;
            }
            flushLiveChanges();
            if (node.value(slot) != 0) {
                previous[i] = node.value(slot);
                node.setValue(slot, 0);
            } else node.setValue(slot, previous[i]);
            if (editing == i) closeDetail();
            paint(i);
            onGraphChanged();
        }

        private void closeDetail() {
            int old = editing;
            editing = -1;
            hideKeyboard(details);
            details.removeAllViews();
            if (old >= 0) paint(old);
        }

        private void edit(int i) {
            flushLiveChanges();
            closeDetail();
            editing = i;
            paint(i);
            int slot = Rhythm.FIRST_STEP + i;
            addMetaProperty(details, node.parameters().get(slot), node.value(slot), v -> {
                updateParameter(node, slot, v);
                if (v != 0) previous[i] = v;
                paint(i);
            }, node, slot);
            addRow(details, button(tr("Collapse", "Свернуть"), false, false, this::closeDetail), 4, dp(35));
            details.post(() -> details.requestRectangleOnScreen(new Rect(0, 0, details.getWidth(), details.getHeight())));
        }

        private void presets() {
            String[] names = {tr("Accents", "Акценты"), tr("Every fourth step", "Каждый четвёртый шаг"),
                    tr("Rising ramp", "Нарастание"), tr("Clear unbound steps", "Очистить свободные шаги")};
            showImmersive(prompt().setTitle(tr("Pattern · unbound steps", "Шаблон для шагов без привязок"))
                    .setItems(names, (dialog, which) -> {
                        flushLiveChanges();
                        closeDetail();
                        for (int i = 0; i < pads.length; i++) {
                            int slot = Rhythm.FIRST_STEP + i;
                            if (node.binding(slot) != null) continue;
                            float value = Rhythm.preset(which, i);
                            previous[i] = value == 0 ? 1 : value;
                            node.setValue(slot, value);
                            paint(i);
                        }
                        onGraphChanged();
                    }).setNegativeButton(tr("Cancel", "Отмена"), null).create());
        }
    }

    private void openMontage(GraphDocument.Node node) {
        if (montageEditor != null || node == null) return;
        if (recorder.isRunning() || finishingRecording || awaitingRecordingFile) {
            toast(tr("Stop recording before editing clips", "Заверши запись перед монтажом"));
            return;
        }
        dismissSettings();
        hideKeyboard(workspace);
        boolean resume = preview.isTimelinePlaying();
        preview.setTimelinePlaying(false);
        preview.setActive(false);
        nodePreviews.onHostStop();
        String project = openProjectId;
        MontageEditor sheet = new MontageEditor(this, document, node.id, projectSettings,
                (int) preview.currentTimelineFrame(), this::commitMontage, this::dismissSettings);
        montageEditor = sheet;
        Dialog dialog = new Dialog(this, dialogTheme()) {
            @Override public void cancel() { if (isShowing()) sheet.cancel(); }
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        arrangeDialog(dialog, sheet.panel, true, true, false);
        settingsDialog = dialog;
        showImmersive(dialog);
        dialog.setOnDismissListener(ignored -> {
            sheet.release();
            if (settingsDialog == dialog) settingsDialog = null;
            if (montageEditor == sheet) {
                montageEditor = null;
                if (!isFinishing() && !isDestroyed() && home == null && project.equals(openProjectId)) {
                    if (editorResumed) nodePreviews.onHostStart();
                    preview.setActive(outputVisible && !turboOutputSuspended);
                    preview.setTimelinePlaying(resume);
                    nodePreviews.updateTimelinePosition();
                    updateTimeline();
                }
            }
            hideSystemBars();
        });
        sheet.onStart();
    }

    private void commitMontage(MontageEditor sheet) {
        if (sheet != montageEditor) return;
        GraphDocument.Node node = document.find(sheet.draft.node.id);
        if (node == null) return;
        try {
            ProjectSettings previous = projectSettings;
            sheet.draft.applyTo(document);
            if (sheet.matchDuration.isChecked() && projectSettings.durationFrames() != sheet.draft.edit().frames) {
                projectSettings = new ProjectSettings(projectSettings.width, projectSettings.height,
                        projectSettings.frameRate, ProjectSettings.DurationUnit.FRAMES,
                        Integer.toString(sheet.draft.edit().frames)).withDurationUnit(projectSettings.durationUnit);
                projectStore.saveSettings(openProjectId, projectSettings);
                applyProjectTimeline(false);
            }
            if (!document.resolvePreview().available()) document.setPreview(node.id);
            recordGraph(null, previous);
            preview.seekToFrame(Math.min(projectSettings.durationFrames() - 1, sheet.draft.cursor));
            for (int slot = 0; slot < inspectors.length; slot++) {
                if (node.id.equals(inspectorIds[slot])) showInspector(node, slot);
            }
            dismissSettings();
        } catch (IllegalArgumentException error) {
            toast(error.getMessage());
        }
    }

    private void openKeyframes(GraphDocument.Node node) {
        dismissSettings();
        hideKeyboard(workspace);
        preview.setTimelinePlaying(false);
        nodePreviews.updateTimelinePosition();
        KeyframeSheet sheet = new KeyframeSheet(node);
        keyframeSheet = sheet;
        nodePreviews.focusOutput(sheet.outputId);
        settingsDialog = showPanelDialog(sheet.panel, true, true);
        settingsDialog.setOnDismissListener(dialog -> {
            if (keyframeSheet == sheet) {
                keyframeSheet = null;
                nodePreviews.focusOutput(null);
            }
            if (settingsDialog == dialog) settingsDialog = null;
            hideSystemBars();
        });
        updateTimeline();
    }

    /** The frame numbers shown in this sheet follow the main timeline (first frame is 1). */
    private final class KeyframeSheet implements KeyframeGraph.Listener {
        final GraphDocument.Node node;
        final LinearLayout panel = column();
        final KeyframeGraph graph;
        final String outputId;
        final View output;
        private GraphDocument draftDocument;
        final TextView play, add, remove, timing, position, value, status, count;
        final int duration = (int) projectSettings.durationFrames();
        int cursor;

        KeyframeSheet(GraphDocument.Node node) {
            this.node = node;
            panel.setPadding(dp(13), dp(9), dp(13), dp(11));
            LinearLayout header = row();
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = label(node.name(), 17, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            addWeighted(header, title, -2, 0);
            status = label("", 13, true);
            status.setGravity(Gravity.END);
            status.setTextColor(accentColor());
            status.setSingleLine(true);
            status.setEllipsize(TextUtils.TruncateAt.END);
            addWeighted(header, status, -2, 5);
            ImageButton close = iconButton(StudioIcon.Kind.CLOSE, tr("Close keyframe editor", "Закрыть редактор ключей"),
                    MainActivity.this::dismissSettings);
            LinearLayout.LayoutParams closeSize = new LinearLayout.LayoutParams(dp(42), dp(38));
            closeSize.leftMargin = dp(10);
            header.addView(close, closeSize);
            addRow(panel, header, 0, -2);

            LinearLayout body = row();
            LinearLayout.LayoutParams main = new LinearLayout.LayoutParams(-1, 0, 1);
            main.topMargin = dp(7);
            panel.addView(body, main);
            LinearLayout left = column();
            body.addView(left, new LinearLayout.LayoutParams(0, -1, 1));
            graph = new KeyframeGraph(MainActivity.this, node, palette(), dp(10) / 10f, this);
            graph.setBackground(shape(inputColor(), 0, 16));
            graph.setClipToOutline(true);
            left.addView(graph, new LinearLayout.LayoutParams(-1, 0, 1));

            LinearLayout transport = row();
            play = icon("▶", tr("Play", "Воспроизвести"), this::toggle);
            transport.addView(play, new LinearLayout.LayoutParams(dp(41), -1));
            TextView previous = icon("‹", tr("Previous key", "Предыдущий ключ"), () -> jump(-1));
            TextView next = icon("›", tr("Next key", "Следующий ключ"), () -> jump(1));
            addWeighted(transport, previous, -1, 6);
            add = button("", true, false, this::insert);
            add.setPadding(dp(3), 0, dp(3), 0);
            add.setMaxLines(2);
            LinearLayout.LayoutParams insertSize = new LinearLayout.LayoutParams(0, -1, 2.2f);
            insertSize.leftMargin = dp(6);
            transport.addView(add, insertSize);
            addWeighted(transport, next, -1, 6);
            addRow(left, transport, 7, dp(41));

            LinearLayout tools = column();
            outputId = showThumbnails && !node.id.equals(document.previewId())
                    && document.resolvePreview().available() ? document.previewId() : null;
            if (outputId != null) {
                output = new View(MainActivity.this) {
                    private final RectF bounds = new RectF();
                    @Override protected void onDraw(Canvas canvas) {
                        super.onDraw(canvas);
                        NodePreviews.Frame frame = nodePreviews.getPreview(outputId);
                        if (frame == null) return;
                        bounds.set(0, 0, getWidth(), getHeight());
                        frame.draw(canvas, bounds);
                    }
                };
                output.setContentDescription(tr("Output preview", "Предпросмотр вывода") + " · " + document.previewName());
                output.setBackground(shape(inputColor(), 0, 12));
                output.setClipToOutline(true);
                addRow(tools, output, 0, Math.min(dp(110), Math.max(dp(64), workspace.getHeight() - dp(314))));
            } else output = null;
            count = label("", 12, true);
            count.setTextColor(mutedColor());
            addRow(tools, count, 3, -2);
            position = button("", false, false, () -> editNumber(true));
            value = button("", false, false, () -> editNumber(false));
            timing = button("", false, false, this::chooseShape);
            for (TextView control : new TextView[]{position, value, timing}) {
                control.setSingleLine(true);
                control.setEllipsize(TextUtils.TruncateAt.END);
                addRow(tools, control, 5, dp(40));
            }
            remove = button(tr("Delete key", "Удалить ключ"), false, true, () -> {
                pause();
                int index = node.curve().indexAt(cursor);
                if (index >= 0) commit(node.curve().remove(index), cursor);
            });
            addRow(tools, remove, 7, dp(40));
            TextView hint = label(node.input(0) == null
                    ? tr("Tap to seek. Drag a diamond to edit. The curve type applies up to the next key.",
                        "Коснись графика для перемотки. Перетаскивай ромбы. Тип кривой действует до следующего ключа.")
                    : tr("The connected input controls playback. Here you edit the curve by frame.",
                        "При воспроизведении позицию задаёт вход. Здесь кривая редактируется по кадрам."), 12, false);
            hint.setTextColor(mutedColor());
            addRow(tools, hint, 8, -2);
            int width = Math.min(dp(212), Math.round(getResources().getDisplayMetrics().widthPixels * .34f));
            LinearLayout.LayoutParams toolSize = new LinearLayout.LayoutParams(width, -1);
            toolSize.leftMargin = dp(12);
            body.addView(dialogScroll(tools), toolSize);
            sync((int) preview.currentTimelineFrame());
        }

        private TextView icon(String text, String description, Runnable action) {
            TextView view = button(text, false, false, action);
            view.setContentDescription(description);
            view.setTextSize(19 * uiScale);
            view.setPadding(0, 0, 0, 0);
            return view;
        }

        private void toggle() {
            preview.setTimelinePlaying(!preview.isTimelinePlaying());
            nodePreviews.updateTimelinePosition();
            sync((int) preview.currentTimelineFrame());
            updateTimeline();
        }

        private void pause() {
            if (preview.isTimelinePlaying()) {
                preview.setTimelinePlaying(false);
                nodePreviews.updateTimelinePosition();
                sync((int) preview.currentTimelineFrame());
                updateTimeline();
            }
        }

        private void jump(int direction) {
            pause();
            AnimationCurve curve = node.curve();
            int i = curve.floor(cursor);
            if (direction > 0) i++;
            else if (i >= 0 && curve.key(i).frame() == cursor) i--;
            if (i < 0) i = curve.size() - 1;
            if (i >= curve.size()) i = 0;
            seek(curve.key(i).frame());
        }

        private float at(int frame) {
            return node.curve().sample(frame, Math.round(node.value(0)), Math.round(node.value(1)));
        }

        private AnimationCurve.Key newKey(float v) {
            AnimationCurve curve = node.curve();
            AnimationCurve.Shape shape = curve.key(Math.max(0, curve.floor(cursor))).shape();
            return new AnimationCurve.Key(cursor, v, shape);
        }

        private void insert() {
            pause();
            if (node.curve().indexAt(cursor) < 0) commit(node.curve().put(newKey(at(cursor))), cursor);
            else editNumber(false);
        }

        @Override public void seek(int frame) {
            nodePreviews.showCurveDraft(null, 0);
            preview.setTimelinePlaying(false);
            preview.seekToFrame(Math.min(frame, duration - 1));
            nodePreviews.updateTimelinePosition();
            sync(frame);
            updateTimeline();
        }

        private void showPosition(int frame, float v) {
            status.setText(String.format(AppLanguage.locale(), "%d   ·   %s", frame + 1, CurvePlot.compact(v)));
        }

        @Override public void moving(AnimationCurve draft, int frame, float v) {
            showPosition(frame, v);
            if (output == null) return;
            // This sheet is modal. Only its curve can change until the sheet is closed.
            if (draftDocument == null) draftDocument = GraphDocument.fromJson(document.toJson());
            GraphDocument.Node working = draftDocument.find(node.id);
            if (working == null) return;
            working.setCurve(draft);
            nodePreviews.showCurveDraft(draftDocument, Math.min(frame, duration - 1));
        }

        @Override public void commit(AnimationCurve curve, int frame) {
            if (document.find(node.id) != node) return;
            if (!node.curve().equals(curve)) {
                node.setCurve(curve);
                onGraphChanged();
            }
            seek(frame);
        }

        void sync(int frame) {
            cursor = frame;
            AnimationCurve curve = node.curve();
            int index = curve.indexAt(frame);
            boolean keyed = index >= 0;
            boolean playing = preview.isTimelinePlaying();
            play.setText(playing ? "Ⅱ" : "▶");
            play.setContentDescription(playing ? tr("Pause", "Пауза") : tr("Play", "Воспроизвести"));
            graph.update(frame, duration);
            float sample = at(frame);
            showPosition(frame, sample);
            count.setText(frame >= duration ? tr("Outside project", "За пределами проекта")
                    : tr("Keys  ·  ", "Ключи  ·  ") + (keyed ? (index + 1) + " / " : "") + curve.size());
            position.setText(String.format(AppLanguage.locale(), tr("Frame  %d  ›", "Кадр  %d  ›"), frame + 1));
            value.setText(String.format(AppLanguage.locale(), tr("Value  %s  ›", "Значение  %s  ›"), CurvePlot.compact(sample)));
            add.setText(keyed ? tr("◆  Value", "◆  Значение") : tr("+  Key", "+  Ключ"));
            timing.setText(keyed ? curve.key(index).shape().label() + "  ▾" : tr("Interpolation", "Переход"));
            timing.setEnabled(keyed);
            timing.setAlpha(keyed ? 1f : .45f);
            remove.setEnabled(keyed && curve.size() > 1);
            remove.setAlpha(remove.isEnabled() ? 1f : .45f);
        }

        private void chooseShape() {
            pause();
            int index = node.curve().indexAt(cursor);
            if (index < 0) return;
            AnimationCurve.Key current = node.curve().key(index);
            AnimationCurve.Shape[] options = AnimationCurve.Shape.values();
            String[] names = new String[options.length];
            for (int i = 0; i < options.length; i++) names[i] = options[i].label();
            showImmersive(prompt().setTitle(tr("To next key", "До следующего ключа"))
                    .setSingleChoiceItems(names, current.shape().ordinal(), (dialog, selected) -> {
                        dialog.dismiss();
                        commit(node.curve().replace(index, new AnimationCurve.Key(cursor, current.value(), options[selected])), cursor);
                    }).setNegativeButton(tr("Cancel", "Отмена"), null).create());
        }

        private void editNumber(boolean frame) {
            pause();
            int index = node.curve().indexAt(cursor);
            String title = frame ? tr("Frame number", "Номер кадра") : tr("Key value", "Значение ключа");
            EditText field = input(title, frame ? String.valueOf(cursor + 1) : number(at(cursor)), true);
            LinearLayout form = column();
            form.setPadding(dp(20), dp(12), dp(20), dp(4));
            addRow(form, field, 0, dp(44));
            String action = frame ? (index >= 0 ? tr("Move key", "Переместить") : tr("Go", "Перейти"))
                    : (index >= 0 ? tr("Apply", "Применить") : tr("Add key", "Добавить ключ"));
            StudioDialog.Builder builder = prompt().setTitle(title).setView(form)
                    .setPositiveButton(action, null).setNegativeButton(tr("Cancel", "Отмена"), null);
            if (frame && index >= 0) builder.setNeutralButton(tr("Go", "Перейти"), null);
            StudioDialog dialog = builder.create();
            showImmersive(dialog);
            Consumer<Boolean> apply = move -> {
                try {
                    String raw = normalizedNumber(field.getText().toString());
                    if (frame) {
                        int n = Integer.parseInt(raw);
                        if (n < 1 || n > duration) {
                            field.setError(tr("Frame range 1–", "Диапазон кадров 1–") + duration);
                            return;
                        }
                        int target = n - 1;
                        if (index >= 0 && move) {
                            if (target != cursor && node.curve().indexAt(target) >= 0) {
                                field.setError(tr("This frame already has a key", "В этом кадре уже есть ключ"));
                                return;
                            }
                            AnimationCurve.Key key = node.curve().key(index);
                            commit(node.curve().replace(index, new AnimationCurve.Key(target, key.value(), key.shape())), target);
                        } else seek(target);
                    } else {
                        float v = Float.parseFloat(raw);
                        if (!Float.isFinite(v)) throw new NumberFormatException();
                        commit(node.curve().put(newKey(v)), cursor);
                    }
                    hideKeyboard(field);
                    dialog.dismiss();
                } catch (NumberFormatException invalid) {
                    field.setError(frame ? tr("Enter a whole frame number", "Введите целый номер кадра")
                            : tr("Enter a finite number", "Введите конечное число"));
                }
            };
            dialog.getButton(StudioDialog.BUTTON_POSITIVE).setOnClickListener(v -> apply.accept(true));
            if (frame && index >= 0) dialog.getButton(StudioDialog.BUTTON_NEUTRAL).setOnClickListener(v -> apply.accept(false));
            field.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId != EditorInfo.IME_ACTION_DONE) return false;
                apply.accept(true);
                return true;
            });
            field.requestFocus();
            field.selectAll();
            field.post(() -> {
                InputMethodManager keyboard = getSystemService(InputMethodManager.class);
                if (keyboard != null && dialog.isShowing()) keyboard.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
            });
        }
    }

    private void addBindingEditor(LinearLayout expanded, GraphDocument.Node node, int index) {
        EditText expression = input(tr("Formula", "Формула"), node.binding(index) == null ? "" : node.binding(index), false);
        TextView animation = button("", false, false, () -> {
            hideKeyboard(expression);
            flushLiveChanges();
            if (document.find(node.id) != node) return;
            GraphDocument.Node curve = document.boundAnimation(node, index);
            if (curve == null && node.binding(index) == null && expression.getText().toString().trim().isEmpty()) {
                preview.setTimelinePlaying(false);
                float x = node.x - GraphEditor.NODE_WIDTH - 46;
                curve = document.animateParameter(node, index, (int) preview.currentTimelineFrame(),
                        x, freeNodeY(x, node.y));
                if (curve == null) return;
                onGraphChanged();
                for (int panel = 0; panel < inspectorIds.length; panel++) {
                    if (node.id.equals(inspectorIds[panel])) {
                        int y = inspectors[panel].getScrollY();
                        showInspector(node, panel);
                        ScrollView rebuilt = inspectors[panel];
                        rebuilt.post(() -> rebuilt.scrollTo(0, y));
                    }
                }
            }
            if (curve != null) openKeyframes(curve);
        });
        Runnable syncCurve = () -> {
            boolean create = node.binding(index) == null;
            boolean available = create || document.boundAnimation(node, index) != null;
            animation.setVisibility(available && expression.getError() == null ? View.VISIBLE : View.GONE);
            animation.setText(create ? tr("◇  Animate with keys", "◇  Анимировать ключами")
                    : tr("◆  Edit keyframes", "◆  Править ключи"));
        };
        syncCurve.run();
        addRow(expanded, animation, 6, dp(40));
        String[] lastAccepted = {expression.getText().toString().trim()};
        expression.setTag((Runnable) () -> {
            // Leave an incomplete draft in place while another inspector renames the source.
            if (!expression.getText().toString().trim().equals(lastAccepted[0])) return;
            String current = Objects.toString(node.binding(index), "");
            if (current.equals(lastAccepted[0])) return;
            lastAccepted[0] = current;
            expression.setText(current);
        });
        expression.setHint("AudioAnalyze1.rms");
        TextView sources = button(tr("Choose channel…", "Выбрать канал…"), false, false, () -> {
            hideKeyboard(expression);
            showImmersive(BindingChannelMenu.create(prompt(), document, node.id,
                    (source, channel) -> expression.setText(channelReference(source.name(), channel))));
        });
        addRow(expanded, sources, 6, dp(38));
        addField(expanded, tr("Formula", "Формула"), expression);
        watchText(expression, source -> {
            String value = source.trim();
            String old = node.binding(index);
            if (Objects.equals(old, value.isEmpty() ? null : value)) {
                lastAccepted[0] = value;
                expression.setError(null);
                syncCurve.run();
                return;
            }
            if (document.setBinding(node.id, index, value)) {
                lastAccepted[0] = value;
                expression.setError(null);
                if (node.type == GraphDocument.Type.MATH_SEQUENCER) {
                    for (StepPads pads : stepPads) {
                        if (pads == null || pads.node != node) continue;
                        if (index == 0) pads.refreshLength();
                        else if (index >= Rhythm.FIRST_STEP) pads.paint(index - Rhythm.FIRST_STEP);
                    }
                }
                scheduleLiveChange(node.id + ":binding:" + index);
            } else {
                expression.setError(tr("Check the formula and connections", "Проверьте формулу и связи"));
            }
            syncCurve.run();
        });
        addBindingAdjustment(expanded, tr("Binding gain", "Усиление привязки"), node.bindingGain(index), gain -> {
            if (Float.compare(node.bindingGain(index), gain) != 0 && node.setBindingGain(index, gain)) {
                scheduleLiveChange(node.id + ":gain:" + index);
            }
        });
        addBindingAdjustment(expanded, tr("Binding offset", "Смещение привязки"), node.bindingOffset(index), offset -> {
            if (Float.compare(node.bindingOffset(index), offset) != 0 && node.setBindingOffset(index, offset)) {
                scheduleLiveChange(node.id + ":offset:" + index);
            }
        });
        TextView guide = label(tr("Formula result × gain + offset", "Значение формулы × усиление + смещение"), 12, false);
        guide.setTextColor(mutedColor());
        addRow(expanded, guide, 6, -2);
    }

    private void syncBindingFields(View view) {
        if (view == null) return;
        if (view instanceof EditText && view.getTag() instanceof Runnable) {
            ((Runnable) view.getTag()).run();
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) syncBindingFields(group.getChildAt(index));
        }
    }

    private void addBindingAdjustment(LinearLayout content, String title, float value,
                                      Consumer<Float> update) {
        EditText field = input(title, number(value), true);
        addField(content, title, field);
        watchText(field, text -> {
            try {
                float entered = Float.parseFloat(normalizedNumber(text));
                if (Float.isFinite(entered)) update.accept(entered);
            } catch (NumberFormatException incomplete) {
                // Keep the last valid value while typing.
            }
        });
    }

    private static String channelReference(String node, String channel) {
        if (node.matches("[\\p{L}_][\\p{L}\\p{N}_]*")) return node + "." + channel;
        return "op('" + node.replace("\\", "\\\\").replace("'", "\\'") + "')['" + channel + "']";
    }

    private void addChoiceProperty(LinearLayout content, String title, String[] choices, int selected,
                                   Consumer<Integer> update) {
        addRow(content, label(title, 12, false), 8, -2);
        int[] choice = {Math.max(0, Math.min(choices.length - 1, selected))};
        TextView selector = button(choices[choice[0]], false, false, () -> { });
        selector.setCompoundDrawablePadding(dp(7));
        selector.setCompoundDrawablesRelative(null, null,
                new StudioIcon(StudioIcon.Kind.DOWN, mutedColor(), dp(19)), null);
        selector.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        selector.setMaxLines(2);
        selector.setEllipsize(TextUtils.TruncateAt.END);
        selector.setContentDescription(title + " · " + choices[choice[0]]);
        selector.setOnClickListener(view -> {
            hideKeyboard(view);
            showImmersive(prompt().setTitle(title)
                    .setSingleChoiceItems(choices, choice[0], (dialog, position) -> {
                        if (choice[0] == position) return;
                        choice[0] = position;
                        selector.setText(choices[position]);
                        selector.setContentDescription(title + " · " + choices[position]);
                        update.accept(position);
                    }).setNegativeButton(tr("Cancel", "Отмена"), null).create());
        });
        addRow(content, selector, 2, dp(42));
    }

    private void addSelectSource(LinearLayout content, GraphDocument.Node node) {
        List<String> choices = new java.util.ArrayList<>();
        boolean feedback = node.type == GraphDocument.Type.FEEDBACK;
        choices.add(feedback ? tr("No target", "Без цели") : tr("No source", "Без источника"));
        int selected = 0;
        for (GraphDocument.Node other : document.nodes()) {
            if (other == node || other.type.category() != GraphDocument.Category.TOP) continue;
            if (other.id.equals(node.referenceId)) selected = choices.size();
            choices.add(other.name());
        }
        addChoiceProperty(content, feedback ? tr("Target TOP", "Целевой TOP") : tr("Source node", "Нода-источник"),
                choices.toArray(new String[0]), selected, choice -> {
            String previous = node.referenceId;
            if (!document.setReference(node.id, choice == 0 ? null : choices.get(choice))) {
                toast(feedback ? tr("Choose a different TOP node", "Выберите другую ноду TOP") : tr("This source creates a cycle", "Этот источник образует цикл"));
            } else if (!Objects.equals(previous, node.referenceId)) {
                scheduleLiveChange(node.id + ":source");
            }
        });
    }

    private void addNodeText(LinearLayout content, GraphDocument.Node node) {
        boolean multiShader = node.type == GraphDocument.Type.TOP_GLSL_MULTI;
        boolean shader = multiShader || node.type == GraphDocument.Type.GLSL || node.type == GraphDocument.Type.PLUGIN;
        String title = shader ? tr("Fragment shader", "Фрагментный шейдер") : tr("Text", "Текст");
        addRow(content, label(title, 12, false), 8, -2);
        EditText value = input(title, node.text, false);
        value.setSingleLine(false);
        value.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        value.setGravity(Gravity.TOP | Gravity.LEFT);
        value.setPadding(dp(8), dp(8), dp(8), dp(8));
        if (shader) {
            value.setTypeface(Typeface.MONOSPACE);
            value.setHorizontallyScrolling(true);
        }
        watchText(value, text -> {
            node.text = text;
            scheduleLiveChange(node.id + ":text");
        });
        addRow(content, value, 3, dp(shader ? 176 : 87));
        if (shader) {
            String guide = node.plugin() == null
                    ? "GLSL ES 1.00 · vUv, uTexture, uResolution, uTime, uValue" : pluginShaderGuide(node.plugin());
            if (multiShader) guide += ", uTexture0–uTexture" + (node.inputCount() - 1);
            addRow(content, label(guide, 11, false), 6, -2);
        }
    }

    private static String pluginShaderGuide(NodePlugin plugin) {
        StringBuilder guide = new StringBuilder("GLSL ES 1.00 · vUv, uResolution, uTime");
        for (int port = 0; port < plugin.inputCount(); port++) guide.append(", uTexture").append(port);
        for (int slot = 0; slot < plugin.parameters().size(); slot++) guide.append(", ").append(plugin.uniform(slot));
        return guide.toString();
    }

    private static boolean isNetworkNode(GraphDocument.Type type) {
        return type == GraphDocument.Type.TOP_VIDEO_STREAM_IN || type == GraphDocument.Type.TOP_VIDEO_STREAM_OUT
                || type == GraphDocument.Type.TOP_WEB_RENDER;
    }

    private void addNetworkActions(LinearLayout content, GraphDocument.Node node, int panel) {
        boolean output = node.type == GraphDocument.Type.TOP_VIDEO_STREAM_OUT;
        EditText address;
        if (output) {
            address = null;
        } else {
            String title = node.type == GraphDocument.Type.TOP_WEB_RENDER ? tr("HTTPS address", "Адрес HTTPS")
                    : tr("Stream address", "Адрес потока");
            address = input(title, node.text, false);
            address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            address.setHint("https://");
            addField(content, title, address);
            watchText(address, text -> {
                String url = text.trim();
                if (url.equals(node.text)) return;
                stopNetworkNode(node.id);
                node.text = url;
                address.setError(null);
                scheduleLiveChange(node.id + ":url");
            });
        }

        TextView control = button("", true, false, () -> {
            if (TopHttpSources.active(node.id)) {
                stopNetworkNode(node.id);
                return;
            }
            if (address != null) hideKeyboard(address);
            flushLiveChanges();
            try {
                if (output) startLocalVideoStream(node);
                else if (node.type == GraphDocument.Type.TOP_WEB_RENDER) {
                    TopHttpSources.startWeb(this, node.id, node.text, node.value(0) >= .5f);
                } else {
                    TopHttpSources.startStream(this, node.id, node.text);
                }
                activeNetworkNodes.add(node.id);
            } catch (IllegalArgumentException | IllegalStateException | IOException error) {
                String message = error.getMessage();
                if (message == null) message = tr("Could not start the network node", "Не удалось запустить сетевую ноду");
                if (address != null && error instanceof IllegalArgumentException) address.setError(message);
                toast(message);
            }
            updateNetworkStatuses();
        });
        inspectorNetworkControls[panel] = control;
        addRow(content, control, 6, dp(42));
        TextView status = label("", 12, false);
        status.setTextIsSelectable(output);
        inspectorNetworkStatuses[panel] = status;
        addRow(content, status, 6, -2);
        String guide = output ? tr("Use the MJPEG link on this phone while TouchSensor stays visible, for example in split screen. Restart after changing the graph.",
                "Ссылку MJPEG можно открыть на этом телефоне, пока TouchSensor виден, например в режиме разделения экрана. После изменения графа перезапусти поток.")
                : node.type == GraphDocument.Type.TOP_WEB_RENDER
                    ? tr("JavaScript is optional. Start again after changing the address or JavaScript setting.",
                            "JavaScript можно включить в настройках ноды. После изменения адреса или JavaScript запусти ноду заново.")
                    : tr("Enter an HTTP or HTTPS MJPEG stream or JPEG address without credentials.",
                            "Укажи адрес потока MJPEG или изображения JPEG по HTTP или HTTPS без логина и пароля.");
        addRow(content, label(guide, 12, false), 4, -2);
    }

    private void startLocalVideoStream(GraphDocument.Node node) throws IOException {
        TopProgram program = TopProgram.compile(document, node.id);
        if (program == null || node.input(0) == null) {
            throw new IllegalArgumentException(tr("Connect a renderable TOP to Video Stream Out",
                    "Подключи TOP с изображением к Video Stream Out"));
        }
        ProjectSettings settings = projectSettings;
        long firstFrame = preview.currentTimelineFrame();
        int[] size = settings.previewSize(720);
        TopHttpSources.startOutput(this, node.id, Math.round(node.value(0)), (session, elapsed) -> {
            long frame = (firstFrame + elapsed * settings.frameRate / 1_000L) % settings.durationFrames();
            return session.render(program, size[0], size[1], frame * 1_000L / settings.frameRate, frame, settings.frameRate);
        });
    }

    private void stopNetworkNode(String id) {
        TopHttpSources.stop(id);
        activeNetworkNodes.remove(id);
        updateNetworkStatuses();
    }

    private void stopNetworkNodes() {
        TopHttpSources.stopAll();
        activeNetworkNodes.clear();
        updateNetworkStatuses();
    }

    private void updateNetworkStatuses() {
        handler.removeCallbacks(networkStatusTick);
        long generation = TopHttpSources.generation();
        if (generation != visibleNetworkGeneration) {
            visibleNetworkGeneration = generation;
            refreshExternalSources();
        }
        for (int panel = 0; panel < inspectorNetworkStatuses.length; panel++) {
            TextView row = inspectorNetworkStatuses[panel];
            if (row == null) continue;
            String id = inspectorIds[panel];
            if (id == null) continue;
            boolean active = TopHttpSources.active(id);
            String status = TopHttpSources.status(id);
            if (status == null) status = tr("Stopped", "Остановлено");
            if (!status.contentEquals(row.getText())) row.setText(status);
            TextView control = inspectorNetworkControls[panel];
            String action = active ? tr("Stop", "Остановить") : tr("Start", "Запустить");
            if (!action.contentEquals(control.getText())) {
                control.setText(action);
                styleButton(control, !active, false);
            }
        }
        activeNetworkNodes.removeIf(id -> !TopHttpSources.active(id));
        if (!activeNetworkNodes.isEmpty()) handler.postDelayed(networkStatusTick, 500);
    }

    private void updateParameter(GraphDocument.Node node, int index, float value) {
        if(RenderTrace.recording())RenderTrace.event("graph.parameter "+node.type.name()+" slot="+index);
        if (node.type == GraphDocument.Type.TRANSFORM) {
            switch (index) {
                case 0: node.scale = value; break;
                case 1: node.rotation = value; break;
                case 2: node.offsetX = value; break;
                case 3: node.offsetY = value; break;
                case 4: node.scaleX = value; break;
                case 5: node.scaleY = value; break;
                case 6: node.pivotX = value; break;
                case 7: node.pivotY = value; break;
                case 8: node.sampling = value; break;
                case 9: node.transformOrder = value; break;
                case 10: node.translateUnit = value; break;
                case 11: node.pivotUnit = value; break;
                case 12: node.growPixels = value; break;
                case 13: node.transformExtend = value; break;
                case 14: node.backgroundR = value; break;
                case 15: node.backgroundG = value; break;
                case 16: node.backgroundB = value; break;
                case 17: node.backgroundA = value; break;
                default: throw new IllegalArgumentException("Unknown transform parameter");
            }
        } else {
            if (node.type == GraphDocument.Type.SCREEN_OUT && node.value(index) == value) return;
            if (isNetworkNode(node.type) && node.value(index) != value) stopNetworkNode(node.id);
            node.setValue(index, value);
            if (node.type == GraphDocument.Type.MATH_SEQUENCER && index == 0) {
                for (StepPads pads : stepPads) if (pads != null && pads.node == node) pads.refreshLength();
            }
            if (node.type == GraphDocument.Type.SCREEN_OUT) ScreenSessionService.updateOverlayOpacity(node.id, value);
        }
        scheduleLiveChange(node.id + ":parameter:" + index);
    }

    private void watchText(EditText field, Consumer<String> update) {
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                update.accept(text.toString());
            }

            @Override
            public void afterTextChanged(Editable text) { }
        });
    }

    private static String normalizedNumber(String text) {
        return text.trim().replace(',', '.').replace('−', '-');
    }

    private void dismissSettings() {
        flushLiveChanges();
        if (nodeHelpDialog != null) {
            Dialog help = nodeHelpDialog;
            nodeHelpDialog = null;
            help.dismiss();
        }
        if (settingsDialog != null) {
            settingsDialog.dismiss();
            settingsDialog = null;
        }
    }

    private void openDocument(int request, String mime, boolean tree) {
        Intent picker = new Intent(tree ? Intent.ACTION_OPEN_DOCUMENT_TREE : Intent.ACTION_OPEN_DOCUMENT);
        if (!tree) {
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            if (request == IMPORT_PROJECT || request == IMPORT_PLUGIN) {
                picker.setType("*/*");
            } else {
                picker.setType(mime);
            }
        }
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(picker, request);
        } catch (android.content.ActivityNotFoundException unavailable) {
            toast(tr("No system file picker is available", "Системное приложение выбора файлов недоступно"));
        }
    }

    private void addScreenActions(LinearLayout content, GraphDocument.Node node, int panel) {
        boolean input = node.type == GraphDocument.Type.SCREEN_IN;
        TopProgram program = input || document.find(node.input(0)) == null
                ? null : TopProgram.compile(document, node.id);
        String guidance;
        if (input) {
            addScreenAction(content, tr("Capture the entire screen", "Захватить весь экран"), ScreenRequest.CAPTURE, null, true);
            guidance = tr("Start capture and the overlay together from Screen Out.", "Для слоя поверх приложения запускай захват и вывод одной кнопкой в Screen Out.");
        } else {
            if (program == null) {
                guidance = tr("Connect an image or a node chain to Screen Out.", "Подключи изображение или цепочку нод ко входу Screen Out.");
            } else if (program.screenInput) {
                boolean canGoLive = ScreenSessionService.supportsLiveAppOverlay();
                if (canGoLive) {
                    addScreenAction(content, tr("Live effect over an app", "Живой эффект поверх приложения"), ScreenRequest.LIVE_APP, node.id, true);
                }
                addScreenAction(content, tr("Show processed screenshot", "Показать обработанный снимок"), ScreenRequest.SNAPSHOT, node.id, !canGoLive);
                guidance = canGoLive ? tr("Use a processed screenshot if Android does not offer single-app capture.", "Если выбор приложения в Android недоступен, используй обработанный снимок.")
                        : tr("After you grant permission, you have 3 seconds to open the screen you want to capture.", "После разрешения есть 3 секунды, чтобы открыть экран для снимка.");
            } else {
                addScreenAction(content, tr("Show over other apps", "Показать поверх приложений"), ScreenRequest.OUTPUT, node.id, true);
                guidance = tr("The overlay updates live and lets touches pass through.", "Слой пропускает касания и обновляется в реальном времени.");
            }
            addScreenAction(content, tr("Test overlay", "Проверить слой"), ScreenRequest.TEST, null, false);
        }
        addRow(content, button(tr("Stop screen session", "Остановить экранную сессию"), false, false,
                () -> ScreenSessionService.stop(this)), 6, dp(40));
        TextView status = label("", 12, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        inspectorScreenStatuses[panel] = status;
        addRow(content, status, 6, -2);
        updateScreenStatuses();
        addRow(content, label(guidance, 12, false), 6, -2);
    }

    private void addFrameGrabActions(LinearLayout content, GraphDocument.Node node, int panel) {
        addScreenAction(content, tr("Capture one frame…", "Захватить один кадр…"), ScreenRequest.GRAB, node.id, true);
        addRow(content, button(tr("Cancel capture / clear frame", "Отменить захват / очистить кадр"), false, false, () -> {
            ScreenSessionService.cancelFrameGrab(this, node.id);
            ScreenStillFrames.clear(node.id);
            updateScreenStatuses();
        }), 6, dp(40));
        TextView status = label("", 12, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        inspectorGrabStatuses[panel] = status;
        addRow(content, status, 6, -2);
        addRow(content, label(tr("The snapshot stays in memory for this project session.",
                "Снимок хранится в памяти, пока открыт этот проект."), 12, false), 6, -2);
    }

    private void refreshScreenStillSources() {
        long generation = ScreenStillFrames.generation();
        if (generation == visibleScreenStillGeneration) return;
        visibleScreenStillGeneration = generation;
        refreshExternalSources();
    }

    private void refreshExternalSources() {
        nodePreviews.refreshExternalSources();
        preview.refreshExternalSources();
    }

    private void addScreenAction(LinearLayout content, String title, ScreenRequest action, String outputId,
                                 boolean primary) {
        TextView control = button(title, primary, false, () -> requestScreen(action, outputId));
        control.setMinimumHeight(dp(42));
        addRow(content, control, 6, -2);
    }

    private void updateScreenStatuses() {
        boolean running = ScreenSessionService.isRunning();
        if (running && ScreenSessionService.isPreviewOnly()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            if (!screenPreviewRevealed && home == null && document.find(screenOutputId) != null) {
                screenPreviewRevealed = true;
                if (inspectors[1] != null) closeInspector(1);
                if (!screenOutputId.equals(document.previewId())) {
                    document.setPreview(screenOutputId);
                    onGraphChanged();
                }
                showOutput(true, !outputVisible);
            }
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            if (!running) {
                screenOutputId = null;
                screenPreviewRevealed = false;
            }
        }
        String status = ScreenSessionService.status();
        boolean visible = !status.isEmpty();
        for (TextView row : inspectorScreenStatuses) {
            if (row == null) continue;
            row.setText(visible ? status : "");
            row.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        for (int panel = 0; panel < inspectorGrabStatuses.length; panel++) {
            TextView row = inspectorGrabStatuses[panel];
            if (row == null) continue;
            String label = ScreenSessionService.isGrabbing(inspectorIds[panel]) ? status
                    : ScreenStillFrames.frame(inspectorIds[panel]) != null ? tr("Frame ready", "Кадр готов")
                    : tr("No captured frame", "Кадр не захвачен");
            if (!label.contentEquals(row.getText())) row.setText(label);
        }
        refreshScreenStillSources();
    }

    private void requestScreen(ScreenRequest action, String outputId) {
        if (pendingScreenProject != null) return;
        if (ScreenSessionService.isRunning()) {
            toast(tr("Stop the current screen session before starting another", "Останови текущую экранную сессию перед запуском новой"));
            return;
        }
        if (usesOverlayPermission(action) && Build.VERSION.SDK_INT < 26) {
            toast(tr("App overlays require Android 8.0 or later", "Режим поверх приложений доступен с Android 8.0"));
            return;
        }
        flushLiveChanges();
        pendingScreenProject = openProjectId;
        pendingScreenOutput = outputId;
        pendingScreenAction = action;
        try {
            boolean expectsCapture = action == ScreenRequest.LIVE_APP || action == ScreenRequest.SNAPSHOT;
            if (action != ScreenRequest.GRAB && outputId != null
                    && ScreenSessionService.needsCapture(document, outputId) != expectsCapture) {
                throw new IllegalStateException(tr("The Screen Out connection changed. Select the action again.", "Подключение Screen Out изменилось. Выбери действие заново."));
            }
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                    && !preferences.getBoolean("requested_screen_notifications", false)) {
                preferences.edit().putBoolean("requested_screen_notifications", true).apply();
                screenSystemRequest = true;
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, SCREEN_NOTIFICATIONS_REQUEST);
                return;
            }
            checkOverlayPermission();
        } catch (RuntimeException error) {
            screenRequestError(error);
        }
    }

    private static boolean usesOverlayPermission(ScreenRequest action) {
        return action != ScreenRequest.CAPTURE && action != ScreenRequest.GRAB;
    }

    private void checkOverlayPermission() {
        if (usesOverlayPermission(pendingScreenAction) && !Settings.canDrawOverlays(this)) {
            screenSystemRequest = true;
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())), OVERLAY_PERMISSION);
            } catch (android.content.ActivityNotFoundException unavailable) {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), OVERLAY_PERMISSION);
            }
        } else {
            advanceScreenRequest();
        }
    }

    private void advanceScreenRequest() {
        switch (pendingScreenAction) {
            case TEST:
                ScreenSessionService.showOverlayTest(this);
                clearScreenRequest();
                toast(tr("The test overlay will appear for a few seconds", "Проверочный слой появится на несколько секунд"));
                break;
            case OUTPUT:
                ScreenSessionService.startOutput(this, document, pendingScreenOutput, projectSettings, 0, null);
                clearScreenRequest();
                toast(tr("Starting the overlay", "Запускаю слой поверх приложений"));
                break;
            case SNAPSHOT:
                confirmScreenSnapshot();
                break;
            case GRAB:
                showImmersive(screenConsentDialog(tr("Capture one screen frame", "Захват одного кадра экрана"),
                        tr("Grant screen capture in Android. You will have 3 seconds to open the screen you want to capture.",
                                "Разреши захват в Android. Затем будет 3 секунды, чтобы открыть нужный экран.")).create());
                break;
            case LIVE_APP:
                confirmLiveScreenOutput();
                break;
            case CAPTURE:
                openScreenConsent();
                break;
        }
    }

    private void confirmScreenSnapshot() {
        showImmersive(screenConsentDialog(tr("Full-screen screenshot", "Снимок всего экрана"),
                tr("After you grant permission, you have 3 seconds to open the screen you want to capture. ", "После системного разрешения у тебя будет 3 секунды, чтобы открыть нужный экран. ")
                        + tr("TouchSensor will show the processed screenshot over other apps.", "TouchSensor покажет обработанный снимок поверх приложений.")).create());
    }

    private void confirmLiveScreenOutput() {
        String instructions = tr("In the Android dialog, choose to share a single app. ", "В окне Android выбери «Показать приложение». ")
                + tr("If that option is disabled, cancel the Android dialog and choose a processed screenshot in Screen Out.", "Если пункт серый, нажми «Отмена» в окне Android и выбери обработанный снимок в Screen Out.");
        if (ScreenSessionService.requiresLiveScopeCheck()) {
            instructions += tr(" Once the selected app opens, return to TouchSensor, then reopen that app. ", " Когда откроется выбранное приложение, вернись в TouchSensor и снова открой его. ")
                    + tr("This lets TouchSensor verify the capture scope.", "Так TouchSensor проверит режим захвата.");
        }
        showImmersive(screenConsentDialog(tr("Live effect over an app", "Живой эффект поверх приложения"), instructions)
                .setNeutralButton(tr("Screenshot", "Снимок экрана"), (dialog, which) -> {
                    dialog.dismiss();
                    pendingScreenAction = ScreenRequest.SNAPSHOT;
                    confirmScreenSnapshot();
                }).create());
    }

    private StudioDialog.Builder screenConsentDialog(String title, String instructions) {
        return prompt().setTitle(title).setMessage(instructions)
                .setNegativeButton(tr("Cancel", "Отмена"), (dialog, which) -> clearScreenRequest())
                .setOnCancelListener(dialog -> clearScreenRequest())
                .setPositiveButton(tr("Continue", "Далее"), (dialog, which) -> {
                    try {
                        openScreenConsent();
                    } catch (RuntimeException error) {
                        screenRequestError(error);
                    }
                });
    }

    private void finishScreenRequest(int request, int result, Intent data) {
        screenSystemRequest = false;
        if (pendingScreenAction == null || !openProjectId.equals(pendingScreenProject)) {
            clearScreenRequest();
            return;
        }
        try {
            if (request == OVERLAY_PERMISSION) {
                if (Settings.canDrawOverlays(this)) {
                    advanceScreenRequest();
                } else {
                    clearScreenRequest();
                    toast(tr("Android did not grant permission to display over other apps", "Android не предоставил разрешение на показ поверх приложений"));
                }
            } else if (result != RESULT_OK || data == null) {
                clearScreenRequest();
                toast(tr("Screen capture canceled", "Захват экрана отменён"));
            } else if (pendingScreenAction == ScreenRequest.CAPTURE) {
                ScreenSessionService.startCapture(this, result, data);
                clearScreenRequest();
                toast(tr("Screen capture started", "Захват экрана запущен"));
            } else if (pendingScreenAction == ScreenRequest.GRAB) {
                GraphDocument.Node target = document.find(pendingScreenOutput);
                if (target == null || target.type != GraphDocument.Type.TOP_SCREEN_GRAB) {
                    clearScreenRequest();
                    return;
                }
                ScreenSessionService.startFrameGrab(this, target.id, result, data);
                clearScreenRequest();
                toast(tr("Capturing one frame in 3 seconds", "Захват одного кадра через 3 секунды"));
            } else {
                boolean live = pendingScreenAction == ScreenRequest.LIVE_APP;
                screenOutputId = live ? pendingScreenOutput : null;
                screenPreviewRevealed = false;
                ScreenSessionService.startOutput(this, document, pendingScreenOutput, projectSettings, result, data, live);
                clearScreenRequest();
                if (!live) {
                    toast(tr("Taking a screenshot in 3 seconds. Open the screen you want to capture.", "Через 3 секунды будет сделан снимок. Открой нужный экран."));
                } else {
                    updateScreenStatuses();
                    toast(tr("Starting the live effect for the selected app", "Запускаю живой эффект для выбранного приложения"));
                }
            }
        } catch (RuntimeException error) {
            screenRequestError(error);
        }
    }

    private void clearScreenRequest() {
        pendingScreenProject = null;
        pendingScreenOutput = null;
        pendingScreenAction = null;
        screenSystemRequest = false;
    }

    private void openScreenConsent() {
        screenSystemRequest = true;
        boolean selectedApp = pendingScreenAction == ScreenRequest.LIVE_APP;
        startActivityForResult(ScreenSessionService.captureIntent(this, selectedApp), SCREEN_CONSENT);
    }

    private void screenRequestError(RuntimeException error) {
        Log.w("TouchSensorScreen", "Screen request failed: " + pendingScreenAction, error);
        clearScreenRequest();
        updateScreenStatuses();
        String message = error instanceof IllegalArgumentException || error instanceof IllegalStateException
                ? error.getMessage() : null;
        toast(message == null ? tr("Could not start screen capture or output", "Не удалось открыть режим захвата или вывода экрана") : message);
    }

    private void openPortableExample(String file) {
        ArchiveTransfer.example(this,file,timeline->{
            if(timeline!=null){
                if(home!=null)renderHome();
                if("sunset-line".equals(file)||"pulse-cut".equals(file)){
                    dismissSettings();
                    startActivityForResult(new Intent(this,TimelineActivity.class)
                        .putExtra("timeline",timeline).putExtra("cut_edit",true)
                        .putExtra("beat_deck","pulse-cut".equals(file)),TIMELINE_EDITOR);
                } else openTimeline(timeline);
            }else{
                enterEditor();
                showOutput(true,true);
                editor.post(editor::fitGraph);
            }
        });
    }

    private void openMotionExample(String file) {
        try (InputStream input = getAssets().open(file + ".touchsensor.json")) {
            if ("python-pulse".equals(file) || "match-cut".equals(file) || "signal-relay".equals(file) || "tidal-shift".equals(file) || "signal-bloom".equals(file) || "focus-lab".equals(file) || "kinetic".equals(file) || "motion-lab".equals(file)) {
                newTimeline(new Timeline(readProjectText(input)));
                return;
            }
            projectStore.importProject(readProjectText(input));
            enterEditor();
            showOutput(true, true);
            editor.post(editor::fitGraph);
            if ("prism-cut".equals(file)) {
                for (GraphDocument.Node node : document.nodes()) {
                    if (node.type == GraphDocument.Type.TOP_MONTAGE) {
                        preview.seekToFrame(0);
                        openMontage(node);
                        break;
                    }
                }
            }
        } catch (IOException | IllegalArgumentException error) {
            toast(tr("Could not open the example project", "Не удалось открыть пример проекта"));
        }
    }

    private void saveProjectExample(String name) {
        try (InputStream input = getAssets().open(name + ".touchsensor.json")) {
            chooseJsonDestination(SHARE_PROJECT, name, readProjectText(input));
        } catch (IOException error) {
            toast(tr("Could not open the example project", "Не удалось открыть пример проекта"));
        }
    }

    private void findUnavailableProjectMedia(){findUnavailableProjectMedia(false);}
    private void findUnavailableProjectMedia(boolean manual) {
        int request=++mediaReview;
        GraphDocument graph=document;
        List<ProjectMedia.Slot> slots=ProjectMedia.slots(graph);
        if(slots.isEmpty()){
            editor.post(()->{
                if(request!=mediaReview||document!=graph||home!=null||isFinishing()||isDestroyed()
                        ||!ProjectMedia.slots(graph).isEmpty())return;
                showImmersive(prompt().setTitle(tr("Add media","Добавить медиа"))
                        .setItems(new String[]{tr("Video","Видео"),tr("Photo","Фото"),tr("Audio","Звук")},
                                (d,i)->openGallery(EMPTY_VIDEO+i,i==0?GraphDocument.Type.VIDEO:
                                        i==1?GraphDocument.Type.IMAGE:GraphDocument.Type.AUDIO_FILE,true,null))
                        .setNegativeButton(tr("Skip","Пропустить"),null).create());
            });
            return;
        }
        new Thread(()->{
            List<ProjectMedia.Slot> missing=ProjectMedia.missing(slots,path->ProjectMedia.readable(this,path));
            if(missing.isEmpty()){
                if(manual)handler.post(()->{if(!isDestroyed()&&graph==document)toast(tr("All media available","Все файлы на месте"));});
                return;
            }
            handler.post(()->{
                if(request!=mediaReview||document!=graph||home!=null||isDestroyed()||isFinishing())return;
                List<String> names=new java.util.ArrayList<>();
                List<GraphDocument.Node> nodes=new java.util.ArrayList<>();
                for(ProjectMedia.Slot slot:missing){
                    GraphDocument.Node n=graph.find(slot.id());
                    if(n!=null&&Objects.equals(n.uri,slot.uri())){
                        names.add(slot.label());nodes.add(n);
                    }
                }
                if(nodes.isEmpty())return;
                showImmersive(prompt().setTitle(tr("Template media","Медиа шаблона")+" · "+nodes.size())
                        .setItems(names.toArray(new String[0]),(d,i)->pickMedia(nodes.get(i),true))
                        .setNegativeButton(tr("Later","Позже"),null).create());
            });
        },"TouchSensor-media-review").start();
    }

    private void chooseJsonDestination(int request, String name, String json) {
        if (pendingJsonFile != null) return;
        File staged = null;
        try {
            staged = File.createTempFile("touchsensor-json-", ".json", getCacheDir());
            try (FileOutputStream output = new FileOutputStream(staged)) {
                output.write(json.getBytes(StandardCharsets.UTF_8));
            }
            pendingJsonFile = staged.getName();
            Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("application/json");
            String suffix = request == SHARE_PROJECT ? ".touchsensor.json" : ".json";
            picker.putExtra(Intent.EXTRA_TITLE, name.replaceAll("[/\\\\:*?\"<>|]", "_") + suffix);
            picker.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(picker, request);
        } catch (IOException | android.content.ActivityNotFoundException error) {
            if (staged != null) staged.delete();
            pendingJsonFile = null;
            toast(tr("Could not open the JSON save dialog", "Не удалось открыть сохранение JSON"));
        }
    }

    private String readProjectJson(Uri uri) throws IOException {
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException(tr("File unavailable", "Файл недоступен"));
            return readProjectText(input);
        }
    }

    private static String readProjectText(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int count;
        while ((count = input.read(chunk)) != -1) {
            if (bytes.size() + count > 8 * 1024 * 1024) throw new IOException(tr("JSON file is too large", "Слишком большой JSON"));
            bytes.write(chunk, 0, count);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private void writePendingJson(Uri uri) throws IOException {
        String token = pendingJsonFile;
        pendingJsonFile = null;
        if (token == null) return;
        File staged = new File(getCacheDir(), token);
        try {
            if (uri == null) return;
            try (InputStream input = new FileInputStream(staged);
                 OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IOException(tr("File unavailable", "Файл недоступен"));
                byte[] block = new byte[8192];
                int length;
                while ((length = input.read(block)) != -1) output.write(block, 0, length);
            }
            toast(tr("JSON saved", "JSON сохранён"));
        } finally {
            staged.delete();
        }
    }

    private void finishJsonPicker(int code, Uri uri) {
        try {
            if (code == SHARE_PROJECT || code == SHARE_PLUGIN) {
                writePendingJson(uri);
            } else if (uri != null && code == IMPORT_PROJECT) {
                String raw = readProjectJson(uri);
                if (Timeline.FORMAT.equals(Timeline.parse(raw).optString("format"))) {
                    newTimeline(new Timeline(raw));
                    return;
                }
                projectStore.importProject(raw);
                enterEditor();
            } else if (uri != null) {
                String message;
                if (code == IMPORT_PLUGIN) {
                    message = tr("Plugin installed · ", "Плагин установлен · ") + pluginStore.importSpec(uri).displayName();
                } else {
                    message = tr("Plugins installed: ", "Установлено плагинов: ") + pluginStore.importTree(uri).size();
                }
                dismissSettings();
                if (home != null) renderHome();
                toast(message);
            }
        } catch (Exception error) {
            String message = error.getMessage() == null ? tr("Could not read or write the JSON file", "Не удалось обработать JSON") : error.getMessage();
            if (code == IMPORT_PROJECT) {
                showImmersive(prompt().setTitle(tr("Could not open the project", "Не удалось открыть проект"))
                        .setMessage(message).setPositiveButton(tr("Close", "Закрыть"), null).create());
            } else {
                toast(message);
            }
        }
    }

    private void pickMedia(GraphDocument.Node node) {
        pickMedia(node,false);
    }

    private void pickMedia(GraphDocument.Node node,boolean template) {
        flushLiveChanges();
        pendingMediaId=node.id;
        openGallery(PICK_MEDIA,node.type,template,node.name());
    }

    private void openGallery(int code, GraphDocument.Type type, boolean template,String label){
        ++mediaReview;
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type==GraphDocument.Type.IMAGE?"image/*":"*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{
            if(type==GraphDocument.Type.GEO_GLB)startActivityForResult(picker,PICK_GLB);
            else{
                int mask=type==GraphDocument.Type.IMAGE?GalleryIndex.PHOTO:
                        type==GraphDocument.Type.AUDIO_FILE?GalleryIndex.SOUND:GalleryIndex.VIDEO;
                DeviceGallery.launch(this,code,mask,1,label==null?type.displayName():label,
                        picker,template,projectSettings.frameRate,0);
            }
        }catch(android.content.ActivityNotFoundException ex){
            pendingMediaId=null;
            toast(tr("No file picker available","Не удалось открыть выбор файлов"));
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if(DebugMenu.result(this,code,result,data))return;
        if(RenderTrace.recording()) RenderTrace.event("picker.result code="+code+" ok="+(result==RESULT_OK));
        if (scripts!=null && scripts.result(code,result,data)) return;
        hideSystemBars();
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if(code==DeliveryPanel.FOLDER){
            if(deliveryPanel!=null)deliveryPanel.picked(uri,data==null?0:data.getFlags());
            return;
        }
        if(code==ArchiveTransfer.UNPACK){
            if(uri!=null)new ArchiveTransfer(this,uri,null,false,timeline->{
                if(timeline!=null){if(home!=null)renderHome();openTimeline(timeline);}
                else {
                    enterEditor();
                    editor.post(editor::fitGraph);
                }
            });
        }else if(code==ArchiveTransfer.PACK){
            if(uri!=null&&archiveProject!=null)new ArchiveTransfer(this,uri,archiveProject,archiveTimeline,null);
            archiveProject=null;
        }else if (code == TIMELINE_EDITOR) {
            if (home != null) renderHome();
        } else if (code == PICK_MONTAGE) {
            if (result == RESULT_OK && data != null) importMontage(data);
        } else if (code == PICK_EXPORT_FOLDER) {
            if (uri != null) saveExportFolder(uri, data.getFlags());
        } else if(code==PICK_GLB){
            GraphDocument.Node target=document.find(pendingMediaId);pendingMediaId=null;
            if(uri!=null&&target!=null&&target.type==GraphDocument.Type.GEO_GLB)openGlb(target,uri,true);
        } else if(code==PICK_TABLE){
            GraphDocument.Node node=document.find(pendingMediaId);pendingMediaId=null;
            if(uri!=null&&node!=null&&(node.type==GraphDocument.Type.MATH_TABLE||node.type==GraphDocument.Type.TOP_TABLE)){
                new Thread(()->{
                    try{
                        String raw=DataTable.load(this,uri);
                        handler.post(()->{
                            if(isDestroyed()||document.find(node.id)!=node)return;
                            node.text=raw;node.setValue(0,0);onGraphChanged();
                            for(int i=0;i<2;i++)if(node.id.equals(inspectorIds[i]))showInspector(node,i);
                        });
                    }catch(Exception e){handler.post(()->{if(!isDestroyed())toast(DataTable.bad().getMessage());});}
                },"TouchSensor-table").start();
            }
        } else if (code == PICK_MEDIA || code>=EMPTY_VIDEO && code<=EMPTY_SOUND) {
            GraphDocument.Node target = code==PICK_MEDIA ? document.find(pendingMediaId) : null;
            pendingMediaId = null;
            if(uri!=null && (code!=PICK_MEDIA || target!=null&&target.type.isMediaFile())){
                GraphDocument.Type kind=target!=null?target.type:code==EMPTY_VIDEO?GraphDocument.Type.VIDEO:
                        code==EMPTY_PHOTO?GraphDocument.Type.IMAGE:GraphDocument.Type.AUDIO_FILE;
                importMedia(target,kind,uri,data);
            }
        } else if (code == CREATE_EXPORT) {
            String id = pendingExportId;
            pendingExportId = null;
            if (uri != null) {
                performExport(id, uri, loadExportSettings());
            }
        } else if (code == CREATE_RECORDING) {
            awaitingRecordingFile = false;
            if (uri != null) startRecording(uri);
            updateRecordingPanel();
        } else if (code >= IMPORT_PROJECT && code <= SHARE_PLUGIN) {
            finishJsonPicker(code, uri);
        } else if (code == SCREEN_CONSENT || code == OVERLAY_PERMISSION) {
            finishScreenRequest(code, result, data);
        }
    }

    private void pickMontage() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "application/mxf", "application/octet-stream", "image/jpeg", "image/png"})
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { DeviceGallery.launch(this,PICK_MONTAGE,GalleryIndex.VISUAL,Montage.PORTS,
                tr("New montage","Новый монтаж"),picker,false,30,0); }
        catch (android.content.ActivityNotFoundException error) {
            toast(tr("Android file picker is unavailable", "Системное окно выбора файлов недоступно"));
        }
    }

    private void importMontage(Intent result) {
        if (montageImport != null) return;
        List<Uri> files = new java.util.ArrayList<>();
        android.content.ClipData data = result.getClipData();
        if (data != null) {
            for (int i = 0; i < data.getItemCount(); i++) {
                Uri file = data.getItemAt(i).getUri();
                if (file != null) files.add(file);
            }
        } else if (result.getData() != null) files.add(result.getData());
        if (files.isEmpty() || files.size() > Montage.PORTS) {
            toast(tr("Choose between one and six files", "Выбери от одного до шести файлов"));
            return;
        }
        Dialog pending = prompt().icon(StudioIcon.Kind.MONTAGE).setTitle(tr("New montage", "Новый монтаж"))
                .setMessage(tr("Reading clip lengths and dimensions…", "Определяю длину и размер фрагментов…"))
                .setNegativeButton(tr("Cancel", "Отмена"), null).create();
        montageImport = pending;
        showImmersive(pending);
        Thread load = new Thread(() -> {
            try {
                MontageProject project = MontageImport.read(this, files);
                String text = TextProject.write(tr("Montage · ", "Монтаж · ") + project.document.find(project.montage.input(0)).label,
                        project.montage.id, project.document, project.settings);
                handler.post(() -> {
                    if (!pending.isShowing() || isDestroyed() || isFinishing() || montageImport != pending) return;
                    pending.dismiss();
                    try {
                        projectStore.importProject(text);
                        boolean temporary = false;
                        for (Uri file : files) {
                            if(DeviceGallery.storeUri(file))continue;
                            try { getContentResolver().takePersistableUriPermission(file, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                            catch (RuntimeException error) { temporary = true; }
                        }
                        enterEditor();
                        preview.seekToFrame(0);
                        showOutput(true, true);
                        editor.post(editor::fitGraph);
                        openMontage(document.find(project.montage.id));
                        if (temporary) toast(tr("Android granted temporary access. You may need to relink files later.",
                                "Android дал временный доступ. При повторном открытии может понадобиться выбрать файлы заново."));
                    } catch (IllegalArgumentException error) { toast(error.getMessage()); }
                });
            } catch (IOException | RuntimeException error) {
                handler.post(() -> {
                    if (!pending.isShowing() || isDestroyed() || isFinishing()) return;
                    pending.dismiss();
                    toast(error.getMessage() != null ? error.getMessage()
                            : tr("Cannot create montage", "Не удалось создать монтаж"));
                });
            }
        }, "TouchSensor-montage-import");
        pending.setOnDismissListener(ignored -> {
            load.interrupt();
            if (montageImport == pending) montageImport = null;
            hideSystemBars();
        });
        load.start();
    }

    private void openGlb(GraphDocument.Node node,Uri uri,boolean replace){
        String before=node.uri;
        new Thread(()->{
            try{
                GlbModel model=GlbModel.load(this,uri.toString(),replace);
                String filename=displayName(uri);
                handler.post(()->{
                    if(isDestroyed()||isFinishing()||document.find(node.id)!=node||!Objects.equals(before,node.uri))return;
                    if(replace){
                        try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
                        catch(SecurityException e){toast(tr("Temporary access. Pack the project for offline use.","Доступ временный. Собери архив проекта для переноса."));}
                        int selection = Math.round(node.value(0));
                        if (!Objects.equals(filename,node.label) || selection < 0 || selection >= model.names().length)
                            node.setValue(0,0);
                        node.uri=uri.toString();node.label=filename;onGraphChanged();
                        for(int i=0;i<2;i++)if(node.id.equals(inspectorIds[i]))showInspector(node,i);
                    }
                    showImmersive(prompt().setTitle(model.describe()).setItems(model.names(),(d,i)->{
                        if(document.find(node.id)!=node)return;
                        updateParameter(node,0,i);flushLiveChanges();
                        for(int slot=0;slot<2;slot++)if(node.id.equals(inspectorIds[slot]))showInspector(node,slot);
                    }).setNegativeButton(tr("Close","Закрыть"),null).create());
                });
            }catch(Exception e){handler.post(()->{if(!isDestroyed())toast(e.getMessage()==null?tr("Cannot open GLB","Не удалось открыть GLB"):e.getMessage());});}
        },"TouchSensor-GLB").start();
    }
    private void importMedia(GraphDocument.Node target,GraphDocument.Type kind,Uri source, Intent result) {
        GraphDocument graph=document;
        boolean template=result.getBooleanExtra(TemplateTrim.TEMPLATE,false);
        TemplateRange range=TemplateTrim.selection(result);
        if (!DeviceGallery.storeUri(source)) try {
            getContentResolver().takePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ex) {
            toast(tr("Temporary access to this file","Файл доступен только на время сеанса"));
        }
        int review=++mediaReview;
        Dialog busy=null;
        if(kind==GraphDocument.Type.AUDIO_FILE&&range!=null){
            busy=prompt().setTitle(tr("Preparing audio","Подготовка звука"))
                .setNegativeButton(tr("Cancel","Отмена"),(d,i)->mediaReview++)
                .setOnCancelListener(d->mediaReview++).create();
            showImmersive(busy);
        }
        Dialog status=busy;
        new Thread(()->{
            try{
                String file=displayName(source);
                if(!isSupportedMedia(kind,source,file))throw new IOException(kind==GraphDocument.Type.AUDIO_FILE?
                        tr("No readable audio track","Нет доступной аудиодорожки"):kind==GraphDocument.Type.IMAGE?
                        tr("Choose a supported photo","Выбери поддерживаемое фото"):tr("Choose a supported video","Выбери поддерживаемое видео"));
                Uri uri=kind==GraphDocument.Type.AUDIO_FILE&&range!=null?
                        ProjectMedia.audioCut(this,source,range,file,()->isDestroyed()||mediaReview!=review):source;
                handler.post(()->{
                    if(status!=null&&status.isShowing())status.dismiss();
                    if(isDestroyed()||isFinishing()||review!=mediaReview||graph!=document||home!=null
                            ||target!=null&&document.find(target.id)!=target)return;
                    GraphDocument.Node node=target==null?insertNode(kind,null):target;
                    ProjectMedia.videoRange(node,range);
                    applyMedia(node,uri,file);
                    if(template)findUnavailableProjectMedia();
                });
            }catch(Exception e){
                handler.post(()->{
                    if(status!=null&&status.isShowing())status.dismiss();
                    if(!isDestroyed()&&review==mediaReview){
                        toast(e.getMessage()==null?tr("Could not read media","Не удалось прочитать файл"):e.getMessage());
                        if(template&&graph==document&&home==null)findUnavailableProjectMedia();
                    }
                });
            }
        },"TouchSensor-import-media").start();
    }
    private void applyMedia(GraphDocument.Node node,Uri uri,String file) {
        node.uri = uri.toString();
        node.label = file;
        for (int panel = 0; panel < inspectors.length; panel++) {
            TextView name = inspectorMediaNames[panel];
            if (name != null && node.id.equals(inspectorIds[panel])) {
                name.setText(file);
                name.setVisibility(View.VISIBLE);
            }
        }
        editor.selectNode(node.id);
        if (document.previewId() == null) {
            document.setPreview(node.id);
        }
        onGraphChanged();
        preview.retryIfFailed();
    }

    boolean isSupportedMedia(GraphDocument.Type type, Uri uri, String name) {
        String lowercase = name.toLowerCase(Locale.ROOT);
        String mime;
        try {
            mime = getContentResolver().getType(uri);
        } catch (RuntimeException ex) {
            mime = null;
        }
        if (type == GraphDocument.Type.IMAGE) {
            return lowercase.endsWith(".webp") || "image/webp".equals(mime)
                    || Build.VERSION.SDK_INT>=28&&("image/heic".equals(mime)||"image/heif".equals(mime))
                    || Build.VERSION.SDK_INT>=31&&"image/avif".equals(mime)
                    || lowercase.endsWith(".png") || lowercase.endsWith(".jpg") || lowercase.endsWith(".jpeg")
                    || "image/png".equals(mime) || "image/jpeg".equals(mime);
        }
        if (type == GraphDocument.Type.AUDIO_FILE) {
            return containsAudioTrack(uri);
        }
        return lowercase.endsWith(".mkv") || lowercase.endsWith(".avi") || lowercase.endsWith(".mxf")
                || lowercase.endsWith(".webm") || lowercase.endsWith(".m4v")
                || "video/x-matroska".equals(mime) || "video/x-msvideo".equals(mime)
                || "application/mxf".equals(mime) || "video/webm".equals(mime)
                || lowercase.endsWith(".mp4") || lowercase.endsWith(".mov") || "video/mp4".equals(mime)
                || "video/quicktime".equals(mime) || "video/mov".equals(mime)
                || "video/x-quicktime".equals(mime);
    }

    private boolean containsAudioTrack(Uri uri) {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(this, uri, null);
            for (int track = 0; track < extractor.getTrackCount(); track++) {
                String codec = extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME);
                if (codec != null && codec.startsWith("audio/")) return true;
            }
        } catch (IOException | RuntimeException unreadable) {
            return false;
        } finally {
            extractor.release();
        }
        return false;
    }

    private void startLiveDevice(GraphDocument.Node node) {
        boolean camera = node.type == GraphDocument.Type.DEVICE_IN;
        if (camera) cameraNodeId = node.id;
        else microphoneNodeId = node.id;
        String permission = camera ? Manifest.permission.CAMERA : Manifest.permission.RECORD_AUDIO;
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{permission}, camera ? CAMERA_REQUEST : MICROPHONE_REQUEST);
        } else {
            reconcileLiveDevices();
            if (camera && node.value(4) >= .5f) liveInputs.retryCamera();
        }
        if (camera) {
            document.setPreview(node.id);
            onGraphChanged();
            showOutput(true, !outputVisible);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] granted) {
        super.onRequestPermissionsResult(requestCode, permissions, granted);
        if (requestCode == SCREEN_NOTIFICATIONS_REQUEST) {
            screenSystemRequest = false;
            if (pendingScreenAction == null || !openProjectId.equals(pendingScreenProject)) {
                clearScreenRequest();
                return;
            }
            try {
                checkOverlayPermission();
            } catch (RuntimeException error) {
                screenRequestError(error);
            }
            return;
        }
        if (requestCode != CAMERA_REQUEST && requestCode != MICROPHONE_REQUEST) return;
        if (granted.length > 0 && granted[0] == PackageManager.PERMISSION_GRANTED) {
            reconcileLiveDevices();
            preview.retryIfFailed();
        } else if (requestCode == CAMERA_REQUEST) {
            cameraNodeId = null;
            toast(tr("Camera access denied", "Доступ к камере отклонён"));
        } else {
            microphoneNodeId = null;
            toast(tr("Microphone access denied", "Доступ к микрофону отклонён"));
        }
    }

    private void syncGyro(){
        boolean active=false;
        if(document!=null&&editorResumed&&home==null)for(GraphDocument.Node n:document.nodes()){
            if(n.type==GraphDocument.Type.MATH_GYRO&&(n.value(0)>=.5f||n.binding(0)!=null)){active=true;break;}
        }
        PhoneMotion.INSTANCE.watch(this,active);
    }
    private void reconcileLiveDevices() {
        syncGyro();
        GraphDocument.Node camera = document.find(cameraNodeId);
        if (camera == null || camera.type != GraphDocument.Type.DEVICE_IN) {
            if (cameraNodeId != null) liveInputs.disableCamera();
            cameraNodeId = null;
        } else if (camera.value(4) < .5f) {
            liveInputs.disableCamera();
        } else if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            liveInputs.enableCamera(Math.round(camera.value(0)), Math.round(camera.value(1)),
                    camera.value(5) >= .5f, camera.value(6));
        }
        GraphDocument.Node microphone = document.find(microphoneNodeId);
        if (microphone == null || microphone.type != GraphDocument.Type.AUDIO_IN) {
            if (microphoneNodeId != null) liveInputs.disableMicrophone();
            microphoneNodeId = null;
        } else if (microphone.value(1) < .5f) {
            liveInputs.disableMicrophone();
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            liveInputs.enableMicrophone();
        }
    }

    private void stopLiveDevices() {
        PhoneMotion.INSTANCE.watch(this,false);
        cameraNodeId = null;
        microphoneNodeId = null;
        liveInputs.disableCamera();
        liveInputs.disableMicrophone();
    }

    String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String title = cursor.getString(0);
                if (title != null && !title.isEmpty()) {
                    return title;
                }
            }
        } catch (RuntimeException ignored) {
            // Some providers cannot return a display name for otherwise readable files.
        }
        String lastSegment = uri.getLastPathSegment();
        return lastSegment == null ? "Media" : lastSegment.substring(lastSegment.lastIndexOf('/') + 1);
    }

    private void beginExport() { beginExport(null); }

    private void beginExport(String nodeId) {
        if (recorder.isRunning() || awaitingRecordingFile || finishingRecording) {
            toast(tr("Finish recording the output first", "Сначала завершите запись вывода"));
            return;
        }
        if (ExportService.isRunning()) {
            openExportProgress();
            return;
        }
        GraphDocument.RenderPlan plan = nodeId == null ? document.resolvePreview() : document.resolve(nodeId);
        if (!plan.available()) {
            if (nodeId == null) showOutput(true, true);
            toast(nodeId == null ? tr("Select an output node first", "Сначала укажите ноду с результатом")
                    : tr("Connect a renderable TOP to Movie File Out", "Подключи TOP с изображением к Movie File Out"));
            return;
        }
        if (!canExport(plan)) return;
        if (nodeId != null && !nodeId.equals(document.previewId())) {
            document.setPreview(nodeId);
            onGraphChanged();
        }
        showExportOptions(false);
    }

    private boolean canExport(GraphDocument.RenderPlan plan) {
        if (plan.program == null || !plan.program.liveInput) return true;
        toast(plan.program.liveExportHint());
        return false;
    }

    private void showExportOptions(boolean recording) {
        RenderTrace.event(recording?"graph.record.menu":"graph.export.menu");
        dismissSettings();
        String key = recording ? "recording_" : "export_";
        ExportSettings last = loadExportSettings(key);
        LinearLayout content = dialogContent(recording ? tr("MP4 recording settings", "Настройки записи MP4") : tr("MP4 export", "Экспорт MP4"));
        EditText width = exportNumber(tr("Width, px", "Ширина, px"), recording ? last.width : projectSettings.width, tr("Auto", "Авто"));
        EditText height = exportNumber(tr("Height, px", "Высота, px"), recording ? last.height : projectSettings.height, tr("Auto", "Авто"));
        EditText fps = exportNumber("FPS", recording ? last.frameRate : projectSettings.frameRate,
                Integer.toString(defaultRecordingRate()));
        String bitrateText = last.bitrateBitsPerSecond == 0 ? "" : BigDecimal
                .valueOf(last.bitrateBitsPerSecond, 6).stripTrailingZeros().toPlainString();
        EditText bitrate = input(tr("Bit rate, Mbps", "Битрейт, Мбит/с"), bitrateText, true);
        bitrate.setHint(tr("Auto", "Авто"));
        if (recording) {
            LinearLayout presets = row();
            addExportPreset(presets, tr("Auto", "Авто"), width, height, 0, 0);
            addExportPreset(presets, "720p", width, height, 1280, 720);
            addExportPreset(presets, "1080p", width, height, 1920, 1080);
            addRow(content, presets, 9, -2);
            addFieldPair(content, tr("Width, px", "Ширина, px"), width, tr("Height, px", "Высота, px"), height);
            addFieldPair(content, "FPS", fps, tr("Bit rate, Mbps", "Битрейт, Мбит/с"), bitrate);
        } else {
            String summary = projectSettings.width + " × " + projectSettings.height + " · "
                    + projectSettings.frameRate + " FPS · " + projectSettings.durationFrames() + tr(" frames", " кадр.");
            addRow(content, label(summary, 13, false), 8, -2);
            TextView fit = label(tr("Fills the frame, cropping the edges if needed.",
                    "Заполняет кадр, при необходимости обрезая края."), 12, false);
            fit.setTextColor(mutedColor());
            addRow(content, fit, 5, -2);
            addRow(content, button(tr("Change in project settings", "Изменить в настройках проекта"), false, false,
                    this::showProjectSettings), 6, dp(37));
            addField(content, tr("Bit rate, Mbps", "Битрейт, Мбит/с"), bitrate);
        }

        LinearLayout codecs = row();
        ExportSettings.Codec[] selectedCodec = {last.codec};
        TextView h264 = button(ExportSettings.Codec.H264.label,
                last.codec == ExportSettings.Codec.H264, false, () -> { });
        TextView h265 = button(ExportSettings.Codec.H265.label,
                last.codec == ExportSettings.Codec.H265, false, () -> { });
        h264.setOnClickListener(view -> {
            selectedCodec[0] = ExportSettings.Codec.H264;
            styleButton(h264, true, false);
            styleButton(h265, false, false);
        });
        h265.setOnClickListener(view -> {
            selectedCodec[0] = ExportSettings.Codec.H265;
            styleButton(h264, false, false);
            styleButton(h265, true, false);
        });
        addWeighted(codecs, h264, dp(38), 0);
        addWeighted(codecs, h265, dp(38), 6);
        addRow(content, label(tr("Codec", "Кодек"), 12, false), 9, -2);
        addRow(content, codecs, 4, -2);

        Switch audio = setting(content, tr("Include audio in MP4", "Включить звук в MP4"), last.includeAudio, null);
        Switch turbo = recording ? null : setting(content, tr("Turbo export", "Турбоэкспорт"), last.turbo, null);
        if (turbo != null) {
            TextView description = label(tr("Pauses the output window, enables optimized processing, and updates export thumbnails less often.",
                    "Приостанавливает окно вывода, включает оптимизацию и реже обновляет миниатюру экспорта."), 12, false);
            description.setTextColor(mutedColor());
            addRow(content, description, 4, -2);
        }
        Switch optimized = recording ? null : setting(content, tr("Optimized export", "Оптимизированный экспорт"), last.optimized, null);
        Switch suspendCards = recording ? null : setting(content,
                tr("Pause node previews during export", "Отключать превью карточек на время экспорта"), last.suspendNodePreviews, null);
        boolean automatic = exportFolder.tree() != null;
        TextView path = label(automatic ? tr("Folder · ", "Папка · ") + exportFolder.name()
                : tr("Ask where to save each file", "Каждый раз спрашивать, куда сохранить"), 12, false);
        path.setTextColor(mutedColor());
        path.setMaxLines(2);
        path.setEllipsize(TextUtils.TruncateAt.END);
        addRow(content, path, 10, -2);
        java.util.function.Consumer<Boolean> saveChoice=extended->{
            ExportSettings settings;
            try {
                int rate = optionalInteger(fps);
                String bits = normalizedNumber(bitrate.getText().toString());
                int bitrateBps = bits.isEmpty() ? 0 : new BigDecimal(bits).movePointRight(6).intValueExact();
                settings = new ExportSettings(optionalInteger(width), optionalInteger(height), rate,
                        selectedCodec[0], bitrateBps, audio.isChecked(), last.stillDurationMs,
                        optimized == null || optimized.isChecked(), suspendCards == null || suspendCards.isChecked(),
                        turbo != null && turbo.isChecked());
            } catch (NumberFormatException | ArithmeticException error) {
                toast(tr("Check the resolution, frame rate, bit rate, and duration", "Проверьте разрешение, FPS, битрейт и длительность"));
                return;
            } catch (IllegalArgumentException error) {
                toast(error.getMessage());
                return;
            }
            saveExportSettings(settings, key);
            dismissSettings();
            if (recording) updateRecordingPanel();
            else if(extended)specialExport(settings);
            else chooseExportDestination();
        };
        if(!recording){
            addRow(content,button(DeliveryPanel.label(),false,false,()->saveChoice.accept(true)),10,dp(42));
            TextView other=label(DeliveryPanel.hint(),12,false);other.setTextColor(mutedColor());
            addRow(content,other,5,-2);
        }
        TextView saveButton = button(recording ? tr("Save", "Сохранить")
                : automatic ? tr("Export MP4", "Экспортировать MP4") : tr("Choose file", "Выбрать файл"), true, false, () ->saveChoice.accept(false));
        settingsDialog = showDialog(content, saveButton);
    }

    private void addExportPreset(LinearLayout row, String title, EditText width, EditText height,
                                 int presetWidth, int presetHeight) {
        TextView preset = button(title, false, false, () -> {
            width.setText(presetWidth == 0 ? "" : Integer.toString(presetWidth));
            height.setText(presetHeight == 0 ? "" : Integer.toString(presetHeight));
        });
        addWeighted(row, preset, dp(36), row.getChildCount() == 0 ? 0 : 6);
    }

    private EditText exportNumber(String label, int value, String hint) {
        EditText field = input(label, value == 0 ? "" : Integer.toString(value), true);
        field.setHint(hint);
        return field;
    }

    private void addFieldPair(LinearLayout content, String left, EditText leftField,
                              String right, EditText rightField) {
        LinearLayout fields = row();
        LinearLayout first = column();
        LinearLayout second = column();
        addField(first, left, leftField);
        addField(second, right, rightField);
        addWeighted(fields, first, -2, 0);
        addWeighted(fields, second, -2, 7);
        addRow(content, fields, 0, -2);
    }

    void addWeighted(LinearLayout row, View view, int height, int margin) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, height, 1);
        size.leftMargin = dp(margin);
        row.addView(view, size);
    }

    private int optionalInteger(EditText field) {
        String number = normalizedNumber(field.getText().toString());
        return number.isEmpty() ? 0 : Integer.parseInt(number);
    }

    private ExportSettings loadExportSettings() {
        return loadExportSettings("export_");
    }

    private ExportSettings loadExportSettings(String key) {
        try {
            return new ExportSettings(preferences.getInt(key + "width", 0),
                    preferences.getInt(key + "height", 0), preferences.getInt(key + "fps", 0),
                    ExportSettings.Codec.valueOf(preferences.getString(key + "codec", "H264")),
                    preferences.getInt(key + "bitrate", 0), preferences.getBoolean(key + "audio", true),
                    preferences.getLong(key + "still_ms", ExportSettings.DEFAULT_STILL_DURATION_MS),
                    preferences.getBoolean(key + "optimized", true), preferences.getBoolean(key + "suspend_cards", true),
                    preferences.getBoolean(key + "turbo", false));
        } catch (IllegalArgumentException invalidSettings) {
            return ExportSettings.DEFAULT;
        }
    }

    private void saveExportSettings(ExportSettings settings, String key) {
        preferences.edit().putInt(key + "width", settings.width).putInt(key + "height", settings.height)
                .putInt(key + "fps", settings.frameRate).putString(key + "codec", settings.codec.name())
                .putInt(key + "bitrate", settings.bitrateBitsPerSecond)
                .putBoolean(key + "audio", settings.includeAudio)
                .putBoolean(key + "optimized", settings.optimized)
                .putBoolean(key + "suspend_cards", settings.suspendNodePreviews)
                .putBoolean(key + "turbo", settings.turbo)
                .putLong(key + "still_ms", settings.stillDurationMs).apply();
    }

    private void chooseExportDestination() {
        if (!canExport(document.resolvePreview())) return;
        prepareMp4(false);
    }

    private void openRecordingPanel() {
        if (recordingPanel == null) {
            recordingPanel = row();
            recordingPanel.setGravity(Gravity.CENTER_VERTICAL);
            recordingPanel.setPadding(dp(9), dp(5), dp(5), dp(5));
            recordingPanel.setBackground(card());
            recordingPanel.setElevation(dp(12));

            recordingClock = label(tr("Recording", "Запись"), 12, true);
            recordingClock.setGravity(Gravity.CENTER);
            recordingClock.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
            recordingPanel.addView(recordingClock, new LinearLayout.LayoutParams(0, dp(36), .8f));
            recordingAction = button(tr("Start", "Начать"), true, false, () -> {
                if (recorder.isRunning()) stopRecording();
                else chooseRecordingDestination();
            });
            recordingOptions = iconButton(StudioIcon.Kind.SLIDERS, tr("MP4 recording settings", "Настройки записи MP4"),
                    () -> showExportOptions(true));
            recordingClose = iconButton(StudioIcon.Kind.CLOSE, tr("Close recording panel", "Закрыть панель записи"),
                    this::closeRecordingPanel);
            recordingAction.setSingleLine(true);
            recordingAction.setEllipsize(TextUtils.TruncateAt.END);
            for (View control : Arrays.asList(recordingAction, recordingOptions, recordingClose)) {
                boolean action = control == recordingAction;
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(action ? 0 : dp(41), dp(37),
                        action ? 1.2f : 0);
                control.setPadding(dp(3), 0, dp(3), 0);
                size.leftMargin = dp(4);
                recordingPanel.addView(control, size);
            }
            workspace.addView(recordingPanel, bottomCenterArea());
            reveal(recordingPanel, 0, 15);
            timeline.setVisibility(View.GONE);
        }
        updateRecordingPanel();
    }

    private void closeRecordingPanel() {
        if (recordingPanel == null || recorder.isRunning() || awaitingRecordingFile || finishingRecording) return;
        handler.removeCallbacks(recordingTick);
        dismissSurface(recordingPanel, 0, 14);
        timeline.setVisibility(View.VISIBLE);
        reveal(timeline, 0, 12);
        recordingPanel = null;
        recordingClock = null;
        recordingAction = null;
        recordingOptions = null;
        recordingClose = null;
    }

    private void updateRecordingPanel() {
        handler.removeCallbacks(recordingTick);
        if (recordingPanel == null) return;
        boolean running = recorder.isRunning();
        boolean busy = running || finishingRecording || awaitingRecordingFile;
        long time = recorder.elapsedMs() / 1_000;
        String clock = busy && !awaitingRecordingFile
                ? String.format(Locale.ROOT, "%02d:%02d", time / 60, time % 60) : tr("Recording", "Запись");
        if (!clock.contentEquals(recordingClock.getText())) recordingClock.setText(clock);
        String action = finishingRecording ? tr("Saving…", "Сохранение…") : running ? tr("Stop", "Стоп") : tr("Start", "Начать");
        boolean enabled = !finishingRecording && !awaitingRecordingFile;
        if (!action.contentEquals(recordingAction.getText()) || recordingAction.isEnabled() != enabled) {
            recordingAction.setText(action);
            recordingAction.setEnabled(enabled);
            styleButton(recordingAction, !busy, running && !finishingRecording);
        }
        recordingOptions.setVisibility(busy ? View.GONE : View.VISIBLE);
        recordingClose.setVisibility(busy ? View.GONE : View.VISIBLE);
        if (running && !finishingRecording) handler.postDelayed(recordingTick, 200);
    }

    private void chooseRecordingDestination() {
        if (awaitingRecordingFile || finishingRecording || recorder.isRunning()) return;
        if (ExportService.isRunning()) {
            toast(tr("Wait for the export to finish", "Дождитесь завершения экспорта"));
            return;
        }
        flushLiveChanges();
        showOutput(true, !outputVisible);
        if (!document.resolvePreview().available()) {
            toast(tr("Select an output node first", "Сначала укажите ноду с результатом"));
            return;
        }
        prepareMp4(true);
    }

    private void prepareMp4(boolean recording) {
        if (preparingMp4 != null) return;
        if (choosingFolder) {
            toast(tr("Please wait while the folder is verified", "Дождись окончания проверки папки"));
            return;
        }
        Uri folder = exportFolder.tree();
        String target = document.previewId();
        String name = ExportFolder.filename(document.previewName(), recording, System.currentTimeMillis());
        if (folder == null) {
            pickMp4(recording, target, name);
            return;
        }
        String project = openProjectId;
        Dialog progress = prompt().icon(StudioIcon.Kind.EXPORT).setTitle(tr("Preparing MP4", "Подготовка MP4"))
                .setMessage(exportFolder.name() + " / " + name)
                .setNegativeButton(tr("Cancel", "Отмена"), null).create();
        preparingMp4 = progress;
        showImmersive(progress);
        progress.setOnDismissListener(ignored -> {
            if (preparingMp4 == progress) preparingMp4 = null;
            hideSystemBars();
        });
        new Thread(() -> {
            Uri created = null;
            try {
                created = exportFolder.create(folder, name);
            } catch (IOException | RuntimeException failure) {
                Log.w("TouchSensorExport", "Folder unavailable", failure);
            }
            Uri file = created;
            handler.post(() -> {
                boolean eligible = progress.isShowing() && preparingMp4 == progress && !isDestroyed()
                        && !isFinishing() && editorResumed && home == null && project.equals(openProjectId)
                        && !ExportService.isRunning() && !recorder.isRunning() && !finishingRecording;
                if (preparingMp4 == progress) preparingMp4 = null;
                if (progress.isShowing()) progress.dismiss();
                if (!eligible) {
                    if (file != null) ExportService.discardDocument(this, file);
                } else if (file == null) {
                    toast(tr("Folder unavailable. Choose a file for this save.",
                            "Папка недоступна. Выбери файл для этого сохранения."));
                    pickMp4(recording, target, name);
                } else if (recording) startRecording(file);
                else performExport(target, file, loadExportSettings());
            });
        }, "TouchSensor-create-mp4").start();
    }

    private void pickMp4(boolean recording, String target, String filename) {
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("video/mp4");
        picker.putExtra(Intent.EXTRA_TITLE, filename);
        picker.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (recording) {
            awaitingRecordingFile = true;
            updateRecordingPanel();
        } else pendingExportId = target;
        try {
            startActivityForResult(picker, recording ? CREATE_RECORDING : CREATE_EXPORT);
        } catch (android.content.ActivityNotFoundException error) {
            awaitingRecordingFile = false;
            pendingExportId = null;
            if (recording) updateRecordingPanel();
            toast(tr("No system file save dialog is available", "Системное приложение сохранения файлов недоступно"));
        }
    }

    private void startRecording(Uri destination) {
        if (recorder.isRunning() || finishingRecording || ExportService.isRunning()) return;
        openRecordingPanel();
        showOutput(true, !outputVisible);
        ExportSettings saved = loadExportSettings("recording_");
        int fps = saved.frameRate == 0 ? defaultRecordingRate() : saved.frameRate;
        ExportSettings settings = new ExportSettings(saved.width, saved.height, fps, saved.codec,
                saved.bitrateBitsPerSecond, saved.includeAudio, saved.stillDurationMs);
        Uri audioUri = saved.includeAudio ? preview.playingAudioUri() : null;
        GraphDocument.AudioRoute audioRoute = audioUri == null ? null : document.resolveAudioRoute();
        LiveRecording.AudioSource audio = audioUri == null ? null
                : new LiveRecording.AudioSource(audioUri, preview.playingAudioPosition(), true, preview.playingAudioGain(),
                        audioRoute == null ? 1f : audioRoute.speed);
        recorder.start(destination, settings, preview::captureFrame, audio, new LiveRecording.Listener() {
            @Override
            public void onAudioUnavailable(String reason) {
                if (!isDestroyed()) toast(reason);
            }

            @Override
            public void onCompleted() {
                finishRecording(tr("Recording saved", "Запись сохранена"));
            }

            @Override
            public void onError(String message) {
                finishRecording(message);
            }
        });
        updateRecordingPanel();
    }

    private int defaultRecordingRate() {
        return previewRate == 0 ? DEFAULT_RECORDING_RATE : previewRate;
    }

    private void stopRecording() {
        if (!recorder.isRunning() || finishingRecording) return;
        finishingRecording = true;
        recorder.stop();
        updateRecordingPanel();
    }

    private void finishRecording(String message) {
        finishingRecording = false;
        if (!isDestroyed()) {
            updateRecordingPanel();
            toast(message);
        }
    }

    private void performExport(String nodeId, Uri destination, ExportSettings settings) {
        try {
            flushLiveChanges();
            observedExportId = ExportService.start(this, document, nodeId, destination, settings, projectSettings);
            openExportProgress();
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                    && !preferences.getBoolean("requested_export_notifications", false)) {
                preferences.edit().putBoolean("requested_export_notifications", true).apply();
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS_REQUEST);
            }
        } catch (RuntimeException error) {
            toast(error.getMessage() == null ? tr("Could not start export", "Не удалось начать экспорт") : error.getMessage());
        }
    }

    private void openExportProgress() {
        closeExport();
        ExportService.Snapshot snapshot = ExportService.snapshot();
        LinearLayout panel = dialogContent(snapshot.turbo ? tr("Turbo export", "Турбоэкспорт")
                : tr("Export video", "Экспорт видео"), this::closeExport);
        exportProgress = label(tr("Preparing…", "Подготовка…"), 14, true);
        addRow(panel, exportProgress, 9, -2);
        exportProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        exportProgressBar.setMax(100);
        exportProgressBar.setProgressTintList(ColorStateList.valueOf(accentColor()));
        exportProgressBar.setProgressBackgroundTintList(ColorStateList.valueOf(palette().primaryContainer()));
        exportProgressBar.setIndeterminateTintList(ColorStateList.valueOf(accentColor()));
        exportProgressBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addRow(panel, exportProgressBar, 6, dp(7));
        exportEstimate = label("", 13, true);
        exportEstimate.setTextColor(accentColor());
        exportEstimate.setVisibility(View.GONE);
        addRow(panel, exportEstimate, 6, -2);
        exportPreview = new ImageView(this);
        exportPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        exportPreview.setBackground(shape(palette().preview(), 0, 14));
        exportPreview.setClipToOutline(true);
        exportPreview.setContentDescription(tr("Rendered export frame", "Кадр из рендера экспорта"));
        exportPreview.setVisibility(View.GONE);
        addRow(panel, exportPreview, 8, dp(104));
        exportPreviewFrame = label("", 11, false);
        exportPreviewFrame.setTextColor(mutedColor());
        exportPreviewFrame.setVisibility(View.GONE);
        addRow(panel, exportPreviewFrame, 4, -2);
        LinearLayout actions = row();
        addWeighted(actions, button(tr("Minimize", "Свернуть"), true, false, this::closeExport), dp(40), 0);
        if(ExportService.canPause())addWeighted(actions,button(tr("Pause","Пауза"),false,false,()->ExportService.pause(this)),dp(40),6);
        addWeighted(actions, button(tr("Cancel", "Отмена"), false, true, () -> ExportService.cancel(this)), dp(40), 6);
        observedExportId = snapshot.jobId;
        exportDialog = showDialog(panel, actions);
        exportDialog.setOnDismissListener(dismissed -> {
            if (exportDialog == dismissed) clearExportDialog();
            hideSystemBars();
        });
        showExportProgress();
    }

    private void showExportProgress() {
        handler.removeCallbacks(exportProgressTick);
        ExportService.Snapshot snapshot = ExportService.snapshot();
        boolean running = snapshot.state == ExportService.State.RUNNING;
        boolean suspend = running && snapshot.suspendNodePreviews;
        if (exportCardsSuspended != suspend) {
            exportCardsSuspended = suspend;
            nodePreviews.setExportSuspended(suspend);
            editor.setPreviewProvider(showThumbnails && !suspend ? nodePreviews : null);
        }
        boolean suspendOutput = running && snapshot.turbo;
        if (turboOutputSuspended != suspendOutput) {
            turboOutputSuspended = suspendOutput;
            if (suspendOutput) preview.suspendForTurboExport();
            preview.setVisibility(suspendOutput ? View.GONE : View.VISIBLE);
            turboOutputNotice.setVisibility(suspendOutput ? View.VISIBLE : View.GONE);
            if (!suspendOutput) preview.setActive(outputVisible && home == null);
        }
        updateExportBadge(exportBadge, snapshot);
        updateExportBadge(homeExportBadge, snapshot);
        if (running) {
            observedExportId = snapshot.jobId;
            if (exportDialog != null) {
                String phase = switch (snapshot.phase) {
                    case PREPARING -> tr("Preparing", "Подготовка");
                    case RENDERING -> tr("Rendering", "Рендер");
                    case ENCODING -> tr("Encoding", "Кодирование");
                    case SAVING -> tr("Saving", "Сохранение");
                    case COMPLETE -> tr("Finishing", "Завершение");
                };
                String status = (snapshot.message==null?phase:snapshot.message) + " · " + exportFrameText(snapshot);
                if (snapshot.progress >= 0) status += " · " + snapshot.progress + "%";
                if (!status.contentEquals(exportProgress.getText())) exportProgress.setText(status);
                boolean indeterminate = snapshot.progress < 0;
                if (exportProgressBar.isIndeterminate() != indeterminate) {
                    exportProgressBar.setIndeterminate(indeterminate);
                }
                if (!indeterminate && exportProgressBar.getProgress() != snapshot.progress) {
                    exportProgressBar.setProgress(snapshot.progress);
                }
                String estimate = ExportService.estimateLabel(snapshot);
                if (estimate == null && (snapshot.phase == ExportProgress.Phase.RENDERING
                        || snapshot.phase == ExportProgress.Phase.ENCODING)) {
                    estimate = tr("Estimating time…", "Оцениваем оставшееся время…");
                }
                exportEstimate.setVisibility(estimate == null ? View.GONE : View.VISIBLE);
                if (estimate != null && !estimate.contentEquals(exportEstimate.getText())) {
                    exportEstimate.setText(estimate);
                }
                if (snapshot.preview != null && snapshot.preview != shownExportPreview) {
                    shownExportPreview = snapshot.preview;
                    exportPreview.setImageBitmap(snapshot.preview);
                    exportPreview.setVisibility(View.VISIBLE);
                    exportPreviewFrame.setText(String.format(AppLanguage.locale(), tr("Preview of frame %,d", "Превью кадра %,d"), snapshot.previewFrame));
                    exportPreviewFrame.setVisibility(View.VISIBLE);
                }
            }
            handler.postDelayed(exportProgressTick, 250);
        } else if (observedExportId != 0 && snapshot.jobId == observedExportId) {
            observedExportId = 0;
            closeExport();
            if (snapshot.message != null) toast(snapshot.message);
        }
    }

    private void updateExportBadge(TextView badge, ExportService.Snapshot snapshot) {
        if (badge == null) return;
        boolean running = snapshot.state == ExportService.State.RUNNING;
        badge.setVisibility(running ? View.VISIBLE : View.GONE);
        if (running) {
            String text = tr("Export · ", "Экспорт · ") + exportFrameText(snapshot);
            if (!text.contentEquals(badge.getText())) badge.setText(text);
        }
    }

    private String exportFrameText(ExportService.Snapshot snapshot) {
        if (snapshot.totalFrames > 0) {
            return String.format(AppLanguage.locale(), tr("frame %,d / %,d", "кадр %,d / %,d"), snapshot.frame, snapshot.totalFrames);
        }
        return snapshot.frame > 0 ? String.format(AppLanguage.locale(), tr("frame %,d", "кадр %,d"), snapshot.frame) : tr("waiting for a frame", "ожидание кадра");
    }

    private void closeExport() {
        if (exportDialog != null) {
            Dialog dialog = exportDialog;
            clearExportDialog();
            dialog.dismiss();
        }
    }

    private void clearExportDialog() {
        exportDialog = null;
        exportProgress = null;
        exportProgressBar = null;
        exportEstimate = null;
        exportPreview = null;
        exportPreviewFrame = null;
        shownExportPreview = null;
    }

    private Dialog showDialog(LinearLayout content) {
        return showDialog(content, null);
    }

    private Dialog showDialog(LinearLayout content, View footer) {
        LinearLayout panel = column();
        if(content.getChildCount()>0 && content.getChildAt(0) instanceof LinearLayout header){
            content.removeView(header);
            header.setPadding(dp(12),dp(5),dp(6),dp(4));
            panel.addView(header,-1,-2);
            content.setPadding(dp(12),0,dp(12),dp(10));
        }
        ScrollView body = dialogScroll(content);
        panel.addView(body, new LinearLayout.LayoutParams(-1, -2, 1f));
        if(footer!=null){
            LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(-1, dp(42));
            action.setMargins(dp(12), dp(3), dp(12), dp(10));
            panel.addView(footer, action);
        }
        return showPanelDialog(panel, false);
    }

    ScrollView dialogScroll(View content) {
        ScrollView scroll = new ScrollView(new ContextThemeWrapper(this,
                light ? android.R.style.Theme_Material_Light : android.R.style.Theme_Material));
        scroll.setScrollbarFadingEnabled(true);
        scroll.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    StudioDialog.Builder prompt() {
        return new StudioDialog.Builder(this);
    }

    private Dialog showPanelDialog(View panel, boolean fillHeight) {
        return showPanelDialog(panel, fillHeight, false);
    }

    int dialogTheme() {
        return light ? android.R.style.Theme_Material_Light_Dialog : android.R.style.Theme_Material_Dialog;
    }

    private Dialog showPanelDialog(View panel, boolean fillHeight, boolean wide) {
        Dialog dialog = new Dialog(this, dialogTheme());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        arrangeDialog(dialog, panel, fillHeight, wide, false);
        showImmersive(dialog);
        return dialog;
    }

    void arrangeDialog(Dialog dialog, View panel, boolean fillHeight, boolean wide, boolean centered) {
        FrameLayout area = new FrameLayout(this);
        area.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        area.setOnClickListener(view -> dialog.cancel());
        panel.setClickable(true);
        panel.setBackground(card());
        panel.setClipToOutline(true);
        panel.setElevation(dp(8));
        int displayWidth = workspace.getWidth() > 0 ? workspace.getWidth()
                : getResources().getDisplayMetrics().widthPixels;
        int edge = dp(9);
        int safeWidth = displayWidth - workspace.getPaddingLeft() - workspace.getPaddingRight();
        int panelWidth = Math.max(1, Math.min(dp(wide ? 940 : centered ? 414 : 376), safeWidth - edge - dp(10)));
        FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(panelWidth, fillHeight ? -1 : -2,
                wide || centered ? Gravity.CENTER : Gravity.END | Gravity.CENTER_VERTICAL);
        size.setMargins(dp(10), dp(8), edge, dp(8));
        area.addView(panel, size);
        dialog.setContentView(area);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setDimAmount(centered ? .4f : light ? .18f : .24f);
            int transition = centered || wide ? R.style.PromptMotion : R.style.PanelMotion;
            window.setWindowAnimations(motionEnabled() ? transition : 0);
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
                area.setOnApplyWindowInsetsListener((view, insets) -> {
                    android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.displayCutout()
                            | WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                    area.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                    return insets;
                });
            } else {
                resizeLegacyDialogAroundIme(area);
            }
        }
        area.post(area::requestApplyInsets);
    }

    private void resizeLegacyDialogAroundIme(View area) {
        Rect visible = new Rect();
        int[] origin = new int[2];
        area.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            area.getWindowVisibleDisplayFrame(visible);
            if (visible.isEmpty()) return;
            area.getLocationOnScreen(origin);
            int left = Math.max(0, visible.left - origin[0]);
            int top = Math.max(0, visible.top - origin[1]);
            int right = Math.max(0, origin[0] + area.getWidth() - visible.right);
            int bottom = Math.max(0, origin[1] + area.getHeight() - visible.bottom);
            if (left != area.getPaddingLeft() || top != area.getPaddingTop()
                    || right != area.getPaddingRight() || bottom != area.getPaddingBottom()) {
                area.setPadding(left, top, right, bottom);
            }
        });
    }

    void showImmersive(Dialog dialog) {
        Window window = dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            hideSystemBars(window);
            decor.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
                if (focused) hideSystemBars(window);
            });
            if (!decor.isAttachedToWindow()) {
                decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View view) {
                        view.removeOnAttachStateChangeListener(this);
                        hideSystemBars(window);
                    }

                    @Override public void onViewDetachedFromWindow(View view) { }
                });
            }
        }
        dialog.setOnDismissListener(ignored -> hideSystemBars());
        try {
            dialog.show();
            hideSystemBars(window);
        } finally {
            if (window != null) window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    private LinearLayout dialogContent(String title) {
        return dialogContent(title, null);
    }

    private LinearLayout dialogContent(String title, Runnable onClose) {
        return dialogContent(title, onClose, null);
    }

    private LinearLayout dialogContent(String title, Runnable onClose, GraphDocument.Category group) {
        LinearLayout content = column();
        content.setPadding(dp(12), dp(6), dp(12), dp(9));
        content.setFocusableInTouchMode(true);
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label(title, 17, true);
        if (group != null) leading(heading, StudioIcon.Kind.valueOf(group.name()), TouchSensorTheme.family(group, light));
        heading.setMaxLines(2);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        addWeighted(header, heading, -2, 0);
        header.addView(iconButton(StudioIcon.Kind.CLOSE, tr("Close", "Закрыть"),
                onClose == null ? this::dismissSettings : onClose), new LinearLayout.LayoutParams(dp(40), dp(40)));
        content.addView(header, new LinearLayout.LayoutParams(-1, -2));
        return content;
    }

    private void addField(LinearLayout content, String title, EditText input) {
        TextView label = label(title, 12, false);
        label.setTextColor(mutedColor());
        addRow(content, label, 7, -2);
        addRow(content, input, 3, dp(38));
    }

    EditText input(String description, String value, boolean numeric) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setContentDescription(description);
        field.setTextSize(14 * uiScale);
        field.setSelectAllOnFocus(true);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        if (numeric) {
            field.setKeyListener(DigitsKeyListener.getInstance("0123456789+-.,−eE"));
            field.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                    | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        } else {
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        }
        styleField(field);
        field.setText(value);
        return field;
    }

    private boolean motionEnabled() {
        return motion && (Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled());
    }

    private void reveal(View view, int fromX, int fromY) {
        view.animate().cancel();
        boolean animate = motionEnabled();
        view.setAlpha(animate ? .08f : 1f);
        view.setTranslationX(animate ? dp(fromX) : 0);
        view.setTranslationY(animate ? dp(fromY) : 0);
        if (animate) view.animate().alpha(1f).translationX(0).translationY(0).setDuration(172)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
    }

    // Detach immediately so an outgoing surface cannot intercept input or remove its replacement.
    private void dismissSurface(View surface, int toX, int toY) {
        surface.animate().cancel();
        if (motionEnabled() && surface.isShown() && surface.isLaidOut() && !isFinishing()) {
            android.view.animation.AnimationSet exit = new android.view.animation.AnimationSet(true);
            exit.addAnimation(new android.view.animation.AlphaAnimation(1f, 0f));
            exit.addAnimation(new android.view.animation.TranslateAnimation(0, dp(toX), 0, dp(toY)));
            exit.setDuration(112);
            exit.setInterpolator(new android.view.animation.AccelerateInterpolator());
            surface.startAnimation(exit);
        }
        workspace.removeView(surface);
    }

    private void leading(TextView view, StudioIcon.Kind kind, int color) {
        view.setCompoundDrawablePadding(dp(9));
        view.setCompoundDrawablesRelative(new StudioIcon(kind, color, dp(19)), null, null, null);
    }

    ImageButton iconButton(StudioIcon.Kind kind, String description, Runnable action) {
        ImageButton control = new ImageButton(this);
        control.setImageDrawable(new StudioIcon(kind, textColor(), dp(21)));
        control.setContentDescription(description);
        control.setPadding(0, 0, 0, 0);
        control.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        control.setBackground(ripple(palette().surfaceContainer(), 0, 10));
        StudioSurfaces.describe(control,description);
        control.setOnClickListener(view -> action.run());
        return control;
    }

    private void styleField(EditText field) {
        field.setTextColor(textColor());
        field.setHintTextColor(mutedColor());
        field.setPadding(dp(11), 0, dp(11), 0);
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_focused}, shape(inputColor(), accentColor(), 10));
        background.addState(new int[0], shape(inputColor(), borderColor(), 10));
        field.setBackground(background);
    }

    TextView button(String title, boolean primary, boolean destructive, Runnable action) {
        TextView button = label(title, 13, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(9), 0, dp(9), 0);
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        styleButton(button, primary, destructive);
        return button;
    }

    private void styleButton(TextView view, boolean primary, boolean destructive) {
        TouchSensorTheme.Palette colors = palette();
        view.setTextColor(primary ? colors.onPrimary() : destructive ? colors.onErrorContainer() : textColor());
        int fill = primary ? colors.primary() : destructive ? colors.errorContainer() : colors.surfaceContainer();
        view.setBackground(ripple(fill, 0, 10));
    }

    TextView label(String value, int size, boolean medium) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size * uiScale);
        view.setTextColor(textColor());
        view.setIncludeFontPadding(false);
        if (medium) {
            view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        return view;
    }

    private int textColor() {
        return palette().onSurface();
    }

    private int mutedColor() {
        return palette().onSurfaceVariant();
    }

    private int inputColor() {
        return palette().input();
    }

    private int borderColor() {
        return palette().outline();
    }

    private int accentColor() {
        return palette().primary();
    }

    private GradientDrawable card() {
        return shape(palette().surface(), borderColor(), 16);
    }

    private GradientDrawable controlSurface() {
        return shape(palette().surface(), borderColor(), 13);
    }

    TouchSensorTheme.Palette palette() {
        return TouchSensorTheme.palette(light);
    }

    GradientDrawable shape(int fill, int border, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(radius));
        shape.setColor(fill);
        if (border != 0) {
            shape.setStroke(Math.max(1,dp(.68f)), border);
        }
        return shape;
    }

    RippleDrawable ripple(int fill, int border, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(palette().ripple()),
                shape(fill, border, radius), shape(Color.WHITE, 0, radius));
    }

    private String number(float value) {
        return new BigDecimal(Float.toString(value)).stripTrailingZeros().toPlainString();
    }

    LinearLayout row() {
        return new LinearLayout(this);
    }

    LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    void addRow(LinearLayout parent, View child, int margin, int height) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, height);
        size.topMargin = dp(margin);
        parent.addView(child, size);
    }

    int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density * uiScale);
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        ScreenSessionService.addStatusListener(screenStatusListener);
        updateScreenStatuses();
        liveInputs.onHostStart();
        reconcileLiveDevices();
        showExportProgress();
        if (montageEditor == null) nodePreviews.onHostStart();
        else montageEditor.onStart();
        preview.onHostStart();
        refreshScreenStillSources();
        for (GraphDocument.Node node : document.nodes()) {
            if (isNetworkNode(node.type) && TopHttpSources.active(node.id)) activeNetworkNodes.add(node.id);
        }
        updateNetworkStatuses();
        updateTimeline();
    }

    @Override
    protected void onStop() {
        ScreenSessionService.removeStatusListener(screenStatusListener);
        flushLiveChanges();
        liveInputs.onHostStop();
        if (montageEditor != null) montageEditor.onStop();
        nodePreviews.onHostStop();
        preview.onHostStop();
        if (!awaitingRecordingFile) {
            if (recorder.isRunning()) {
                TopProgram program = document.resolvePreview().program;
                if (program != null && program.networkInput) {
                    stopRecording();
                    toast(tr("Recording ended because TouchSensor moved to the background",
                            "Запись завершена, потому что TouchSensor перешёл в фон"));
                }
            }
            stopNetworkNodes();
        }
        handler.removeCallbacks(networkStatusTick);
        handler.removeCallbacks(timelineTick);
        handler.removeCallbacks(exportProgressTick);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        flushLiveChanges();
        super.onSaveInstanceState(state);
        state.putString("pending_media", pendingMediaId);
        state.putString("archive_id",archiveProject);state.putBoolean("archive_timeline",archiveTimeline);
        state.putString("pending_export", pendingExportId);
        state.putBoolean("output_visible", outputVisible);
        state.putStringArray("inspected_nodes", inspectorIds.clone());
        state.putString("active_camera_node", cameraNodeId);
        state.putString("active_microphone_node", microphoneNodeId);
        state.putBoolean("awaiting_recording_file", awaitingRecordingFile);
        state.putBoolean("show_recording_panel", recordingPanel != null);
        state.putBoolean("home_open", home != null);
        state.putInt("home_tab", homeTab);
        state.putBoolean("reopen_language_settings", reopenLanguageSettings);
        if (editor.getWidth() > 0 && editor.getHeight() > 0) {
            state.putFloatArray("editor_viewport", editor.savedViewport());
            state.putString("viewport_project", openProjectId);
        }
        state.putString("pending_json", pendingJsonFile);
        state.putString("screen_output", screenOutputId);
        state.putBoolean("screen_preview_revealed", screenPreviewRevealed);
        if (screenSystemRequest) {
            state.putString("pending_screen_project", pendingScreenProject);
            state.putString("pending_screen_output", pendingScreenOutput);
            if (pendingScreenAction != null) state.putString("pending_screen_action", pendingScreenAction.name());
        }
        state.putLong("timeline_frame", preview.currentTimelineFrame());
        state.putBoolean("timeline_playing", preview.isTimelinePlaying());
    }

    @Override
    public Object onRetainNonConfigurationInstance() {
        return histories;
    }

    @Override
    protected void onDestroy() {
        if(scripts!=null)scripts.dismiss();
        if(deliveryPanel!=null)deliveryPanel.close();
        if (montageImport != null) montageImport.dismiss();
        if (preparingMp4 != null) preparingMp4.dismiss();
        closePopup();
        dismissSettings();
        handler.removeCallbacks(exportProgressTick);
        handler.removeCallbacks(timelineTick);
        closeExport();
        handler.removeCallbacks(recordingTick);
        if (recorder.isRunning() && !finishingRecording) recorder.stop();
        if (montageEditor != null) {
            montageEditor.release();
            montageEditor = null;
        }
        nodePreviews.release();
        preview.release();
        if (!isChangingConfigurations()) {
            TopHttpSources.stopAll();
            ScreenSessionService.cancelFrameGrab(this, null);
            ScreenStillFrames.clearAll();
        }
        if (isFinishing()) stopLiveDevices();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (home != null) {
            if (homeTab == 0) super.onBackPressed();
            else {
                homeTab = 0;
                renderHome();
            }
        } else if (menuOverlay != null) {
            closePopup();
        } else if (inspectorIds[1] != null) {
            closeInspector(1);
        } else if (inspectorIds[0] != null) {
            closeInspector(0);
        } else if (recordingPanel != null && !recorder.isRunning() && !finishingRecording) {
            closeRecordingPanel();
        } else if (recorder.isRunning() && !finishingRecording) {
            toast(tr("Tap Stop to finish recording", "Чтобы закончить запись, нажмите «Стоп»"));
        } else if (finishingRecording) {
            return;
        } else if (outputVisible) {
            showOutput(false, true);
        } else {
            showHome();
        }
    }

    private final class EdgeButton extends View {
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        EdgeButton(int kind) {
            super(MainActivity.this);
            this.kind = kind;
            paint.setStrokeWidth(1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
        }

        void updateAppearance() {
            TouchSensorTheme.Palette colors = palette();
            int fill = kind == ADD ? colors.primary()
                    : kind == OUTPUT && outputVisible ? colors.primaryContainer() : colors.surface();
            setBackground(ripple(fill, fill == colors.surface() ? colors.outline() : 0, 12));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.translate(getWidth() * .5f, getHeight() * .5f);
            float density = getResources().getDisplayMetrics().density * uiScale;
            canvas.scale(density, density);
            TouchSensorTheme.Palette colors = palette();
            paint.setColor(kind == ADD ? colors.onPrimary()
                    : kind == OUTPUT && outputVisible ? colors.onPrimaryContainer() : colors.onSurface());
            if (kind == MENU) {
                canvas.drawLine(-8, -5, 8, -5, paint);
                canvas.drawLine(-8, 0, 8, 0, paint);
                canvas.drawLine(-8, 5, 3, 5, paint);
            } else if (kind == ADD) {
                canvas.drawLine(-8, 0, 8, 0, paint);
                canvas.drawLine(0, -8, 0, 8, paint);
            } else {
                canvas.drawRoundRect(-9, -7, 9, 6, 2.5f, 2.5f, paint);
                canvas.drawLine(-3, 9, 3, 9, paint);
                float direction = outputVisible ? -1 : 1;
                canvas.drawLine(-direction * 4, 0, direction * 4, 0, paint);
                canvas.drawLine(direction, -3, direction * 4, 0, paint);
                canvas.drawLine(direction, 3, direction * 4, 0, paint);
            }
            canvas.restore();
        }
    }
}
