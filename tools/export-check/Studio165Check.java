package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import org.json.JSONObject;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Host-only checks for layout bounds and the template-to-renderer contract. */
public final class Studio165Check {
    private static void layout() {
        int cases = 0;
        for (int w : new int[] {240, 300, 320, 360, 400, 480, 555, 640, 720, 854, 940, 1024, 1440})
            for (int h : new int[] {192, 232, 290, 320, 360, 480, 520, 720, 1030})
                for (float scale : new float[] {.75f, .9f, 1, 1.15f, 1.3f, 1.5f}) {
                    int width = StudioLayout.inspector(w, scale);
                    ok(width > 0 && width * 2 + Math.round(38 * scale) <= w, "both inspectors fit");
                    int min = Math.round(254 * scale), g = Math.round(6 * scale);
                    int n = StudioLayout.columns(w, g, min);
                    ok(n >= 1 && n <= 3 && (n == 1 || n * min + (n - 1) * g <= w), "project grid");
                    int side = StudioLayout.panelWidth(w, .58f);
                    ok(side >= 0 && side + 11 + 84 <= w, "timeline available");
                    for (float ratio : new float[] {.15f, .36f, .62f}) {
                        int tracks = StudioLayout.timelineTracks(h, ratio, 43);
                        ok(h - tracks - 53 >= Math.min(76, (h - 53) / 2), "monitor");
                        for (int tab = 0; tab < 6; tab++) {
                            CutLayout p = CutLayout.plan(w, h, ratio, false, tab, true);
                            ok(p.deck() == CutLayout.TAB + 4, "collapsed shelf");
                            ok(
                                    h - p.tracks() - p.transport() - p.deck() - CutLayout.HANDLE
                                            >= 48,
                                    "fold");
                            cases++;
                        }
                    }
                }
        ok(
                StudioLayout.matches(
                        StudioLayout.key("Ёлка · Nodes · 1080"),
                        1,
                        1,
                        new String[] {"елка", "1080"}),
                "search");
        ok(!StudioLayout.matches("nodes", 1, 2, new String[] {""}), "category");
        System.out.println(
                "PASS compact layout · "
                        + cases
                        + " size, density, tab and track combinations, library search");
    }

    private static void gallery() {
        List<GalleryIndex.Item> list = new ArrayList<>();
        list.add(new GalleryIndex.Item("content://a", "A", 1, "Camera", 80, 0, 9));
        list.add(new GalleryIndex.Item("content://b", "B", 2, "Downloads", 95, 84000, 11));
        list.add(new GalleryIndex.Item("content://c", "C", 4, "Voice", 80, 2000, 12));
        list.sort(GalleryIndex.NEWEST);
        ok(list.get(0).name().equals("B") && list.get(1).name().equals("C"), "order");
        ok(
                GalleryIndex.filter(list, 3, "").size() == 2
                        && GalleryIndex.filter(list, 6, "").size() == 2,
                "visual vs sound");
        ok(
                GalleryIndex.filter(list, 3, "Camera").size() == 1
                        && GalleryIndex.filter(list, 1, "Voice").isEmpty(),
                "albums");
        ok(
                GalleryIndex.duration(84_000).equals("1:24")
                        && GalleryIndex.duration(3_665_000).equals("1:01:05"),
                "timecode");
        int[] checks = {0};
        var a = new ProjectMedia.Slot("1", "V", "video", "content://a");
        var b = new ProjectMedia.Slot("2", "A", "audio", "content://a");
        var empty = new ProjectMedia.Slot("3", "B", "image", "");
        var lost = new ProjectMedia.Slot("4", "D", "video", "content://d");
        var gone =
                ProjectMedia.missing(
                        Arrays.asList(a, b, empty, lost),
                        s -> {
                            checks[0]++;
                            return s.endsWith("a");
                        });
        ok(checks[0] == 2 && gone.equals(Arrays.asList(empty, lost)), "missing, grouped probes");
        System.out.println(
                "PASS gallery · chronological order, album and media filters, duration, only"
                    + " unavailable slots");
    }

    private static void ranges() throws Exception {
        ok(
                TemplateRange.parse("1:04.500") == 64500
                        && TemplateRange.parse("64,5") == 64500
                        && TemplateRange.parse("1:02:03.250") == 3723250,
                "time");
        for (String bad :
                new String[] {
                    "", "1:60", "a", "-1", "1:01:99", "1::2", "Infinity", "9999999999", "2.0:00"
                }) {
            try {
                TemplateRange.parse(bad);
                throw new AssertionError("invalid accepted " + bad);
            } catch (IllegalArgumentException expected) {
            }
        }
        TemplateRange range = new TemplateRange(64_000, 68_000);
        GraphDocument g = new GraphDocument();
        var original = g.add(GraphDocument.Type.VIDEO, 1, 1);
        original.uri = "content://picked";
        var fx = g.add(GraphDocument.Type.TRANSFORM, 200, 40);
        g.connect(original.id, fx.id, 0);
        GraphDocument copy = GraphDocument.fromJson(g.toJson());
        ProjectMedia.clear(copy);
        var input = copy.find(original.id);
        ok(
                input.uri == null
                        && original.uri != null
                        && copy.find(fx.id).input(0).equals(original.id),
                "copy isolated");
        ProjectMedia.videoRange(input, range);
        input.uri = "content://replacement";
        var loaded = GraphDocument.fromJson(copy.toJson()).find(original.id);
        ok(
                loaded.value(7) == 1 && loaded.value(8) == 64 && loaded.value(9) == 68,
                "movie trim persisted");
        var state = new MediaTop.MovieState();
        var movie = new GraphDocument.Step(loaded);
        ok(
                state.position(movie, 0, 90000, 30) == 64000
                        && state.position(movie, 3999, 90000, 30) == 67999
                        && state.position(movie, 4000, 90000, 30) == 64000,
                "movie playback");
        int count = 0;
        for (int fps : new int[] {24, 25, 30, 59, 60, 120})
            for (boolean reverse : new boolean[] {false, true}) {
                for (int duration : new int[] {1, 2, 4, 7, 10}) {
                    Timeline t = new Timeline("Fixture", 720, 1280, fps);
                    var c = t.add("video", "A", "content://a", 0, 10, duration * fps);
                    put(c, "timeOffset", 19);
                    put(c, "reverse", reverse);
                    put(c, "transition", obj("type", "PUSH", "frames", 8));
                    put(
                            c,
                            "curves",
                            obj("zoom", new org.json.JSONArray().put(obj("frame", 0, "value", 1))));
                    var audio = t.add("audio", "B", "content://b", -1, 10, duration * fps);
                    put(audio, "reverse", reverse);
                    ok(CutBeats.tap(t, audio, 18), "tap");
                    range.apply(c, fps, 90 * fps);
                    range.apply(audio, fps, 90 * fps);
                    CutBeats.relink(t, audio);
                    t.updateBeats();
                    ok(
                            t.markers.length() == 1
                                    && t.markers.optJSONObject(0).optInt("at") == 18,
                            "beats");
                    Timeline reloaded = new Timeline(t.data.toString());
                    JSONObject picture = reloaded.byId(c.optString("id"));
                    ok(
                            len(picture) == duration * fps
                                    && start(picture) == 10
                                    && picture.has("transition")
                                    && picture.has("curves"),
                            "preserve slots");
                    for (int at = start(c); at < end(c); at++) {
                        int sample = source(picture, at);
                        ok(
                                sample >= 64 * fps
                                        && sample < 68 * fps
                                        && sample == source(audio, at),
                                "bounds and sync " + at);
                        count++;
                    }
                    Timeline fresh = ProjectMedia.template(reloaded);
                    ok(
                            !picture.optString("uri").isEmpty()
                                    && fresh.byId(c.optString("id")).optString("uri").isEmpty(),
                            "non-destructive");
                }
            }
        Timeline example =
                new Timeline(
                        Files.readString(Path.of("../../examples/match-cut.touchsensor.json")));
        var all = ProjectMedia.slots(example);
        ok(
                all.size() == 4
                        && example.duration() == 210
                        && ProjectMedia.missing(all, x -> true).size() == 4,
                "example");
        String raw = example.data.toString();
        try {
            new Timeline(raw.replaceFirst("\"uri\":\"\"", "\"uri\":\"file:///ref\""));
            throw new AssertionError("file scheme");
        } catch (IllegalArgumentException expected) {
        }
        System.out.println(
                "PASS template · "
                        + count
                        + " samples, 6 frame rates, reverse, synced audio, clips, keys,"
                        + " transitions, beats, Match Cut, node timing");
    }

    private static void pcm() throws Exception {
        File file = File.createTempFile("ts-window", ".raw");
        try (RandomAccessFile r = new RandomAccessFile(file, "rw")) {
            byte[] pattern = new byte[2 * 44100 * 4];
            new Random(721).nextBytes(pattern);
            r.write(pattern);
            var out = new ByteArrayOutputStream();
            ProjectMedia.writeWave(r, out, new TemplateRange(250, 1750), () -> false);
            byte[] wav = out.toByteArray();
            ByteBuffer h = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
            ok(
                    wav.length == 44 + 66150 * 4
                            && h.getInt(40) == wav.length - 44
                            && h.getInt(24) == 44100,
                    "WAV");
            ok(
                    Arrays.equals(
                            Arrays.copyOfRange(pattern, 44100, 308700),
                            Arrays.copyOfRange(wav, 44, wav.length)),
                    "PCM bit equality");
            try {
                ProjectMedia.writeWave(r, out, new TemplateRange(30, 500), () -> true);
                throw new AssertionError("cancel");
            } catch (InterruptedIOException expected) {
            }
            System.out.println(
                    "PASS template audio · 66,150 stereo frames match selected samples byte for"
                        + " byte, cancel");
        } finally {
            file.delete();
        }
    }

    public static void main(String[] args) throws Exception {
        layout();
        gallery();
        ranges();
        pcm();
    }
}
