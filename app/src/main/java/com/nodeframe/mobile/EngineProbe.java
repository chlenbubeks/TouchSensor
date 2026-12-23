package com.nodeframe.mobile;

import android.graphics.Bitmap;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.nodeframe.mobile.AppLanguage.tr;

/** A local, opt-in comparison of the same render work. Never opens a project
 * or a media file. Timings include bitmap transfers on both sides. */
final class EngineProbe {
    static final AtomicBoolean running = new AtomicBoolean();
    private static final int WIDTH = 960, HEIGHT = 540;
    private static final int SAMPLES = 5;
    private EngineProbe() {}

    static String counters() {
        return (EngineOptions.gpu.isEmpty() ? tr("Vulkan has not run yet", "Vulkan ещё не запускался") : EngineOptions.gpu)
                + "\n" + tr("Vulkan passes · ", "Проходы Vulkan · ") + EngineOptions.gpuPasses.get()
                + "\n" + tr("Surface frames · ", "Кадры через Surface · ") + EngineOptions.directFrames.get()
                + "\n" + tr("C++ blur passes · ", "Проходы размытия C++ · ") + EngineOptions.nativePasses.get()
                + "\n" + tr("C++ color frames · ", "Цветокоррекция C++ · ") + EngineOptions.gradeFrames.get()
                + "\n" + tr("FFmpeg frames · ", "Кадры FFmpeg · ") + EngineOptions.softwareFrames.get()
                + "\n" + tr("Cache hits · ", "Попадания в кэш · ") + EngineOptions.cacheHits.get()
                + "\n" + tr("Cache · ", "Кэш · ") + (EngineOptions.Frames.bytes() >> 20)
                + " / " + (EngineOptions.Frames.budget() >> 20) + tr(" MB", " МБ");
    }

    static final class Result {
        final double cpuMs, gpuMs;
        final int delta;
        final boolean exact;
        Result(long[] cpu, long[] gpu, int delta, boolean exact) {
            Arrays.sort(cpu);
            Arrays.sort(gpu);
            cpuMs = cpu[cpu.length / 2] / 1e6;
            gpuMs = gpu[gpu.length / 2] / 1e6;
            this.delta = delta;
            this.exact = exact;
        }
        String summary() {
            String unit = tr(" ms", " мс");
            String outcome;
            if (delta == 0) outcome = tr("Pixels match", "Пиксели совпали");
            else if (exact) outcome = tr("Mismatch. Auto switched to CPU for this session.",
                    "Обнаружено расхождение. В авторежиме до перезапуска используется CPU.");
            else outcome = tr("Largest channel difference · ", "Максимальная разница по каналу · ") + delta + "/255";
            return String.format(AppLanguage.locale(),
                    "960 × 540 · %s\nCPU %.2f%s  ·  Vulkan %.2f%s\n%s",
                    exact ? tr("Auto", "Авто") : "FP16", cpuMs, unit, gpuMs, unit, outcome);
        }
    }

    static Result compare(boolean exact) {
        GraphDocument graph = new GraphDocument();
        GraphDocument.Node level = graph.add(GraphDocument.Type.LEVEL,0,0);
        level.setValue(0,.04f);
        level.setValue(1,1.17f);
        GraphDocument.Node inv = graph.add(GraphDocument.Type.INVERT,0,0);
        inv.setValue(0,.78f);
        inv.setValue(1,0);
        GraphDocument.Node blur = graph.add(GraphDocument.Type.BLUR,0,0);
        blur.setValue(0,15);
        blur.setValue(1,7);
        blur.setValue(3,2);
        List<GraphDocument.Step> steps = Arrays.asList(
                new GraphDocument.Step(level),new GraphDocument.Step(inv),new GraphDocument.Step(blur));
        GpuChain chain = new GpuChain(exact);
        for (GraphDocument.Step step : steps)
            if (!chain.append(step,WIDTH,HEIGHT)) return null;
        long[] cpu = new long[SAMPLES], gpu = new long[SAMPLES];
        Bitmap source = pattern();
        int delta = 0;
        try {
            // Exclude shader compilation and class loading. Alternate which renderer goes first.
            for (int i = -1; i < SAMPLES; i++) {
                if (Thread.currentThread().isInterrupted()) return null;
                Bitmap reference = null, actual = null;
                try {
                    for (int pass = 0; pass < 2; pass++) {
                        boolean software = (i & 1) == pass;
                        long start = System.nanoTime();
                        if (software) reference = TopEffects.renderGroup(source, steps);
                        else actual = chain.run(source, false);
                        long elapsed = System.nanoTime() - start;
                        if (i >= 0) (software ? cpu : gpu)[i] = elapsed;
                    }
                    if (actual == null || reference == null) return null;
                    delta = Math.max(delta, difference(reference, actual));
                } finally {
                    if (actual != null && actual != source) actual.recycle();
                    if (reference != null && reference != source) reference.recycle();
                }
            }
        } finally {
            source.recycle();
        }
        if (exact && delta != 0) GpuChain.disable(true);
        return new Result(cpu, gpu, delta, exact);
    }
    private static Bitmap pattern() {
        Bitmap source = Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888);
        int[] line = new int[WIDTH];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++)
                line[x] = 0xff000000 | (x & 255) << 16 | (y & 255) << 8 | ((13*x + 27*y) & 255);
            source.setPixels(line,0,WIDTH,0,y,WIDTH,1);
        }
        source.setHasAlpha(false);
        return source;
    }
    private static int difference(Bitmap a, Bitmap b) {
        int[] x = new int[WIDTH * 16], y = new int[x.length];
        int max = 0;
        for (int row = 0; row < HEIGHT; row += 16) {
            int rows = Math.min(HEIGHT - row, 16);
            a.getPixels(x,0,WIDTH,0,row,WIDTH,rows);
            b.getPixels(y,0,WIDTH,0,row,WIDTH,rows);
            for (int i = 0; i < rows * WIDTH; i++) {
                if (x[i] == y[i]) continue;
                for (int bit = 0; bit <= 24; bit += 8) {
                    int d = Math.abs((x[i] >> bit & 255) - (y[i] >> bit & 255));
                    if (d > max) max = d;
                }
            }
        }
        return max;
    }
}
