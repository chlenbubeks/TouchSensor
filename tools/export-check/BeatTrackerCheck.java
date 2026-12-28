package com.nodeframe.mobile;

import static com.nodeframe.mobile.BeatAnalysis.*;
import static com.nodeframe.mobile.CutBeats.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineAudio.*;

import org.json.JSONObject;

import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.*;

/** Deterministic DSP checks on generated PCM, with no codecs, network or device. */
public final class BeatTrackerCheck {
    static void check(boolean ok, String note) {
        if (!ok) throw new AssertionError(note);
    }

    static final class Fixture implements AutoCloseable {
        final File file;
        final Sound sound;
        final Timeline t;
        final JSONObject clip;

        Fixture(ByteBuffer pcm, int fps) throws Exception {
            file = File.createTempFile("beat-analysis", ".pcm");
            Files.write(file.toPath(), pcm.array());
            sound = new Sound(file, () -> false);
            t = new Timeline("Probe", 640, 360, fps);
            clip =
                    t.add(
                            "audio",
                            "Audio",
                            "content://probe",
                            -1,
                            0,
                            pcm.capacity() * fps / (STRIDE * RATE));
        }

        Result detect(Band band, Mode mode) throws Exception {
            int[] previous = {-1};
            Result result =
                    analyze(
                            sound,
                            clip,
                            t.fps,
                            band,
                            50,
                            180,
                            mode,
                            () -> false,
                            p -> {
                                check(p > previous[0] && p <= 100, "non-monotone progress");
                                previous[0] = p;
                            });
            check(previous[0] == 100, "missing progress");
            return result;
        }

        @Override
        public void close() throws IOException {
            Files.delete(file.toPath());
        }
    }

    private static ByteBuffer pcm(int seconds) {
        return ByteBuffer.allocate(RATE * seconds * STRIDE).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void pulse(ByteBuffer data, int index, int length, double hz, double gain) {
        for (int i = 0; i < length; i++) {
            short s = (short) (gain * 32767 * Math.cos(i * 2 * Math.PI * hz / RATE));
            data.putShort((i + index) * STRIDE, s);
            data.putShort((i + index) * STRIDE + 2, (short) -s);
        }
    }

    // A faint codec pre-echo crosses the frame boundary ahead of the real attack.
    private static void preEcho() throws Exception {
        ByteBuffer data = pcm(8);
        List<Integer> expected = new ArrayList<>();
        for (int i = 1; i < 16; i++) {
            int at = i * RATE / 2 + 120;
            int noise = 250 + (i * 37 % 300);
            pulse(data, at - noise, noise, 3200, .0025);
            pulse(data, at, RATE / 12, i % 2 == 0 ? 70 : 7600, .55);
            expected.add(i * 30);
        }
        try (Fixture f = new Fixture(data, 60)) {
            for (Mode mode : List.of(Mode.PULSE, Mode.ACCENTS)) {
                var frames = f.detect(Band.FULL, mode).frames();
                check(frames.equals(expected), "pre-echo " + mode + " " + frames);
            }
        }
        System.out.println("PASS Pre-echo · no early frames on 15 attacks in Pulse and Accents");
    }

    // Treble roll-off in lossy audio must not turn a sharp midrange sound into bass.
    private static void bassBody() throws Exception {
        ByteBuffer data = pcm(8);
        List<Integer> expected = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            pulse(data, i * RATE / 2 + 120, RATE / 12, i % 2 == 0 ? 80 : 440, .6);
            if (i % 2 == 0) expected.add(i * 15);
        }
        try (Fixture f = new Fixture(data, 30)) {
            var all = f.detect(Band.FULL, Mode.PULSE).frames();
            var bass = f.detect(Band.BASS, Mode.PULSE).frames();
            check(all.size() == 16 && bass.equals(expected), "bass body " + bass + " / " + all);
        }
        System.out.println("PASS Bass filter · 8 low hits, 8 midrange attacks excluded");
    }

    private static void bands() throws Exception {
        ByteBuffer pcm = pcm(8);
        for (int i = 0; i < 16; i++)
            pulse(pcm, i * RATE / 2, RATE / 10, i % 2 == 0 ? 70 : 8200, .55);
        for (int fps : new int[] {24, 30, 60, 120, 240})
            try (Fixture f = new Fixture(pcm, fps)) {
                for (Band band : Band.values()) {
                    List<Integer> expected = new ArrayList<>();
                    for (int i = 0; i < 16; i++)
                        if (band == Band.FULL || (band == Band.BASS) == (i % 2 == 0))
                            expected.add(i * fps / 2);
                    Result result = f.detect(band, Mode.PULSE);

                    check(
                            result.frames().equals(expected),
                            "band " + band + " " + result.frames() + " vs " + expected);
                }
                if (fps == 60) {
                    Retime.reverse(f.clip);
                    var reversed = f.detect(Band.FULL, Mode.PULSE);
                    for (int i = 0; i < 16; i++)
                        check(reversed.frames().get(i) == 24 + 30 * i, "reverse " + reversed);
                    Retime.reverse(f.clip);
                    trim(f.clip, 15, 225);
                    check(
                            f.detect(Band.FULL, Mode.PULSE)
                                    .frames()
                                    .equals(List.of(30, 60, 90, 120, 150, 180, 210)),
                            "trim");
                }
            }
        System.out.println(
                "PASS Spectral detection · 16 antiphase pulses, bass/high isolation, 24–240 fps,"
                    + " reversed edges and trims");
    }

    private static int correct(List<Integer> expected, List<Integer> got) {
        int count = 0;
        for (int k : expected) if (got.stream().anyMatch(e -> Math.abs(k - e) <= 2)) count++;
        return count;
    }

    private static void mixture(int bpm, int change, int seconds, double amplitude)
            throws Exception {
        Random random = new Random(1266);
        int fps = 120;
        ByteBuffer data = pcm(seconds);
        List<Integer> expected = new ArrayList<>();
        double next = .23, last = -1, gap = 60d / bpm;
        for (int i = 0; i < seconds * RATE; i++) {
            double t = i / (double) RATE;
            if (t >= next) {
                expected.add((int) Math.round(t * fps));
                gap = 60d / (t >= seconds / 2 ? change : bpm);
                last = next;
                next += gap;
            }
            double d = t - last;
            // A sustained two-frequency background with random noise, quiet pulses,
            // off-beat high-frequency decoys and short noise bursts.
            double x =
                    .155 * Math.sin(t * 2 * Math.PI * 440)
                            + .07 * Math.sin(t * 2 * Math.PI * 130)
                            + .015 * (random.nextDouble() - .5);
            if (d < .15)
                x += amplitude * Math.exp(-d * 23) * Math.cos(2 * Math.PI * d * (117 - d * 273));
            double h = d - gap * .5;
            if (h >= 0 && h < .028) x += .04 * Math.exp(-h * 88) * Math.sin(2 * Math.PI * h * 7000);
            if (d >= .13 && d < .145) x += .034 * (random.nextDouble() - .5);
            short q = (short) (x * 28000);
            data.putShort(q);
            data.putShort((short) -q);
        }
        try (Fixture f = new Fixture(data, fps)) {
            var result = f.detect(Band.FULL, Mode.PULSE);
            var list = result.frames();
            var quick = f.detect(Band.FULL, Mode.QUICK).frames();
            int found = correct(expected, list);
            System.out.println(
                    "Mixture "
                            + bpm
                            + "→"
                            + change
                            + " · pulse "
                            + found
                            + "/"
                            + expected.size()
                            + ", extra "
                            + (list.size() - found)
                            + ", quick "
                            + correct(expected, quick)
                            + "/"
                            + expected.size()
                            + ", extra "
                            + (quick.size() - correct(expected, quick)));
            if (found != expected.size() || found != list.size())
                System.out.println(list + " vs " + expected);
            check(found >= .94 * expected.size() && list.size() - found <= 2, "tempo " + bpm);
            if (bpm == change) check(Math.abs(result.bpm() - bpm) <= 1, "tempo estimate " + result);
            check(found > correct(expected, quick), "no improvement");
        }
    }

    private static void noise() throws Exception {
        for (int type = 0; type <= 2; type++) {
            Random random = new Random(44);
            ByteBuffer data = pcm(12);
            for (int i = 0; i < 12 * RATE; i++) {
                double x =
                        type == 0
                                ? 0
                                : type == 1
                                        ? Math.sin(i * 2 * Math.PI * 69 / RATE)
                                        : random.nextDouble() - .5;
                data.putShort((short) (x * 12000)).putShort((short) (x * 13000));
            }
            try (Fixture f = new Fixture(data, 60)) {
                var result = f.detect(Band.FULL, Mode.PULSE);
                System.out.println(
                        "background "
                                + type
                                + " "
                                + result.frames().size()
                                + " "
                                + result.frames().subList(0, Math.min(12, result.frames().size())));
                check(result.frames().size() <= (type == 0 ? 0 : 1), "false pulse train");
                check(result.bpm() == 0, "spurious BPM");
            }
        }
    }

    private static void split() throws Exception {
        ByteBuffer pcm = pcm(12);
        for (int i = 0; i < 24; i++)
            if (i < 8 || i >= 16) pulse(pcm, i * RATE / 2 + 59, RATE / 15, 71, .6);
        try (Fixture f = new Fixture(pcm, 60)) {
            var hits = f.detect(Band.FULL, Mode.PULSE).frames();
            check(
                    hits.size() == 16 && hits.stream().noneMatch(i -> i >= 240 && i < 480),
                    "beats in silent break " + hits);
            put(f.clip, Retime.FIELD, obj("base", 0, "rate", 2));
            var fast = f.detect(Band.FULL, Mode.PULSE).frames();
            check(fast.size() == 16 && fast.get(15) == 345, "rate");
            check(install(f.t, f.clip, fast) == 16, "apply");
            Retime.reset(f.clip);
            f.t.updateBeats();
            for (int at : hits) check(nearest(f.t, f.clip, at, 0) != null, "source anchor");
            String raw = f.t.data.toString();
            int[] last = {0};
            try {
                analyze(
                        f.sound,
                        f.clip,
                        60,
                        Band.FULL,
                        50,
                        180,
                        Mode.PULSE,
                        () -> last[0] >= 10,
                        p -> last[0] = p);
                throw new AssertionError("cancel");
            } catch (InterruptedIOException ok) {
                check(
                        last[0] >= 10 && last[0] < 100 && raw.equals(f.t.data.toString()),
                        "cancel changed project");
            }
        }
        System.out.println(
                "PASS Beat analysis · silent break, 2× speed, restored anchors, cancellation"
                    + " without edits");
    }

    private static void pad() {
        for (int fps : new int[] {24, 25, 30, 60, 120, 240}) {
            Timeline t = new Timeline("Tap", 640, 360, fps);
            JSONObject c = t.add("audio", "Music", "content://music", -1, 10, fps * 4);
            var take = new BeatTake(c, 10 + fps, fps);
            check(new BeatTake(c, 0, fps).first == 10, "before");
            check(take.first == 10 + fps && take.limit == 10 + 4 * fps, "cursor");
            for (int delay : new int[] {0, 3, 12, 65, 133}) {
                int head = BeatTake.position(take.first, fps, RATE, delay * 1_000_000L, delay);
                check(head == take.first + fps, "timestamp delay " + delay + " " + fps);
            }
            check(BeatTake.position(0, fps, 0, -55_000_000L, 5) == 0, "future stamp");
            check(
                    !take.tap(0)
                            && take.tap(take.first)
                            && !take.tap(take.first)
                            && !take.tap(take.limit),
                    "range");
            check(take.tap(take.first + 4) && take.back() && take.size() == 1, "undo");
            check(take.tap(take.first + fps) && take.tap(take.first + 2 * fps), "take");
            check(
                    take.offset(-1, start(c)) && !take.offset(-fps, start(c)) && take.shift() == -1,
                    "offset");
            check(t.markers.length() == 0, "private take");
            check(
                    install(t, c, List.of(take.get(0))) == 1 && take.commit(t, c) == 3,
                    "upgrade auto in place");
            check(t.markers.length() == 3 && take.commit(t, c) == 0, "dedupe");
            JSONObject mark = nearest(t, c, take.get(1), 0);
            check(reposition(t, mark, take.get(1) + 1), "move beat");
            check(!reposition(t, mark, end(c)) && !reposition(t, mark, take.get(0)), "collision");
            String name = "Downbeat";
            put(mark, "name", name);
            keep(mark);
            put(mark, "color", 0xff117755);
            check(
                    install(t, c, List.of(take.get(1), start(c))) == 1,
                    "corrected tap survives rescan");
            t.marker(18, "Label", 0);
            check(reposition(t, t.markers.optJSONObject(t.markers.length() - 1), 19), "move label");
            put(c, "start", 30);
            t.updateBeats();
            var copy = new Timeline(t.data.toString());
            var m = nearest(copy, copy.byId(c.optString("id")), take.get(1) + 21, 0);
            check(
                    m != null
                            && m.optBoolean("cutTap")
                            && m.optInt("color") == 0xff117755
                            && name.equals(m.optString("name")),
                    "anchor preserved");
        }
        System.out.println(
                "PASS Beat takes · 6 frame rates, input delay, cursor, undo, offset, merge, drag,"
                    + " reanalysis and JSON");
    }

    private static void detail() throws Exception {
        ByteBuffer data = pcm(8);
        for (int i = 0; i < 16; i++) {
            pulse(data, i * RATE / 2, RATE / 14, 75, .7);
            pulse(data, i * RATE / 2 + RATE / 4, RATE / 35, 6200, .085);
        }
        try (Fixture f = new Fixture(data, 60)) {
            var p = f.detect(Band.FULL, Mode.PULSE);
            var a = f.detect(Band.FULL, Mode.ACCENTS);
            System.out.println("syncopation " + p.frames().size() + "/" + a.frames().size());
            check(p.frames().size() == 16 && p.bpm() == 120, "main pulse " + p);
            check(a.frames().size() == 32, "offbeats " + a);
            check(
                    analyze(
                                            f.sound,
                                            f.clip,
                                            60,
                                            Band.FULL,
                                            50,
                                            420,
                                            Mode.ACCENTS,
                                            () -> false,
                                            x -> {})
                                    .frames()
                                    .size()
                            == 16,
                    "min gap");
        }
        ByteBuffer quiet = pcm(2);
        pulse(quiet, RATE / 2, RATE / 10, 75, .002);
        try (Fixture f = new Fixture(quiet, 60)) {
            int low =
                    analyze(
                                    f.sound,
                                    f.clip,
                                    60,
                                    Band.FULL,
                                    0,
                                    180,
                                    Mode.ACCENTS,
                                    () -> false,
                                    x -> {})
                            .frames()
                            .size();
            int high =
                    analyze(
                                    f.sound,
                                    f.clip,
                                    60,
                                    Band.FULL,
                                    100,
                                    180,
                                    Mode.ACCENTS,
                                    () -> false,
                                    x -> {})
                            .frames()
                            .size();
            check(high == 1 && low == 0, "sensitivity " + low + "/" + high);
        }
        System.out.println("PASS Offbeats · pulse vs accents, minimum gap and sensitivity");
    }

    public static void main(String[] args) throws Exception {
        mixture(120, 120, 12, .064);
        for (int bpm : new int[] {72, 97, 139, 174}) mixture(bpm, bpm, 16, .16);
        mixture(120, 150, 24, .16);
        noise();
        preEcho();
        bassBody();
        bands();
        split();
        pad();
        detail();
    }
}
