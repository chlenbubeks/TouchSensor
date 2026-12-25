package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.view.WindowManager;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** Foreground-only, explicitly enabled local device sources. */
final class LiveInputs {
    private static LiveInputs instance;
    private static final int AUDIO_RATE = 44100;
    private static final float[] SILENCE = new float[6];

    private enum CameraStatus {
        DISABLED("Enable the camera in Device In", "Включите камеру в Device In"),
        OPENING("Opening camera…", "Открываем камеру…"),
        MISSING("This camera is not available on the device", "Этой камеры нет на устройстве"),
        START_FAILED("Could not start camera capture", "Не удалось начать съёмку"),
        CONFIGURATION_FAILED("Could not configure the camera", "Не удалось настроить камеру"),
        STREAM_FAILED("Could not open the camera stream", "Не удалось открыть поток камеры"),
        DISCONNECTED("Camera disconnected", "Камера отключена"),
        UNAVAILABLE("The camera is unavailable or in use", "Камера недоступна или занята");

        private final String english;
        private final String russian;

        CameraStatus(String english, String russian) {
            this.english = english;
            this.russian = russian;
        }

        String text() { return tr(english, russian); }
    }

    static synchronized LiveInputs shared(Context context) {
        if (instance == null) instance = new LiveInputs(context.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final Handler worker;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArraySet<Runnable> cameraObservers = new CopyOnWriteArraySet<>();
    private final AtomicLong cameraRevision = new AtomicLong();
    private final AtomicBoolean cameraUpdatePending = new AtomicBoolean();
    private final Runnable notifyCameraObservers = () -> {
        cameraUpdatePending.set(false);
        for (Runnable observer : cameraObservers) observer.run();
    };
    private volatile boolean foreground;
    private volatile int requestedLens = -1;
    private volatile int requestedFps = 24;
    private volatile boolean requestedCapture = true;
    private volatile float requestedExposure;
    private volatile boolean wantsMicrophone;
    private volatile Bitmap cameraFrame;
    private volatile int frameLens = -1;
    private volatile CameraStatus cameraStatus = CameraStatus.DISABLED;
    private volatile float[] microphone = SILENCE;
    private AudioRecord audioRecord;
    private int audioGeneration;
    private int generation;
    private int openLens = -1;
    private int openFps;
    private boolean cameraFailed;
    private ImageReader reader;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private CaptureRequest.Builder repeatingRequest;
    private Range<Integer> exposureRange;
    private float exposureStep;
    private float appliedExposure;

    private LiveInputs(Context context) {
        this.context = context;
        HandlerThread thread = new HandlerThread("touchsensor-camera");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    void onHostStart() {
        foreground = true;
        worker.post(this::configureCamera);
        startMicrophone();
    }

    void onHostStop() {
        foreground = false;
        cameraFrame = null;
        worker.post(this::configureCamera);
        stopMicrophone();
    }

    boolean enableCamera(int facing, int fps) {
        return enableCamera(facing, fps, true, 0f);
    }

    boolean enableCamera(int facing, int fps, boolean capture, float exposureEv) {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        int lens = facing == 0 ? CameraCharacteristics.LENS_FACING_BACK : CameraCharacteristics.LENS_FACING_FRONT;
        int rate = Math.max(5, Math.min(60, fps));
        float exposure = Float.isFinite(exposureEv) ? Math.max(-6f, Math.min(6f, exposureEv)) : 0f;
        if (requestedLens == lens && requestedFps == rate && requestedCapture == capture
                && requestedExposure == exposure) return true;
        if (requestedLens != lens || requestedFps != rate) cameraStatus = CameraStatus.OPENING;
        if (requestedLens != lens) cameraFrame = null;
        requestedLens = lens;
        requestedFps = rate;
        requestedCapture = capture;
        requestedExposure = exposure;
        cameraChanged(true);
        worker.post(this::configureCamera);
        return true;
    }

    /** Only a user request may retry unchanged settings after a Camera2 failure. */
    void retryCamera() {
        worker.post(() -> {
            if (foreground && requestedLens != -1 && cameraFailed) {
                closeCamera();
                configureCamera();
            }
        });
    }

    void disableCamera() {
        if (requestedLens == -1) return;
        requestedLens = -1;
        cameraFrame = null;
        cameraStatus = CameraStatus.DISABLED;
        cameraChanged(true);
        worker.post(this::configureCamera);
    }

    long cameraRevision() { return cameraRevision.get(); }

    void addCameraObserver(Runnable observer) { cameraObservers.add(observer); }

    void removeCameraObserver(Runnable observer) { cameraObservers.remove(observer); }

    private synchronized void cameraChanged(boolean immediate) {
        cameraRevision.incrementAndGet();
        if (cameraObservers.isEmpty()) return;
        if (immediate) {
            cameraUpdatePending.set(true);
            main.removeCallbacks(notifyCameraObservers);
            main.post(notifyCameraObservers);
        } else if (cameraUpdatePending.compareAndSet(false, true)) {
            main.postDelayed(notifyCameraObservers, 150);
        }
    }

    Bitmap cameraFrame(int facing) {
        int lens = facing == 0 ? CameraCharacteristics.LENS_FACING_BACK : CameraCharacteristics.LENS_FACING_FRONT;
        return foreground && requestedLens == lens && frameLens == lens ? cameraFrame : null;
    }

    String cameraStatus(int facing) {
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return tr("Camera permission is required", "Нужно разрешение камеры");
        }
        int lens = facing == 0 ? CameraCharacteristics.LENS_FACING_BACK : CameraCharacteristics.LENS_FACING_FRONT;
        if (requestedLens == lens && !requestedCapture) {
            return tr("Camera capture is paused", "Захват камеры приостановлен");
        }
        return requestedLens == lens ? cameraStatus.text()
                : tr("Enable this camera in Device In", "Включите эту камеру в Device In");
    }

    @SuppressLint("MissingPermission")
    private void configureCamera() {
        int lens = foreground ? requestedLens : -1;
        int fps = requestedFps;
        if (openLens == lens && (lens == -1 || openFps == fps)) {
            if (session != null && repeatingRequest != null && applyRequestedExposure(repeatingRequest)) {
                try {
                    session.setRepeatingRequest(repeatingRequest.build(), null, worker);
                } catch (Exception ignored) {
                    // A preview session may be closing while a parameter update is queued.
                }
            }
            return;
        }
        closeCamera();
        if (lens == -1 || context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        openLens = lens;
        openFps = fps;
        cameraStatus = CameraStatus.OPENING;
        cameraChanged(true);
        int token = generation;
        try {
            CameraManager manager = context.getSystemService(CameraManager.class);
            if (manager == null) throw new IllegalStateException("Camera service is unavailable");
            String selected = null;
            CameraCharacteristics traits = null;
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics next = manager.getCameraCharacteristics(id);
                Integer facing = next.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == lens) { selected = id; traits = next; break; }
            }
            if (selected == null || traits == null) {
                failCamera(token, CameraStatus.MISSING);
                return;
            }
            android.hardware.camera2.params.StreamConfigurationMap map =
                    traits.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map == null ? null : map.getOutputSizes(ImageFormat.YUV_420_888);
            if (sizes == null || sizes.length == 0) throw new IllegalStateException("No supported camera format");
            Size size = Arrays.stream(sizes).min(java.util.Comparator.comparingLong(s ->
                    Math.abs((long) s.getWidth() * s.getHeight() - 640L * 480L))).orElse(sizes[0]);
            Range<Integer>[] ranges = traits.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            Range<Integer> range = ranges == null ? null : Arrays.stream(ranges).min(java.util.Comparator
                    .comparingInt((Range<Integer> rangeValue) -> Math.abs(rangeValue.getUpper() - fps) * 2
                            + Math.abs(rangeValue.getLower() - fps))).orElse(null);
            Integer rotation = traits.get(CameraCharacteristics.SENSOR_ORIENTATION);
            int angle = rotation == null ? 0 : rotation;
            exposureRange = traits.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
            Rational step = traits.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
            exposureStep = step == null ? 0 : step.floatValue();
            appliedExposure = Float.NaN;
            ImageReader input = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
            reader = input;
            input.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                private long last;
                @Override public void onImageAvailable(ImageReader source) {
                    try (Image image = source.acquireLatestImage()) {
                        if (image == null || !wanted(lens, fps, token) || !requestedCapture) return;
                        long now = SystemClock.elapsedRealtime();
                        if (now - last < 1000 / fps) return;
                        last = now;
                        Bitmap frame = readImage(image, displayAngle(lens, angle));
                        if (wanted(lens, fps, token) && requestedCapture) {
                            boolean firstFrame = cameraFrame == null;
                            frameLens = lens;
                            cameraFrame = frame;
                            cameraChanged(firstFrame);
                        }
                    } catch (RuntimeException ignored) {
                        // The ImageReader may close between queued callbacks.
                    }
                }
            }, worker);
            manager.openCamera(selected, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice device) {
                    if (!wanted(lens, fps, token)) { device.close(); return; }
                    camera = device;
                    try {
                        CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        request.addTarget(input.getSurface());
                        if (range != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range);
                        applyRequestedExposure(request);
                        device.createCaptureSession(Collections.singletonList(input.getSurface()),
                                new CameraCaptureSession.StateCallback() {
                                    @Override public void onConfigured(CameraCaptureSession configured) {
                                        if (!wanted(lens, fps, token)) { configured.close(); return; }
                                        session = configured;
                                        repeatingRequest = request;
                                        applyRequestedExposure(request);
                                        try { configured.setRepeatingRequest(request.build(), null, worker); }
                                        catch (Exception error) { failCamera(token, CameraStatus.START_FAILED); }
                                    }
                                    @Override public void onConfigureFailed(CameraCaptureSession failed) {
                                        failed.close();
                                        failCamera(token, CameraStatus.CONFIGURATION_FAILED);
                                    }
                                }, worker);
                    } catch (Exception error) { failCamera(token, CameraStatus.STREAM_FAILED); }
                }
                @Override public void onDisconnected(CameraDevice device) {
                    device.close();
                    failCamera(token, CameraStatus.DISCONNECTED);
                }
                @Override public void onError(CameraDevice device, int error) {
                    device.close();
                    failCamera(token, CameraStatus.UNAVAILABLE);
                }
            }, worker);
        } catch (Exception error) {
            failCamera(token, CameraStatus.UNAVAILABLE);
        }
    }

    private boolean wanted(int lens, int fps, int token) {
        return foreground && requestedLens == lens && requestedFps == fps && generation == token;
    }

    private boolean applyRequestedExposure(CaptureRequest.Builder request) {
        float exposure = requestedExposure;
        if (exposureRange == null || exposureStep <= 0 || exposure == appliedExposure) return false;
        int compensation = exposureRange.clamp(Math.round(exposure / exposureStep));
        request.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, compensation);
        appliedExposure = exposure;
        return true;
    }

    private int displayAngle(int lens, int sensorAngle) {
        WindowManager manager = context.getSystemService(WindowManager.class);
        int deviceAngle = manager == null ? 0 : manager.getDefaultDisplay().getRotation() * 90;
        int sign = lens == CameraCharacteristics.LENS_FACING_FRONT ? 1 : -1;
        return Math.floorMod(sensorAngle + sign * deviceAngle, 360);
    }

    private void failCamera(int token, CameraStatus message) {
        if (generation != token) return;
        int failedLens = openLens;
        int failedRate = openFps;
        closeCamera();
        openLens = failedLens;
        openFps = failedRate;
        cameraFailed = true;
        cameraStatus = message;
        cameraChanged(true);
    }

    private void closeCamera() {
        generation++;
        openLens = -1;
        cameraFailed = false;
        cameraFrame = null;
        repeatingRequest = null;
        exposureRange = null;
        exposureStep = 0;
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        if (reader != null) { reader.close(); reader = null; }
    }

    private static Bitmap readImage(Image image, int rotation) {
        Rect area = image.getCropRect();
        int step = Math.max(1, (Math.max(area.width(), area.height()) + 639) / 640);
        int width = (area.width() + step - 1) / step;
        int height = (area.height() + step - 1) / step;
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer y = planes[0].getBuffer(), u = planes[1].getBuffer(), v = planes[2].getBuffer();
        int[] rgb = new int[width * height];
        for (int iy = 0; iy < height; iy++) {
            int row = area.top + iy * step;
            for (int ix = 0; ix < width; ix++) {
                int col = area.left + ix * step;
                int luma = Math.max(0, sample(y, planes[0], row, col) - 16);
                int cb = sample(u, planes[1], row / 2, col / 2) - 128;
                int cr = sample(v, planes[2], row / 2, col / 2) - 128;
                int a = 298 * luma + 128;
                rgb[iy * width + ix] = 0xff000000 | (byteRange((a + 409 * cr) >> 8) << 16)
                        | (byteRange((a - 100 * cb - 208 * cr) >> 8) << 8) | byteRange((a + 516 * cb) >> 8);
            }
        }
        Bitmap frame = Bitmap.createBitmap(rgb, width, height, Bitmap.Config.ARGB_8888);
        if (rotation == 0) return frame;
        Matrix matrix = new Matrix();
        matrix.setRotate(rotation);
        Bitmap oriented = Bitmap.createBitmap(frame, 0, 0, width, height, matrix, true);
        if (oriented != frame) frame.recycle();
        return oriented;
    }

    private static int sample(ByteBuffer data, Image.Plane plane, int row, int col) {
        return data.get(data.position() + row * plane.getRowStride() + col * plane.getPixelStride()) & 255;
    }

    private static int byteRange(int value) { return Math.max(0, Math.min(255, value)); }

    boolean enableMicrophone() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false;
        wantsMicrophone = true;
        startMicrophone();
        return true;
    }

    void disableMicrophone() {
        wantsMicrophone = false;
        stopMicrophone();
    }

    float[] microphone() { return foreground ? microphone : SILENCE; }

    @SuppressLint("MissingPermission")
    private synchronized void startMicrophone() {
        if (!foreground || !wantsMicrophone || audioRecord != null
                || context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        try {
            int min = AudioRecord.getMinBufferSize(AUDIO_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min < 0) return;
            AudioRecord record = new AudioRecord(MediaRecorder.AudioSource.MIC, AUDIO_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096));
            if (record.getState() != AudioRecord.STATE_INITIALIZED) { record.release(); return; }
            try { record.startRecording(); }
            catch (RuntimeException error) { record.release(); throw error; }
            audioRecord = record;
            int token = ++audioGeneration;
            new Thread(() -> readAudio(record, token), "touchsensor-mic").start();
        } catch (RuntimeException ignored) {
            microphone = SILENCE;
        }
    }

    private volatile BandWindow.Microphone latestMic;
    float bandValue(GraphDocument.Step step) {
        BandWindow.Microphone detector=latestMic;
        return foreground&&detector!=null ? detector.level(step) : 0;
    }
    private void readAudio(AudioRecord record, int token) {
        BandWindow.Microphone detector=new BandWindow.Microphone(AUDIO_RATE);
        short[] samples = new short[1024];
        try {
            while (foreground && wantsMicrophone) {
                int count = record.read(samples, 0, samples.length);
                if (count <= 0) break;
                float[] features = analyze(samples, count, AUDIO_RATE);
                detector.accept(samples,count);
                synchronized (this) {
                    if (audioGeneration != token) break;
                    microphone = features;
                    latestMic=detector;
                }
            }
        } catch (RuntimeException ignored) {
            // The recorder can be stopped by the user while read() is pending.
        } finally {
            synchronized (this) {
                if (audioRecord == record) {
                    audioRecord = null;
                    latestMic=null;
                    microphone = SILENCE;
                }
            }
            record.release();
        }
    }

    private synchronized void stopMicrophone() {
        AudioRecord record = audioRecord;
        audioRecord = null;
        audioGeneration++;
        latestMic=null;
        microphone = SILENCE;
        if (record != null) try { record.stop(); } catch (RuntimeException ignored) { }
    }

    static float[] analyze(short[] samples, int count, int rate) {
        if (count == 0) return SILENCE;
        double energy = 0, bass = 0, mid = 0, treble = 0, peak = 0;
        double low = 0, middle = 0;
        double c0 = 1 - Math.exp(-2 * Math.PI * 200 / rate);
        double c1 = 1 - Math.exp(-2 * Math.PI * 2400 / rate);
        for (int i = 0; i < count; i++) {
            double value = samples[i] / 32768d;
            low += (value - low) * c0;
            middle += (value - middle) * c1;
            energy += value * value;
            peak = Math.max(peak, Math.abs(value));
            bass += low * low;
            mid += (middle - low) * (middle - low);
            treble += (value - middle) * (value - middle);
        }
        float rms = (float) Math.sqrt(energy / count);
        return new float[]{rms, rms, (float) peak, (float) Math.sqrt(bass / count),
                (float) Math.sqrt(mid / count), (float) Math.sqrt(treble / count)};
    }
}
