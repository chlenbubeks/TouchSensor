package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.net.Uri;

import org.json.JSONObject;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Snapshot on the UI thread, then check each distinct content URI once off the UI thread. */
final class ProjectMedia {
    private ProjectMedia() {}

    record Slot(String id, String name, String kind, String uri) {
        String label() {
            String type =
                    switch (kind) {
                        case "image" -> tr("Photo", "Фото");
                        case "audio" -> tr("Audio", "Звук");
                        case "glb" -> "GLB";
                        default -> tr("Video", "Видео");
                    };
            return type + "  ·  " + name;
        }
    }

    static Timeline template(Timeline original) {
        Timeline copy = new Timeline(original.data.toString());
        Timeline.put(
                copy.data,
                "name",
                original.data.optString("name") + tr(" · Template", " · Шаблон"));
        for (JSONObject c : copy.ordered()) {
            switch (c.optString("kind")) {
                case "video", "image", "audio" -> Timeline.put(c, "uri", "");
            }
        }
        return copy;
    }

    static void clear(GraphDocument copy) {
        for (GraphDocument.Node n : copy.nodes()) {
            if (n.type.isMediaFile()) n.uri = null;
        }
    }

    static boolean vacant(JSONObject c) {
        if (!c.optString("uri", "").isEmpty()) return false;
        String kind = c.optString("kind");
        return "video".equals(kind) || "audio".equals(kind) || "image".equals(kind);
    }

    static List<Slot> slots(Timeline t) {
        List<Slot> out = new ArrayList<>();
        for (JSONObject c : t.ordered()) {
            String kind = c.optString("kind");
            if (!kind.equals("video") && !kind.equals("image") && !kind.equals("audio")) continue;
            String name = c.optString("name", kind) + "  ·  " + t.time(Timeline.start(c));
            out.add(new Slot(c.optString("id"), name, kind, c.optString("uri", "")));
        }
        return out;
    }

    static List<Slot> slots(GraphDocument document) {
        List<Slot> out = new ArrayList<>();
        for (GraphDocument.Node n : document.nodes()) {
            String kind =
                    switch (n.type) {
                        case VIDEO -> "video";
                        case IMAGE -> "image";
                        case AUDIO_FILE -> "audio";
                        case GEO_GLB -> "glb";
                        default -> null;
                    };
            if (kind != null)
                out.add(
                        new Slot(
                                n.id,
                                n.name() + (n.label == null ? "" : " · " + n.label),
                                kind,
                                n.uri));
        }
        return out;
    }

    static List<Slot> missing(List<Slot> slots, java.util.function.Predicate<String> canRead) {
        List<Slot> out = new ArrayList<>();
        Map<String, Boolean> seen = new HashMap<>();
        for (Slot slot : slots) {
            if (Thread.currentThread().isInterrupted()) break;
            if (slot.uri == null
                    || !slot.uri.startsWith("content://")
                    || !seen.computeIfAbsent(slot.uri, canRead::test)) out.add(slot);
        }
        return out;
    }

    static boolean readable(Context app, String path) {
        try (android.content.res.AssetFileDescriptor file =
                app.getContentResolver().openAssetFileDescriptor(Uri.parse(path), "r")) {
            return file != null && file.getLength() != 0;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    static void videoRange(GraphDocument.Node n, TemplateRange range) {
        if (range == null || n.type != GraphDocument.Type.VIDEO) return;
        n.setValue(7, 1);
        n.setValue(8, range.from() / 1000f);
        n.setValue(9, range.to() / 1000f);
    }

    /** Reuse the app's stereo decoder. A local PCM cut also feeds analysis, bindings and export. */
    static Uri audioCut(
            Context app, Uri source, TemplateRange range, String label, BooleanSupplier stop)
            throws IOException {
        TimelineAudio audio = new TimelineAudio(app);
        JSONObject c = Timeline.obj("uri", source.toString());
        audio.load(c, stop);
        String id = UUID.randomUUID().toString();
        File base = new File(app.getFilesDir(), "packs");
        File tmp = new File(base, ".part-" + id);
        File dest = new File(base, id);
        if (!tmp.mkdirs()) throw new IOException(tr("Storage unavailable", "Нет места для звука"));
        try {
            try (RandomAccessFile from =
                            new RandomAccessFile(audio.cacheFile(source.toString()), "r");
                    BufferedOutputStream to =
                            new BufferedOutputStream(new FileOutputStream(new File(tmp, "0")))) {
                writeWave(from, to, range, stop);
            }
            ArchiveStorage.receipt(tmp, label, Collections.emptyList());
            if (stop.getAsBoolean() || !tmp.renameTo(dest))
                throw new IOException(tr("Cannot save audio", "Не удалось сохранить звук"));
        } finally {
            File[] files = tmp.listFiles();
            if (files != null) for (File f : files) f.delete();
            tmp.delete();
        }
        return Uri.parse(
                "content://"
                        + PortableProject.AUTHORITY
                        + "/"
                        + id
                        + "/0/"
                        + Uri.encode("audio.wav")
                        + "?mime=audio%2Fwav");
    }

    static void writeWave(
            RandomAccessFile input, OutputStream output, TemplateRange range, BooleanSupplier stop)
            throws IOException {
        int rate = TimelineAudio.RATE, step = TimelineAudio.STRIDE;
        long from = Math.round(range.from() * rate / 1000.) * step;
        long end =
                Math.min(
                        Math.round(range.to() * rate / 1000.) * step, input.length() / step * step);
        long bytes = end - from;
        if (bytes <= 0 || bytes > 0xffffffc0L)
            throw new IOException(tr("Invalid audio range", "Недопустимый отрезок звука"));
        java.nio.ByteBuffer h =
                java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        h.putInt(0x46464952)
                .putInt(36 + (int) bytes)
                .putInt(0x45564157)
                .putInt(0x20746d66)
                .putInt(16)
                .putShort((short) 1)
                .putShort((short) 2)
                .putInt(rate)
                .putInt(rate * step)
                .putShort((short) step)
                .putShort((short) 16)
                .putInt(0x61746164)
                .putInt((int) bytes);
        output.write(h.array());
        input.seek(from);
        byte[] buf = new byte[65536];
        while (bytes > 0) {
            if (stop.getAsBoolean()) throw new InterruptedIOException();
            int n = (int) Math.min(bytes, buf.length);
            input.readFully(buf, 0, n);
            output.write(buf, 0, n);
            bytes -= n;
        }
    }
}
