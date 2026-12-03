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
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Owns an explicitly started whole-display capture session or visual overlay. */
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

    private final Handler main = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) finish(OFF, false);
        }
    };
    private final DisplayManager.DisplayListener displaysChanged = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { }
        @Override public void onDisplayRemoved(int id) {
            if (id == Display.DEFAULT_DISPLAY) finish(OFF, false);
        }
        @Override public void onDisplayChanged(int id) {
            if (id == Display.DEFAULT_DISPLAY && capture != null) resizeToCurrentDisplay();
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
        MediaProjectionManager manager = context.getSystemService(MediaProjectionManager.class);
        if (manager == null) throw new IllegalStateException("Захват экрана недоступен");
        return Build.VERSION.SDK_INT >= 34
                ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : manager.createScreenCaptureIntent();
    }

    public static boolean needsCapture(GraphDocument document, String nodeId) {
        return outputProgram(document, nodeId).screenInput;
    }

    public static void startCapture(Context context, int resultCode, Intent resultData) {
        enqueue(context, null, null, checkedConsent(resultCode, resultData));
    }

    public static void startOutput(Context context, GraphDocument document, String nodeId,
                                   ProjectSettings settings, int resultCode, Intent resultData) {
        if (Build.VERSION.SDK_INT < 26) {
            throw new IllegalStateException("Вывод поверх приложений доступен с Android 8");
        }
        if (!Settings.canDrawOverlays(context)) {
            throw new IllegalStateException("Разрешите вывод поверх других приложений");
        }
        TopProgram program = outputProgram(document, nodeId);
        if (program.deviceInput) {
            throw new IllegalArgumentException("Вывод поверх приложений не поддерживает графы с камерой или микрофоном");
        }
        Intent consent = program.screenInput ? checkedConsent(resultCode, resultData) : null;
        enqueue(context, program, settings == null ? ProjectSettings.DEFAULT : settings, consent);
    }

    public static boolean isRunning() {
        return running;
    }

    public static String status() {
        return status;
    }

    public static void stop(Context context) {
        synchronized (ScreenSessionService.class) {
            pending = null;
        }
        if (!context.stopService(new Intent(context, ScreenSessionService.class))) {
            running = false;
            status = OFF;
        }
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
                                             ProjectSettings settings, Intent consent) {
        if (running) throw new IllegalStateException("Сначала остановите текущую экранную сессию");
        long id = ++nextId;
        pending = new Request(id, program, settings, consent);
        running = true;
        status = "Запуск экранной сессии…";
        Intent start = new Intent(context, ScreenSessionService.class).setAction(ACTION_START)
                .putExtra(JOB_ID, id);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(start);
            else context.startService(start);
        } catch (RuntimeException error) {
            pending = null;
            running = false;
            status = "Android не разрешил запустить экранную сессию";
            throw new IllegalStateException(status, error);
        }
    }

    private static synchronized Request take(long id) {
        if (pending == null || pending.id != id) return null;
        Request request = pending;
        pending = null;
        return request;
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
            else if (active == null) stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(intent.getAction())) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        Request request = take(id);
        if (request == null) {
            if (active == null && !hasPending()) stopSelf(startId);
            return START_NOT_STICKY;
        }
        clearSession();
        active = request;
        try {
            KeyguardManager keyguard = getSystemService(KeyguardManager.class);
            if (keyguard != null && keyguard.isKeyguardLocked()) {
                throw new IllegalStateException("Экран заблокирован");
            }
            if (request.consent != null) {
                announce(request.snapshot() ? "Снимок через 3 секунды" : "Захват всего экрана", true);
                beginCapture(request);
            } else {
                announce("Эффект поверх приложений", false);
                beginOverlay(request);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Screen session could not start", error);
            finish("Не удалось начать экранную сессию", true);
        }
        return START_NOT_STICKY;
    }

    private static synchronized boolean hasPending() {
        return pending != null;
    }

    private void announce(String message, boolean projection) {
        status = message;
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
        try {
            DisplayMetrics metrics = displayMetrics();
            capture.resize(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi);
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
        worker.post(overlay.render);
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
        status = message;
        running = false;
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
            if (running) status = OFF;
            running = false;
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
        Intent consent;

        Request(long id, TopProgram program, ProjectSettings settings, Intent consent) {
            this.id = id;
            this.program = program;
            this.settings = settings;
            this.consent = consent;
        }

        boolean snapshot() {
            return program != null;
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
                if (capture == Capture.this) resizeToCurrentDisplay();
            }
        };
        volatile ImageReader reader;
        volatile boolean closed;
        VirtualDisplay display;
        ByteBuffer unpacked;
        Bitmap latest;
        ImageReader latestReader;
        long lastFrameMs;
        boolean frozen;

        Capture(Request request, MediaProjection projection) {
            this.request = request;
            this.projection = projection;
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
            makeReader(size[0], size[1]);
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
            if (!closed && reader == source) ScreenFrames.publish(pixels);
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
        volatile boolean closed;
        TopProgram.Session session;
        ImageView view;
        int width;
        int height;
        long interval;
        long loopMs;
        boolean attached;

        Overlay(Request request) {
            this.request = request;
        }

        void attach() {
            int[] size = frameSize(request.settings.width, request.settings.height);
            width = size[0];
            height = size[1];
            interval = Math.max(1, 1_000L / Math.min(30, request.settings.frameRate));
            loopMs = Math.max(1, request.settings.timelineMicros() / 1_000L);
            view = new ImageView(ScreenSessionService.this);
            view.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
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

        void renderFrame() {
            if (closed) return;
            long started = SystemClock.elapsedRealtime();
            try {
                if (session == null) session = new TopProgram.Session(getApplicationContext());
                Bitmap frame = session.render(request.program, width, height, (started - launchedAt) % loopMs);
                main.post(() -> {
                    if (closed || overlay != this) return;
                    view.setImageBitmap(frame);
                    if (request.program.animated) {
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
}
