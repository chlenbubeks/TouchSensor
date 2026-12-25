package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import java.io.*;
import java.nio.file.*;

public final class SpliceCheck {
    public static void main(String[] argv) throws Exception {
        File root = new File(argv[0]);
        boolean hevc = argv[1].equals("hevc");
        int fps = Integer.parseInt(argv[2]), n = 8 * fps + 1;
        Timeline t = new Timeline("Resume", 160, 96, fps);
        t.add("video", "asset", "content://a", 0, 0, n);
        ExportSettings s =
                new ExportSettings(
                        160,
                        96,
                        fps,
                        hevc ? ExportSettings.Codec.H265 : ExportSettings.Codec.H264,
                        500000,
                        true,
                        1);
        DeliveryPlan p =
                new DeliveryPlan(
                        DeliveryPlan.Mode.RECOVERABLE,
                        "Test",
                        t.settings(),
                        s,
                        null,
                        t.data.toString(),
                        null,
                        0);
        RenderJournal job = RenderJournal.begin(root, p, obj());
        int source = 0;
        try {
            for (int start = 0; start < n; start = p.end(start)) {
                Files.copy(
                        new File(root, "segment" + source + ".pack").toPath(),
                        job.staging().toPath());
                DeliveryMux.validate(job.staging(), s, p.end(start) - start, () -> false);
                job.commit(p, start, () -> false);
                source++;
                if (source == 1) {
                    Files.write(job.staging().toPath(), new byte[733]);
                    job = RenderJournal.open(job.dir);
                    p = DeliveryPlan.read(job.snapshot());
                    if (job.recover(p, () -> false) != 4 * fps)
                        throw new AssertionError("bad resume");
                }
            }
            File audio = new File(root, "audio.pack");
            final int[] checked = {0};
            try {
                DeliveryMux.assemble(job, p, audio, () -> ++checked[0] > n / 2);
                throw new AssertionError("no cancellation");
            } catch (InterruptedIOException expected) {
            }
            if (job.movie().exists()) throw new AssertionError("unpublished output remains");
            DeliveryMux.assemble(job, p, audio, () -> false);
            Files.move(
                    job.movie().toPath(),
                    new File(root, "mix.mp4").toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            RenderJournal.remove(job.dir);
        }
    }
}
