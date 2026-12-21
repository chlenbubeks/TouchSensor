package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionClip.*;
import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;

final class StudioExample extends MotionExample {
    static final int PAPER = 0xfff6f2e7, BLUE = 0xff4541ee, VIOLET = 0xff3f2677;

    void startShot(int number, String title, int bg) {
        now = (number - 1) * FRAMES;
        timeline.marker(now, title, number % 2 == 0 ? LILAC : LIME);
        put(timeline.add("solid", "Paper", "", 0, now, FRAMES), "color", bg);
    }

    void note(int i, String label, int ink) {
        String tag = String.format(Locale.ROOT, "%02d  /  %s", i, label);
        layer("cascade", tag, .042, ink, ink, 0, -.394, 0, "font", 3, "align", 0, "spacing", .06);
        layer(
                "cascade",
                "MOTION LAB     +     TS 1.4",
                .042,
                ink,
                ink,
                0,
                -.394,
                0,
                "font",
                3,
                "align",
                2);
    }

    static JSONArray hand() {
        JSONArray data = new JSONArray();
        for (int i = 0; i <= 150; i++) {
            double t = i / 150d;
            double x = .12 + t * .76 + .084 * Math.sin(t * 5 * Math.PI);
            double y = .53 - .11 * t + .22 * Math.cos(t * 5 * Math.PI);
            data.put((Object) x);
            data.put((Object) y);
        }
        return new JSONArray().put(data);
    }

    @Override
    Timeline create() {
        put(timeline.data, "name", "Motion Lab");
        startShot(1, "ALPHA MATTE", NIGHT);
        JSONObject liquid =
                layer("liquid", "", .85, LIME, LILAC, 0, 0, 0, "third", PINK, "speed", 1.56);
        JSONObject matte =
                layer("cascade", "FLOW", .53, LIGHT, LIGHT, 0, .022, 21, "spacing", -.04);
        put(liquid, "matteTrack", track(matte));
        note(1, "ALPHA MATTE", PAPER);
        layer("tag", "TYPE + WAVES", .043, NIGHT, LIME, 0, .341, 14, "delay", 14);

        startShot(2, "KINETIC TYPE", LIME);
        layer(
                "splittext",
                "BREAK\nAPART",
                .341,
                NIGHT,
                BLUE,
                0,
                .029,
                28,
                "spacing",
                -.041,
                "leading",
                .81);
        layer("star", "", .14, BLUE, PAPER, .386, .239, 14, "points", 8, "delay", 20, "inset", .62);
        note(2, "KINETIC TYPE", NIGHT);

        startShot(3, "PARTICLES", NIGHT);
        layer("aurora", "", .9, 0xff121029, 0xff2e9981, 0, 0, 0, "third", 0xff634abd);
        layer("snow", "", 1.2, PAPER, CYAN, 0, 0, 0, "count", 110, "seed", 8);
        layer("credit", "N O R T H", .158, LIGHT, LIME, 0, -.078, 20, "sub", "66° 33′   /   N");
        note(3, "PARTICLES", LIGHT);

        startShot(4, "DRAW", VIOLET);
        layer(
                "neon", "", 1, CYAN, PAPER, 0, 0, 44, "lines", hand(), "stroke", .018, "ease",
                "Linear");
        layer("type", "01   /   FREEHAND", .044, CYAN, LIGHT, 0, .362, 30, "font", 3);
        note(4, "STROKES", LIGHT);

        startShot(5, "PROJECTED 3D", NIGHT);
        layer("torus3", "", .57, LILAC, PINK, -.232, .026, 14, "speed", 2.4, "weight", 1.8);
        layer(
                "globe3", "", .57, CYAN, MINT, .232, .026, 14, "delay", 5, "speed", 2.25, "weight",
                1.7);
        note(5, "PROJECTED 3D", PAPER);

        startShot(6, "CHARTS", PAPER);
        layer(
                "donut",
                "",
                .502,
                BLUE,
                PINK,
                -.246,
                .023,
                41,
                "series",
                "12 10 5 7 11 15",
                "hole",
                .56);
        layer(
                "columns",
                "",
                .51,
                BLUE,
                PINK,
                .193,
                .026,
                39,
                "series",
                "12 10 5 7 11 15",
                "numbers",
                true);
        layer(
                "cascade",
                "12    10    5    7    11    15",
                .042,
                NIGHT,
                NIGHT,
                0,
                .364,
                15,
                "font",
                3);
        note(6, "DATA", NIGHT);

        startShot(7, "LOOPS", NIGHT);
        layer("gridFloor", "", 1, 0xff150932, LILAC, 0, 0, 0, "third", PINK, "speed", 1.64);
        JSONObject bolt = layer("bolt", "", .527, LIME, PAPER, 0, -.038, 10);
        put(bolt, "loop", obj("style", "Jelly", "rate", 1.27));
        note(7, "LOOPS", PAPER);

        startShot(8, "AUDIO", NIGHT);
        layer(
                "spectrumRing",
                "",
                .566,
                LIME,
                MINT,
                0,
                .035,
                17,
                "count",
                64,
                "weight",
                1.2,
                "amount",
                1.48);
        layer("waveScope", "", .201, LIGHT, MINT, 0, .035, 19, "weight", 1.77, "speed", 1.27);
        note(8, "SOUND  /  IDLE", LIME);

        startShot(9, "PATH", LILAC);
        layer("cascade", "ORBIT", .31, NIGHT, NIGHT, 0, .026, 17, "spacing", -.03);
        JSONObject star = layer("star", "", .16, LIME, LIGHT, 0, 0, 6, "points", 9, "inset", .65);
        JSONArray xy = new JSONArray();
        for (float point : MotionPaths.preset(2, 1280, 720)) xy.put((Object) point);
        put(star, "path", obj("xy", xy, "frames", 58, "orient", true));
        put(star, "trail", 8);
        put(star, "trailFade", .8);
        note(9, "PATH", NIGHT);

        startShot(10, "INSTRUMENTS", NIGHT);
        layer("radar", "", .62, MINT, LIME, -.229, .045, 12, "speed", 1.42, "weight", 1.2);
        layer("scramble", "LOCK", .213, LIME, MINT, .205, -.015, 36);
        layer("meter", "SIGNAL", .056, LIGHT, MINT, .205, .168, 46);
        note(10, "HUD", MINT);

        startShot(11, "TICKET", BLUE);
        layer("confetti", "", 1, LIME, PINK, 0, 0, 0, "count", 137, "wind", .32);
        JSONObject ticket =
                layer(
                        "ticket",
                        "STUDIO 14",
                        .111,
                        NIGHT,
                        PAPER,
                        0,
                        .054,
                        23,
                        "sub",
                        "MOTION LAB  /  2026",
                        "ease",
                        "Elastic");
        put(ticket, "loop", obj("style", "Swing", "strength", .31, "rate", .53));
        note(11, "CAPTIONS", LIGHT);

        startShot(12, "BLEND", NIGHT);
        layer(
                "gradient",
                "",
                .82,
                0xff161940,
                0xff5634dc,
                0,
                0,
                0,
                "third",
                0xff3a246b,
                "speed",
                1.2);
        JSONObject waves =
                layer(
                        "audioTide",
                        "",
                        1.541,
                        0xff6464fc,
                        0xff8649b9,
                        0,
                        .14,
                        0,
                        "count",
                        36,
                        "weight",
                        .42,
                        "speed",
                        .54);
        put(waves, "blend", "Screen");
        layer("fliptype", "TouchSensor", .223, PAPER, LIME, 0, -.038, 24, "spacing", -.041);
        layer("tag", "MOTION LAB", .046, NIGHT, LIME, 0, .235, 10, "delay", 20);
        note(12, "SCREEN BLEND", LIGHT);
        return timeline;
    }
}
