package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;

/** Private write-ahead log. A .part file is never a completed checkpoint. */
final class RenderJournal {
    private static final int LIMIT = 64 * 1024 * 1024;
    final File dir;
    private final File saved;
    private JSONObject state;

    private RenderJournal(File dir, JSONObject state) {
        this.dir = dir;
        this.saved = new File(dir, "progress.json");
        this.state = state;
    }

    static File root(android.content.Context app) {
        return new File(app.getNoBackupFilesDir(), "render-v1");
    }

    static List<File> jobs(File root) {
        File[] entries =
                root.listFiles(
                        f ->
                                f.getName().matches("[a-f0-9-]{36}")
                                        && new File(f, "progress.json").isFile());
        if (entries == null) return Collections.emptyList();
        Arrays.sort(entries, Comparator.comparingLong(File::lastModified).reversed());
        return Arrays.asList(entries);
    }

    static RenderJournal begin(File root, DeliveryPlan plan, JSONObject media) throws IOException {
        if (!plan.checkpointed()) throw Timeline.invalid();
        File folder = new File(root, UUID.randomUUID().toString());
        if (!folder.mkdirs()) throw new IOException("Cannot create render directory");
        RenderJournal job =
                new RenderJournal(
                        folder,
                        obj(
                                "title",
                                plan.title,
                                "time",
                                plan.started,
                                "format",
                                plan.mode.name(),
                                "frames",
                                plan.total,
                                "ready",
                                0,
                                "output",
                                0,
                                "count",
                                plan.outputs.size()));
        try {
            JSONObject scene = plan.json();
            if (media == null) {
                // This state is committed before the potentially long first SAF read.
                // An interruption here has a scene but no trusted source data or parts.
                put(job.state, "inputState", "scanning");
            } else put(scene, "inputs", media);
            write(new File(folder, "frozen.json"), scene);
            job.persist();
            return job;
        } catch (IOException | RuntimeException ex) {
            remove(folder);
            throw ex;
        }
    }

    static RenderJournal open(File dir) throws IOException {
        return new RenderJournal(dir, read(new File(dir, "progress.json")));
    }

    JSONObject snapshot() throws IOException {
        return read(new File(dir, "frozen.json"));
    }

    boolean checkingInputs() {
        return "scanning".equals(state.optString("inputState"));
    }

    /** Commit the first COMPLETE set of source identities once, then only compare. */
    void checkInputs(JSONObject scanned) throws IOException {
        File sourceMap = new File(dir, "sources.json");
        if (scanned == null) throw new IOException("Missing source fingerprints");
        if (checkingInputs()) {
            if (output() != 0
                    || ready() != 0
                    || part(0).exists()
                    || stamp(0).exists()
                    || !pending().isEmpty()
                    || new File(dir, "sound.m4a").exists())
                throw new IOException("Invalid source checkpoint");
            // If the process died between these two atomic writes, there was
            // no opportunity to start encoding. A new scan is safe in that case.
            write(sourceMap, scanned);
            put(state, "inputState", "ready");
            persist();
            return;
        }
        JSONObject expected =
                "ready".equals(state.optString("inputState"))
                        ? read(sourceMap)
                        : snapshot().optJSONObject("inputs");
        if (expected == null) throw new IOException("Invalid checkpoint");
        if (!DeliveryInputs.same(expected, scanned))
            throw new IOException(
                    tr(
                            "A source changed or is unavailable. Restore the original to resume.",
                            "Исходник изменён или недоступен. Верни исходный файл, чтобы"
                                + " продолжить."));
    }

    String title() {
        return state.optString("title");
    }

    long started() {
        return state.optLong("time");
    }

    long ready() {
        return state.optLong("ready");
    }

    long frames() {
        return state.optLong("frames");
    }

    int output() {
        return state.optInt("output");
    }

    int count() {
        return state.optInt("count");
    }

    String pending() {
        return state.optString("pending", "");
    }

    String folder() {
        return state.optString("folder", "");
    }

    void publishing(String folder, String child, long length, long crc) throws IOException {
        put(state, "folder", folder);
        put(state, "pending", child);
        put(state, "publishedSize", length);
        put(state, "publishedCRC", crc);
        persist();
    }

    // After process death an external document could have been replaced. Read only.
    // A failed match makes the next attempt create a new file, never truncate the old one.
    boolean copied(InputStream previous, BooleanSupplier stop) throws IOException {
        long expected = state.optLong("publishedSize", -1);
        if (previous == null || pending().isEmpty() || expected <= 0) return false;
        CRC32 crc = new CRC32();
        byte[] block = new byte[131072];
        for (long left = expected; left > 0; ) {
            check(stop);
            int n = previous.read(block, 0, (int) Math.min(left, block.length));
            if (n <= 0) return false;
            crc.update(block, 0, n);
            left -= n;
        }
        check(stop);
        return previous.read() == -1 && crc.getValue() == state.optLong("publishedCRC", -1);
    }

    void published(DeliveryPlan plan) throws IOException {
        if (pending().isEmpty()) throw new IOException("No destination");
        int next = output() + 1;
        state.remove("pending");
        state.remove("folder");
        state.remove("publishedSize");
        state.remove("publishedCRC");
        put(state, "output", next);
        put(state, "ready", (long) next * plan.frames);
        persist();
        clearParts();
    }

    private void clearParts() {
        File[] old = dir.listFiles(f -> f.getName().startsWith("piece-"));
        if (old != null) for (File f : old) f.delete();
    }

    void persist() throws IOException {
        write(saved, state);
    }

    static void remove(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.isFile()) f.delete();
        dir.delete();
    }

    File part(int start) {
        return new File(dir, "piece-" + output() + "-" + start + ".mp4");
    }

    File stamp(int start) {
        return new File(dir, "piece-" + output() + "-" + start + ".json");
    }

    File staging() {
        return new File(dir, "encode.part");
    }

    File movie() {
        return new File(dir, "publish.part");
    }

    void commit(DeliveryPlan plan, int start, BooleanSupplier stop) throws IOException {
        if (checkingInputs()) throw new IOException("Source check incomplete");
        File file = staging();
        if (start < 0 || start >= plan.frames || start % plan.partSize != 0 || file.length() == 0)
            throw new IOException("Invalid video segment");
        try (RandomAccessFile closed = new RandomAccessFile(file, "rw")) {
            closed.getFD().sync();
        }
        long crc = checksum(file, stop);
        check(stop);
        if (!file.renameTo(part(start))) throw new IOException("Cannot commit segment");
        write(
                stamp(start),
                obj("length", part(start).length(), "checksum", crc, "end", plan.end(start)));
        put(state, "ready", (long) output() * plan.frames + plan.end(start));
        persist();
    }

    int recover(DeliveryPlan plan, BooleanSupplier stop) throws IOException {
        if (checkingInputs()) throw new IOException("Source check incomplete");
        if (frames() != plan.total
                || count() != plan.outputs.size()
                || output() < 0
                || output() > count()) throw new IOException("Invalid render journal");
        staging().delete();
        movie().delete();
        int first = 0;
        if (output() < count())
            while (first < plan.frames) {
                check(stop);
                File v = part(first);
                if (!v.isFile() || v.length() == 0 || !stamp(first).exists()) break;
                JSONObject record;
                try {
                    record = read(stamp(first));
                } catch (IOException invalid) {
                    break;
                }
                if (record.optLong("length") != v.length()
                        || record.optInt("end") != plan.end(first)
                        || record.optLong("checksum", -1) != checksum(v, stop)) break;
                first = plan.end(first);
            }
        // Invalidate the rest of a broken chain. A second interruption must not
        // turn later fragments from the old generation into a trusted prefix.
        int boundary = first;
        String prefix = "piece-" + output() + "-";
        File[] old = dir.listFiles(f -> f.getName().startsWith(prefix));
        if (old != null)
            for (File f : old) {
                String n = f.getName();
                int dot = n.lastIndexOf('.');
                if (dot < 0) continue;
                try {
                    if (Integer.parseInt(n.substring(prefix.length(), dot)) >= boundary) f.delete();
                } catch (NumberFormatException ignored) {
                }
            }
        put(state, "ready", (long) output() * plan.frames + first);
        persist();
        return first;
    }

    static void check(BooleanSupplier stop) throws InterruptedIOException {
        if (stop.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new InterruptedIOException();
    }

    static long checksum(File file, BooleanSupplier stop) throws IOException {
        CRC32 crc = new CRC32();
        byte[] block = new byte[131072];
        try (InputStream in = new FileInputStream(file)) {
            for (int n; (n = in.read(block)) != -1; ) {
                check(stop);
                crc.update(block, 0, n);
            }
        }
        return crc.getValue();
    }

    static JSONObject read(File file) throws IOException {
        if (!file.exists() || file.length() < 2 || file.length() > LIMIT)
            throw new IOException("Invalid checkpoint size");
        byte[] bytes = new byte[(int) file.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            in.readFully(bytes);
            return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        } catch (org.json.JSONException bad) {
            throw new IOException("Invalid checkpoint", bad);
        }
    }

    static void write(File dest, JSONObject json) throws IOException {
        byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > LIMIT)
            throw new IOException(
                    tr(
                            "Project is too large for a checkpoint",
                            "Проект слишком велик для сохранения экспорта"));
        File part = new File(dest.getParentFile(), dest.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(bytes);
            out.getFD().sync();
        }
        if (!part.renameTo(dest)) throw new IOException("Cannot store checkpoint");
    }
}
