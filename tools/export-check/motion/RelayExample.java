package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionClip.*;
import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.nio.file.*;

/** Builds the three two-second posters included in the editor. Each layer stays editable. */
final class RelayExample {
    final Timeline t = new Timeline("Signal Relay", 1280, 720, 30);
    static final int PAPER = 0xfff1f0df,
            INK = 0xff11131c,
            MINT = 0xff99ffcf,
            FLAME = 0xffff6637,
            IRIS = 0xff4633fb,
            LEMON = 0xffe6ff47;
    int at;

    JSONObject plate(
            String style,
            String name,
            int color,
            double x,
            double y,
            double size,
            Object... fields) {
        JSONObject c = MotionClip.add(t, LIBRARY[index(style)], at, 60);
        put(c, "name", name);
        put(c, "x", x);
        put(c, "y", y);
        JSONObject a = c.optJSONObject("art");
        put(a, "text", name);
        put(a, "color", color);
        put(a, "accent", color);
        put(a, "intro", 0);
        put(a, "size", size);
        for (int i = 0; i < fields.length; i += 2) put(a, fields[i].toString(), fields[i + 1]);
        return c;
    }

    void start(int n, int bg, int color, String title) {
        at = 60 * (n - 1);
        t.marker(at, title, color);
        put(t.add("solid", "Paper 0" + n, "", 0, at, 60), "color", bg);
        plate(
                "cascade",
                "TouchSensor    /    1.6",
                color,
                0,
                -.394,
                .038,
                "align",
                0,
                "spacing",
                .015);
        plate("cascade", "0" + n + "     " + title, color, 0, -.394, .034, "align", 2, "font", 3);
    }

    void sceneA() {
        start(1, INK, PAPER, "RANGE");
        var c =
                plate(
                        "cascade",
                        "SIGNAL",
                        PAPER,
                        0,
                        -.033,
                        .357,
                        "spacing",
                        -.013,
                        "accent",
                        LEMON,
                        "letterField",
                        true,
                        "letterSweep",
                        false,
                        "letterHeight",
                        .28,
                        "letterWidth",
                        -.1,
                        "letterTint",
                        1,
                        "letterAngle",
                        -10,
                        "letterRadius",
                        .28,
                        "letterLift",
                        .25,
                        "letterFalloff",
                        "Cosine");
        JSONObject pad = child(c, "xyPad");
        for (int[] q :
                new int[][] {
                    {0, 22, 44}, {15, 72, 100}, {30, 100, 16}, {45, 43, 86}, {59, 0, 20}
                }) {
            writeValue(pad, "x", q[0], q[1] / 100f, true);
            writeValue(pad, "y", q[0], q[2] / 100f, true);
        }
        put(
                c.optJSONObject("art"),
                "xyRoutes",
                obj(
                        "letterCenter",
                        obj("axis", 0, "min", 0, "max", 1),
                        "letterLift",
                        obj("axis", 1, "min", .07, "max", .31)));
        put(c, "xyRoutes", obj("angle", obj("axis", 0, "min", -3, "max", 3)));
        plate(
                "bars",
                "Frequency",
                MINT,
                0,
                .308,
                .5,
                "weight",
                1.3,
                "speed",
                .8,
                "accent",
                LEMON,
                "spread",
                1.84,
                "count",
                64,
                "amount",
                .815);
    }

    void sceneB() {
        start(2, FLAME, INK, "ORBIT");
        var dial =
                plate(
                        "box",
                        "Rotor",
                        INK,
                        0,
                        .042,
                        .084,
                        "round",
                        .33,
                        "width",
                        .26,
                        "repeater",
                        obj("layout", "Ring", "copies", 24, "spread", .322, "zoom", 1, "spin", 15));
        writeValue(dial, "angle", 0, 0, true);
        writeValue(dial, "angle", 16, 98, true);
        writeValue(dial, "angle", 44, 300, true);
        writeValue(dial, "angle", 59, 360, true);
        put(dial, "shutter", 225);
        put(dial, "shutterSamples", 6);
        var dot = plate("disc", "Satellite", PAPER, 0, -.322, .13);
        LayerMotion.parent(t, dot, dial);
        put(dot, "shutter", 270);
        put(dot, "shutterSamples", 6);
        var data =
                plate(
                        "cascade",
                        "120",
                        INK,
                        0,
                        .017,
                        .19,
                        "spacing",
                        -.022,
                        "table",
                        obj(
                                "raw",
                                "RPM\n120\n265\n496\n598\n675\n719\n793\n845\n861\n624\n331\n120\n",
                                "step",
                                5));
        put(data, "name", "RPM · CSV");
        plate("cascade", "R P M", INK, 0, .157, .038, "font", 3);
        plate("cascade", "( X )", INK, 0, .041, .039, "align", 0, "font", 3);
        plate("cascade", "( Y )", INK, 0, .041, .039, "align", 2, "font", 3);
    }

    void sceneC() {
        start(3, PAPER, IRIS, "MESH");
        int lane = 0;
        JSONObject prev = null, fx = null;
        for (int k = -1; k <= 1; k++) {
            JSONObject layer =
                    plate(
                            "cascade",
                            "WAVE",
                            k == 0 ? FLAME : IRIS,
                            0,
                            -.005 + k * .229,
                            .49,
                            "spacing",
                            -.038);
            put(layer, "scaleY", .535);
            JSONArray keys = new JSONArray();
            for (int f = 0; f <= 60; f += 5) {
                float[] xy = LayerWarp.base(7);
                for (int i = 0; i < 49; i++) {
                    if (i / 7 == 0 || i / 7 == 6) continue;
                    int j = i * 2;
                    xy[j + 1] += .121f * Math.sin((xy[j] - f / 60f + lane * .035f) * Math.PI * 2);
                }
                keys.put(LayerWarp.point(f, xy));
            }
            put(layer, "mesh", obj("side", 7, "keys", keys));
            if (prev == null) {
                fx = TimelineGraph.make(GraphDocument.Type.HSV_ADJUST, false);
                put(fx, "mix", .15);
                layer.optJSONArray("fx").put(fx);
                prev = layer;
            } else {
                JSONObject clone = LinkedEffects.attach(prev, fx, layer);
                put(clone, "mix", k == 0 ? .08 : .35);
            }
            lane++;
        }
    }

    Timeline create() {
        BeatGrid.set(t, 0, 120);
        put(child(t.data, "beatGrid"), "sub", 2);
        sceneA();
        sceneB();
        sceneC();
        return new Timeline(t.data.toString());
    }

    public static void main(String[] args) throws Exception {
        Files.writeString(
                Path.of("../../examples/signal-relay.touchsensor.json"),
                new RelayExample().create().data.toString(2) + "\n");
    }
}
