package com.nodeframe.mobile;

import static com.nodeframe.mobile.AnimationCurve.Shape.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;

import android.content.Context;
import android.graphics.Bitmap;

import com.nodeframe.mobile.AnimationCurve.Key;
import com.nodeframe.mobile.AnimationCurve.Shape;
import com.nodeframe.mobile.GraphDocument.Node;
import com.nodeframe.mobile.GraphDocument.Step;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Checks the real graph, frame clock and render sessions without launching Android. */
final class AnimationCheck {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void near(double actual, double expected) {
        if (!(Math.abs(actual - expected) < .00001)) throw new AssertionError(actual + " != " + expected);
    }

    private static void rejects(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static AnimationCurve ramp(Shape shape) {
        return AnimationCurve.single(5, 1, shape).put(new Key(9, 5, LINEAR));
    }

    private static void curves() {
        AnimationCurve line = ramp(LINEAR);
        near(line.sample(6.5, 0, 0), 2.5);
        near(ramp(SMOOTH).sample(6, 0, 0), 1.625);
        near(ramp(EASE_IN).sample(6, 0, 0), 1.25);
        near(ramp(EASE_OUT).sample(6, 0, 0), 2.75);
        near(ramp(HOLD).sample(8.999, 0, 0), 1);
        near(ramp(HOLD).sample(9, 0, 0), 5);
        AnimationCurve spline = ramp(CUBIC).put(new Key(9, 5, CUBIC))
                .put(new Key(20, 6, CUBIC)).put(new Key(22, -9, HOLD));
        for (int i = 500; i <= 2200; i++) {
            double frame = i / 100d;
            double v = spline.sample(frame, 0, 0);
            check(frame < 9 ? v >= 1 && v <= 5 : frame <= 20 ? v >= 5 && v <= 6 :
                    v >= -9 && v <= 6, "Spline overshoot");
        }
        near(line.sample(4, 0, 0), 1);
        near(line.sample(10, 0, 0), 5);
        near(line.sample(10, 3, 1), 1);
        near(line.sample(-1, 1, 3), 5);
        near(line.sample(4, 2, 0), 2);
        near(line.sample(10, 0, 2), 4);
        near(line.sample(-8, 3, 0), 0);
        near(line.sample(11, 0, 3), 0);
        near(line.sample(Double.NaN, 1, 2), 0);
        check(AnimationCurve.pulse(1).size() == 1 && AnimationCurve.pulse(2).size() == 2, "Short project");
        AnimationCurve single = line.remove(1);
        check(single.remove(0) == single, "Last key must survive");
        near(single.sample(-5, 2, 1), 1);
        AnimationCurve edited = line.put(new Key(6, 2, HOLD)).replace(1, new Key(1, 8, LINEAR));
        check(edited.start() == 1 && edited.indexAt(5) == 1 && line.size() == 2, "Immutable edit");
        rejects(() -> line.replace(0, new Key(9, 0, HOLD)));
        rejects(() -> new Key(-1, 2, LINEAR));
        rejects(() -> new Key(0, Float.POSITIVE_INFINITY, HOLD));
    }

    private static void inputs() {
        GraphDocument g = new GraphDocument();
        Node source = g.add(MATH_ANIMATION, 0, 0);
        source.setCurve(ramp(LINEAR));
        Step step = new Step(source);
        check(g.resolve(source.id).available(), "Standalone curve");
        check(g.setPreview(source.id) && g.resolvePreview().available(), "Selectable curve");
        try (ValueSignals signals = new ValueSignals(new Context(), null)) {
            near(signals.evaluate(source.id, step, null, null, null, null, 33, 7, 120)[0], 3);
            near(signals.evaluate(source.id, step, null, null, null, null, 100, -1, 60)[0], 2);
            near(signals.evaluate(source.id, step, new float[]{.25f}, null, null, null, 0, 0, 30)[0], 2);
            source.setValue(2, 1);
            near(signals.evaluate(source.id, new Step(source), new float[]{8.5f}, null, null, null, 0, 0, 30)[0], 4.5);
            source.setValue(2, 2);
            near(signals.evaluate(source.id, new Step(source), new float[]{.125f}, null, null, null, 0, 0, 48)[0], 2);
        }
        Node driver = g.add(MATH_CONSTANT, 0, 0);
        check(g.connect(driver.id, source.id) && !g.bindParameter(driver.id, 0, source.id, "chan1"), "Cycle guard");
        check(g.connect(g.add(AUDIO_ANALYZE, 0, 0).id, source.id), "Audio input");
        check(!g.connect(g.add(CONSTANT, 0, 0).id, source.id), "Reject texture input");
    }

    private static void bindings() {
        GraphDocument g = new GraphDocument();
        Node transform = g.add(TRANSFORM, 0, 0);
        transform.scale = 1.35f;
        transform.setBindingGain(0, 5);
        transform.setBindingOffset(0, -7);
        GraphHistory history = new GraphHistory(g);
        Node source = g.animateParameter(transform, 0, 14, -100, 0);
        check(source != null && g.boundAnimation(transform, 0) == source, "Create binding");
        near(source.curve().sample(14, 0, 0), 1.35);
        near(transform.bindingGain(0), 1);
        near(transform.bindingOffset(0), 0);
        check(history.record(g.toJson()), "History revision");
        check(GraphDocument.fromJson(history.undo()).nodes().size() == 1, "Undo both changes");
        GraphDocument restored = GraphDocument.fromJson(history.redo());
        check(restored.boundAnimation(restored.find(transform.id), 0).curve().equals(source.curve()), "Redo binding");
        check(g.animateParameter(transform, 0, 24, 0, 0) == null && g.nodes().size() == 2, "Preserve formula");
        check(g.renameNode(source.id, "Wide shot") && g.boundAnimation(transform, 0) == source, "Rename");
        check(g.animateParameter(transform, 8, 1, 0, 0).curve().key(0).shape() == HOLD, "Discrete keys");
        Node mode = g.add(RAMP, 0, 0);
        check(g.animateParameter(mode, 0, 1, 0, 0).curve().key(0).shape() == HOLD, "Menu keys");
        check(g.animateParameter(mode, 1, 1, 0, 0).curve().key(0).shape() == SMOOTH, "Continuous keys");
    }

    private static void pixelBinding() throws Exception {
        GraphDocument g = new GraphDocument();
        Node color = g.add(CONSTANT, 0, 0);
        Node anim = g.add(MATH_ANIMATION, 0, 0);
        anim.setCurve(AnimationCurve.single(0, 0, LINEAR).put(new Key(60, 1, HOLD)));
        check(g.bindParameter(color.id, 0, anim.id, "chan1"), "Bind red channel");
        TopProgram program = TopProgram.compile(g, color.id);
        check(program.animated && !program.root.frameInvariant, "Dynamic channel under Turbo");
        try (var session = new TopProgram.Session(new Context(), true, null, true)) {
            for (int f : new int[]{0, 15, 30, 59, 60, 0, 30}) {
                int px = session.render(program, 40, 40, 1000L * f / 120, f, 120).getPixel(0, 0);
                check(Math.abs((px >> 16 & 255) - 255d * f / 60) <= 1, "Red channel at frame " + f);
            }
            anim.setCurve(AnimationCurve.single(0, 1, LINEAR));
            TopProgram newer = TopProgram.compile(g, color.id);
            check(!program.equals(newer), "Curve edit invalidates cached program");
            check((session.render(program, 40, 40, 0, 0, 120).getPixel(0, 0) >> 16 & 255) == 0, "Frozen snapshot");
            check((session.render(newer, 40, 40, 0, 0, 120).getPixel(0, 0) >> 16 & 255) == 255, "Updated graph");
        }
    }

    private static void orbit() throws Exception {
        Path examples = Path.of("../../examples");
        TextProject.read(Files.readString(examples.resolve("geometry-scene.touchsensor.json")));
        String json = Files.readString(examples.resolve("keyframe-orbit.touchsensor.json"));
        TextProject demo = TextProject.read(json);
        String saved = TextProject.write(demo.name, "phase", demo.document, demo.settings);
        TextProject copy = TextProject.read(saved);
        check(copy.document.find("phase").curve().equals(demo.document.find("phase").curve()), "JSON round trip");
        check(copy.document.boundAnimation(copy.document.find("move"), 2) == copy.document.find("phase"), "Shared curve");
        rejects(() -> TextProject.read(json.replace("\"frame\": 18", "\"frame\": 0")));
        rejects(() -> TextProject.read(json.replace("\"frame\": 18", "\"frame\": 18.5")));
        rejects(() -> TextProject.read(json.replace("\"value\": 0.62", "\"value\": 1e48")));
        rejects(() -> TextProject.read(json.replace("\"SMOOTH\"", "\"TYPO\"")));
        TopProgram original = TopProgram.compile(demo.document, demo.document.previewId());
        TopProgram restored = TopProgram.compile(copy.document, copy.document.previewId());
        check(original.animated && !restored.root.frameInvariant, "Animated GEO");
        try (var normal = new TopProgram.Session(new Context(), true, null, false);
             var turbo = new TopProgram.Session(new Context(), true, null, true)) {
            int count = (int) demo.settings.durationFrames();
            check(count == 120, "Orbit duration");
            int[] hash = new int[count];
            int[] pixels = new int[160 * 160];
            for (int i = 0; i < count; i++) {
                Bitmap a = normal.render(original, 160, 160, 1000L * i / 30, i, 30);
                Bitmap b = turbo.render(restored, 160, 160, 1000L * i / 30, i, 30);
                check(a.sameAs(b), "Turbo mismatch at " + i);
                a.getPixels(pixels, 0, 160, 0, 0, 160, 160);
                hash[i] = Arrays.hashCode(pixels);
            }
            check(Arrays.stream(hash).distinct().count() == count, "Stale frames");
            for (int i : new int[]{0, 62, 17, 119, 72, 1}) {
                Bitmap b = turbo.render(restored, 160, 160, 1000L * i / 30, i, 30);
                b.getPixels(pixels, 0, 160, 0, 0, 160, 160);
                check(hash[i] == Arrays.hashCode(pixels), "Seeking changed frame " + i);
            }
            String savedGraph = demo.document.toJson();
            GraphDocument draft = GraphDocument.fromJson(savedGraph);
            Node tilt = draft.find("tilt");
            tilt.setCurve(tilt.curve().replace(1, new Key(39, 0, SMOOTH)));
            TopProgram draftProgram = draft.resolvePreview().program;
            Bitmap changed = normal.render(draftProgram, 160, 160, 1300, 39, 30);
            changed.getPixels(pixels, 0, 160, 0, 0, 160, 160);
            check(hash[39] != Arrays.hashCode(pixels), "Dragging did not update output");
            check(savedGraph.equals(demo.document.toJson()), "Drag leaked into original graph");
            Bitmap cancelled = normal.render(demo.document.resolvePreview().program, 160, 160, 1300, 39, 30);
            cancelled.getPixels(pixels, 0, 160, 0, 0, 160, 160);
            check(hash[39] == Arrays.hashCode(pixels), "Cancelling changed the output");
        }
    }

    public static void main(String[] args) throws Exception {
        curves();
        inputs();
        bindings();
        pixelBinding();
        orbit();
        System.out.println("PASS Animation curves, signals, bindings, history, JSON, 120/120 Orbit frames, seeking and draft isolation");
    }
}
