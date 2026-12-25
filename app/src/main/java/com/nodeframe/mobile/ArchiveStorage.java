package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.obj;

import org.json.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Imported files are immutable and may be shared by copies, undo steps and suspended exports. Only
 * app-created local receipts are eligible. No path from a supplied project is ever deleted.
 */
final class ArchiveStorage {
    private static final String RECEIPT = "import.json";

    record Pack(String id, String name, long bytes, boolean referenced, List<File> assets) {}

    static void receipt(File staging, String title, List<File> cubes) throws IOException {
        JSONArray luts = new JSONArray();
        for (File cube : cubes) luts.put(cube.getName().substring(0, 36));
        RenderJournal.write(
                new File(staging, RECEIPT),
                obj("version", 1, "name", PortableProject.safe(title, 0), "luts", luts));
    }

    private static File[] entries(File dir) throws IOException {
        File[] items = dir.listFiles();
        if (items == null) throw new IOException("Cannot list local project storage");
        return items;
    }

    /**
     * Keep at most the IDs of local packs and LUTs. Scan serialized graph strings as well as JSON
     * objects.
     */
    private static final class References {
        final Set<String> wanted = new HashSet<>(), found = new HashSet<>();
        final char[] chars = new char[32768 + 35];

        void add(String s) {
            for (int i = s.indexOf('-', 8);
                    i >= 0 && i + 28 <= s.length();
                    i = s.indexOf('-', i + 1)) {
                if (s.charAt(i + 5) != '-' || s.charAt(i + 10) != '-' || s.charAt(i + 15) != '-')
                    continue;
                String id = s.substring(i - 8, i + 28);
                if (wanted.contains(id)) found.add(id);
            }
        }

        void scan(File folder, int depth) throws IOException {
            if (!folder.exists()) return;
            if (depth > 4) throw new IOException("Unexpected project directory");
            for (File f : entries(folder)) {
                if (f.isDirectory()) {
                    scan(f, depth + 1);
                    continue;
                }
                if (!f.getName().contains(".json")) continue;
                try (Reader in =
                        new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                    int carry = 0;
                    for (int n; (n = in.read(chars, carry, chars.length - carry)) >= 0; ) {
                        if (Thread.currentThread().isInterrupted())
                            throw new InterruptedIOException();
                        int end = n + carry;
                        add(new String(chars, 0, end));
                        carry = Math.min(35, end);
                        System.arraycopy(chars, end - carry, chars, 0, carry);
                    }
                }
            }
        }
    }

    private record Pending(
            String id, String name, List<File> assets, List<String> luts, long bytes) {}

    static List<Pack> scan(File files, File jobs, List<String> library) throws IOException {
        File root = new File(files, "packs");
        if (!root.isDirectory()) return Collections.emptyList();
        List<Pending> pending = new ArrayList<>();
        References refs = new References();
        for (File dir : entries(root)) {
            String id = dir.getName();
            File index = new File(dir, RECEIPT);
            if (!PortableProject.uuid(id) || !index.isFile()) continue;
            JSONObject meta = RenderJournal.read(index);
            if (meta.optInt("version") != 1) continue;
            JSONArray luts = meta.optJSONArray("luts");
            if (luts == null || luts.length() > PortableProject.LIMIT)
                throw PortableProject.invalidPack();
            refs.wanted.add(id);
            List<File> assets = new ArrayList<>();
            List<String> cubes = new ArrayList<>();
            long bytes = 0;
            for (File media : entries(dir)) {
                if (media.getName().equals(RECEIPT)) continue;
                if (!media.isFile() || !media.getName().matches("[0-9]{1,4}"))
                    throw PortableProject.invalidPack();
                bytes += media.length();
                assets.add(media);
            }
            for (int i = 0; i < luts.length(); i++) {
                String key = luts.optString(i);
                if (!PortableProject.uuid(key)) throw PortableProject.invalidPack();
                refs.wanted.add(key);
                cubes.add(key);
                File f = new File(files, key + ".cube");
                if (f.isFile()) {
                    bytes += f.length();
                    assets.add(f);
                }
            }
            pending.add(new Pending(id, meta.optString("name"), assets, cubes, bytes));
        }
        if (pending.isEmpty()) return Collections.emptyList();
        for (String s : library) refs.add(s);
        refs.scan(new File(files, "timelines"), 0);
        refs.scan(jobs, 0);
        List<Pack> result = new ArrayList<>();
        for (Pending p : pending) {
            boolean used = refs.found.contains(p.id) || !Collections.disjoint(refs.found, p.luts);
            result.add(
                    new Pack(p.id, p.name, p.bytes, used, Collections.unmodifiableList(p.assets)));
        }
        result.sort(
                (a, b) -> {
                    int cmp = Boolean.compare(a.referenced, b.referenced);
                    return cmp == 0 ? Long.compare(b.bytes, a.bytes) : cmp;
                });
        return result;
    }

    /** Always do a fresh inventory after confirmation. The UI selection supplies only an ID. */
    static boolean remove(File files, File jobs, List<String> library, String id)
            throws IOException {
        for (Pack p : scan(files, jobs, library)) {
            if (!p.id.equals(id) || p.referenced) continue;
            File dir = new File(new File(files, "packs"), p.id);
            for (File asset : p.assets)
                if (!asset.delete() && asset.exists())
                    throw new IOException("Cannot remove imported asset");
            if (!new File(dir, RECEIPT).delete() || !dir.delete())
                throw new IOException("Cannot remove archive directory");
            return true;
        }
        return false;
    }
}
