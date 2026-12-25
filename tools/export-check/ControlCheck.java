package com.nodeframe.mobile;

import static com.nodeframe.mobile.AnimationCurve.Shape.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;

import org.json.*;

import java.util.*;

public final class ControlCheck {
    static void near(double a, double b, double tol) {
        ok(Math.abs(a - b) < tol, a + " ≠ " + b);
    }

    static void gestures() throws Exception {
        int[] bounds = PadTake.measure(94, 5, 120, 30, 36, 200);
        ok(Arrays.equals(bounds, new int[] {65, 125}), "tempo aligned punch");
        PadTake take = new PadTake(65, 125);
        take.sample(65, .8f, .1f);
        take.sample(69, .4f, .2f);
        take.sample(69, .7f, .3f);
        take.sample(126, .25f, .75f);
        AnimationCurve base =
                AnimationCurve.single(0, 0, LINEAR).put(new AnimationCurve.Key(160, 1, LINEAR));
        AnimationCurve cut = take.splice(base, 0, 180, true);
        for (int i = 0; i < 180; i++)
            if (i < 65 || i >= 125) near(cut.sample(i, 0, 0), base.sample(i, 0, 0), .00001);
        near(cut.sample(69, 0, 0), .7, .00001);
        near(cut.sample(124, 0, 0), .25, .00001);
        GraphDocument g = new GraphDocument();
        var xy = g.add(MATH_PAD, 10, 10);
        var color = g.add(CONSTANT, 0, 0);
        var rotate = g.add(TRANSFORM, 2, 3);
        ok(
                g.bindParameter(color.id, 0, xy.id, "x")
                        && g.bindParameter(color.id, 1, xy.id, "y")
                        && g.bindParameter(rotate.id, 1, xy.id, "x"),
                "fan-out");
        rotate.setBindingGain(1, 360);
        rotate.setBindingOffset(1, -180);
        var x = g.animateParameter(xy, 0, 0, 0, 0);
        var y = g.animateParameter(xy, 1, 0, 0, 0);
        x.setCurve(cut);
        y.setCurve(take.splice(base, 1, 180, true));
        GraphDocument loaded = GraphDocument.fromJson(g.toJson());
        try (var session = new TopProgram.Session(new Context(), true, null, true)) {
            var program = TopProgram.compile(loaded, color.id);
            ok(program.animated && loaded.find(rotate.id).bindingGain(1) == 360, "saved binding");
            int px = session.render(program, 32, 32, 2300, 69, 30).getPixel(0, 0);
            near(px >> 16 & 255, .7 * 255, 1.5);
            near(px >> 8 & 255, .3 * 255, 1.5);
            xy.padOverride = new float[] {.1f, .9f};
            int live =
                    session.render(TopProgram.compile(g, color.id), 32, 32, 2300, 69, 30)
                            .getPixel(0, 0);
            near(live >> 16 & 255, .1 * 255, 1.5);
            near(live >> 8 & 255, .9 * 255, 1.5);
            ok(!g.toJson().contains("padOverride"), "temporary edit");
        }
        Timeline t = new Timeline("XY", 320, 180, 30);
        JSONObject layer = t.add("solid", "B", "", 0, 0, 180);
        JSONObject fx = TimelineGraph.make(BLUR, false);
        list(layer, "fx").put(fx);
        put(
                layer,
                "xyPad",
                obj(
                        "curves",
                        obj(
                                "x",
                                take.splice(null, .5f, 0, 180, true),
                                "y",
                                take.splice(null, .5f, 1, 180, true))));
        put(layer, "xyRoutes", obj("angle", obj("min", -180, "max", 180)));
        put(fx, "xyRoutes", obj("mix", obj("axis", 1, "min", 1, "max", 0)));
        t = new Timeline(t.data.toString());
        layer = t.clips.optJSONObject(0);
        near(value(layer, "angle", 0, 69, null), 72, .001);
        near(value(layer.optJSONArray("fx").optJSONObject(0), "mix", 1, 69, null), .7, .0001);
    }

    static void table() throws Exception {
        String csv = "\ufeffX;Label;Z\r\n0;\"a;b\";1\r\n0,8;\"two\n\"\"q\"\"\";5\r\n";
        DataTable t = DataTable.of(csv);
        ok(
                t.rows.length == 2
                        && t.text(0, 1).equals("a;b")
                        && t.text(1, 1).equals("two\n\"q\""),
                "CSV escape");
        near(t.sample(.5f, 0, true), .4, .0001);
        DataTable j = DataTable.of("[{\"x\":1,\"y\":2},{\"x\":3},{\"y\":4,\"z\":\"й\"}]");
        ok(
                j.headers.length == 3 && j.text(1, 1).isEmpty() && j.text(2, 2).equals("й"),
                "JSON schema");
        ok(DataTable.of("{\"rows\":[[\"A\"],[14]]}").number(0, 0) == 14, "array table");
        for (String raw :
                new String[] {"A,B\n\"broken", "{}", "[],", "[{\"x\":[]}]", "a,b\n1,2,3"}) {
            boolean rejected = false;
            try {
                DataTable.of(raw);
            } catch (IllegalArgumentException ex) {
                rejected = true;
            }
            ok(rejected, "invalid table accepted");
        }
        GraphDocument g = new GraphDocument();
        var node = g.add(MATH_TABLE, 0, 0);
        node.text = csv;
        node.setValue(1, 5);
        node.setValue(4, 1);
        var view = g.add(TOP_TABLE, 0, 0);
        ok(g.connect(node.id, view.id), "table view input");
        var color = g.add(CONSTANT, 1, 1);
        ok(g.bindParameter(color.id, 0, node.id, "chan1"), "table link");
        g = GraphDocument.fromJson(g.toJson());
        try (var session = new TopProgram.Session(new Context(), true, null, true)) {
            var program = TopProgram.compile(g, color.id);
            ok(program.animated, "table clock");
            for (int i : new int[] {0, 2, 4, 5, 6, 10, 5}) {
                int px = session.render(program, 30, 30, i * 33, i, 30).getPixel(0, 0);
                near(px >> 16 & 255, t.sample(t.position(i, 5, 0, true, true), 0, true) * 255, 1.5);
            }
        }
    }

    static void gyro() {
        var pose =
                PhoneMotion.angles(
                        new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1},
                        new float[] {0, -1, 0, 1, 0, 0, 0, 0, 1});
        near(pose[2], 90, .00001);
        GraphDocument g = new GraphDocument();
        var gyro = g.add(MATH_GYRO, 0, 0);
        var live = TopProgram.compile(g, gyro.id);
        ok(
                live.deviceInput
                        && live.gyroInput
                        && live.liveExportHint().equals(TopProgram.gyroHint()),
                "live gyro");
        var tint = g.add(CONSTANT, 120, 0);
        ok(g.bindParameter(tint.id, 1, gyro.id, "roll"), "motion binding");
        try {
            new DeliveryPlan(
                    DeliveryPlan.Mode.RECOVERABLE,
                    "Tilt",
                    ProjectSettings.DEFAULT,
                    ExportSettings.DEFAULT,
                    null,
                    g.toJson(),
                    tint.id,
                    0);
            throw new AssertionError("missed a live gyro via a binding");
        } catch (IllegalArgumentException expected) {
            ok(TopProgram.gyroHint().equals(expected.getMessage()), "gyro fix message");
        }
        gyro.setValue(0, 0);
        gyro.setValue(3, 25);
        gyro.setValue(1, -.2f);
        ok(!TopProgram.compile(g, gyro.id).deviceInput, "frozen gyro");
        near(PhoneMotion.INSTANCE.sample(gyro.id, new GraphDocument.Step(gyro))[0], -5, .00001);
        PhoneMotion sensor = new PhoneMotion();
        float[] origin = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        float[] turn = {0, -1, 0, 1, 0, 0, 0, 0, 1};
        gyro.setValue(0, 1);
        ok(!sensor.freeze(gyro), "not initialized");
        sensor.acceptPose(origin, 1_000_000_000L);
        sensor.sample(gyro.id, new GraphDocument.Step(gyro));
        sensor.acceptPose(turn, 1_050_000_000L);
        float[] shown = sensor.sample(gyro.id, new GraphDocument.Step(gyro));
        ok(shown[2] < 0 && shown[2] > -18, "smoothing");
        sensor.acceptPose(turn, 1_065_000_000L);
        gyro.setBinding(5, "12");
        ok(
                !sensor.freeze(gyro) && gyro.value(0) == 1 && gyro.binding(5) != null,
                "preserve binding");
        gyro.setBinding(5, null);
        ok(sensor.freeze(gyro), "freeze");
        float[] fixed = sensor.sample(gyro.id, new GraphDocument.Step(gyro));
        for (int j = 0; j < 3; j++) {
            near(shown[j], fixed[j], .0001);
            near(fixed[j + 3], 0, 0.0001);
        }
        ok(!sensor.freeze(gyro), "preserve fixed pose");
        ok(sensor.zero(), "calibrate");
        gyro.setValue(0, 1);
        sensor.acceptPose(origin, 1_050_000_000L);
        sensor.acceptPose(new float[] {Float.NaN}, 1_200_000_000L);
        near(sensor.sample(gyro.id, new GraphDocument.Step(gyro))[2], 0, .0001);
        sensor.acceptPose(turn, 1_180_000_000L);
        near(sensor.sample(gyro.id, new GraphDocument.Step(gyro))[2], 0, .0001);
        sensor.watch(null, false);
        ok(!sensor.freeze(gyro), "no stale sensor");
        WireSignal signal = new WireSignal();
        for (int i = 0; i <= 3000; i += 10) signal.append(i, new float[] {i});
        ok(
                signal.history.size() == 201 && signal.history.getFirst().values()[0] == 1000,
                "rolling window");
        signal.append(3000, new float[] {1, 2, 3});
        ok(signal.history.size() == 1, "wire changed schema");
        signal.append(2999, new float[] {1, Float.NaN, 4});
        ok(
                signal.history.size() == 1 && signal.history.getLast().values()[1] == 0,
                "wire resets on rewind");
        for (var type : GraphDocument.Type.values()) {
            for (int i = 0; i < type.signalChannelCount(); i++) {
                String name = BindingChannelMenu.channelName(type, i);
                ok(type.channelIndex(name) == i, "unreadable wire " + type + "." + name);
                ok(
                        !BindingChannelMenu.channelDescription(type, i).isEmpty(),
                        "missing description");
            }
        }
        near(WireSignal.distance(20, 80, 70, 10, 45, 45), 0, .01);
        near(WireSignal.distance(110, 80, 20, 110, 65, 95), 0, .01);
    }

    public static void main(String[] ignored) throws Exception {
        gestures();
        table();
        gyro();
        System.out.println("PASS ControlCheck");
    }
}
