package com.nodeframe.mobile;

import static com.nodeframe.mobile.CutStyle.*;
import static com.nodeframe.mobile.SunsetArt.H;
import static com.nodeframe.mobile.SunsetArt.HANDLE;
import static com.nodeframe.mobile.SunsetArt.SHOTS;
import static com.nodeframe.mobile.SunsetArt.TAKE;
import static com.nodeframe.mobile.SunsetArt.W;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import static java.lang.StrictMath.*;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Editable on-beat cut built from the original train plates and a generated test click track. */
public final class PulseCut {
    private static final String MOVIE = SunsetLine.URI, CLICK = "content://studio/Pulse.wav";
    private static final int FRAMES = 240, FPS = 30, STEP = 15, RATE = TimelineAudio.RATE;
    private static final List<Integer> HITS =
            java.util.stream.IntStream.range(0, FRAMES / STEP).map(i -> i * STEP).boxed().toList();

    private static void shot(
            Timeline t,
            String name,
            int plate,
            int from,
            int at,
            int length,
            CutVelocity curve,
            float amount,
            int join) {
        JSONObject c = t.add("video", name, MOVIE, 0, at, length);
        put(c, "id", "coast" + at);
        put(c, "in", plate * TAKE + HANDLE + from);
        put(c, "sourceFrames", TAKE * SHOTS);
        put(c, "hasAudio", false);
        curve.apply(c, amount);
        if (join >= 0) put(c, "transition", TimelineLooks.transition(join, 6));
    }

    private static void hit(JSONObject clip, CutStyle style, int at, int length, float strength) {
        JSONObject fx = CutCue.make(style, clip, new int[] {at}, length, CutCue.Shape.HIT);
        put(fx, fx.optString("cutNode") + ".1", strength);
        clip.optJSONArray("fx").put(fx);
    }

    private static Timeline project() {
        Timeline t = new Timeline("Pulse Cut", W, H, FPS);
        shot(t, "01 · Platform", 0, 0, 0, 60, CutVelocity.DROP, .56f, -1);
        shot(t, "02 · Jerk Edit", 1, 0, 60, 30, CutVelocity.KICK, .83f, 17);
        shot(t, "03 · Glass", 2, 0, 90, 30, CutVelocity.DIVE, .64f, -1);
        shot(t, "04 · Drag Edit", 1, 30, 120, 30, CutVelocity.KICK, .61f, 8);
        shot(t, "05 · Crosstown", 2, 30, 150, 30, CutVelocity.BUILD, .47f, -1);
        shot(t, "06 · Last light", 3, 0, 180, 60, CutVelocity.DROP, .48f, 16);

        hit(t.byId("coast0"), KICK, 15, 11, .65f);
        hit(t.byId("coast0"), DRAG, 30, 9, .56f);
        hit(t.byId("coast0"), STARS, 45, 14, .92f);
        JSONObject jerk = t.byId("coast60"), drag = t.byId("coast120");
        CutCombo.attach(jerk, CutCombo.JERK.build(jerk, new int[] {75}, FPS));
        hit(t.byId("coast90"), SPIN, 90, 13, .54f);
        hit(t.byId("coast90"), PIXELS, 105, 8, .53f);
        CutCombo.attach(drag, CutCombo.DRAG_EDIT.build(drag, new int[] {135}, FPS));
        hit(t.byId("coast150"), BASS, 150, 14, .73f);
        hit(t.byId("coast150"), SLITS, 165, 9, .55f);
        hit(t.byId("coast180"), KICK, 195, 13, .43f);
        hit(t.byId("coast180"), STARS, 210, 29, .96f);

        JSONObject audio = t.add("audio", "Pulse · 120 BPM", CLICK, -1, 0, FRAMES);
        put(audio, "id", "click");
        BeatGrid.set(t, 0, 120);
        put(t.data.optJSONObject("beatGrid"), "snap", false);

        return t;
    }

    /** A click track with two short isolated percussion sounds and a downbeat accent. */
    private static byte[] clicks() {
        var pcm = ByteBuffer.allocate(FRAMES * RATE / FPS * 4).order(ByteOrder.LITTLE_ENDIAN);
        Random noise = new Random(0x56eaa);
        for (int n = 0; n < FRAMES / STEP; n++) {
            boolean rim = n % 2 == 1;
            double accent = n % 4 == 0 ? 1 : .86;
            double lowpass = 0;
            for (int i = 0; i < RATE * STEP / FPS; i++) {
                // Leave 5 ms inside the target frame for codec pre-echo.
                double t = max(0, i / (double) RATE - .005);
                double cycle = rim ? 438 * t : 59 * t + 2.3 * (1 - exp(-t * 65));
                double body = sin(2 * PI * cycle) * exp(-t * (rim ? 39 : 15));
                double white = 2 * noise.nextDouble() - 1;
                lowpass += .41 * (white - lowpass);
                double texture = (white - lowpass) * exp(-t * (rim ? 22 : 128));
                double attack = min(1, t * 1700);
                double tail = max(0, min(1, (rim ? .22 - t : .38 - t) * 35));
                double hit = rim ? .36 * body + .62 * texture : .8 * body + .24 * texture;
                short value = (short) round(30900 * accent * attack * tail * hit);
                pcm.putShort(value).putShort(value);
            }
        }
        return pcm.array();
    }

    private static TimelineAudio load(Context context, JSONObject c, byte[] pcm)
            throws IOException {
        TimelineAudio audio = new TimelineAudio(context);
        Path cache = audio.cacheFile(c.optString("uri")).toPath();
        Files.write(cache, pcm);
        audio.load(c, () -> false);
        return audio;
    }

    private static void pack(Path video, Path target) throws Exception {
        Timeline t = project();
        Context context = new Context();
        TimelineAudio audio = load(context, t.byId("click"), clicks());
        JSONObject music = t.byId("click");
        List<Integer> detected = audio.get(music).beats(music, FPS, CutBeats.Band.FULL, 50, 180);
        ok(HITS.equals(detected), "click track timing " + detected);
        CutBeats.install(t, music, detected);
        Path wave = audio.wave(t, () -> false).toPath();
        try (OutputStream out = Files.newOutputStream(target)) {
            PortableProject.write(
                    out,
                    t.data.toString(),
                    new PortableProject.Source() {
                        public InputStream open(String uri, boolean lut) throws IOException {
                            ok(
                                    (MOVIE.equals(uri) || CLICK.equals(uri)) && !lut,
                                    "unrecognized asset");
                            return Files.newInputStream(MOVIE.equals(uri) ? video : wave);
                        }

                        public String name(String uri) {
                            return MOVIE.equals(uri) ? "Coast07.mp4" : "Pulse.wav";
                        }

                        public String mime(String uri) {
                            return MOVIE.equals(uri) ? "video/mp4" : "audio/wav";
                        }
                    },
                    (i, n, k) -> {});
        } finally {
            Files.deleteIfExists(wave);
            Files.deleteIfExists(audio.cacheFile(CLICK).toPath());
        }
    }

    /** Exercise the file that ships with the app, including rebinding both packed source URIs. */
    private static Timeline read(Path archive, Path video, Path wav) throws Exception {
        Path dir = Files.createTempDirectory("pulse");
        try (InputStream input = Files.newInputStream(archive)) {
            var saved = PortableProject.read(input, dir.toFile(), (i, n, b) -> {});
            Timeline t = new Timeline(saved.project());
            ok(
                    t.fps == FPS && t.duration() == FRAMES && t.clips.length() == 7,
                    "six shots + audio");
            Path packed = saved.dir().toPath();
            if (video != null) ok(Files.mismatch(packed.resolve("0"), video) == -1, "wrong source");
            String uri = t.byId("coast0").optString("uri");
            String prefix = "content://" + PortableProject.AUTHORITY + "/";
            ok(uri.startsWith(prefix), "missing video asset");
            var styles = EnumSet.noneOf(CutStyle.class);
            int next = 0, joins = 0;
            for (JSONObject shot : t.ordered()) {
                if (track(shot) != 0) continue;
                ok(start(shot) == next && HITS.contains(next), "edit drift");
                next = end(shot);
                if (shot.has("transition")) joins++;
                ok(uri.equals(shot.optString("uri")) && Retime.of(shot) != null, "plate or ramp");
                JSONArray stack = shot.optJSONArray("fx");
                for (int i = 0; i < stack.length(); i++) {
                    JSONObject fx = stack.optJSONObject(i);
                    ok(CutCue.editable(fx), "broken impact");
                    styles.add(CutCue.style(fx));
                    for (int clock : CutCue.clocks(fx)) {
                        int at = clock + start(shot) - shot.optInt("timeOffset");
                        ok(active(shot, at) && HITS.contains(at), "off-beat key");
                    }
                }
            }
            ok(
                    next == FRAMES
                            && joins == 3
                            && styles.containsAll(
                                    EnumSet.of(KICK, DRAG, SPIN, BASS, PIXELS, STARS, SLITS)),
                    "missing style or cut");
            JSONObject c = t.byId("click");
            ok(
                    track(c) == -1
                            && c.optString("uri").startsWith(prefix)
                            && !uri.equals(c.optString("uri")),
                    "audio source");
            t.updateBeats();
            ok(t.markers.length() == HITS.size(), "beat count");
            for (int i = 0; i < t.markers.length(); i++) {
                JSONObject m = t.markers.optJSONObject(i);
                ok(
                        m.optBoolean("beat")
                                && "click".equals(m.optString("source"))
                                && m.optInt("at", -1) == HITS.get(i)
                                && m.optInt("sampleFrame", -1) == HITS.get(i),
                        "beat clock " + i);
            }
            Path original = packed.resolve("1");
            byte[] wave = Files.readAllBytes(original);
            byte[] pcm = clicks();
            ok(
                    wave.length == pcm.length + 44
                            && Arrays.equals(wave, 44, wave.length, pcm, 0, pcm.length),
                    "sample waveform mismatch");
            TimelineAudio audio = load(new Context(), c, pcm);
            try {
                List<Integer> detected = audio.get(c).beats(c, FPS, CutBeats.Band.FULL, 50, 180);
                ok(HITS.equals(detected), "click detection " + detected);
                List<Integer> bass = audio.get(c).beats(c, FPS, CutBeats.Band.BASS, 50, 180);
                List<Integer> rim = audio.get(c).beats(c, FPS, CutBeats.Band.HIGH, 50, 180);
                ok(
                        bass.equals(HITS.stream().filter(f -> f % FPS == 0).toList()),
                        "bass detection " + bass);
                ok(
                        rim.equals(HITS.stream().filter(f -> f % FPS == STEP).toList()),
                        "rim detection " + rim);
                for (CutBeats.Band band : CutBeats.Band.values()) {
                    BeatAnalysis.Result result = BeatAnalysis.analyze(
                            audio.get(c), c, FPS, band, 50, 180, BeatAnalysis.Mode.PULSE,
                            () -> false, progress -> {});
                    List<Integer> expected = switch (band) {
                        case FULL -> HITS;
                        case BASS -> bass;
                        case HIGH -> rim;
                    };
                    ok(result.frames().equals(expected), "spectral " + band + " " + result);
                    if (band == CutBeats.Band.FULL)
                        ok(result.bpm() == 120, "Pulse Cut tempo");
                }
                System.out.println("PASS Pulse Cut spectral tracker · 120 BPM, 16/16 beats, 8 bass, 8 high");
                Path mix = audio.wave(t, () -> false).toPath();
                try {
                    ok(Files.mismatch(original, mix) == -1, "audio mix drift");
                    if (wav != null) Files.copy(mix, wav, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(mix);
                }
            } finally {
                Files.deleteIfExists(audio.cacheFile(c.optString("uri")).toPath());
            }
            return t;
        } finally {
            try (var files = Files.walk(dir)) {
                for (Path f : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);
            }
        }
    }

    /** Host equivalent of decoding just the frame and handles requested at this point. */
    private static int[] render(
            TimelineRenderer r,
            Timeline t,
            int at,
            RandomAccessFile media,
            byte[] bytes,
            int[] pixels)
            throws Exception {
        List<JSONObject> shots = t.ordered();
        for (int i = 0; i < shots.size(); i++) {
            JSONObject c = shots.get(i);
            if (track(c) < 0) continue;
            if (!active(c, at)
                    && !(i > 0 && TimelineRenderer.join(shots.get(i - 1), c, at))
                    && !(i + 1 < shots.size() && TimelineRenderer.join(c, shots.get(i + 1), at)))
                continue;
            int frame = (int) Retime.of(c).position(c, at - start(c));
            ok(frame / TAKE == c.optInt("in") / TAKE, "transition past source handle " + at);
            long us = frame * 1000000L / FPS;
            String key = (r.export ? "fill:" + W + "x" + H + ":" : "") + c.optString("uri");
            if (r.seekCache.get(key, us, H, H) != null) continue;
            media.seek((long) frame * bytes.length);
            media.readFully(bytes);
            for (int k = 0, j = 0; k < pixels.length; k++)
                pixels[k] =
                        0xff000000
                                | (bytes[j++] & 255) << 16
                                | (bytes[j++] & 255) << 8
                                | (bytes[j++] & 255);
            r.seekCache.put(
                    key, us, H, H, Bitmap.createBitmap(pixels, W, H, Bitmap.Config.ARGB_8888));
        }
        return TopRaster.pixels(r.render(t, at, W, H));
    }

    private static void movie(Timeline t, String rgb, String out) throws Exception {
        Context context = new Context();
        TimelineAudio audio = load(context, t.byId("click"), clicks());
        EngineOptions.Frames.setCapacity(40L << 20);
        int[] pixels = new int[W * H], hashes = new int[FRAMES];
        byte[] bytes = new byte[W * H * 3];
        try (var media = new RandomAccessFile(rgb, "r");
                var export = new TimelineRenderer(context, audio, true, () -> false);
                var preview = new TimelineRenderer(context, audio, false, () -> false);
                var stream = new BufferedOutputStream(new FileOutputStream(out))) {
            for (int i = 0; i < FRAMES; i++) {
                int[] result = render(export, t, i, media, bytes, pixels);
                hashes[i] = Arrays.hashCode(result);
                int j = 0;
                for (int px : result) {
                    if (px >>> 24 != 255) throw new AssertionError("alpha at " + i);
                    bytes[j++] = (byte) (px >> 16);
                    bytes[j++] = (byte) (px >> 8);
                    bytes[j++] = (byte) px;
                }
                stream.write(bytes);
            }
            for (int i = FRAMES - 1; i >= 0; i--)
                ok(
                        Arrays.hashCode(render(preview, t, i, media, bytes, pixels)) == hashes[i],
                        "preview mismatch " + i);
            System.err.println(
                    "PASS Pulse Cut · 240 exported frames vs. 240 reverse-seek previews");
        } finally {
            Files.deleteIfExists(audio.cacheFile(t.byId("click").optString("uri")).toPath());
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            read(Path.of("../../examples/pulse-cut.touchsensor.zip"), null, null);
            System.out.println(
                    "PASS Pulse Cut · six shots, three joins, 16/16 linked beats (8 bass and 8"
                            + " high), editable impacts and sample-accurate stereo mix");
            return;
        }
        if (args.length < 4 || !(args[0].equals("--pack") || args[0].equals("--check")))
            throw new IllegalArgumentException("--pack | --check video archive wav [rgb output]");
        Path video = Path.of(args[1]), archive = Path.of(args[2]);
        if (args[0].equals("--pack")) pack(video, archive);
        Timeline t = read(archive, video, Path.of(args[3]));
        if (args.length == 6) movie(t, args[4], args[5]);
    }
}
