package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.util.*;

public final class TimelineLookCheck {
    private static void check(boolean b, String s) {
        if (!b) throw new AssertionError(s);
    }

    static final int WIDTH = 144, HEIGHT = 84;

    static Bitmap chart() {
        Bitmap b = TimelineRenderer.blank(WIDTH, HEIGHT);
        for (int y = 0; y < HEIGHT; y++)
            for (int x = 0; x < WIDTH; x++) {
                int red = x * 255 / WIDTH, green = y * 255 / HEIGHT, blue = 255 - red;
                double r = Math.hypot(x - 60, y - 46);
                int v = 0xff000000 | (red << 16) | (green << 8) | blue;
                if (r < 31) v = 0xffffad51;
                if (r < 23) v = 0xff203963;
                if (r < 14) v = 0xffffeed1;
                if (Math.abs(y - 62 - Math.sin(x * .13) * 8) < 2) v = 0xff73eeda;
                if (x > 95 && x < 122 && y > 13 && y < 70)
                    v = (x / 4) % 2 == 0 ? 0xffee4281 : 0xff201928;
                if (x < 28 && y < 22) v = 0xff00ff00;
                b.setPixel(x, y, v);
            }
        return b;
    }

    public static void main(String[] args) throws Exception {
        Context ctx = new Context();
        Bitmap a = chart(), b = TimelineRenderer.blank(WIDTH, HEIGHT);
        b.eraseColor(0xff613b8f);
        int count = TimelineLooks.EN.length + TimelineGraph.LIBRARY.length;
        check(count == 100 && TimelineLooks.EN.length == TimelineLooks.RU.length, "catalog size");
        int[] pixels = new int[WIDTH * HEIGHT];
        Set<Integer> distinct = new HashSet<>();
        File folder = args.length > 0 && new File(args[0]).isDirectory() ? new File(args[0]) : null;
        for (int id = 0; id < count; id++) {
            JSONObject spec =
                    id < TimelineLooks.EN.length
                            ? TimelineLooks.make(id, 0, 50)
                            : TimelineGraph.make(
                                    TimelineGraph.LIBRARY[id - TimelineLooks.EN.length], false);
            String label = spec.optString("name");
            try (TimelineGraph g = new TimelineGraph(ctx, parse(spec.toString()))) {
                Bitmap result = g.render(a, null, 0, 14, 30, null, null);
                check(result.getWidth() == WIDTH && result.getHeight() == HEIGHT, "size " + label);
                result.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
                int hash = Arrays.hashCode(pixels);
                boolean diff = distinct.add(hash);
                check(diff && !result.sameAs(a), "unchanged or duplicate rendering " + label);
                if (folder != null) {
                    try (DataOutputStream os =
                            new DataOutputStream(
                                    new BufferedOutputStream(
                                            new FileOutputStream(
                                                    new File(
                                                            folder,
                                                            String.format(
                                                                    Locale.ROOT,
                                                                    "%02d.ppm",
                                                                    id)))))) {
                        os.writeBytes("P6\n" + WIDTH + " " + HEIGHT + "\n255\n");
                        for (int c : pixels) {
                            os.write(c >>> 16);
                            os.write(c >>> 8);
                            os.write(c);
                        }
                    }
                }
                Bitmap again = g.render(a, null, 0, 14, 30, null, null);
                check(result.sameAs(again), "repeat " + label);
            } catch (Throwable ex) {
                throw new AssertionError("preset " + id + " " + label, ex);
            }
        }
        check(distinct.size() == count, "every preset must have a distinct result");
        Set<Integer> midpoints = new HashSet<>();
        for (int i = 0; i < TimelineLooks.TRANS_EN.length; i++) {
            try (TimelineGraph transition =
                    new TimelineGraph(ctx, TimelineLooks.transition(i, 31))) {
                Bitmap first = transition.render(a, b, 0, 0, 30, null, null);
                Bitmap last = transition.render(a, b, 1, 30, 30, null, null);
                Bitmap mid = transition.render(a, b, .5f, 15, 30, null, null);
                check(first.sameAs(a) && last.sameAs(b), "endpoints " + i);
                check(!mid.sameAs(a) && !mid.sameAs(b), "middle " + i);
                mid.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
                check(midpoints.add(Arrays.hashCode(pixels)), "duplicate transition " + i);
            }
        }
        System.out.println(
                "PASS Timeline catalog · "
                        + distinct.size()
                        + " different outputs, " + midpoints.size() + " transition graphs");
    }
}
