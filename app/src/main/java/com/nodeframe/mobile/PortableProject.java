package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/**
 * Streaming transport for Nodes and Timeline. All imported asset identifiers are assigned locally.
 * No ZIP name, external URI, shader string or file name is used as a local path.
 */
final class PortableProject {
    static final String MAGIC = "TouchSensor.Archive", AUTHORITY = "com.nodeframe.mobile.assets";
    static final int LIMIT = 4096, BUFFER = 131072, JSON_BYTES = 16 << 20, LUT_BYTES = 24 << 20;
    static final String TOKEN = "touchsensor-asset:";

    interface Source {
        InputStream open(String key, boolean lut) throws IOException;

        default String name(String ref) {
            return "";
        }

        default String mime(String ref) {
            return "";
        }
    }

    interface Progress {
        void report(int asset, int count, long bytes) throws IOException;
    }

    interface Visitor {
        String convert(String ref, boolean lut) throws IOException;
    }

    record Asset(String key, boolean lut, String name, String mime) {}

    record Saved(boolean timeline, String project, File dir, List<File> cubes) {
        void rollback() {
            deleteTree(dir);
            for (File f : cubes) f.delete();
        }
    }

    private static void deleteTree(File folder) {
        if (folder == null) return;
        File[] entries = folder.listFiles();
        if (entries != null) for (File file : entries) file.delete();
        folder.delete();
    }

    static IOException invalidPack() {
        return new IOException(
                tr(
                        "Incomplete or invalid TouchSensor archive.",
                        "Архив TouchSensor повреждён или неполный."));
    }

    private static IOException missing(String name) {
        return new IOException(
                tr("Cannot read a source. Relink it first. ", "Привяжи исходный файл заново. ")
                        + name);
    }

    static String safe(String name, int index) {
        String clean = name == null ? "" : name.trim().replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|]", "_");
        if (clean.isEmpty() || clean.equals(".") || clean.equals(".."))
            return "media-" + (index + 1);
        return clean.length() <= 96 ? clean : clean.substring(clean.length() - 96);
    }

    static String mime(String value) {
        return value != null && value.matches("[a-zA-Z0-9_.+-]{1,40}/[a-zA-Z0-9_.+-]{1,70}")
                ? value
                : "application/octet-stream";
    }

    static String id() {
        return UUID.randomUUID().toString();
    }

    static boolean uuid(String id) {
        try {
            return id.length() == 36 && UUID.fromString(id).toString().equals(id);
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    static void checkJson(String json) throws IOException {
        if (json == null || json.length() > JSON_BYTES) throw invalidPack();
        int depth = 0;
        boolean string = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && string) {
                i++;
                continue;
            }
            if (c == '"') string = !string;
            if (!string) {
                if (c == '[' || c == '{') depth++;
                if (c == ']' || c == '}') depth--;
                if (depth > 96 || depth < 0) throw invalidPack();
            }
        }
        if (string || depth != 0) throw invalidPack();
    }

    private static JSONObject load(String raw) throws IOException {
        checkJson(raw);
        try {
            return new JSONObject(raw);
        } catch (JSONException malformed) {
            throw invalidPack();
        }
    }

    static void walk(Object v, Visitor fn, int depth) throws IOException {
        if (depth > 96) throw invalidPack();
        if (v instanceof JSONArray a) {
            for (int i = 0; i < a.length(); i++) walk(a.opt(i), fn, depth + 1);
        } else if (v instanceof JSONObject o) {
            List<String> keys = new ArrayList<>();
            for (Iterator<String> i = o.keys(); i.hasNext(); ) keys.add(i.next());
            for (String key : keys) {
                Object child = o.opt(key);
                if (child instanceof String path
                        && (key.equals("uri") || key.equals("lut"))
                        && !path.isEmpty()) {
                    if (key.equals("uri") && (path.equals("clip:A") || path.equals("clip:B")))
                        continue;
                    String next = fn.convert(path, key.equals("lut"));
                    if (!path.equals(next)) put(o, key, next);
                } else if (child instanceof JSONObject || child instanceof JSONArray)
                    walk(child, fn, depth + 1);
            }
        }
    }

    static String entry(int i, boolean lut) {
        return String.format(Locale.ROOT, lut ? "luts/%05d.cube" : "media/%05d.bin", i);
    }

    static void jsonEntry(ZipOutputStream zip, String name, JSONObject json, int max)
            throws IOException {
        byte[] raw;
        try {
            raw = json.toString(2).getBytes(StandardCharsets.UTF_8);
        } catch (JSONException ex) {
            throw invalidPack();
        }
        if (raw.length > max)
            throw new IOException(
                    tr(
                            "Project JSON exceeds archive capacity.",
                            "Слишком большой JSON для архива."));
        zip.putNextEntry(new ZipEntry(name));
        zip.write(raw);
        zip.closeEntry();
    }

    static void write(OutputStream output, String project, Source source, Progress progress)
            throws IOException {
        JSONObject root = load(project);
        boolean timeline = Timeline.FORMAT.equals(root.optString("format"));
        if (timeline) new Timeline(root);
        else TextProject.read(project);
        LinkedHashMap<String, Integer> refs = new LinkedHashMap<>();
        List<Asset> assets = new ArrayList<>();
        walk(
                root,
                (ref, lut) -> {
                    if (lut ? !uuid(ref) : !ref.startsWith("content://"))
                        throw missing(lut ? "LUT" : "");
                    if (refs.containsKey(ref)) return TOKEN + refs.get(ref);
                    int index = assets.size();
                    if (index >= LIMIT) throw invalidPack();
                    refs.put(ref, index);
                    assets.add(
                            new Asset(
                                    ref,
                                    lut,
                                    lut ? "LUT.cube" : safe(source.name(ref), index),
                                    lut ? "text/plain" : mime(source.mime(ref))));
                    return TOKEN + index;
                },
                0);
        JSONArray fields = new JSONArray();
        for (int i = 0; i < assets.size(); i++) {
            Asset item = assets.get(i);
            fields.put(
                    obj(
                            "file",
                            entry(i, item.lut),
                            "lut",
                            item.lut,
                            "name",
                            item.name,
                            "mime",
                            item.mime));
        }
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(output, BUFFER))) {
            jsonEntry(
                    zip,
                    "manifest.json",
                    obj("format", MAGIC, "version", 1, "timeline", timeline, "assets", fields),
                    2 << 20);
            jsonEntry(zip, "project.json", root, JSON_BYTES);
            long total = 0;
            byte[] buffer = new byte[BUFFER];
            // Media is normally already compressed. Avoid wasting CPU compressing it a second time.
            for (int i = 0; i < assets.size(); i++) {
                Asset item = assets.get(i);
                progress.report(i, assets.size(), total);
                zip.setLevel(item.lut ? Deflater.DEFAULT_COMPRESSION : Deflater.NO_COMPRESSION);
                zip.putNextEntry(new ZipEntry(entry(i, item.lut)));
                long start = total;
                try (InputStream in = source.open(item.key, item.lut)) {
                    if (in == null) throw missing(item.name);
                    for (int n; (n = in.read(buffer)) != -1; ) {
                        if (n == 0) continue;
                        zip.write(buffer, 0, n);
                        total += n;
                        if (item.lut && total - start > LUT_BYTES) throw invalidPack();
                        progress.report(i, assets.size(), total);
                    }
                } catch (FileNotFoundException | SecurityException ex) {
                    throw missing(item.name);
                }
                if (total == start) throw missing(item.name);
                zip.closeEntry();
            }
            jsonEntry(zip, "complete.json", obj("assets", assets.size(), "bytes", total), 1024);
            progress.report(assets.size(), assets.size(), total);
        }
    }

    private static void expect(ZipInputStream zip, String name) throws IOException {
        ZipEntry entry = zip.getNextEntry();
        if (entry == null || entry.isDirectory() || !name.equals(entry.getName()))
            throw invalidPack();
    }

    private static JSONObject json(ZipInputStream zip, String name, int max) throws IOException {
        expect(zip, name);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = zip.read(buf)) != -1) {
            if (data.size() + n > max) throw invalidPack();
            data.write(buf, 0, n);
        }
        zip.closeEntry();
        return load(new String(data.toByteArray(), StandardCharsets.UTF_8));
    }

    // Catch interrupted writes that finished the last item but not the ZIP directory.
    static final class Tail extends FilterInputStream {
        final byte[] recent = new byte[22];
        long bytes;

        Tail(InputStream stream) {
            super(stream);
        }

        @Override
        public int read() throws IOException {
            int ch = in.read();
            if (ch >= 0) recent[(int) (bytes++ % 22)] = (byte) ch;
            return ch;
        }

        @Override
        public int read(byte[] dst, int offset, int length) throws IOException {
            int n = in.read(dst, offset, length);
            if (n > 0) {
                for (int j = Math.max(0, n - 22); j < n; j++)
                    recent[(int) ((bytes + j) % 22)] = dst[offset + j];
                bytes += n;
            }
            return n;
        }

        private int at(int k) {
            return recent[(int) ((bytes + k) % 22)] & 255;
        }

        void end(int count) throws IOException {
            byte[] buf = new byte[8192];
            int n = 0;
            for (int k; (k = read(buf)) >= 0; ) if ((n += k) > 4 << 20) throw invalidPack();
            if (bytes < 22
                    || at(0) != 80
                    || at(1) != 75
                    || at(2) != 5
                    || at(3) != 6
                    || at(20) != 0
                    || at(21) != 0
                    || (at(10) + 256 * at(11) != count && at(10) + 256 * at(11) != 65535))
                throw invalidPack();
        }
    }

    static String encode(String s) throws IOException {
        return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    static Saved read(InputStream input, File files, Progress progress) throws IOException {
        String pack = id();
        File base = new File(files, "packs");
        File stage = new File(base, ".part-" + pack), dest = new File(base, pack);
        List<File> cubes = new ArrayList<>();
        if (!stage.mkdirs())
            throw new IOException(
                    tr("Cannot create project folder.", "Не удалось создать папку проекта."));
        boolean done = false;
        try {
            Tail tail = new Tail(new BufferedInputStream(input, BUFFER));
            Saved result;
            try (ZipInputStream zip = new ZipInputStream(tail)) {
                JSONObject manifest = json(zip, "manifest.json", 2 << 20),
                        root = json(zip, "project.json", JSON_BYTES);
                boolean timeline = Timeline.FORMAT.equals(root.optString("format"));
                JSONArray fields = manifest.optJSONArray("assets");
                if (!MAGIC.equals(manifest.optString("format"))
                        || manifest.optInt("version") != 1
                        || manifest.optBoolean("timeline") != timeline
                        || fields == null
                        || fields.length() > LIMIT) throw invalidPack();
                int count = fields.length();
                boolean[] luts = new boolean[count], referenced = new boolean[count];
                String[] output = new String[count];
                for (int i = 0; i < count; i++) {
                    JSONObject item = fields.optJSONObject(i);
                    if (item == null || !item.has("lut")) throw invalidPack();
                    luts[i] = item.optBoolean("lut");
                    if (!entry(i, luts[i]).equals(item.optString("file"))) throw invalidPack();
                    output[i] =
                            luts[i]
                                    ? id()
                                    : "content://"
                                            + AUTHORITY
                                            + "/"
                                            + pack
                                            + "/"
                                            + i
                                            + "/"
                                            + encode(safe(item.optString("name"), i))
                                            + "?mime="
                                            + encode(mime(item.optString("mime")));
                }
                walk(
                        root,
                        (ref, lut) -> {
                            if (!ref.startsWith(TOKEN)) throw invalidPack();
                            int n;
                            try {
                                n = Integer.parseInt(ref.substring(TOKEN.length()));
                            } catch (NumberFormatException ex) {
                                throw invalidPack();
                            }
                            if (n < 0 || n >= count || luts[n] != lut) throw invalidPack();
                            referenced[n] = true;
                            return output[n];
                        },
                        0);
                if (timeline) new Timeline(root);
                else TextProject.read(root.toString());
                long total = 0, budget = Math.max(0, stage.getUsableSpace() - (32L << 20));
                byte[] buf = new byte[BUFFER];
                for (int i = 0; i < count; i++) {
                    if (!referenced[i]) throw invalidPack();
                    progress.report(i, count, total);
                    expect(zip, entry(i, luts[i]));
                    long begin = total, compressed = tail.bytes;
                    File file = new File(stage, Integer.toString(i));
                    try (FileOutputStream stream = new FileOutputStream(file)) {
                        for (int n; (n = zip.read(buf)) != -1; ) {
                            total += n;
                            if (total > budget)
                                throw new IOException(
                                        tr(
                                                "Not enough local storage.",
                                                "На телефоне недостаточно места."));
                            if (luts[i] && total - begin > LUT_BYTES) throw invalidPack();
                            if (total - begin > (16L << 20)
                                    && total - begin > 500L * (tail.bytes - compressed + BUFFER))
                                throw invalidPack();
                            stream.write(buf, 0, n);
                            progress.report(i, count, total);
                        }
                        stream.getFD().sync();
                    }
                    zip.closeEntry();
                    if (total == begin) throw invalidPack();
                    if (luts[i])
                        try (Reader reader =
                                new InputStreamReader(
                                        new FileInputStream(file), StandardCharsets.UTF_8)) {
                            new TimelineGrade.Cube(reader);
                        }
                }
                JSONObject end = json(zip, "complete.json", 1024);
                if (end.optLong("bytes", -1) != total
                        || end.optInt("assets", -1) != count
                        || zip.getNextEntry() != null) throw invalidPack();
                tail.end(count + 3);
                progress.report(count, count, total);
                for (int i = 0; i < count; i++)
                    if (luts[i]) {
                        File cube = new File(files, output[i] + ".cube");
                        if (cube.exists() || !new File(stage, "" + i).renameTo(cube))
                            throw invalidPack();
                        cubes.add(cube);
                    }
                if (count > 0) {
                    ArchiveStorage.receipt(stage, root.optString("name"), cubes);
                    if (!stage.renameTo(dest)) throw invalidPack();
                } else if (!stage.delete()) throw invalidPack();
                result = new Saved(timeline, root.toString(), count == 0 ? null : dest, cubes);
            }
            done = true;
            return result;
        } catch (IllegalArgumentException | ZipException | EOFException | StackOverflowError ex) {
            throw invalidPack();
        } finally {
            if (!done) {
                deleteTree(stage);
                deleteTree(dest);
                for (File file : cubes) file.delete();
            }
        }
    }
}
