package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.obj;
import static com.nodeframe.mobile.Timeline.put;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import java.io.*;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.zip.ZipInputStream;

/**
 * Test APK only. No output folder, user media, real jobs or project store are touched. Run with the
 * "delivery" argument on a physical Android test device.
 */
final class DeliveryDeviceCheck {
    private DeliveryDeviceCheck() {}

    static void run(Context ctx, Consumer<String> report) throws Exception {
        packs(ctx);
        report.accept(
                "PASS package imports, private content provider, GLB and H.264 with clip graph");
        transparency(ctx);
        report.accept("PASS PNG archive decoded by Android, transparent gap and straight alpha");
        segmented(ctx);
        report.accept(
                "PASS resumed AVC + stereo AAC, final one-frame part, exact sample clocks and"
                    + " decoded colors");
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static void packs(Context ctx) throws Exception {
        for (String name : new String[] {"gyro-knot", "north-ridge"}) {
            PortableProject.Saved local = null;
            try (InputStream in = ctx.getAssets().open(name + ".touchsensor.zip")) {
                local = PortableProject.read(in, ctx.getFilesDir(), (i, count, b) -> {});
                if (name.equals("gyro-knot")) {
                    check(!local.timeline(), "wrong project type");
                    String path = TextProject.read(local.project()).document.find("model").uri;
                    check(
                            PortableProject.AUTHORITY.equals(Uri.parse(path).getAuthority()),
                            "GLB URI");
                    check(GlbModel.load(ctx, path, true).names().length == 4, "model groups");
                } else {
                    check(local.timeline(), "wrong project type");
                    Timeline scene = new Timeline(local.project());
                    Uri movie = Uri.parse(scene.clips.optJSONObject(0).optString("uri"));
                    check(PortableProject.AUTHORITY.equals(movie.getAuthority()), "video URI");
                    MediaExtractor ex = new MediaExtractor();
                    try {
                        ex.setDataSource(ctx, movie, null);
                        MediaFormat fmt = ex.getTrackFormat(0);
                        check(
                                "video/avc".equals(fmt.getString(MediaFormat.KEY_MIME)),
                                "archive movie type");
                        ex.selectTrack(0);
                        int n = 0;
                        while (ex.getSampleTime() >= 0) {
                            n++;
                            if (!ex.advance()) break;
                        }
                        check(n == 180, "archive movie frame count " + n);
                    } finally {
                        ex.release();
                    }
                    try (TimelineRenderer render =
                            new TimelineRenderer(ctx, new TimelineAudio(ctx), true, () -> false)) {
                        Bitmap a = render.render(scene, 3, 320, 180);
                        try {
                            Bitmap b = render.render(scene, 111, 320, 180);
                            try {
                                check(!a.sameAs(b), "frozen Timeline after archive import");
                            } finally {
                                b.recycle();
                            }
                        } finally {
                            a.recycle();
                        }
                    }
                }
            } finally {
                if (local != null) local.rollback();
            }
        }
    }

    private static void transparency(Context ctx) throws Exception {
        Timeline t = new Timeline("Sequence", 80, 64, 30);
        put(t.add("solid", "Pink", "", 0, 1, 2), "color", 0x80ff0080);
        DeliveryPlan p =
                new DeliveryPlan(
                        DeliveryPlan.Mode.PNG,
                        "Sequence",
                        t.settings(),
                        ExportSettings.DEFAULT,
                        null,
                        t.data.toString(),
                        null,
                        0);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (DeliveryFrames scene =
                new DeliveryFrames(ctx, p, 0, new TimelineAudio(ctx), () -> false)) {
            PngSequence.write(data, p, scene::owned, new ExportProgress(p.frames), () -> false);
        }
        check(p.frames == 3, "sequence duration");
        byte[] buf = new byte[4096];
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(data.toByteArray()))) {
            for (int i = 0; i < 3; i++) {
                check(
                        z.getNextEntry()
                                .getName()
                                .equals(String.format(Locale.ROOT, "frames/%06d.png", i + 1)),
                        "frame " + i);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                for (int n; (n = z.read(buf)) != -1; ) out.write(buf, 0, n);
                Bitmap decoded = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size());
                check(decoded != null, "PNG decoder");
                try {
                    int c = decoded.getPixel(35, 22);
                    if (i == 0) check(c == 0, "gap");
                    else
                        check(
                                (c >>> 24) == 128
                                        && (c >> 16 & 255) == 255
                                        && (c >> 8 & 255) == 0
                                        && Math.abs((c & 255) - 128) <= 1,
                                "alpha " + Integer.toHexString(c));
                } finally {
                    decoded.recycle();
                }
            }
            check("sequence.json".equals(z.getNextEntry().getName()), "sequence metadata");
            z.closeEntry();
            check(z.getNextEntry() == null, "unexpected entry");
        }
    }

    private static void segmented(Context ctx) throws Exception {
        final int fps = 24, count = fps * 4 + 1;
        String id = UUID.randomUUID().toString(), uri = "content://device-check/" + id;
        Timeline t = new Timeline("Clock", 320, 192, fps);
        put(t.add("solid", "Red", "", 0, 0, count - 1), "color", 0xffe52323);
        put(t.add("solid", "Blue", "", 0, count - 1, 1), "color", 0xff2323e5);
        var input = t.add("audio", "Silent PCM", uri, -1, 0, count);
        ExportSettings settings =
                new ExportSettings(320, 192, fps, ExportSettings.Codec.H264, 1000000, true, 5000);
        DeliveryPlan plan =
                new DeliveryPlan(
                        DeliveryPlan.Mode.RECOVERABLE,
                        "Clock",
                        t.settings(),
                        settings,
                        null,
                        t.data.toString(),
                        null,
                        0);
        File root = new File(ctx.getCacheDir(), "device-" + id);
        TimelineAudio sound = new TimelineAudio(ctx);
        File silent = sound.cacheFile(uri);
        RenderJournal job = null;
        try {
            try (RandomAccessFile out = new RandomAccessFile(silent, "rw")) {
                out.setLength(DeliveryAudio.samples(plan) * TimelineAudio.STRIDE);
            }
            sound.load(input, () -> false);
            job = RenderJournal.begin(root, plan, null);
            job = RenderJournal.open(job.dir);
            check(job.checkingInputs(), "missing early checkpoint");
            job.checkInputs(obj());
            File track = DeliveryAudio.soundtrack(sound, plan, job, () -> false);
            check(track != null && track.length() > 0, "missing stereo audio");
            long audioCrc = RenderJournal.checksum(track, () -> false);
            var progress = new ExportProgress(count);
            try (DeliveryFrames frames = new DeliveryFrames(ctx, plan, 0, sound, () -> false);
                    DeliveryVideo encoder = new DeliveryVideo(plan, job, progress, () -> false)) {
                encoder.encode(frames, 0);
            }
            check(job.ready() == count - 1, "first part");
            try (FileOutputStream failed = new FileOutputStream(job.staging())) {
                failed.write(new byte[16]);
            }
            job = RenderJournal.open(job.dir);
            job.checkInputs(obj());
            plan = DeliveryPlan.read(job.snapshot());
            int start = job.recover(plan, () -> false);
            check(start == count - 1 && !job.staging().exists(), "resume point");
            File reused = DeliveryAudio.soundtrack(sound, plan, job, () -> false);
            check(
                    reused != null && RenderJournal.checksum(reused, () -> false) == audioCrc,
                    "audio continuity");
            try (DeliveryFrames frames = new DeliveryFrames(ctx, plan, 0, sound, () -> false);
                    DeliveryVideo encoder = new DeliveryVideo(plan, job, progress, () -> false)) {
                encoder.encode(frames, start);
            }
            check(job.ready() == count && progress.snapshot().frame == count, "last part");
            DeliveryMux.assemble(job, plan, reused, () -> false);
            DeliveryMux.verify(job.movie(), plan, 0, true, () -> false);
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(job.movie().getAbsolutePath());
                for (int pos : new int[] {0, count - 1}) {
                    Bitmap image =
                            r.getFrameAtTime(
                                    plan.pts(pos), MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    check(image != null, "decode " + pos);
                    try {
                        int px = image.getPixel(image.getWidth() / 2, image.getHeight() / 2);
                        int delta = (px >> 16 & 255) - (px & 255);
                        check(
                                pos == 0 ? delta > 90 : delta < -90,
                                "boundary " + pos + " " + Integer.toHexString(px));
                    } finally {
                        image.recycle();
                    }
                }
            } finally {
                r.release();
            }
        } finally {
            if (job != null) RenderJournal.remove(job.dir);
            root.delete();
            silent.delete();
        }
    }
}
