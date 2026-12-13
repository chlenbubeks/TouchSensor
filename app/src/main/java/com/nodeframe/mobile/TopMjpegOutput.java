package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** A touch-activated, device-local MJPEG publisher for a live TOP output. */
final class TopMjpegOutput implements AutoCloseable {
    private static final String TAG = "TouchSensorMjpeg";
    private static final int CLIENT_LIMIT = 4;
    private static final int MAX_EDGE = 960;
    private static final int JPEG_QUALITY = 80;
    private static final int REQUEST_BYTES = 8 * 1024;
    private static final int REQUEST_TIMEOUT_MS = 3_000;
    private static final long FRAME_INTERVAL_NS = TimeUnit.MILLISECONDS.toNanos(100);
    private static final long REPEAT_FRAME_NS = TimeUnit.SECONDS.toNanos(3);
    private static final long FIRST_FRAME_NS = TimeUnit.SECONDS.toNanos(12);
    private static final long STALLED_WRITE_NS = TimeUnit.SECONDS.toNanos(5);
    private static final byte[] STREAM_HEADER = ascii("HTTP/1.0 200 OK\r\nConnection: close\r\n"
            + "Content-Type: multipart/x-mixed-replace; boundary=frame\r\nCache-Control: no-store\r\n\r\n");
    private static final byte[] NOT_FOUND = ascii("HTTP/1.0 404 Not Found\r\nConnection: close\r\nContent-Length: 0\r\n\r\n");
    private static final byte[] CRLF = ascii("\r\n");

    private final String path = "/" + UUID.randomUUID() + "/stream.mjpg";
    private final String endpoint;
    private final ServerSocket server;
    private final ExecutorService encoder = Executors.newSingleThreadExecutor(work -> new Thread(work, "touchsensor-mjpeg-encode"));
    private final Set<Client> clients = new HashSet<>();
    private byte[] frame;
    private long lastOfferNs = Long.MIN_VALUE;
    private boolean encoding;
    private boolean closed;

    private TopMjpegOutput(ServerSocket server) {
        this.server = server;
        endpoint = "http://127.0.0.1:" + server.getLocalPort() + path;
    }

    static TopMjpegOutput start(int port) throws IOException {
        ServerSocket server = new ServerSocket();
        try {
            server.setReuseAddress(true);
            InetAddress loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
            server.bind(new InetSocketAddress(loopback, port), CLIENT_LIMIT);
            server.setSoTimeout(1_000);
            TopMjpegOutput publisher = new TopMjpegOutput(server);
            new Thread(publisher::acceptClients, "touchsensor-mjpeg-listen").start();
            return publisher;
        } catch (IOException | RuntimeException | OutOfMemoryError failure) {
            closeQuietly(server);
            throw failure;
        }
    }

    String endpoint() {
        return endpoint;
    }

    synchronized boolean isClosed() {
        return closed;
    }

    /** Samples at most 10 FPS. The caller retains ownership of the frame. */
    void offer(Bitmap image) {
        if (image == null || image.isRecycled()) return;
        long now = System.nanoTime();
        synchronized (this) {
            if (closed || encoding || lastOfferNs != Long.MIN_VALUE && now - lastOfferNs < FRAME_INTERVAL_NS) return;
            encoding = true;
            lastOfferNs = now;
        }
        Bitmap snapshot = null;
        try {
            int width = image.getWidth();
            int height = image.getHeight();
            float scale = Math.min(1f, MAX_EDGE / (float) Math.max(width, height));
            snapshot = Bitmap.createScaledBitmap(image, Math.max(1, Math.round(width * scale)),
                    Math.max(1, Math.round(height * scale)), true);
            if (snapshot == image) snapshot = image.copy(Bitmap.Config.ARGB_8888, false);
            if (snapshot != null) {
                Bitmap owned = snapshot;
                encoder.execute(() -> encode(owned));
                return;
            }
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            // A missed sample leaves the last complete JPEG available to clients.
        }
        if (snapshot != null && snapshot != image) snapshot.recycle();
        synchronized (this) {
            encoding = false;
        }
    }

    private void encode(Bitmap snapshot) {
        try {
            synchronized (this) {
                if (closed) return;
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (snapshot.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                byte[] encoded = output.toByteArray();
                synchronized (this) {
                    if (!closed) {
                        frame = encoded;
                        notifyAll();
                    }
                }
            }
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            // A missed sample leaves the last complete JPEG available to clients.
        } finally {
            snapshot.recycle();
            synchronized (this) {
                encoding = false;
            }
        }
    }

    private void acceptClients() {
        try {
            while (!server.isClosed()) {
                closeStalledClients();
                try {
                    acceptClient(server.accept());
                } catch (SocketTimeoutException waiting) {
                    // Check for stalled writes even if nobody is trying to connect.
                }
            }
        } catch (IOException | RuntimeException failure) {
            if (!server.isClosed()) Log.w(TAG, "MJPEG listener stopped", failure);
        } finally {
            close();
        }
    }

    private void acceptClient(Socket socket) {
        Client client = new Client(socket);
        synchronized (this) {
            if (closed || clients.size() >= CLIENT_LIMIT) {
                closeQuietly(socket);
                return;
            }
            clients.add(client);
        }
        try {
            new Thread(client::serve, "touchsensor-mjpeg-client").start();
        } catch (RuntimeException | OutOfMemoryError failure) {
            client.close();
            Log.w(TAG, "Could not start MJPEG client", failure);
        }
    }

    private void closeStalledClients() {
        long now = System.nanoTime();
        synchronized (this) {
            for (Client client : clients) {
                long started = client.writeStarted;
                if (started != 0 && now - started > STALLED_WRITE_NS) closeQuietly(client.socket);
            }
        }
    }

    private synchronized byte[] awaitFrame(byte[] previous) throws InterruptedException {
        long deadline = System.nanoTime() + (previous == null ? FIRST_FRAME_NS : REPEAT_FRAME_NS);
        while (!closed && (frame == null || frame == previous)) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) break;
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
        return closed ? null : frame;
    }

    @Override public void close() {
        ArrayList<Client> connected;
        synchronized (this) {
            if (closed) return;
            closed = true;
            frame = null;
            connected = new ArrayList<>(clients);
            clients.clear();
            notifyAll();
        }
        closeQuietly(server);
        for (Client client : connected) closeQuietly(client.socket);
        encoder.shutdown();
    }

    private final class Client {
        private final Socket socket;
        private volatile long writeStarted;

        Client(Socket socket) {
            this.socket = socket;
        }

        void serve() {
            try {
                socket.setSoTimeout(REQUEST_TIMEOUT_MS);
                socket.setSendBufferSize(64 * 1024);
                String request = readRequest(new BufferedInputStream(socket.getInputStream()));
                OutputStream output = new BufferedOutputStream(socket.getOutputStream());
                if (request == null) return;
                String[] words = request.split(" ", 3);
                if (words.length != 3 || !words[1].equals(path)
                        || !("GET".equals(words[0]) || "HEAD".equals(words[0]))) {
                    output.write(NOT_FOUND);
                    output.flush();
                    return;
                }
                output.write(STREAM_HEADER);
                output.flush();
                if ("HEAD".equals(words[0])) return;

                byte[] current = null;
                while ((current = awaitFrame(current)) != null) {
                    writeStarted = System.nanoTime();
                    byte[] part = ascii("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: " + current.length + "\r\n\r\n");
                    output.write(part);
                    output.write(current);
                    output.write(CRLF);
                    output.flush();
                    writeStarted = 0;
                }
            } catch (IOException disconnected) {
                // A viewer disconnect or a timed-out request ends this client only.
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                close();
            }
        }

        void close() {
            closeQuietly(socket);
            synchronized (TopMjpegOutput.this) {
                clients.remove(this);
            }
        }
    }

    /** Reads only a small HTTP request header and bounds deliberately slow requests. */
    private static String readRequest(InputStream input) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(REQUEST_TIMEOUT_MS);
        StringBuilder firstLine = new StringBuilder();
        boolean readingFirstLine = true;
        boolean emptyLine = true;
        for (int count = 0; count < REQUEST_BYTES && System.nanoTime() < deadline; count++) {
            int next = input.read();
            if (next < 0) return null;
            if (next == '\n') {
                if (emptyLine) return readingFirstLine ? null : firstLine.toString();
                emptyLine = true;
                readingFirstLine = false;
            } else if (next != '\r') {
                emptyLine = false;
                if (readingFirstLine) firstLine.append((char) next);
            }
        }
        return null;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static void closeQuietly(Closeable closeable) {
        try {
            closeable.close();
        } catch (IOException ignored) { }
    }
}
