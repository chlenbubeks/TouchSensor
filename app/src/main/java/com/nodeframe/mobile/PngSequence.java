package com.nodeframe.mobile;

import android.graphics.Bitmap;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** RGBA8, straight alpha. Both PNG and ZIP are streamed to the destination. */
final class PngSequence {
    interface Source {
        Bitmap at(int index) throws IOException;
    }

    static void write(
            OutputStream out,
            DeliveryPlan plan,
            Source source,
            ExportProgress progress,
            BooleanSupplier stop)
            throws IOException {
        int count = plan.frames;
        int digits = Math.max(6, Integer.toString(count).length());
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(out, 128 * 1024))) {
            zip.setLevel(Deflater.NO_COMPRESSION);
            String pattern = "frames/%0" + digits + "d.png";
            for (int i = 0; i < count; i++) {
                RenderJournal.check(stop);
                Bitmap image = source.at(i);
                try {
                    if (image.getWidth() != plan.project.width
                            || image.getHeight() != plan.project.height)
                        throw new IOException("Changed frame size");
                    zip.putNextEntry(new ZipEntry(String.format(Locale.ROOT, pattern, i + 1)));
                    rgba(image, zip, stop);
                    zip.closeEntry();
                    progress.rendered(i + 1L, image);
                } finally {
                    image.recycle();
                }
            }
            RenderJournal.check(stop);
            progress.saving(count);
            PortableProject.jsonEntry(
                    zip,
                    "sequence.json",
                    Timeline.obj(
                            "format",
                            "TouchSensor.PNG",
                            "fps",
                            plan.project.frameRate,
                            "width",
                            plan.project.width,
                            "height",
                            plan.project.height,
                            "frameCount",
                            count,
                            "pattern",
                            pattern,
                            "first",
                            1,
                            "alpha",
                            "straight",
                            "color",
                            "sRGB"),
                    4096);
            zip.finish();
        }
    }

    // Android's getPixels returns unassociated sRGB. Deflate scanlines in blocks
    // so a 4K sequence never needs a second full image or a temporary PNG on disk.
    static void rgba(Bitmap b, OutputStream stream, BooleanSupplier stop) throws IOException {
        DataOutputStream out = new DataOutputStream(stream);
        out.writeLong(0x89504e470d0a1a0aL);
        int w = b.getWidth(), h = b.getHeight();
        byte[] header =
                java.nio.ByteBuffer.allocate(13)
                        .putInt(w)
                        .putInt(h)
                        .put((byte) 8)
                        .put((byte) 6)
                        .array();
        chunk(out, "IHDR", header, 0, 13);
        chunk(out, "sRGB", new byte[] {0}, 0, 1);
        int rows = Math.max(1, Math.min(h, 65536 / w));
        int[] pixels = new int[rows * w];
        byte[] scan = new byte[1 + 4 * w];
        scan[0] = 1; // Sub filter, four components per pixel.
        OutputStream idat =
                new OutputStream() {
                    @Override
                    public void write(int v) throws IOException {
                        write(new byte[] {(byte) v}, 0, 1);
                    }

                    @Override
                    public void write(byte[] bytes, int at, int length) throws IOException {
                        if (length > 0) chunk(out, "IDAT", bytes, at, length);
                    }
                };
        Deflater d = new Deflater(Deflater.BEST_SPEED);
        try (DeflaterOutputStream compressed = new DeflaterOutputStream(idat, d, 64 * 1024)) {
            for (int y = 0; y < h; y += rows) {
                RenderJournal.check(stop);
                int n = Math.min(rows, h - y);
                b.getPixels(pixels, 0, w, 0, y, w, n);
                for (int row = 0; row < n; row++) {
                    int prev = 0;
                    for (int i = row * w, j = 1, end = i + w; i < end; i++) {
                        int c = pixels[i];
                        scan[j++] = (byte) ((c >>> 16) - (prev >>> 16));
                        scan[j++] = (byte) ((c >>> 8) - (prev >>> 8));
                        scan[j++] = (byte) (c - prev);
                        scan[j++] = (byte) ((c >>> 24) - (prev >>> 24));
                        prev = c;
                    }
                    compressed.write(scan);
                }
            }
        } finally {
            d.end();
        }
        chunk(out, "IEND", header, 0, 0);
    }

    private static void chunk(DataOutputStream out, String key, byte[] data, int offset, int len)
            throws IOException {
        byte[] tag = key.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(tag);
        crc.update(data, offset, len);
        out.writeInt(len);
        out.write(tag);
        out.write(data, offset, len);
        out.writeInt((int) crc.getValue());
    }
}
