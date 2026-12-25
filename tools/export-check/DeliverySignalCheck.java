package com.nodeframe.mobile;

import static com.nodeframe.mobile.DeliveryPlan.*;
import static com.nodeframe.mobile.DeliveryPlan.Mode.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;

import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.*;

public final class DeliverySignalCheck {
    // SPS extracted from x265 testsrc2, 144×96, BT.2020 PQ tagged identically.
    static final String[] SPS = {
        "AAAAAUIBAQFgAAADAJAAAAMAAAMAHqASIGFllZpJMrwFqBAQSCAAAAMAIAAAAwMB",
        "AAAAAUIBAQIgAAADAJAAAAMAAAMAHqASIGE2WVmkkyvAWoEBBIIAAAMAAgAAAwAwEA==",
        "AAAAAUIBAQQIAAADAJmIAAADAAAeoBIgYRSllZpJMrwFqBAQSCAAAAMAIAAAAwMB"
    };

    static void color() throws Exception {
        for (int i = 0; i < SPS.length; i++) {
            ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(SPS[i]));
            ok(
                    WideColorExport.main10(data) == (i == 1) && data.position() == 0,
                    "Main 10 SPS " + i);
            data.limit(6);
            ok(!WideColorExport.main10(data), "truncated SPS");
        }
        ok(!WideColorExport.main10(null), "no sequence header");
        ok(
                WideColorExport.mode(TONE_GL) != WideColorExport.mode(TONE_CODEC)
                        && WideColorExport.mode(HDR10) == 0,
                "tone controls");
        ok(
                WideColorExport.isHdr(6, 6)
                        && WideColorExport.isHdr(6, 7)
                        && !WideColorExport.isHdr(6, 3)
                        && !WideColorExport.isHdr(1, 7),
                "color tags");
        Timeline t = new Timeline("HDR", 1080, 1080, 60);
        var first = t.add("video", "PQ", "content://m", 0, 0, 80);
        put(first, "in", 8);
        put(first, "sourceFrames", 88);
        var second = t.add("video", "PQ", "content://n", 0, 80, 40);
        put(second, "zoom", 1.25);
        var cuts = WideSource.clips(new Context(), plan(t));
        ok(cuts.size() == 2 && cuts.get(0).first == 8 && cuts.get(1).count == 40, "two trims");
        put(second, "reverse", true);
        try {
            WideSource.clips(new Context(), plan(t));
            throw new AssertionError("ignored reverse");
        } catch (IOException expected) {
        }
        var graph = new GraphDocument();
        var movie = graph.add(GraphDocument.Type.VIDEO, 0, 0);
        movie.uri = "content://m";
        var blur = graph.add(GraphDocument.Type.BLUR, 0, 0);
        var end = graph.add(GraphDocument.Type.NULL, 0, 0);
        ok(graph.connect(movie.id, blur.id) && graph.connect(blur.id, end.id), "video chain");
        var plan =
                new DeliveryPlan(
                        HDR10,
                        "PQ",
                        t.settings(),
                        ExportSettings.DEFAULT,
                        null,
                        graph.toJson(),
                        end.id,
                        0);
        ok(
                WideSource.clips(new Context(), plan).get(0).steps.size() == 1
                        && plan.options.codec == ExportSettings.Codec.H265,
                "Main 10 and linear graph");
    }

    static DeliveryPlan plan(Timeline t) {
        return new DeliveryPlan(
                HDR10,
                "HDR",
                t.settings(),
                ExportSettings.DEFAULT,
                null,
                t.data.toString(),
                null,
                0);
    }

    static void timing() throws Exception {
        for (int fps : new int[] {24, 25, 30, 48, 50, 60, 90, 120, 240}) {
            WideColorExport.Frames frames = new WideColorExport.Frames(40, 333, fps);
            var order = new ArrayList<Integer>();
            for (int i = 0; i < 380; i++) order.add(i);
            Collections.shuffle(order, new Random(fps));
            for (int i : order) frames.sample(1000000L * i / fps);
            frames.complete();
            ok(
                    frames.until == 373000000L / fps && frames.start == 40000000L / fps,
                    "frame accurate cut");
            try {
                frames.sample(42000000L / fps);
                throw new AssertionError("duplicate");
            } catch (IOException expected) {
            }
            var video = new DeliveryMux.Clock(fps, 240);
            ok(!video.accept(0, false), "must start on key frame");
            for (int i = 0; i < 240; i++) ok(video.accept(1000000L * i / fps, i == 0), "CFR");
            ok(video.complete() && !video.accept(240000000L / fps, true), "exact count");
            var missing = new DeliveryMux.Clock(fps, 4);
            ok(
                    missing.accept(0, true)
                            && !missing.accept(2000000L / fps, false)
                            && !missing.complete(),
                    "missing picture");
            long n = 12000L * fps + 1;
            long audio = n * 44100 / fps;
            ok(Math.abs(DeliveryAudio.micros(audio) - n * 1000000L / fps) <= 23, "3 h 20 min");
        }
    }

    static void sound() throws Exception {
        File f = File.createTempFile("loop", ".raw");
        try {
            int samples = 4410;
            ByteBuffer buf = ByteBuffer.allocate(samples * 4).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < samples; i++) {
                short s = (short) (13000 * Math.sin(2 * Math.PI * 440 * i / 44100));
                buf.putShort(s).putShort((short) -s);
            }
            Files.write(f.toPath(), buf.array());
            for (float speed : new float[] {1f, .5f, 1.75f}) {
                try (DeliveryAudio.Loop loop = new DeliveryAudio.Loop(f, .5f, speed)) {
                    int zero = 0, prev = 0;
                    byte[] bytes = new byte[4096];
                    for (int n = 0; n < 44; n++) {
                        ok(loop.read(n * 1024L, bytes) == 1024, "packet");
                        ByteBuffer out = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                        for (int j = 0; j < 1024; j++) {
                            short l = out.getShort(), r = out.getShort();
                            if (prev < 0 && l >= 0) zero++;
                            ok(Math.abs(l + r) < 3 && Math.abs(l) <= 6550, "gain + stereo");
                            if (speed == 1f)
                                ok(
                                        Math.abs(
                                                        l
                                                                - buf.getShort(
                                                                                (n * 1024 + j)
                                                                                        % samples
                                                                                        * 4)
                                                                        * .5f)
                                                <= .6f,
                                        "phase across loop");
                            prev = l;
                        }
                    }
                    ok(Math.abs(zero - 449) < 8, "tempo must preserve pitch " + speed + " " + zero);
                }
            }
        } finally {
            f.delete();
        }
    }

    public static void main(String[] args) throws Exception {
        color();
        timing();
        sound();
        System.out.println(
                "PASS HDR proof · x265 Main 8/10/12, PQ/HLG, timeline and TOP, CFR, 9 rates, stereo"
                    + " AAC clock & pitch");
    }
}
