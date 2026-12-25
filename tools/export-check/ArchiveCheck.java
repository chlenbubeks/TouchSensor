package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import org.json.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class ArchiveCheck {
    static final String lut =
            "LUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n";
    static final PortableProject.Progress normal = (i, n, b) -> {};
    static final byte[] media = new byte[2 * 1024 * 1024 + 211];

    static final class Source implements PortableProject.Source {
        int reads = 0;

        public String name(String ref) {
            return "../../запись 100% #.mp4";
        }

        public String mime(String ref) {
            return "video/mp4";
        }

        public InputStream open(String key, boolean cube) {
            reads++;
            return new ByteArrayInputStream(cube ? lut.getBytes(StandardCharsets.UTF_8) : media);
        }
    }

    static void rejects(byte[] zip, File dir, boolean cancel) throws Exception {
        boolean bad = false;
        try {
            PortableProject.read(
                    new ByteArrayInputStream(zip),
                    dir,
                    (a, b, c) -> {
                        if (cancel && c > 131072) throw new InterruptedIOException();
                    });
        } catch (IOException e) {
            bad = true;
        }
        ok(bad, "archive was not rejected");
        File packs = new File(dir, "packs");
        ok(dir.list().length <= 1 && (!packs.exists() || packs.list().length == 0), "orphan stage");
    }

    static void storage(PortableProject.Saved saved, String lutId, File dir) throws Exception {
        String id = saved.dir().getName();
        File jobs = new File(dir, "jobs");
        List<String> protectedGraph = new ArrayList<>();
        GraphHistory history = new GraphHistory("{}");
        history.record(saved.project());
        history.record("{}");
        history.collectSnapshots(protectedGraph);
        ok(!ArchiveStorage.remove(dir, jobs, protectedGraph, id), "undo state in memory");
        File timeline = new File(dir, "timelines");
        File clip = new File(timeline, "abc");
        ok(clip.mkdirs(), "timeline snapshots");
        File snapshot = new File(clip, "55.json.bak");
        Files.writeString(snapshot.toPath(), " ".repeat(32768 - 17) + saved.project());
        ok(!ArchiveStorage.remove(dir, jobs, List.of(), id), "saved snapshot");
        Files.writeString(snapshot.toPath(), " ".repeat(32766) + id);
        ok(!ArchiveStorage.remove(dir, jobs, List.of(), id), "token crossing I/O buffers");
        snapshot.delete();
        clip.delete();
        File preset = new File(timeline, "scenes.json");
        Files.writeString(preset.toPath(), obj("scene", obj("lut", lutId)).toString());
        ok(!ArchiveStorage.remove(dir, jobs, List.of(), id), "LUT alone protects the pack");
        preset.delete();
        timeline.delete();
        File render = new File(jobs, "paused");
        render.mkdirs();
        File job = new File(render, "frozen.json");
        Files.writeString(job.toPath(), saved.project());
        var row = ArchiveStorage.scan(dir, jobs, List.of()).get(0);
        ok(row.referenced() && row.bytes() == media.length + lut.length(), "accurate inventory");
        ok(!ArchiveStorage.remove(dir, jobs, List.of(), id), "paused export");
        job.delete();
        render.delete();
        jobs.delete();
        ok(!ArchiveStorage.scan(dir, jobs, List.of()).get(0).referenced(), "unused");
        ok(
                !ArchiveStorage.remove(dir, jobs, List.of(saved.project()), id),
                "duplicate created since review");
        ok(!ArchiveStorage.remove(dir, jobs, List.of(), "../" + id), "ID check");
        File external = new File(dir, "original.mp4");
        Files.writeString(external.toPath(), "original");
        ok(ArchiveStorage.remove(dir, jobs, List.of(), id), "remove eligible pack");
        ok(
                !saved.dir().exists()
                        && !new File(dir, lutId + ".cube").isFile()
                        && external.isFile(),
                "local media only");
        external.delete();
        System.out.println(
                "PASS archive storage · undo, timeline history, duplicate, library LUT, paused job"
                    + " and recheck after confirmation");
    }

    static void check(File dir) throws Exception {
        new Random(111).nextBytes(media);
        var t = new Timeline("Pack", 1080, 1080, 30);
        String ref = "content://original/001";
        JSONObject clip = t.add("video", "One", ref, 0, 0, 45);
        JSONObject audio = t.add("audio", "Audio", ref, -1, 0, 45);
        put(child(clip, "colorGrade"), "lut", UUID.randomUUID().toString());
        put(clip, "nodes", TimelineGraph.make(GraphDocument.Type.BLUR, false));
        var out = new ByteArrayOutputStream();
        Source source = new Source();
        PortableProject.write(out, t.data.toString(), source, normal);
        byte[] packed = out.toByteArray();
        ok(source.reads == 2, "same video/audio should be packed once");
        var saved = PortableProject.read(new ByteArrayInputStream(packed), dir, normal);
        ok(saved.timeline(), "timeline type");
        var loaded = new Timeline(saved.project());
        String id = loaded.clips.optJSONObject(0).optString("uri");
        ok(
                !id.equals(ref)
                        && id.equals(loaded.clips.optJSONObject(1).optString("uri"))
                        && !id.contains("../")
                        && id.startsWith("content://com.nodeframe.mobile.assets/"),
                "media remap");
        ok(
                Arrays.equals(Files.readAllBytes(new File(saved.dir(), "0").toPath()), media),
                "payload integrity");
        String lutId = loaded.clips.optJSONObject(0).optJSONObject("colorGrade").optString("lut");
        ok(lut.equals(Files.readString(new File(dir, lutId + ".cube").toPath())), "cube integrity");
        storage(saved, lutId, dir);
        rejects(Arrays.copyOf(packed, packed.length - 1), dir, false);
        rejects(Arrays.copyOf(packed, packed.length / 2), dir, false);
        rejects(packed, dir, true);
        byte[] damaged = packed.clone();
        damaged[damaged.length / 2] ^= 22;
        rejects(damaged, dir, false);
        out.reset();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("../danger"));
            zip.write(7);
        }
        rejects(out.toByteArray(), dir, false);
        GraphDocument g = new GraphDocument();
        var glb = g.add(GraphDocument.Type.GEO_GLB, 0, 0);
        glb.uri = "content://original/GLB";
        var data = g.add(GraphDocument.Type.MATH_TABLE, 0, 0);
        data.text = "X,Y\n1,2";
        var plugin = g.addPlugin(NodePlugin.template("Test", 0), 0, 0);
        var result = g.add(GraphDocument.Type.OUTPUT, 100, 0);
        g.connect(plugin.id, result.id);
        String raw = TextProject.write("Nodes", plugin.id, g, ProjectSettings.DEFAULT);
        out.reset();
        PortableProject.write(out, raw, source, normal);
        var unpacked =
                PortableProject.read(new ByteArrayInputStream(out.toByteArray()), dir, normal);
        var n = TextProject.read(unpacked.project()).document;
        ok(
                n.find(glb.id).uri.contains(PortableProject.AUTHORITY)
                        && n.find(result.id).inputId.equals(plugin.id)
                        && n.find(plugin.id).plugin().fragment().equals(plugin.plugin().fragment())
                        && n.find(data.id).text.equals(data.text),
                "graph resources");
        unpacked.rollback();
        System.out.println(
                "PASS ZIP Timeline + Nodes, deduplication, LUT, GLSL, table, GLB, CRC,"
                    + " cancellation, path guards and rollback");
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("archive").toFile();
        try {
            check(dir);
        } finally {
            Files.walk(dir.toPath())
                    .sorted(Comparator.reverseOrder())
                    .forEach(p -> p.toFile().delete());
        }
    }
}
