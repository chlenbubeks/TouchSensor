package com.nodeframe.mobile;

import android.graphics.Bitmap;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Optional CPU-only probe. Compile alongside ImpactCheck and run com.nodeframe.mobile.ImpactSpeed
 * [width height repetitions]. The same seed, parameters and phase are used between runs. Timing
 * covers only the CPU TOPs, including intermediate bitmaps. It excludes input decoding, timeline
 * compositing, preview presentation and video encoding.
 */
public final class ImpactSpeed {
    private static Bitmap image(int width, int height, boolean alpha) {
        int[] pixels = new int[width * height];
        Random random = new Random(214);
        for (int i = 0; i < pixels.length; i++)
            pixels[i] = random.nextInt() | (alpha ? 0 : 0xff000000);
        return TopRaster.bitmap(pixels, width, height);
    }

    private static GraphDocument.Step step(CutStyle style, float power) {
        GraphDocument g = new GraphDocument();
        GraphDocument.Node n = g.add(GraphDocument.Type.TOP_IMPACT, 0, 0);
        n.setValue(0, style.ordinal());
        n.setValue(1, power);
        n.setValue(2, .793f);
        n.setValue(3, .17f);
        n.setValue(6, style.angle);
        n.setValue(7, 1.1f);
        for (int i = 0; i < 3; i++) n.setValue(9 + i, ((style.tint >>> (16 - 8 * i)) & 255) / 255f);
        return new GraphDocument.Step(n);
    }

    private static Bitmap render(Bitmap source, GraphDocument.Step[] effects) {
        Bitmap image = source;
        for (GraphDocument.Step step : effects) {
            Bitmap next = TopEdit.apply(image, step, 0);
            if (image != source && next != image) image.recycle();
            image = next;
        }
        return image;
    }

    private static void measure(
            String name, Bitmap source, int count, GraphDocument.Step... effects) {
        Bitmap expected = render(source, effects);
        long[] elapsed = new long[count];
        for (int i = -5; i < count; i++) {
            long begin = System.nanoTime();
            Bitmap output = render(source, effects);
            long delta = System.nanoTime() - begin;
            if (!expected.sameAs(output)) throw new AssertionError(name + " unstable");
            if (i >= 0) elapsed[i] = delta;
            output.recycle();
        }
        Arrays.sort(elapsed);
        System.out.printf(
                Locale.ROOT,
                "%s\t%.3f\t%08x%n",
                name,
                elapsed[count / 2] / 1e6,
                MotionCheck.hash(expected));
        expected.recycle();
    }

    private static void concurrent() throws Exception {
        // Concurrent renders exercise odd dimensions, partial stripes and shared workers.
        var pool = Executors.newFixedThreadPool(3);
        try {
            Bitmap[] sources = {image(317, 683, true), image(913, 289, false)};
            for (CutStyle style : CutStyle.ALL) {
                GraphDocument.Step[] steps = {step(style, style.strength)};
                Bitmap source = sources[style.ordinal() % 2];
                Bitmap expected = render(source, steps);
                Future<Bitmap> a = pool.submit(() -> render(source, steps));
                Future<Bitmap> b = pool.submit(() -> render(source, steps));
                Future<Bitmap> c = pool.submit(() -> render(source, steps));
                for (Future<Bitmap> job : java.util.List.of(a, b, c)) {
                    Bitmap output = job.get();
                    if (!expected.sameAs(output)) throw new AssertionError(style.name());
                    output.recycle();
                }
                expected.recycle();
            }
            for (Bitmap source : sources) source.recycle();
            System.out.println("PASS Impact concurrency · " + CutStyle.ALL.length + " styles");
        } finally {
            pool.shutdownNow();
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && "--concurrent".equals(args[0])) {
            concurrent();
            return;
        }
        int width = args.length == 0 ? 720 : Integer.parseInt(args[0]);
        int height = args.length == 0 ? 1280 : Integer.parseInt(args[1]);
        int count = args.length == 0 ? 11 : Integer.parseInt(args[2]);
        Bitmap source = image(width, height, false);
        System.out.printf(
                "%dx%d · %d runs · %d processors%n",
                width, height, count, Runtime.getRuntime().availableProcessors());
        System.out.println("Style\tMedian_ms\tARGB_hash");
        for (CutStyle style :
                new CutStyle[] {
                    CutStyle.JOLT,
                    CutStyle.BASS,
                    CutStyle.RGB,
                    CutStyle.LASER,
                    CutStyle.DRAG,
                    CutStyle.RAYS,
                    CutStyle.ZOOM
                }) measure(style.name(), source, count, step(style, style.strength));
        for (CutCombo combo : new CutCombo[] {CutCombo.JUGG, CutCombo.DRAG_EDIT, CutCombo.JERK}) {
            GraphDocument.Step[] steps =
                    Arrays.stream(combo.parts)
                            .map(part -> step(part.style(), part.strength()))
                            .toArray(GraphDocument.Step[]::new);
            measure(combo.name(), source, count, steps);
        }
        source.recycle();
    }
}
