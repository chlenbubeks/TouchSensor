package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionClip.*;
import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.file.*;

/** Rebuild the six editable shots in Kinetic. Optional second output is the raw RGB preview. */
public class MotionExample {
    static final int FRAMES = 60, NIGHT = 0xff0f111b;
    final Timeline timeline = new Timeline("Kinetic", 1280, 720, 30);
    int now;

    void scene(int number, String title, int paper, int label) {
        now = (number - 1) * FRAMES;
        timeline.marker(now, title, label);
        put(timeline.add("solid", "Paper", "", 0, now, FRAMES), "color", paper);
        layer(
                "cascade",
                "0" + number + "  /  " + title,
                .043,
                label,
                label,
                0,
                -.394,
                0,
                "font",
                3,
                "align",
                0,
                "spacing",
                .06);
        layer(
                "cascade",
                "TS   +   1.3",
                .043,
                label,
                label,
                0,
                -.394,
                0,
                "font",
                3,
                "align",
                2,
                "spacing",
                .06);
    }

    JSONObject layer(
            String style,
            String name,
            double size,
            int ink,
            int accent,
            double x,
            double y,
            int intro,
            Object... details) {
        JSONObject clip = MotionClip.add(timeline, LIBRARY[index(style)], now, FRAMES);
        JSONObject art = clip.optJSONObject("art");
        if (!name.isEmpty()) {
            put(clip, "name", name);
            put(art, "text", name);
        }
        put(clip, "x", x);
        put(clip, "y", y);
        put(art, "size", size);
        put(art, "intro", intro);
        put(art, "color", ink);
        put(art, "accent", accent);
        for (int i = 0; i < details.length; i += 2) put(art, (String) details[i], details[i + 1]);
        return clip;
    }

    Timeline create() {
        scene(1, "TYPE", NIGHT, LIME);
        layer(
                "orbit",
                "",
                .76,
                0xff393c6d,
                LILAC,
                0,
                .03,
                16,
                "speed",
                1.3,
                "count",
                12,
                "weight",
                .65);
        JSONObject title =
                layer(
                        "cascade", "MOVE", .51, LIGHT, LIGHT, 0, -.013, 24, "stagger", .59,
                        "spacing", -.035);
        put(title, "exit", obj("style", "Punch", "frames", 9));
        layer("tag", "KINETIC", .049, NIGHT, LIME, 0, .355, 12, "delay", 18, "ease", "Elastic");

        scene(2, "SHAPES", LIME, NIGHT);
        JSONObject star =
                layer(
                        "star", "", .62, NIGHT, NIGHT, .246, .04, 19, "points", 12, "inset", .46,
                        "ease", "Out");
        put(star, "loop", obj("style", "Spin", "rate", .13));
        layer("disc", "", .157, LIME, NIGHT, .246, .04, 13, "delay", 8);
        layer(
                "words",
                "ИГРА\nФОРМ",
                .26,
                NIGHT,
                NIGHT,
                0,
                -.015,
                31,
                "align",
                0,
                "leading",
                .86,
                "spacing",
                -.033);
        layer(
                "underline",
                "",
                .482,
                NIGHT,
                NIGHT,
                -.225,
                .319,
                18,
                "delay",
                22,
                "width",
                1.13,
                "stroke",
                .046);

        scene(3, "MOTION PATH", LILAC, NIGHT);
        layer("outline", "FLOW", .51, NIGHT, NIGHT, 0, .018, 49, "stroke", .017, "spacing", -.04);
        JSONObject arrow =
                layer(
                        "arrow", "", .18, LIME, LIME, 0, 0, 7, "width", 1.4, "stroke", .124, "head",
                        1.27);
        JSONArray route = new JSONArray();
        for (int i = 0; i <= 80; i++) {
            double f = i / 80d;
            route.put((Object) (.095 + .81 * f));
            route.put((Object) (.51 + .27 * Math.sin(2 * Math.PI * f - .71)));
        }
        put(
                arrow,
                "path",
                obj("xy", route, "start", 2, "frames", 55, "orient", true, "ease", "Smooth"));
        put(arrow, "trail", 7);
        put(arrow, "trailLag", 2);
        put(arrow, "trailFade", .79);

        scene(4, "DATA", NIGHT, CYAN);
        layer(
                "bars", "", .423, CYAN, LILAC, -.212, .03, 14, "speed", 1.48, "amount", 1.72,
                "count", 36, "weight", 1.06);
        layer("dial", "%", .175, LIGHT, CYAN, .234, .02, 49, "ease", "Out");
        layer("type", "SIGNAL", .046, CYAN, LILAC, -.212, .313, 20, "spacing", .21);

        scene(5, "LOOPS", ORANGE, NIGHT);
        JSONObject rays =
                layer(
                        "box",
                        "",
                        .36,
                        NIGHT,
                        NIGHT,
                        0,
                        .04,
                        9,
                        "width",
                        .22,
                        "round",
                        .22,
                        "repeater",
                        obj(
                                "layout", "Ring", "copies", 24, "spread", .334, "zoom", .39, "spin",
                                15, "lag", 1));
        put(rays, "loop", obj("style", "Spin", "rate", .13));
        layer("disc", "", .48, NIGHT, NIGHT, 0, .04, 15);
        JSONObject core =
                layer("echo", "BPM", .14, LIGHT, PINK, 0, .04, 15, "delay", 6, "amount", .81);
        put(core, "loop", obj("style", "Heartbeat", "rate", 1.65, "strength", 1.48));

        scene(6, "TOUCHSENSOR", NIGHT, LIME);
        layer(
                "ribbon",
                "",
                .89,
                0xff3f278e,
                0xff9175d9,
                0,
                .14,
                18,
                "spread",
                1.55,
                "speed",
                .84,
                "count",
                15,
                "weight",
                .59);
        layer("wipe", "TouchSensor", .219, LIGHT, LIME, 0, -.024, 30, "spacing", -.038);
        layer("tag", "MOTION DESIGN", .043, NIGHT, LIME, 0, .211, 10, "delay", 26);
        return timeline;
    }

    public static void main(String[] args) throws Exception {
        Timeline t =
                args.length > 2 && "studio".equals(args[2])
                        ? new StudioExample().create()
                        : new MotionExample().create();
        Files.writeString(Path.of(args[0]), t.data.toString(2));
        if (args.length < 2) return;
        Context ctx = new Context();
        try (TimelineRenderer r =
                        new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false);
                OutputStream out = new BufferedOutputStream(new FileOutputStream(args[1]))) {
            int w = 640, h = 360;
            int[] pix = new int[w * h];
            byte[] bytes = new byte[3 * w * h];
            for (int frame = 0; frame < t.duration(); frame++) {
                Bitmap image = r.render(t, frame, w, h);
                image.getPixels(pix, 0, w, 0, 0, w, h);
                for (int k = 0; k < pix.length; k++) {
                    bytes[k * 3] = (byte) (pix[k] >> 16);
                    bytes[k * 3 + 1] = (byte) (pix[k] >> 8);
                    bytes[k * 3 + 2] = (byte) pix[k];
                }
                out.write(bytes);
            }
        }
    }
}
