package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.hardware.input.InputManager;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.concurrent.CopyOnWriteArraySet;

/** Owns the system-approved capture and the touch-through output window. */
public final class ScreenSessionService extends Service {
    private static final String TAG = "TouchSensorScreen";
    private static final String CHANNEL = "screen_session";
    private static final String ACTION_START = "com.nodeframe.mobile.START_SCREEN";
    private static final String ACTION_STOP = "com.nodeframe.mobile.STOP_SCREEN";
    private static final String JOB_ID = "job_id";
    private static final int NOTIFICATION_ID = 1708;
    private static final int MAX_EDGE = 720;
    private static final int CAPTURE_INTERVAL_MS = 67;
    private static final int SNAPSHOT_DELAY_MS = 3_000;
    private static final int SNAPSHOT_TIMEOUT_MS = 6_000;
    private static final int APP_CHECK_TIMEOUT_MS = 30_000;
    private static final int APP_FRAME_TIMEOUT_MS = 7_000;
    private static final int OVERLAY_TEST_DURATION_MS = 7_000;
    private static final StatusMessage CHECK_APP = new StatusMessage(
            "To confirm the capture, open TouchSensor, then return to the selected app",
            "Для проверки открой TouchSensor, затем выбранное приложение");
    private static final StatusMessage WAIT_FOR_APP = new StatusMessage(
            "Open the selected app", "Открой выбранное приложение");
    private static final StatusMessage WAIT_FOR_FRAME = new StatusMessage(
            "Waiting for a Screen Out frame", "Ожидание кадра для Screen Out");
    private static final StatusMessage STOPPING = new StatusMessage(
            "Stopping screen session…", "Остановка экранной сессии…");
    private static final StatusMessage STOPPED_ON_RESIZE = new StatusMessage(
            "Screen capture stopped after the resolution changed", "Захват экрана остановлен при смене разрешения");
    private static final StatusMessage TRANSPARENT_FRAME = new StatusMessage(
            "The Screen Out overlay is fully transparent", "Слой Screen Out полностью прозрачный");
    private static final StatusMessage LIVE_FRAME = new StatusMessage(
            "The live Screen Out overlay is ready", "Живой слой Screen Out отрисован");
    private static final StatusMessage SNAPSHOT_FRAME = new StatusMessage(
            "The processed snapshot is ready", "Обработанный снимок отрисован");
    private static final StatusMessage OFF = new StatusMessage("", "");

    private static Request pending;
    private static long nextId;
    private static volatile boolean running;
    private static volatile StatusMessage status = OFF;
    private static volatile boolean previewOnly;
    private static final CopyOnWriteArraySet<Runnable> statusListeners = new CopyOnWriteArraySet<>();
    private static WeakReference<ScreenSessionService> currentService = new WeakReference<>(null);
    private static boolean editorForeground;

    private enum Mode { DISPLAY, GRAB, SNAPSHOT, APP_OVERLAY, OVERLAY_ONLY, TEST }

    private record StatusMessage(String english, String russian) {
        String text() { return tr(english, russian); }
    }

    private static final class SessionException extends IllegalStateException {
        final StatusMessage status;

        SessionException(String english, String russian) {
            super(tr(english, russian));
            status = new StatusMessage(english, russian);
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) stopWhenReady();
        }
    };
    private final DisplayManager.DisplayListener displaysChanged = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }
        @Override public void onDisplayRemoved(int id) {
            if (id == Display.DEFAULT_DISPLAY) stopWhenReady();
        }
        @Override public void onDisplayChanged(int id) {
            if (id != Display.DEFAULT_DISPLAY) return;
            if (capture != null && !capture.request.choosesApp()) resizeToCurrentDisplay();
        }
    };

    private HandlerThread workerThread;
    private Handler worker;
    private DisplayManager displays;
    private WindowManager windows;
    private Request active;
    private Capture capture;
    private Overlay overlay;
    private TextView testView;
    private final Runnable endOverlayTest = () -> finish(new StatusMessage("Overlay test finished", "Проверка слоя завершена"), false);

    public static Intent captureIntent(Context context) {
        return captureIntent(context, false);
    }

    public static Intent captureIntent(Context context, boolean selectedApp) {
        MediaProjectionManager manager = context.getSystemService(MediaProjectionManager.class);
        if (manager == null) throw new IllegalStateException(tr("Screen capture is unavailable", "Захват экрана недоступен"));
        if (Build.VERSION.SDK_INT < 34) return manager.createScreenCaptureIntent();
        if (!selectedApp) {
            return manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay());
        }
        MediaProjectionConfig appOnly = appOnlyConfig();
        return appOnly == null ? manager.createScreenCaptureIntent() : manager.createScreenCaptureIntent(appOnly);
    }

    public static boolean supportsLiveAppOverlay() {
        return Build.VERSION.SDK_INT >= 34;
    }

    public static boolean requiresLiveScopeCheck() {
        return supportsLiveAppOverlay() && appOnlyConfig() == null;
    }

    public static void setEditorForeground(boolean foreground) {
        editorForeground = foreground;
        ScreenSessionService service = currentService.get();
        if (service != null && service.capture != null) service.updateEditorScope(service.capture);
    }

    private static MediaProjectionConfig appOnlyConfig() {
        return Build.VERSION.SDK_INT >= 37 ? AppOnlyConfig.VALUE : null;
    }

    /** Public API 37 accessed by name while the project still compiles against SDK 35. */
    @android.annotation.TargetApi(34)
    private static final class AppOnlyConfig {
        static final MediaProjectionConfig VALUE = create();

        private static MediaProjectionConfig create() {
            try {
                Class<MediaProjectionConfig> type = MediaProjectionConfig.class;
                int app = type.getField("PROJECTION_SOURCE_APP").getInt(null);
                int display = type.getField("PROJECTION_SOURCE_DISPLAY").getInt(null);
                int appContent = type.getField("PROJECTION_SOURCE_APP_CONTENT").getInt(null);
                Class<?> builder = Class.forName("android.media.projection.MediaProjectionConfig$Builder");
                Object config = builder.getConstructor().newInstance();
                Method enable = builder.getMethod("setSourceEnabled", int.class, boolean.class);
                enable.invoke(config, display, false);
                enable.invoke(config, appContent, false);
                enable.invoke(config, app, true);
                builder.getMethod("setInitiallySelectedSource", int.class).invoke(config, app);
                Object policy = builder.getMethod("build").invoke(config);
                // Never open an overlay on a policy that also permits a display capture.
                int sources = (Integer) type.getMethod("getProjectionSources").invoke(policy);
                return sources == app ? type.cast(policy) : null;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
                Log.i(TAG, "App-only projection selector unavailable", unsupported);
                return null;
            }
        }
    }

    public static boolean needsCapture(GraphDocument document, String nodeId) {
        return outputProgram(document, nodeId).screenInput;
    }

    public static void startCapture(Context context, int resultCode, Intent resultData) {
        enqueue(context, null, null, checkedConsent(resultCode, resultData), Mode.DISPLAY);
    }

    public static void startFrameGrab(Context context, String nodeId, int resultCode, Intent resultData) {
        enqueue(context, null, null, checkedConsent(resultCode, resultData), Mode.GRAB, nodeId);
    }

    public static synchronized void cancelFrameGrab(Context context, String nodeId) {
        Request request = frameGrabRequest();
        if (request != null && (nodeId == null || nodeId.equals(request.grabNodeId))) stop(context);
    }

    public static synchronized boolean isGrabbing(String nodeId) {
        Request request = frameGrabRequest();
        return nodeId != null && request != null && !request.cancelled && nodeId.equals(request.grabNodeId);
    }

    private static Request frameGrabRequest() {
        ScreenSessionService service = currentService.get();
        Request request = pending != null ? pending : service == null ? null : service.active;
        return request != null && request.mode == Mode.GRAB ? request : null;
    }

    public static void startOutput(Context context, GraphDocument document, String nodeId,
                                   ProjectSettings settings, int resultCode, Intent resultData) {
        startOutput(context, document, nodeId, settings, resultCode, resultData, false);
    }

    public static void startOutput(Context context, GraphDocument document, String nodeId,
                                   ProjectSettings settings, int resultCode, Intent resultData, boolean selectedApp) {
        TopProgram program = outputProgram(document, nodeId);
        Mode mode = outputMode(program.screenInput, selectedApp);
        requireOverlayPermission(context);
        if (program.deviceInput) {
            if (program.gyroInput) throw new IllegalArgumentException(TopProgram.gyroHint());
            throw new IllegalArgumentException(tr("Overlay output does not support graphs with a camera or microphone", "Вывод поверх приложений не поддерживает графы с камерой или микрофоном"));
        }
        Intent consent = program.screenInput ? checkedConsent(resultCode, resultData) : null;
        enqueue(context, program, settings == null ? ProjectSettings.DEFAULT : settings, consent, mode);
    }

    /** Applies an inspector change on the main thread without rebuilding the captured graph. */
    public static synchronized void updateOverlayOpacity(String nodeId, float opacity) {
        if (nodeId == null || !Float.isFinite(opacity)) return;
        ScreenSessionService service = currentService.get();
        Request request = overlayRequest(service);
        if (request == null || !nodeId.equals(request.program.root.id)) return;
        request.opacity = Math.min(1f, Math.max(0f, opacity));
        if (service != null && service.overlay != null && service.overlay.request == request) {
            service.overlay.updateOpacity();
        }
    }

    static synchronized String overlayOutputId() {
        Request request = overlayRequest(currentService.get());
        return request == null ? null : request.program.root.id;
    }

    private static Request overlayRequest(ScreenSessionService service) {
        Request request = pending;
        if (request == null && service != null) request = service.active;
        return request == null || request.cancelled || request.program == null ? null : request;
    }

    private static Mode outputMode(boolean hasScreenInput, boolean selectedApp) {
        if (!hasScreenInput) return Mode.OVERLAY_ONLY;
        return selectedApp && supportsLiveAppOverlay() ? Mode.APP_OVERLAY : Mode.SNAPSHOT;
    }

    public static void showOverlayTest(Context context) {
        requireOverlayPermission(context);
        enqueue(context, null, null, null, Mode.TEST);
    }

    private static void requireOverlayPermission(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            throw new IllegalStateException(tr("Overlay output requires Android 8 or later", "Вывод поверх приложений доступен с Android 8"));
        }
        if (!Settings.canDrawOverlays(context)) {
            throw new SessionException("Allow TouchSensor to display over other apps", "Разреши показ поверх приложений");
        }
    }

    public static boolean isRunning() {
        return running;
    }

    public static String status() {
        return status.text();
    }

    public static boolean isPreviewOnly() {
        return previewOnly;
    }

    public static void addStatusListener(Runnable listener) {
        statusListeners.add(listener);
    }

    public static void removeStatusListener(Runnable listener) {
        statusListeners.remove(listener);
    }

    private static void updateStatus(StatusMessage message, boolean active, boolean preview) {
        if (running == active && previewOnly == preview && status.equals(message)) return;
        status = message;
        previewOnly = preview;
        running = active;
        if (!statusListeners.isEmpty()) {
            new Handler(Looper.getMainLooper()).post(() -> {
                for (Runnable listener : statusListeners) listener.run();
            });
        }
    }

    public static synchronized void stop(Context context) {
        Request grab = frameGrabRequest();
        if (grab != null) grab.cancelled = true;
        if (cancelPending()) return;
        if (!context.stopService(new Intent(context, ScreenSessionService.class))) {
            updateStatus(OFF, false, false);
        }
    }

    private static synchronized boolean cancelPending() {
        if (pending == null) return false;
        // A service started by startForegroundService must promote before it is stopped.
        pending.cancelled = true;
        updateStatus(STOPPING, true, previewOnly);
        return true;
    }

    private void stopWhenReady() {
        if (!cancelPending()) finish(OFF, false);
    }

    private static TopProgram outputProgram(GraphDocument document, String nodeId) {
        GraphDocument.Node node = document.find(nodeId);
        if (node == null || node.type != GraphDocument.Type.SCREEN_OUT || document.find(node.input(0)) == null) {
            throw new IllegalArgumentException(tr("Connect an image to the Screen Out input", "Подключи изображение к входу Screen Out"));
        }
        TopProgram program = TopProgram.compile(document, nodeId);
        if (program == null || program.root.step.type != GraphDocument.Type.SCREEN_OUT) {
            throw new IllegalArgumentException(tr("Check the image connections leading to Screen Out", "Проверь цепочку изображения до Screen Out"));
        }
        return program;
    }

    private static Intent checkedConsent(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            throw new IllegalArgumentException(tr("Screen capture permission was not granted", "Разрешение на захват экрана не выдано"));
        }
        return data;
    }

    private static synchronized void enqueue(Context context, TopProgram program,
                                             ProjectSettings settings, Intent consent, Mode mode) {
        enqueue(context, program, settings, consent, mode, null);
    }

    private static synchronized void enqueue(Context context, TopProgram program,
                                             ProjectSettings settings, Intent consent, Mode mode, String grabNodeId) {
        if (running) throw new IllegalStateException(tr("Stop the current screen session first", "Сначала остановите текущую экранную сессию"));
        long id = ++nextId;
        pending = new Request(id, program, settings, consent, mode, grabNodeId);
        updateStatus(new StatusMessage("Starting screen session…", "Запуск экранной сессии…"), true, false);
        Intent start = new Intent(context, ScreenSessionService.class).setAction(ACTION_START)
                .putExtra(JOB_ID, id);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(start);
            else context.startService(start);
        } catch (RuntimeException error) {
            pending = null;
            updateStatus(new StatusMessage("Android did not allow the screen session to start", "Android не разрешил запустить экранную сессию"), false, false);
            throw new IllegalStateException(status(), error);
        }
    }

    private static synchronized Request requested(long id) {
        return pending != null && pending.id == id ? pending : null;
    }

    private static synchronized boolean completeStart(Request request) {
        if (pending == request) pending = null;
        return !request.cancelled;
    }

    @Override public void onCreate() {
        super.onCreate();
        currentService = new WeakReference<>(this);
        displays = getSystemService(DisplayManager.class);
        windows = getSystemService(WindowManager.class);
        workerThread = new HandlerThread("TouchSensorScreen");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff, filter);
        if (displays != null) displays.registerDisplayListener(displaysChanged, main);
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        long id = intent.getLongExtra(JOB_ID, 0);
        if (ACTION_STOP.equals(intent.getAction())) {
            if (active != null && active.id == id) finish(OFF, false);
            else if (active == null && !hasPending()) stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(intent.getAction())) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        Request request = requested(id);
        if (request == null) {
            if (active == null && !hasPending()) stopSelf(startId);
            return START_NOT_STICKY;
        }
        clearSession();
        active = request;
        boolean promoted = false;
        try {
            boolean projection = request.consent != null && !request.cancelled;
            StatusMessage message = request.cancelled ? STOPPING : switch (request.mode) {
                case GRAB, SNAPSHOT -> new StatusMessage("Snapshot in 3 seconds", "Снимок через 3 секунды");
                case APP_OVERLAY -> requiresLiveScopeCheck() ? CHECK_APP : WAIT_FOR_APP;
                case DISPLAY -> new StatusMessage("Entire screen capture", "Захват всего экрана");
                case OVERLAY_ONLY -> WAIT_FOR_FRAME;
                case TEST -> new StatusMessage("Starting overlay test", "Запуск проверки плавающего слоя");
            };
            announce(message, projection);
            promoted = true;
            if (!completeStart(request)) {
                finish(OFF, false);
                return START_NOT_STICKY;
            }
            KeyguardManager keyguard = getSystemService(KeyguardManager.class);
            if (keyguard != null && keyguard.isKeyguardLocked()) {
                finish(new StatusMessage("The screen is locked", "Экран заблокирован"), true);
                return START_NOT_STICKY;
            }
            if (request.consent != null) {
                beginCapture(request);
            } else if (request.mode == Mode.TEST) {
                beginOverlayTest();
            } else {
                beginOverlay(request);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Screen session could not start", error);
            if (!promoted && request.consent != null) {
                try {
                    announce(STOPPING, false);
                } catch (RuntimeException promotionFailed) {
                    Log.w(TAG, "Could not finish foreground start", promotionFailed);
                }
            }
            boolean cancelled = !completeStart(request);
            StatusMessage message = error instanceof SessionException failure
                    ? failure.status
                    : new StatusMessage("Android did not allow the screen session",
                            "Android не разрешил открыть экранную сессию");
            finish(cancelled ? OFF : message, !cancelled);
        }
        return START_NOT_STICKY;
    }

    private static synchronized boolean hasPending() {
        return pending != null;
    }

    private void announce(StatusMessage message, boolean projection) {
        updateStatus(message, true, capture != null && capture.isPreviewOnly());
        Notification notification = buildNotification(message.text());
        if (Build.VERSION.SDK_INT >= 29) {
            int type = projection ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    : Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    : ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE;
            startForeground(NOTIFICATION_ID, notification, type);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildNotification(String message) {
        Notification.Builder notice;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, tr("Screen capture and overlay", "Захват и вывод экрана"),
                    NotificationManager.IMPORTANCE_LOW));
            notice = new Notification.Builder(this, CHANNEL);
        } else {
            notice = new Notification.Builder(this).setPriority(Notification.PRIORITY_LOW);
        }
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), flags);
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, ScreenSessionService.class)
                .setAction(ACTION_STOP)
                .setData(Uri.parse("touchsensor://screen-session/" + active.id))
                .putExtra(JOB_ID, active.id), flags);
        if (Build.VERSION.SDK_INT >= 31) notice.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return notice.setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("TouchSensor")
                .setContentText(message)
                .setContentIntent(open)
                .setOngoing(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(null, tr("Stop", "Стоп"), stop).build())
                .build();
    }

    private void beginCapture(Request request) {
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        if (manager == null) throw new SessionException("Screen capture is unavailable", "Захват экрана недоступен");
        MediaProjection projection = manager.getMediaProjection(Activity.RESULT_OK, request.consent);
        request.consent = null;
        if (projection == null) {
            throw new SessionException("The system revoked screen capture permission", "Системное разрешение на захват отозвано");
        }
        capture = new Capture(request, projection);
        projection.registerCallback(capture.callback, main);
        DisplayMetrics metrics = displayMetrics();
        int[] size = frameSize(metrics.widthPixels, metrics.heightPixels);
        Capture creation = capture;
        creation.makeReader(size[0], size[1]);
        creation.display = projection.createVirtualDisplay("TouchSensor", size[0], size[1], metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, creation.reader.getSurface(), null, main);
        if (creation.display == null) {
            throw new SessionException("Could not open screen capture", "Не удалось открыть захват экрана");
        }
        if (request.snapshot()) {
            worker.postDelayed(creation.freeze, SNAPSHOT_DELAY_MS);
            main.postDelayed(creation.timeout, SNAPSHOT_TIMEOUT_MS);
        } else if (creation.scope != null) {
            main.postDelayed(creation.scopeTimeout, APP_CHECK_TIMEOUT_MS);
        }
    }

    private DisplayMetrics displayMetrics() {
        Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) throw new SessionException("The primary display is unavailable", "Основной дисплей недоступен");
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        return metrics;
    }

    private static int[] frameSize(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException(tr("Invalid screen dimensions", "Некорректные размеры экрана"));
        float scale = Math.min(1, MAX_EDGE / (float) Math.max(width, height));
        return new int[] { Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)) };
    }

    private void resizeToCurrentDisplay() {
        Capture session = capture;
        if (session == null) return;
        try {
            DisplayMetrics metrics = displayMetrics();
            resizeCapture(session, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not resize screen capture", error);
            finish(STOPPED_ON_RESIZE, true);
        }
    }

    private void resizeCapture(Capture session, int width, int height, int density) {
        if (capture != session || width <= 0 || height <= 0) return;
        try {
            session.resize(width, height, density);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not resize screen capture", error);
            finish(STOPPED_ON_RESIZE, true);
        }
    }

    private void beginOverlay(Request request) {
        overlay = new Overlay(request);
        overlay.attach();
    }

    private void beginOverlayTest() {
        float density = getResources().getDisplayMetrics().density;
        int padding = Math.round(18 * density);
        TextView label = new TextView(this);
        label.setText(tr("TouchSensor · Overlay test", "TouchSensor · проверка слоя"));
        label.setTextSize(18);
        label.setTextColor(Color.BLACK);
        label.setPadding(padding, padding, padding, padding);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFF6AFFC1);
        background.setCornerRadius(10 * density);
        label.setBackground(background);
        attachOverlayView(label, -2, -2, 1f);
        testView = label;
        publishStatus(new StatusMessage("The test overlay is visible for 7 seconds", "Проверочный слой открыт на 7 секунд"));
        main.postDelayed(endOverlayTest, OVERLAY_TEST_DURATION_MS);
    }

    @android.annotation.TargetApi(26)
    private WindowManager.LayoutParams attachOverlayView(View view, int width, int height, float opacity) {
        requireOverlayPermission(this);
        if (windows == null || !displayIsInteractive()) {
            throw new SessionException("Unlock the screen to start overlay output", "Разблокируй экран перед началом вывода");
        }
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        params.setTitle("TouchSensor Screen Out");
        params.alpha = touchThroughOpacity(opacity);
        windows.addView(view, params);
        return params;
    }

    private float touchThroughOpacity(float opacity) {
        float limit = 1f;
        if (Build.VERSION.SDK_INT >= 31) {
            InputManager input = getSystemService(InputManager.class);
            limit = Math.max(0f, (input == null ? .8f : input.getMaximumObscuringOpacityForTouch()) - .01f);
        }
        return Float.isFinite(opacity) ? Math.min(limit, Math.max(0f, opacity)) : 0f;
    }

    private boolean displayIsInteractive() {
        Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        return display != null && display.getState() == Display.STATE_ON && power != null && power.isInteractive()
                && keyguard != null && !keyguard.isKeyguardLocked();
    }

    private void showAppFrame(Capture session) {
        if (capture != session || active != session.request || !session.overlayAllowed || ScreenFrames.current() == null) {
            return;
        }
        main.removeCallbacks(session.firstFrameTimeout);
        try {
            if (overlay == null) {
                beginOverlay(session.request);
            } else {
                overlay.setVisible(true);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not show selected application overlay", error);
            if (overlay != null) {
                overlay.close();
                overlay = null;
            }
            fallbackToPreview(session, new StatusMessage("Android could not open the overlay. The effect is available in the preview", "Android не открыл слой. Эффект доступен в предпросмотре"));
        }
    }

    private void publishStatus(StatusMessage message) {
        if (active == null) return;
        boolean preview = capture != null && capture.isPreviewOnly();
        if (status.equals(message) && previewOnly == preview) return;
        updateStatus(message, true, preview);
        publishNotification();
    }

    static void refreshLanguage() {
        ScreenSessionService service = currentService.get();
        if (service == null || service.active == null) return;
        if (service.testView != null) {
            service.testView.setText(tr("TouchSensor · Overlay test", "TouchSensor · проверка слоя"));
        }
        service.publishNotification();
    }

    private void publishNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification(status()));
    }

    private void setCapturedVisibility(Capture session, boolean visible) {
        if (capture != session || !session.request.choosesApp()) return;
        boolean interactive = displayIsInteractive();
        if (visible || session.receivedFrame) session.scope.onVisibilityChanged(visible, interactive);
        boolean allowOverlay = !session.isPreviewOnly() && session.scope.canShowOverlay(interactive);
        boolean startedWaiting = allowOverlay && !session.overlayAllowed;
        boolean firstFrameAvailable = session.setVisible(visible, allowOverlay);
        if (session.isPreviewOnly()) {
            return;
        }
        if (!allowOverlay) {
            main.removeCallbacks(session.firstFrameTimeout);
            if (overlay != null) overlay.setVisible(false);
            publishStatus(session.scope.isSelectionConfirmed() ? WAIT_FOR_APP : CHECK_APP);
        } else if (firstFrameAvailable) {
            showAppFrame(session);
        } else if (overlay == null || !overlay.visible) {
            publishStatus(WAIT_FOR_FRAME);
            if (startedWaiting) main.postDelayed(session.firstFrameTimeout, APP_FRAME_TIMEOUT_MS);
        }
    }

    private void updateEditorScope(Capture session) {
        if (session.scope == null || session.isPreviewOnly()) return;
        boolean confirmed = session.scope.isSelectionConfirmed();
        session.scope.setEditorForeground(editorForeground, displayIsInteractive());
        if (!confirmed && session.scope.isSelectionConfirmed()) publishStatus(WAIT_FOR_APP);
    }

    private void fallbackToPreview(Capture session, StatusMessage message) {
        if (capture != session) return;
        session.previewOnly();
        publishStatus(message);
    }

    private void showSnapshot(Capture source, Bitmap pixels) {
        if (capture != source || active != source.request) return;
        if (source.request.cancelled) return;
        capture = null;
        source.close();
        if (source.request.mode == Mode.GRAB) {
            ScreenStillFrames.publish(source.request.grabNodeId, pixels);
            finish(new StatusMessage("Screen Grab frame ready", "Кадр Screen Grab готов"), false);
            return;
        }
        ScreenFrames.publish(pixels);
        try {
            announce(WAIT_FOR_FRAME, false);
            beginOverlay(source.request);
        } catch (RuntimeException error) {
            Log.w(TAG, "Screen snapshot output could not start", error);
            finish(new StatusMessage("Could not show the snapshot over other apps", "Не удалось показать снимок поверх приложений"), true);
        }
    }

    private void finish(StatusMessage message, boolean showError) {
        clearSession();
        updateStatus(message, false, false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (showError) Toast.makeText(this, message.text(), Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private void clearSession() {
        active = null;
        main.removeCallbacks(endOverlayTest);
        if (testView != null) {
            removeOverlayView(testView);
            testView = null;
        }
        if (capture != null) {
            Capture previous = capture;
            capture = null;
            previous.close();
        }
        if (overlay != null) {
            Overlay previous = overlay;
            overlay = null;
            previous.close();
        }
        ScreenFrames.clear();
    }

    @Override public void onDestroy() {
        if (currentService.get() == this) currentService.clear();
        clearSession();
        if (!hasPending()) {
            if (running) updateStatus(OFF, false, false);
        }
        if (displays != null) displays.unregisterDisplayListener(displaysChanged);
        unregisterReceiver(screenOff);
        workerThread.quitSafely();
        super.onDestroy();
    }

    private void removeOverlayView(View view) {
        try {
            windows.removeViewImmediate(view);
        } catch (IllegalArgumentException alreadyRemoved) {
            Log.d(TAG, "Overlay already detached");
        }
    }

    private static final class Request {
        final long id;
        final TopProgram program;
        final ProjectSettings settings;
        final Mode mode;
        final String grabNodeId;
        volatile boolean cancelled;
        Intent consent;
        float opacity;

        Request(long id, TopProgram program, ProjectSettings settings, Intent consent, Mode mode,
                String grabNodeId) {
            this.id = id;
            this.program = program;
            this.settings = settings;
            this.consent = consent;
            this.mode = mode;
            this.grabNodeId = grabNodeId;
            opacity = program == null ? 0f : program.root.step.value(0);
        }

        boolean snapshot() {
            return mode == Mode.SNAPSHOT || mode == Mode.GRAB;
        }

        boolean choosesApp() {
            return mode == Mode.APP_OVERLAY;
        }
    }

    private final class Capture {
        final Request request;
        final MediaProjection projection;
        final long deadline = SystemClock.elapsedRealtime() + SNAPSHOT_DELAY_MS;
        final Runnable freeze = this::freezeFrame;
        final Runnable timeout = this::captureTimedOut;
        final Runnable scopeTimeout = this::scopeTimedOut;
        final Runnable firstFrameTimeout = this::firstAppFrameTimedOut;
        final ScreenOutScope scope;
        final MediaProjection.Callback callback = new MediaProjection.Callback() {
            @Override public void onStop() {
                if (capture == Capture.this) finish(OFF, false);
            }

            @Override public void onCapturedContentResize(int width, int height) {
                if (capture == Capture.this) {
                    int density = getResources().getDisplayMetrics().densityDpi;
                    resizeCapture(Capture.this, width, height, density);
                }
            }

            @Override public void onCapturedContentVisibilityChanged(boolean visible) {
                setCapturedVisibility(Capture.this, visible);
            }
        };
        volatile ImageReader reader;
        volatile boolean closed;
        volatile boolean overlayAllowed;
        volatile boolean receivedFrame;
        private boolean contentVisible = true;
        private boolean visibilityObserved;
        private boolean previewOnly;
        private volatile long visibilityEpoch;
        private boolean requestOverlayOnFrame;
        VirtualDisplay display;
        ByteBuffer unpacked;
        Bitmap latest;
        ImageReader latestReader;
        long lastFrameMs;
        boolean frozen;

        Capture(Request request, MediaProjection projection) {
            this.request = request;
            this.projection = projection;
            scope = request.choosesApp() ? new ScreenOutScope(!requiresLiveScopeCheck()) : null;
            if (scope != null) scope.setEditorForeground(editorForeground, displayIsInteractive());
        }

        boolean isPreviewOnly() {
            return previewOnly;
        }

        synchronized boolean setVisible(boolean visible, boolean allowOverlay) {
            // On an app-only picker the first frame can arrive before the first visibility callback.
            boolean useFirstFrame = !visibilityObserved && allowOverlay && !requiresLiveScopeCheck()
                    && ScreenFrames.current() != null;
            visibilityObserved = true;
            if (visible != contentVisible || overlayAllowed != allowOverlay) {
                visibilityEpoch++;
                contentVisible = visible;
                overlayAllowed = allowOverlay;
                requestOverlayOnFrame = allowOverlay && !useFirstFrame;
                if (!visible && !previewOnly || allowOverlay && !useFirstFrame) ScreenFrames.clear();
            }
            return useFirstFrame;
        }

        synchronized void previewOnly() {
            previewOnly = true;
            overlayAllowed = false;
            requestOverlayOnFrame = false;
        }

        void makeReader(int width, int height) {
            ImageReader next = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3);
            reader = next;
            next.setOnImageAvailableListener(this::readFrame, worker);
        }

        void resize(int width, int height, int density) {
            ImageReader previous = reader;
            int[] size = frameSize(width, height);
            if (display == null || previous.getWidth() == size[0] && previous.getHeight() == size[1]) return;
            synchronized (this) {
                makeReader(size[0], size[1]);
                if (overlayAllowed) requestOverlayOnFrame = true;
                ScreenFrames.clear();
            }
            try {
                display.resize(size[0], size[1], density);
                display.setSurface(reader.getSurface());
            } finally {
                worker.post(previous::close);
            }
        }

        void readFrame(ImageReader source) {
            if (closed || reader != source) return;
            long epoch = visibilityEpoch;
            try (Image image = source.acquireLatestImage()) {
                if (image == null || frozen) return;
                long now = SystemClock.elapsedRealtime();
                if (lastFrameMs != 0 && now - lastFrameMs < CAPTURE_INTERVAL_MS
                        && (!request.snapshot() || now < deadline)) return;
                Bitmap pixels = readPixels(image);
                lastFrameMs = now;
                if (closed || reader != source) return;
                if (request.snapshot()) {
                    latest = pixels;
                    latestReader = source;
                    if (now >= deadline) freezeFrame();
                } else {
                    publish(source, pixels, epoch);
                }
            } catch (IllegalStateException error) {
                if (!closed && reader == source) fail(new StatusMessage("Could not get a screen frame", "Не удалось получить кадр экрана"), error);
            } catch (RuntimeException | OutOfMemoryError error) {
                fail(new StatusMessage("Could not process a screen frame", "Не удалось обработать кадр экрана"), error);
            }
        }

        Bitmap readPixels(Image image) {
            Image.Plane plane = image.getPlanes()[0];
            if (plane.getPixelStride() != 4) throw new IllegalArgumentException(tr("Unsupported frame format", "Неподдерживаемый формат кадра"));
            int width = image.getWidth();
            int height = image.getHeight();
            int rowSize = width * 4;
            int rowStride = plane.getRowStride();
            ByteBuffer data = plane.getBuffer();
            if (rowStride != rowSize) {
                int required = rowSize * height;
                if (unpacked == null || unpacked.capacity() != required) unpacked = ByteBuffer.allocateDirect(required);
                unpacked.clear();
                int origin = data.position();
                int limit = data.limit();
                for (int row = 0; row < height; row++) {
                    int position = origin + row * rowStride;
                    data.limit(limit).position(position).limit(position + rowSize);
                    unpacked.put(data);
                }
                unpacked.flip();
                data = unpacked;
            }
            Bitmap pixels = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            pixels.setHasAlpha(false);
            pixels.copyPixelsFromBuffer(data);
            return pixels;
        }

        synchronized void publish(ImageReader source, Bitmap pixels, long epoch) {
            if (closed || reader != source || epoch != visibilityEpoch || !contentVisible) return;
            receivedFrame = true;
            ScreenFrames.publish(pixels);
            if (overlayAllowed && requestOverlayOnFrame) {
                requestOverlayOnFrame = false;
                main.post(() -> showAppFrame(this));
            }
        }

        void freezeFrame() {
            if (closed || frozen || latest == null || reader != latestReader) return;
            frozen = true;
            Bitmap pixels = latest;
            latest = null;
            latestReader = null;
            main.post(() -> showSnapshot(this, pixels));
        }

        void captureTimedOut() {
            if (capture == this) finish(new StatusMessage("Could not capture a screen snapshot", "Не удалось получить снимок экрана"), true);
        }

        void scopeTimedOut() {
            if (!isPreviewOnly() && (!scope.isSelectionConfirmed() || !visibilityObserved)) {
                fallbackToPreview(this, new StatusMessage("Single-app capture could not be confirmed. The effect is available in the preview. Try a snapshot to show an overlay", "Захват одного приложения не подтверждён. Эффект открыт в предпросмотре. Для слоя можно запустить снимок"));
            }
        }

        void firstAppFrameTimedOut() {
            if (overlayAllowed && ScreenFrames.current() == null) {
                fallbackToPreview(this, new StatusMessage("Android did not provide a frame from the selected app. Try a snapshot", "Android не передал кадр выбранного приложения. Можно запустить снимок"));
            }
        }

        void fail(StatusMessage message, Throwable error) {
            Log.w(TAG, message.english(), error);
            main.post(() -> {
                if (capture == this) finish(message, true);
            });
        }

        void close() {
            synchronized (this) {
                closed = true;
            }
            projection.unregisterCallback(callback);
            if (display != null) display.release();
            projection.stop();
            ImageReader previous = reader;
            reader = null;
            main.removeCallbacks(timeout);
            main.removeCallbacks(scopeTimeout);
            main.removeCallbacks(firstFrameTimeout);
            worker.removeCallbacks(freeze);
            worker.post(() -> {
                if (previous != null) previous.close();
                latest = null;
                latestReader = null;
                unpacked = null;
            });
        }
    }

    private final class Overlay {
        final Request request;
        final long launchedAt = SystemClock.elapsedRealtime();
        final Runnable render = this::renderFrame;
        final boolean animated;
        volatile boolean closed;
        volatile boolean visible = true;
        volatile OverlaySize geometry;
        volatile long visibilityEpoch;
        TopProgram.Session session;
        ImageView view;
        WindowManager.LayoutParams layout;
        long interval;
        long loopMs;
        boolean framePresented;

        Overlay(Request request) {
            this.request = request;
            animated = request.snapshot() ? request.program.animatedWithoutScreenInput : request.program.animated;
        }

        void attach() {
            interval = Math.max(1, 1_000L / Math.min(30, request.settings.frameRate));
            loopMs = Math.max(1, request.settings.timelineMicros() / 1_000L);
            view = new ImageView(ScreenSessionService.this);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                    setGeometry(right - left, bottom - top));
            layout = attachOverlayView(view, -1, -1, request.opacity);
        }

        void updateOpacity() {
            if (closed || layout == null) return;
            try {
                float opacity = touchThroughOpacity(request.opacity);
                if (layout.alpha == opacity) return;
                layout.alpha = opacity;
                windows.updateViewLayout(view, layout);
            } catch (RuntimeException error) {
                Log.w(TAG, "Overlay opacity update failed", error);
                finish(new StatusMessage("Android did not allow the Screen Out overlay to update", "Android не разрешил обновить слой Screen Out"), true);
                return;
            }
            if (framePresented) publishFrameStatus();
        }

        private void publishFrameStatus() {
            if (layout.alpha == 0f) {
                publishStatus(TRANSPARENT_FRAME);
            } else if (request.snapshot()) {
                publishStatus(SNAPSHOT_FRAME);
            } else {
                publishStatus(LIVE_FRAME);
            }
        }

        private void setGeometry(int width, int height) {
            if (closed || width <= 0 || height <= 0) return;
            int[] size = frameSize(width, height);
            OverlaySize previous = geometry;
            if (previous != null && previous.width == size[0] && previous.height == size[1]) return;
            geometry = new OverlaySize(size[0], size[1]);
            scheduleRender();
        }

        void setVisible(boolean visible) {
            if (closed || this.visible == visible) return;
            visibilityEpoch++;
            this.visible = visible;
            if (!visible) {
                framePresented = false;
                view.setImageDrawable(null);
                view.setVisibility(View.INVISIBLE);
                worker.removeCallbacks(render);
            } else {
                view.setVisibility(View.VISIBLE);
                scheduleRender();
            }
        }

        private void scheduleRender() {
            if (closed || !visible) return;
            worker.removeCallbacks(render);
            worker.post(render);
        }

        void renderFrame() {
            OverlaySize target = geometry;
            long epoch = visibilityEpoch;
            if (closed || !visible || target == null) return;
            long started = SystemClock.elapsedRealtime();
            try {
                if (session == null) session = new TopProgram.Session(getApplicationContext(), true);
                Bitmap frame = session.render(request.program, target.width, target.height,
                        animated ? (started - launchedAt) % loopMs : 0);
                main.post(() -> {
                    if (closed || overlay != this || !visible || visibilityEpoch != epoch || geometry != target) return;
                    view.setImageBitmap(frame);
                    framePresented = true;
                    publishFrameStatus();
                    if (animated) {
                        worker.postDelayed(render, Math.max(0, interval - (SystemClock.elapsedRealtime() - started)));
                    }
                });
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                Log.w(TAG, "Overlay render failed", error);
                main.post(() -> {
                    if (overlay == this) finish(new StatusMessage("Could not render Screen Out", "Не удалось отрисовать Screen Out"), true);
                });
            }
        }

        void close() {
            closed = true;
            if (view != null) {
                view.setImageDrawable(null);
                if (layout != null) {
                    removeOverlayView(view);
                    layout = null;
                }
                view = null;
            }
            worker.removeCallbacks(render);
            worker.post(() -> {
                if (session != null) session.close();
                session = null;
            });
        }
    }

    private static final class OverlaySize {
        final int width;
        final int height;

        OverlaySize(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }
}
