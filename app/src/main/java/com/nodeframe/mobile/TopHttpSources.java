package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.security.NetworkSecurityPolicy;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Explicitly started HTTP video and page sources scoped to the foreground editor. */
final class TopHttpSources {
    interface FrameSource {
        Bitmap render(TopProgram.Session session, long elapsedMs) throws IOException;
    }

    private static final int MAX_SESSIONS = 4;
    private static final int MAX_SOURCE_EDGE = 960;
    private static final long STREAM_FRAME_INTERVAL_MS = 66;
    private static final long STREAM_OUTPUT_INTERVAL_MS = 104;
    private static final long WEB_FRAME_INTERVAL_MS = 700;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ConcurrentHashMap<String, Job> JOBS = new ConcurrentHashMap<>();
    private static final AtomicLong GENERATION = new AtomicLong();

    private TopHttpSources() { }

    static void startStream(Context context, String id, String address) {
        URL url = checkedUrl(address, false);
        if ("http".equals(url.getProtocol()) && !NetworkSecurityPolicy.getInstance()
                .isCleartextTrafficPermitted(url.getHost())) {
            throw new IllegalArgumentException(tr("Cleartext HTTP is unavailable. Enter an HTTPS stream URL.",
                    "Незашифрованный HTTP недоступен. Введите адрес потока с HTTPS."));
        }
        StreamJob job = new StreamJob(url);
        replace(id, job);
        job.worker = new Thread(job, "touchsensor-stream-in");
        job.worker.start();
    }

    static void startWeb(Context context, String id, String address, boolean javascript) {
        URL url = checkedUrl(address, true);
        WebJob job = new WebJob();
        replace(id, job);
        try {
            job.open(context, url, javascript);
        } catch (RuntimeException error) {
            job.fail(tr("Could not start Android WebView", "Не удалось запустить Android WebView"));
            job.releaseView();
        }
    }

    static void startOutput(Context context, String id, int port, FrameSource source) throws IOException {
        if (port < 0 || port > 65_535) throw new IllegalArgumentException(tr("Enter a port from 0 to 65535",
                "Введите порт от 0 до 65535"));
        stop(id);
        checkCapacity();
        TopMjpegOutput output;
        try {
            output = TopMjpegOutput.start(port);
        } catch (IOException error) {
            throw new IOException(tr("Could not open this local port", "Не удалось открыть локальный порт"), error);
        }
        OutputJob job = new OutputJob(context.getApplicationContext(), output, source);
        JOBS.put(id, job);
        job.worker = new Thread(job, "touchsensor-stream-out-frames");
        job.worker.start();
    }

    static void stop(String id) {
        Job job = JOBS.remove(id);
        if (job != null) job.close();
    }

    static void stopAll() {
        for (String id : JOBS.keySet()) stop(id);
    }

    static boolean active(String id) {
        Job job = JOBS.get(id);
        return job != null && job.isActive();
    }

    static boolean hasActiveInputs() {
        for (Job job : JOBS.values()) {
            if (!(job instanceof OutputJob) && job.isActive()) return true;
        }
        return false;
    }

    static String status(String id) {
        Job job = JOBS.get(id);
        return job == null ? null : job.status;
    }

    static long generation() {
        return GENERATION.get();
    }

    static Bitmap frame(Context context, String id, GraphDocument.Type type, int width, int height) {
        Job job = JOBS.get(id);
        if ((job instanceof StreamJob && type == GraphDocument.Type.TOP_VIDEO_STREAM_IN)
                || (job instanceof WebJob && type == GraphDocument.Type.TOP_WEB_RENDER)) {
            return job.frame;
        }
        return null;
    }

    private static void replace(String id, Job job) {
        stop(id);
        checkCapacity();
        JOBS.put(id, job);
    }

    private static void checkCapacity() {
        JOBS.entrySet().removeIf(entry -> entry.getValue().closed || entry.getValue().failed);
        if (JOBS.size() >= MAX_SESSIONS) {
            throw new IllegalStateException(tr("Stop a stream or web page before starting another",
                    "Перед запуском остановите другой поток или веб-страницу"));
        }
    }

    static URL checkedUrl(String address, boolean httpsOnly) {
        try {
            URI url = new URI(address == null ? "" : address.trim());
            String scheme = url.getScheme();
            if (url.getHost() != null && url.getRawUserInfo() == null && url.getPort() <= 65_535
                    && ("https".equalsIgnoreCase(scheme) || !httpsOnly && "http".equalsIgnoreCase(scheme))) {
                return url.toURL();
            }
        } catch (IOException | URISyntaxException ignored) {
            // Fall through to the localized validation message.
        }
        throw new IllegalArgumentException(httpsOnly
                ? tr("Enter an HTTPS page URL", "Введите HTTPS-адрес страницы")
                : tr("Enter an HTTP or HTTPS stream URL", "Введите HTTP- или HTTPS-адрес потока"));
    }

    private abstract static class Job {
        volatile boolean closed;
        volatile boolean failed;
        volatile String status;
        volatile Bitmap frame;
        Thread worker;

        boolean isActive() {
            return !closed && !failed;
        }

        synchronized void publish(Bitmap image) {
            if (closed) {
                image.recycle();
                return;
            }
            frame = image;
            GENERATION.incrementAndGet();
        }

        synchronized void fail(String message) {
            if (closed) return;
            status = message;
            failed = true;
            clearFrame();
        }

        synchronized void close() {
            closed = true;
            clearFrame();
            if (worker != null) worker.interrupt();
        }

        private void clearFrame() {
            // Drawers can still hold the last bitmap. Let it be reclaimed after their reference is released.
            if (frame != null) {
                frame = null;
                GENERATION.incrementAndGet();
            }
        }
    }

    private static final class StreamJob extends Job implements Runnable {
        private final URL initialUrl;
        private long lastDecode;
        private volatile HttpURLConnection connection;

        StreamJob(URL url) {
            initialUrl = url;
            status = tr("Connecting to video stream…", "Подключение к видеопотоку…");
        }

        @Override public void run() {
            int reconnects = 0;
            while (!closed) {
                Bitmap previousFrame = frame;
                try {
                    readResponse();
                    reconnects = 0;
                    Thread.sleep(200);
                } catch (IOException | RuntimeException | OutOfMemoryError error) {
                    if (closed) return;
                    // A connection that delivered a frame has recovered, even if it ended with EOF.
                    if (frame != previousFrame) reconnects = 0;
                    if (frame == null || ++reconnects > 2) {
                        fail(tr("Could not read the MJPEG or JPEG stream", "Не удалось прочитать поток MJPEG или JPEG"));
                        return;
                    }
                    status = tr("Reconnecting to video stream…", "Восстановление видеопотока…");
                    try {
                        Thread.sleep(750);
                    } catch (InterruptedException cancelled) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                } catch (InterruptedException cancelled) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        private void readResponse() throws IOException {
            URL url = initialUrl;
            for (int redirect = 0; redirect <= 4 && !closed; redirect++) {
                HttpURLConnection http = (HttpURLConnection) url.openConnection();
                connection = http;
                http.setInstanceFollowRedirects(false);
                http.setConnectTimeout(6_000);
                http.setReadTimeout(6_000);
                http.setUseCaches(false);
                http.setRequestProperty("Accept", "multipart/x-mixed-replace, image/jpeg");
                try {
                    int code = http.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String location = http.getHeaderField("Location");
                        if (location == null) throw new IOException("Missing stream redirect URL");
                        url = checkedUrl(new URL(url, location).toExternalForm(), "https".equals(url.getProtocol()));
                        continue;
                    }
                    if (code < 200 || code >= 300) throw new IOException("Video stream request failed");
                    if (closed) return;
                    String type = http.getContentType();
                    String mediaType = type == null ? "" : type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
                    try (InputStream input = responseBody(http)) {
                        if ("image/jpeg".equals(mediaType) || "image/jpg".equals(mediaType)) {
                            decode(MjpegStreamReader.readSingleFrame(input, http.getContentLengthLong()));
                            return;
                        }
                        if (!"multipart/x-mixed-replace".equals(mediaType) && !"multipart/mixed".equals(mediaType)) {
                            throw new IOException("Unrecognized video stream media type");
                        }
                        MjpegStreamReader reader = new MjpegStreamReader(input, type);
                        byte[] encoded;
                        while (!closed && (encoded = reader.nextFrame()) != null) decode(encoded);
                        if (!closed) throw new IOException("MJPEG stream ended");
                        return;
                    }
                } finally {
                    connection = null;
                    http.disconnect();
                }
            }
            if (!closed) throw new IOException("Too many video stream redirects");
        }

        private InputStream responseBody(HttpURLConnection http) throws IOException {
            InputStream cancellable = new FilterInputStream(http.getInputStream()) {
                @Override public int read(byte[] buffer, int offset, int count) throws IOException {
                    if (closed) throw new IOException("Video stream closed");
                    return super.read(buffer, offset, count);
                }
            };
            return new BufferedInputStream(cancellable, 32 * 1024);
        }

        private void decode(byte[] encoded) throws IOException {
            long now = SystemClock.elapsedRealtime();
            if (closed || lastDecode != 0 && now - lastDecode < STREAM_FRAME_INTERVAL_MS) return;
            lastDecode = now;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(encoded, 0, encoded.length, options);
            if (!"image/jpeg".equals(options.outMimeType) || options.outWidth <= 0 || options.outHeight <= 0) {
                throw new IOException("Video stream frame is not a JPEG image");
            }
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > MAX_SOURCE_EDGE) {
                options.inSampleSize *= 2;
            }
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap image = BitmapFactory.decodeByteArray(encoded, 0, encoded.length, options);
            if (image == null) throw new IOException("Could not decode JPEG frame");
            publish(image);
            status = tr("Receiving video frames", "Приём кадров видео");
        }

        @Override void close() {
            super.close();
            HttpURLConnection http = connection;
            if (http != null) {
                // Disconnect can wait for a blocked read. Keep it off the Activity thread.
                new Thread(http::disconnect, "touchsensor-stream-close").start();
            }
        }
    }

    private static final class OutputJob extends Job implements Runnable {
        private final Context context;
        private final TopMjpegOutput output;
        private final FrameSource source;

        OutputJob(Context context, TopMjpegOutput output, FrameSource source) {
            this.context = context;
            this.output = output;
            this.source = source;
            status = output.endpoint();
        }

        @Override public void run() {
            long start = SystemClock.elapsedRealtime();
            try (TopProgram.Session session = new TopProgram.Session(context)) {
                while (!closed) {
                    if (output.isClosed()) throw new IOException("Local stream endpoint closed");
                    long begin = SystemClock.elapsedRealtime();
                    Bitmap bitmap = source.render(session, begin - start);
                    if (!closed && bitmap != null) output.offer(bitmap);
                    long end = SystemClock.elapsedRealtime();
                    Thread.sleep(Math.max(1, STREAM_OUTPUT_INTERVAL_MS - (end - begin)));
                }
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                if (!closed) fail(tr("Could not render the video stream output", "Не удалось отрисовать выход видеопотока"));
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
            } finally {
                output.close();
            }
        }

        @Override void close() {
            super.close();
            output.close();
        }
    }

    private static final class WebJob extends Job {
        private static final int WEB_WIDTH = 960;
        private static final int WEB_HEIGHT = 540;

        private final Runnable capture = this::capture;
        private final Runnable timeout = this::unavailable;
        private WebView view;

        void open(Context context, URL page, boolean javascript) {
            status = tr("Loading web page…", "Загрузка веб-страницы…");
            view = new WebView(context);
            view.setBackgroundColor(Color.TRANSPARENT);
            view.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            WebSettings settings = view.getSettings();
            settings.setJavaScriptEnabled(javascript);
            settings.setDomStorageEnabled(false);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setSupportMultipleWindows(false);
            settings.setJavaScriptCanOpenWindowsAutomatically(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            settings.setMediaPlaybackRequiresUserGesture(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);
            view.setWebChromeClient(new WebChromeClient() {
                @Override public void onPermissionRequest(PermissionRequest request) {
                    request.deny();
                }
            });
            view.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView source, WebResourceRequest request) {
                    return !isHttps(request.getUrl());
                }

                @Override public WebResourceResponse shouldInterceptRequest(WebView source, WebResourceRequest request) {
                    return isHttps(request.getUrl()) ? null : new WebResourceResponse("text/plain", "UTF-8",
                            new ByteArrayInputStream(new byte[0]));
                }

                @Override public void onPageFinished(WebView source, String url) {
                    if (source != view || closed || failed || !isHttps(Uri.parse(url))) return;
                    MAIN.removeCallbacks(timeout);
                    MAIN.removeCallbacks(capture);
                    MAIN.postDelayed(capture, 200);
                }

                @Override public void onReceivedError(WebView source, WebResourceRequest request, WebResourceError error) {
                    if (request.isForMainFrame()) unavailable();
                }

                @Override public void onReceivedHttpError(WebView source, WebResourceRequest request,
                                                         WebResourceResponse error) {
                    if (request.isForMainFrame()) unavailable();
                }

                @Override public boolean onRenderProcessGone(WebView source, RenderProcessGoneDetail detail) {
                    unavailable();
                    return true;
                }
            });
            view.measure(View.MeasureSpec.makeMeasureSpec(WEB_WIDTH, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(WEB_HEIGHT, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, WEB_WIDTH, WEB_HEIGHT);
            MAIN.postDelayed(timeout, 30_000);
            view.loadUrl(page.toExternalForm());
        }

        private void capture() {
            if (closed || failed || view == null) return;
            try {
                Bitmap image = Bitmap.createBitmap(WEB_WIDTH, WEB_HEIGHT, Bitmap.Config.ARGB_8888);
                image.eraseColor(Color.TRANSPARENT);
                view.draw(new Canvas(image));
                publish(image);
                status = tr("Rendering web page", "Рендер веб-страницы");
                MAIN.postDelayed(capture, WEB_FRAME_INTERVAL_MS);
            } catch (RuntimeException | OutOfMemoryError error) {
                unavailable();
            }
        }

        private void unavailable() {
            if (closed || failed) return;
            fail(tr("Could not load or render the web page", "Не удалось загрузить или отрисовать веб-страницу"));
            MAIN.post(this::releaseView);
        }

        private void releaseView() {
            MAIN.removeCallbacks(timeout);
            MAIN.removeCallbacks(capture);
            if (view != null) {
                view.destroy();
                view = null;
            }
        }

        @Override void close() {
            super.close();
            releaseView();
        }

        private static boolean isHttps(Uri url) {
            return "https".equalsIgnoreCase(url.getScheme()) && url.getHost() != null && url.getUserInfo() == null;
        }
    }
}
