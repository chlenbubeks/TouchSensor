package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;

import android.content.Context;
import android.graphics.Bitmap;

import com.nodeframe.mobile.GraphDocument.Node;
import com.nodeframe.mobile.GraphDocument.Step;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Host-JVM tests using the application's real time, graph and raster implementations. */
final class RhythmCheck {
    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }

    private static void near(double actual, double expected) {
        if (!(Math.abs(actual - expected) < .00001)) throw new AssertionError(actual + " != " + expected);
    }

    private static int hash(Bitmap frame) {
        int w = frame.getWidth(), h = frame.getHeight();
        int[] pixels = new int[w * h];
        frame.getPixels(pixels, 0, w, 0, 0, w, h);
        return Arrays.hashCode(pixels);
    }

    private static void tempo() {
        Rhythm.Taps taps = new Rhythm.Taps();
        near(taps.tap(0), 0);
        near(taps.tap(10), 0);
        near(taps.tap(500), 120);
        for (int i = 2; i < 13; i++) near(taps.tap(i * 500L), 120);
        near(taps.tap(10000), 0);
        near(taps.tap(10625), 96);
        GraphDocument g = new GraphDocument();
        Node beat = g.add(MATH_BEAT, 0, 0);
        try (ValueSignals signals = new ValueSignals(new Context(), null)) {
            for (int rate : new int[]{24, 30, 60, 120}) {
                int f = rate / 2;
                float[] values = signals.evaluate(beat.id, new Step(beat), null, null, null, null, 0, f, rate);
                near(values[0], 1); near(values[1], 0); near(values[2], 1);
                near(values[3], 1); near(values[4], .25); near(values[5], 1);
                near(signals.evaluate(beat.id, new Step(beat), null, null, null, null, 0, f-1, rate)[2], 0);
            }
            float[] half = signals.evaluate(new Step(beat), null, null, null, 250);
            near(half[0], .5); near(half[1], .5); near(half[2], 0); near(half[5], .125);
            beat.setValue(2, -.5f);
            beat.setValue(1, .25f);
            float[] pre = Rhythm.beat(new Step(beat), 0);
            near(pre[0], -.5); near(pre[3], -2); near(pre[4], .875);
        }
        String[] channels = {"beats", "phase", "pulse", "count", "bar", "accent"};
        for (int i = 0; i < 6; i++) near(MATH_BEAT.channelIndex(channels[i]), i);
        check(MATH_BEAT.channelIndex("gate") < 0 && MATH_TIMELINE.channelIndex("phase") == 2, "Channel aliases");
    }

    private static float[] seq(Node n, double beats) {
        return Rhythm.sequencer(new Step(n), new float[]{(float) beats}, 222);
    }

    private static void steps() {
        Node n = new GraphDocument().add(MATH_SEQUENCER, 0, 0);
        n.setValue(0, 4);
        n.setValue(1, 1);
        for (int i = 0; i < 4; i++) n.setValue(8 + i, 1 + i);
        String[] names = {"value", "index", "phase", "gate", "raw", "cycle"};
        for (int i = 0; i < 6; i++) near(MATH_SEQUENCER.channelIndex(names[i]), i);
        float[] step = seq(n, 2.25);
        near(step[0], 3); near(step[1], 2); near(step[2], .25); near(step[3], 1);
        near(step[4], 3); near(step[5], .5625);
        near(seq(n, 1.5)[3], 0);
        near(seq(n, -1)[0], 4);
        near(seq(n, 4)[0], 1);
        near(Rhythm.sequencer(new Step(n), null, 1.5)[0], 4);
        n.setValue(3, 1);
        near(seq(n, 1)[0], 3);
        n.setValue(3, 2);
        int[] expected = {1, 2, 3, 4, 3, 2, 1};
        for (int i = 0; i < expected.length; i++) near(seq(n, i)[0], expected[i]);
        n.setValue(3, 0);
        n.setValue(4, 1);
        near(seq(n, 3.5)[0], 2.5);
        n.setValue(4, 2);
        near(seq(n, .25)[0], 1.15625);
        n.setValue(4, 3);
        near(seq(n, .5)[0], .25);
        n.setValue(4, 0);
        n.setValue(7, .5f);
        near(seq(n, 1)[0], 1);
        near(seq(n, 1.5)[0], 2);
        near(seq(n, 2)[0], 3);
        n.setValue(6, -2);
        near(seq(n, 2)[0], 1);
        n.setValue(3, 2);
        n.setValue(0, 1);
        n.setValue(8, 0);
        near(seq(n, 8.5)[3], 0);
        near(seq(n, -8.5)[1], 0);
    }

    private static void graph() throws Exception {
        GraphDocument g = new GraphDocument();
        Node beat = g.add(MATH_BEAT, 1, 2), seq = g.add(MATH_SEQUENCER, 30, 40);
        Node dust = g.add(TOP_PARTICLES, 80, 83), bg = g.add(CONSTANT, 99, 60);
        Node over = g.add(TOP_OVER, 125, 20), out = g.add(OUTPUT, 150, 0);
        check(g.resolve(dust.id).available() && g.resolve(seq.id).available(), "Optional inputs");
        check(g.connect(beat.id, seq.id) && g.connect(seq.id, dust.id), "Clock routing");
        check(!g.connect(bg.id, dust.id) && !g.bindParameter(beat.id, 0, seq.id, "raw"), "Wrong type or cycle");
        check(g.connect(dust.id, over.id, 0) && g.connect(bg.id, over.id, 1) && g.connect(over.id, out.id), "Routing");
        check(g.bindParameter(dust.id, 17, beat.id, "accent"), "Accent binding");
        dust.setBindingGain(17, 7);
        dust.setBindingOffset(17, 2);
        dust.setCommon(5, .67f);
        GraphHistory history = new GraphHistory(g);
        Node copy = g.duplicate(dust.id, 10, 70);
        check(!dust.id.equals(copy.id) && !dust.name().equals(copy.name()) && copy.input(0).equals(seq.id), "Duplicate");
        check(copy.binding(17).equals(dust.binding(17)), "Copied expression");
        near(copy.common(5), .67); near(copy.bindingGain(17), 7); near(copy.bindingOffset(17), 2);
        check(g.previewId().equals(out.id) && over.input(0).equals(dust.id), "Downstream unchanged");
        history.record(g.toJson());
        check(GraphDocument.fromJson(history.undo()).find(copy.id) == null, "Duplicate undo");
        check(GraphDocument.fromJson(history.redo()).find(copy.id).input(0).equals(seq.id), "Duplicate redo");
        copy.setValue(17, 9);
        copy.setBindingGain(17, 13);
        near(dust.value(17), 3.5); near(dust.bindingGain(17), 7);
        ParticleField.applyPreset(copy, 2);
        near(copy.value(17), 9); near(copy.bindingGain(17), 13);
        check(copy.binding(17).equals(dust.binding(17)), "Preset kept binding");
        Node over2 = g.duplicate(over.id, 0, 0);
        check(over2.input(0).equals(dust.id) && over2.input(1).equals(bg.id), "Both inputs copied");
        g.disconnect(over2.id, 1);
        check(bg.id.equals(over.input(1)), "Independent ports");
        Node x = g.add(TRANSFORM, 0, 0);
        x.backgroundA = .6f; x.pivotY = .123f; x.transformExtend = 2; x.scale = 7; x.rotation = -120;
        check(new Step(x).equals(new Step(g.duplicate(x.id, 0, 0))), "Transform settings");
        Node keys = g.add(MATH_ANIMATION, 0, 0);
        keys.setCurve(AnimationCurve.pulse(150));
        Node keys2 = g.duplicate(keys.id, 0, 0);
        check(keys.curve().equals(keys2.curve()), "Duplicate keyframes");
        keys2.resetParameters();
        check(keys.curve().end() == 149, "Independent keyframes");
        Node ref = g.add(SELECT, 0, 0);
        check(g.setReference(ref.id, bg.name()), "Select source");
        check(bg.id.equals(g.duplicate(ref.id, 0, 0).referenceId), "Copied reference");
        Node file = g.add(VIDEO, 0, 0);
        file.uri = "content://test/fly.mp4";
        file.label = "fly.mp4";
        Node file2 = g.duplicate(file.id, 0, 0);
        check(file2.uri.equals(file.uri) && file2.label.equals(file.label), "Copied file");
        Node mic = g.add(AUDIO_IN, 0, 0);
        check(g.connect(mic.id, copy.id), "Audio input");
        check(g.renameNode(beat.id, "Master BPM") && copy.binding(17).contains("Master BPM"), "Copied formula rename");
        try (var session = new TopProgram.Session(new Context(), true, null, true)) {
            TopProgram p = TopProgram.compile(g, seq.id);
            Bitmap a = session.render(p, 160, 84, 0, 0, 120);
            check(session.displayedStep(p) == 0, "Start step");
            Bitmap b = session.render(p, 160, 84, 250, 30, 120);
            check(session.displayedStep(p) == 1 && !a.sameAs(b), "Live step indicator");
            TopProgram clock = TopProgram.compile(g, beat.id);
            Bitmap lo = session.render(clock, 160, 84, 0, 0, 30);
            check(!lo.sameAs(session.render(clock, 160, 84, 100, 3, 30)), "Beat card");
            check(session.displayedStep(clock) == -1, "No cross-node state");
        }
    }

    private static void particles() {
        Node dust = new GraphDocument().add(TOP_PARTICLES, 0, 0);
        Set<Integer> distinct = new HashSet<>();
        for (int preset = 0; preset < 4; preset++) {
            ParticleField.applyPreset(dust, preset);
            Step p = new Step(dust);
            Bitmap a = ParticleField.render(p, null, .35, 241, 161);
            check(hash(a) != hash(TopProgram.blank(241, 161)), "Blank preset " + preset);
            distinct.add(hash(a));
            check(a.sameAs(ParticleField.render(p, null, .35, 241, 161)), "Repeatability");
            check(!a.sameAs(ParticleField.render(p, null, .52, 241, 161)), "Static field");
            check(a.sameAs(ParticleField.render(p, null, .35 + p.value(2), 241, 161)), "Loop discontinuity");
        }
        check(distinct.size() == 4, "Identical presets");
        ParticleField.applyPreset(dust, 0);
        for (int shape = 0; shape < 5; shape++) {
            dust.setValue(0, shape);
            Bitmap a = ParticleField.render(new Step(dust), new float[]{0}, .3, 111, 189);
            Bitmap b = ParticleField.render(new Step(dust), new float[]{1}, .3, 111, 189);
            check(!a.sameAs(b), "Energy input " + shape);
        }
        dust.setValue(4, 0);
        Step frozen = new Step(dust);
        check(ParticleField.render(frozen, null, 0, 88, 88).sameAs(
                ParticleField.render(frozen, null, 5, 88, 88)), "Time scale zero");
        dust.setValue(22, 0);
        check(ParticleField.render(new Step(dust), null, 0, 88, 88).sameAs(TopProgram.blank(88, 88)), "Transparent output");
        dust.resetParameters();
        dust.setValue(0, 0); dust.setValue(1, 1); dust.setValue(3, 1); dust.setValue(11, 0);
        dust.setValue(16, 0); dust.setValue(17, 32); dust.setValue(18, 0); dust.setValue(19, 0);
        dust.setValue(22, .5f); dust.setValue(24, 1); dust.setValue(25, .5f); dust.setValue(26, 0);
        Bitmap half = ParticleField.render(new Step(dust), null, 0, 201, 201);
        check(half.getPixel(0, 0) == 0 && half.getPixel(100, 100) == 0x80ff8000, "Straight alpha " +
                Integer.toHexString(half.getPixel(100, 100)));
        dust.setValue(1, 2); dust.setValue(21, 1);
        int over = ParticleField.render(new Step(dust), null, 0, 201, 201).getPixel(100, 100);
        check(over >>> 24 == 192, "Over");
        dust.setValue(21, 0);
        check(ParticleField.render(new Step(dust), null, 0, 201, 201).getPixel(100, 100) >>> 24 == 255, "Add");
        dust.setValue(17, Float.MAX_VALUE); dust.setValue(1, Float.MAX_VALUE);
        Bitmap huge = ParticleField.render(new Step(dust), null, 0, 65, 53);
        check(huge.getWidth() == 65 && huge.getHeight() == 53, "Extreme controls changed canvas");
    }

    private static void pulseGarden() throws Exception {
        TextProject scene = TextProject.read(Files.readString(Path.of("../../examples/pulse-garden.touchsensor.json")));
        TextProject copy = TextProject.read(TextProject.write(scene.name, scene.selectedNodeId, scene.document, scene.settings));
        TopProgram a = scene.document.resolvePreview().program;
        TopProgram b = copy.document.resolvePreview().program;
        check(a.animated && !a.root.frameInvariant && b.animated && !b.root.frameInvariant, "Dynamic graph");
        int[] hashes = new int[120];
        try (var normal = new TopProgram.Session(new Context(), true, null, false);
             var turbo = new TopProgram.Session(new Context(), true, null, true)) {
            for (int i = 0; i < 120; i++) {
                Bitmap left = normal.render(a, 192, 192, 1000L * i / 30, i, 30);
                Bitmap right = turbo.render(b, 192, 192, 1000L * i / 30, i, 30);
                check(left.sameAs(right), "Turbo mismatch at " + i);
                hashes[i] = hash(left);
            }
            check(Arrays.stream(hashes).distinct().count() == 120, "Unexpected still frames");
            for (int f : new int[]{57, 14, 58, 0, 119, 72, 0}) {
                check(hash(turbo.render(b, 192, 192, 1000L * f / 30, f, 30)) == hashes[f], "Seek mismatch " + f);
            }
            check(hash(turbo.render(b, 192, 192, 4000, 120, 30)) == hashes[0], "Loop mismatch");
        }
    }

    public static void main(String[] args) throws Exception {
        tempo();
        steps();
        graph();
        particles();
        pulseGarden();
        System.out.println("PASS Beat, step patterns, particle presets, node duplication, 120/120 Pulse Garden frames, seeking and looping");
    }
}
