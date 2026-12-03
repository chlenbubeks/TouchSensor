package com.nodeframe.mobile;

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
import android.graphics.PixelFormat;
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
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.IOException;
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
    private static final String OFF = "Экранная сессия выключена";

    private static Request pending;
    private static long nextId;
    private static volatile boolean running;
    private static volatile String status = OFF;
    private static volatile boolean previewOnly;
    private static final CopyOnWriteArraySet<Runnable> statusListeners = new CopyOnWriteArraySet<>();

    private enum Mode { DISPLAY, SNAPSHOT, PICKER_PREVIEW, APP_OVERLAY, OVERLAY_ONLY }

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

    public static Intent captureIntent(Context context) {
        return captureIntent(context, false);
    }

    public static Intent captureIntent(Context context, boolean selectedApp) {
        MediaProjectionManager manager = context.getSystemService(MediaProjectionManager.class);
        if (manager == null) throw new IllegalStateException("Захват экрана недоступен");
        if (Build.VERSION.SDK_INT < 34) return manager.createScreenCaptureIntent();
        if (!selectedApp) {
            return manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay());
        }
        MediaProjectionConfig appOnly = appOnlyConfig();
        return appOnly == null ? manager.createScreenCaptureIntent() : manager.createScreenCaptureIntent(appOnly);
    }

    public static boolean supportsLiveAppOverlay() {
        return Build.VERSION.SDK_INT >= 37 && appOnlyConfig() != null;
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

    public static void startOutput(Context context, GraphDocument document, String nodeId,
                                   ProjectSettings settings, int resultCode, Intent resultData) {
        startOutput(context, document, nodeId, settings, resultCode, resultData, false);
    }

    public static void startOutput(Context context, GraphDocument document, String nodeId,
                                   ProjectSettings settings, int resultCode, Intent resultData, boolean selectedApp) {
        TopProgram program = outputProgram(document, nodeId);
        Mode mode = outputMode(program.screenInput, selectedApp);
        boolean needsOverlay = mode != Mode.PICKER_PREVIEW;
        if (Build.VERSION.SDK_INT < 26) {
            throw new IllegalStateException("Вывод поверх приложений доступен с Android 8");
        }
        if (needsOverlay && !Settings.canDrawOverlays(context)) {
            throw new IllegalStateException("Разрешите вывод поверх других приложений");
        }
        if (needsOverlay && program.deviceInput) {
            throw new IllegalArgumentException("Вывод поверх приложений не поддерживает графы с камерой или микрофоном");
        }
        Intent consent = program.screenInput ? checkedConsent(resultCode, resultData) : null;
        enqueue(context, program, settings == null ? ProjectSettings.DEFAULT : settings, consent, mode);
    }

    private static Mode outputMode(boolean hasScreenInput, boolean selectedApp) {
        if (!hasScreenInput) return Mode.OVERLAY_ONLY;
        if (!selectedApp || Build.VERSION.SDK_INT < 34) return Mode.SNAPSHOT;
        return supportsLiveAppOverlay() ? Mode.APP_OVERLAY : Mode.PICKER_PREVIEW;
    }

    public static boolean isRunning() {
        return running;
    }

    public static String status() {
        return status;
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

    private static void updateStatus(String message, boolean active, boolean preview) {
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

    public static void stop(Context context) {
        if (cancelPending()) return;
        if (!context.stopService(new Intent(context, ScreenSessionService.class))) {
            updateStatus(OFF, false, false);
        }
    }

    private static synchronized boolean cancelPending() {
        if (pending == null) return false;
        // A service started by startForegroundService must promote before it is stopped.
        pending.cancelled = true;
        updateStatus("Остановка экранной сессии…", true, previewOnly);
        return true;
    }

    private void stopWhenReady() {
        if (!cancelPending()) finish(OFF, false);
    }

    private static TopProgram outputProgram(GraphDocument document, String nodeId) {
        TopProgram program = TopProgram.compile(document, nodeId);
        if (program == null || program.root.step.type != GraphDocument.Type.SCREEN_OUT) {
            throw new IllegalArgumentException("Подключите изображение к Screen Out");
        }
        return program;
    }

    private static Intent checkedConsent(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            throw new IllegalArgumentException("Разрешение на захват экрана не выдано");
        }
        return data;
    }

    private static synchronized void enqueue(Context context, TopProgram program,
                                             ProjectSettings settings, Intent consent, Mode mode) {
        if (running) throw new IllegalStateException("Сначала остановите текущую экранную сессию");
        long id = ++nextId;
        pending = new Request(id, program, settings, consent, mode);
        updateStatus("Запуск экранной сессии…", true, mode == Mode.PICKER_PREVIEW);
        Intent start = new Intent(context, ScreenSessionService.class).setAction(ACTION_START)
                .putExtra(JOB_ID, id);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(start);
            else context.startService(start);
        } catch (RuntimeException error) {
            pending = null;
            updateStatus("Android не разрешил запустить экранную сессию", false, false);
            throw new IllegalStateException(status, error);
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
            String message = request.cancelled ? "Остановка экранной сессии…" : switch (request.mode) {
                case SNAPSHOT -> "Снимок через 3 секунды";
                case PICKER_PREVIEW -> "Выбранный источник · предпросмотр в TouchSensor";
                case APP_OVERLAY -> "Ожидание выбранного приложения";
                case DISPLAY -> "Захват всего экрана";
                case OVERLAY_ONLY -> "Эффект поверх приложений";
            };
            announce(message, projection);
            promoted = true;
            if (!completeStart(request)) {
                finish(OFF, false);
                return START_NOT_STICKY;
            }
            KeyguardManager keyguard = getSystemService(KeyguardManager.class);
            if (keyguard != null && keyguard.isKeyguardLocked()) {
                finish("Экран заблокирован", true);
                return START_NOT_STICKY;
            }
            if (request.consent != null) {
                beginCapture(request);
            } else {
                beginOverlay(request);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Screen session could not start", error);
            if (!promoted && request.consent != null) {
                try {
                    announce("Остановка экранной сессии…", false);
                } catch (RuntimeException promotionFailed) {
                    Log.w(TAG, "Could not finish foreground start", promotionFailed);
                }
            }
            boolean cancelled = !completeStart(request);
            finish(cancelled ? OFF : "Не удалось начать экранную сессию", !cancelled);
        }
        return START_NOT_STICKY;
    }

    private static synchronized boolean hasPending() {
        return pending != null;
    }

    private void announce(String message, boolean projection) {
        updateStatus(message, true, capture != null && capture.isPreviewOnly()
                || active.mode == Mode.PICKER_PREVIEW);
        Notification notification = buildNotification(message);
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
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Захват и вывод экрана",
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
                .addAction(new Notification.Action.Builder(null, "Стоп", stop).build())
                .build();
    }

    private void beginCapture(Request request) {
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        if (manager == null) throw new IllegalStateException("Захват экрана недоступен");
        MediaProjection projection = manager.getMediaProjection(Activity.RESULT_OK, request.consent);
        request.consent = null;
        if (projection == null) throw new IllegalStateException("Системное разрешение на захват отозвано");
        capture = new Capture(request, projection);
        projection.registerCallback(capture.callback, main);
        DisplayMetrics metrics = displayMetrics();
        int[] size = frameSize(metrics.widthPixels, metrics.heightPixels);
        Capture creation = capture;
        creation.makeReader(size[0], size[1]);
        creation.display = projection.createVirtualDisplay("TouchSensor", size[0], size[1], metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, creation.reader.getSurface(), null, main);
        if (creation.display == null) throw new IllegalStateException("Не удалось открыть захват экрана");
        if (request.snapshot()) {
            worker.postDelayed(creation.freeze, SNAPSHOT_DELAY_MS);
            main.postDelayed(creation.timeout, SNAPSHOT_TIMEOUT_MS);
        }
    }

    private DisplayMetrics displayMetrics() {
        Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) throw new IllegalStateException("Основной дисплей недоступен");
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        return metrics;
    }

    private static int[] frameSize(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Некорректные размеры экрана");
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
            finish("Захват экрана остановлен при смене разрешения", true);
        }
    }

    private void resizeCapture(Capture session, int width, int height, int density) {
        if (capture != session || width <= 0 || height <= 0) return;
        try {
            session.resize(width, height, density);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not resize screen capture", error);
            finish("Захват экрана остановлен при смене разрешения", true);
        }
    }

    private void beginOverlay(Request request) {
        if (Build.VERSION.SDK_INT < 26 || windows == null || !Settings.canDrawOverlays(this)) {
            throw new IllegalStateException("Разрешение на вывод поверх приложений недоступно");
        }
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard != null && keyguard.isKeyguardLocked()) {
            throw new IllegalStateException("Разблокируйте экран перед началом вывода");
        }
        overlay = new Overlay(request);
        overlay.attach();
    }

    private void showAppFrame(Capture session) {
        if (capture != session || active != session.request || !session.visible || ScreenFrames.current() == null) {
            return;
        }
        try {
            if (overlay == null) {
                beginOverlay(session.request);
            } else {
                overlay.setVisible(true);
            }
            announceIfChanged("Эффект поверх выбранного приложения");
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not show selected application overlay", error);
            if (overlay != null) {
                overlay.close();
                overlay = null;
            }
            session.previewOnly();
            announceIfChanged("Выбранное приложение · предпросмотр в TouchSensor");
        }
    }

    private void announceIfChanged(String message) {
        if (!status.equals(message)) announce(message, true);
    }

    private void setCapturedVisibility(Capture session, boolean visible) {
        if (capture != session || !session.request.choosesApp()) return;
        session.setVisible(visible);
        if (session.isPreviewOnly()) {
            announceIfChanged(visible ? "Выбранный источник · предпросмотр в TouchSensor"
                    : "Источник скрыт · последний кадр");
        } else if (!visible) {
            if (overlay != null) overlay.setVisible(false);
            announceIfChanged("Ожидание выбранного приложения");
        }
    }

    private void showSnapshot(Capture source, Bitmap pixels) {
        if (capture != source || active != source.request) return;
        capture = null;
        source.close();
        ScreenFrames.publish(pixels);
        try {
            announce("Эффект поверх приложений · снимок", false);
            beginOverlay(source.request);
        } catch (RuntimeException error) {
            Log.w(TAG, "Screen snapshot output could not start", error);
            finish("Не удалось показать снимок поверх приложений", true);
        }
    }

    private void finish(String message, boolean showError) {
        clearSession();
        updateStatus(message, false, false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (showError) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }

    private void clearSession() {
        active = null;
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
        clearSession();
        if (!hasPending()) {
            if (running) updateStatus(OFF, false, false);
        }
        if (displays != null) displays.unregisterDisplayListener(displaysChanged);
        unregisterReceiver(screenOff);
        workerThread.quitSafely();
        super.onDestroy();
    }

    private static final class Request {
        final long id;
        final TopProgram program;
        final ProjectSettings settings;
        final Mode mode;
        volatile boolean cancelled;
        Intent consent;

        Request(long id, TopProgram program, ProjectSettings settings, Intent consent, Mode mode) {
            this.id = id;
            this.program = program;
            this.settings = settings;
            this.consent = consent;
            this.mode = mode;
        }

        boolean snapshot() {
            return mode == Mode.SNAPSHOT;
        }

        boolean choosesApp() {
            return mode == Mode.PICKER_PREVIEW || mode == Mode.APP_OVERLAY;
        }
    }

    private final class Capture {
        final Request request;
        final MediaProjection projection;
        final long deadline = SystemClock.elapsedRealtime() + SNAPSHOT_DELAY_MS;
        final Runnable freeze = this::freezeFrame;
        final Runnable timeout = this::captureTimedOut;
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
        volatile boolean visible;
        private volatile boolean previewOnly;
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
            visible = request.mode != Mode.APP_OVERLAY;
        }

        boolean canShowAppOverlay() {
            return request.mode == Mode.APP_OVERLAY && !previewOnly;
        }

        boolean isPreviewOnly() {
            return previewOnly || request.mode == Mode.PICKER_PREVIEW;
        }

        synchronized void setVisible(boolean visible) {
            this.visible = visible;
            requestOverlayOnFrame = visible;
            if (!visible && canShowAppOverlay()) ScreenFrames.clear();
        }

        synchronized void previewOnly() {
            previewOnly = true;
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
                if (canShowAppOverlay()) requestOverlayOnFrame = visible;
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
                    publish(source, pixels);
                }
            } catch (IllegalStateException error) {
                if (!closed && reader == source) fail("Не удалось получить кадр экрана", error);
            } catch (RuntimeException | OutOfMemoryError error) {
                fail("Не удалось обработать кадр экрана", error);
            }
        }

        Bitmap readPixels(Image image) {
            Image.Plane plane = image.getPlanes()[0];
            if (plane.getPixelStride() != 4) throw new IllegalArgumentException("Неподдерживаемый формат кадра");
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

        synchronized void publish(ImageReader source, Bitmap pixels) {
            if (closed || reader != source || request.choosesApp() && !visible) return;
            ScreenFrames.publish(pixels);
            if (canShowAppOverlay() && requestOverlayOnFrame) {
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
            if (capture == this) finish("Не удалось получить снимок экрана", true);
        }

        void fail(String message, Throwable error) {
            Log.w(TAG, message, error);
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
        long interval;
        long loopMs;
        boolean attached;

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
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(-1, -1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.CENTER;
            params.setTitle("TouchSensor");
            float limit = 1f;
            if (Build.VERSION.SDK_INT >= 31) {
                InputManager input = getSystemService(InputManager.class);
                limit = Math.max(0, (input == null ? .8f : input.getMaximumObscuringOpacityForTouch()) - .01f);
            }
            params.alpha = Math.min(limit, Math.max(0, request.program.root.step.value(0)));
            windows.addView(view, params);
            attached = true;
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
                    if (animated) {
                        worker.postDelayed(render, Math.max(0, interval - (SystemClock.elapsedRealtime() - started)));
                    }
                });
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                Log.w(TAG, "Overlay render failed", error);
                main.post(() -> {
                    if (overlay == this) finish("Не удалось отрисовать Screen Out", true);
                });
            }
        }

        void close() {
            closed = true;
            if (view != null) {
                view.setImageDrawable(null);
                if (attached) {
                    try {
                        windows.removeViewImmediate(view);
                    } catch (IllegalArgumentException alreadyRemoved) {
                        Log.d(TAG, "Overlay already detached");
                    }
                    attached = false;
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
