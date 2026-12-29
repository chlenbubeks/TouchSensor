package android.graphics;

import java.io.*;

import javax.imageio.ImageIO;

public final class BitmapFactory {
    public static boolean simulateLowMemory;
    public static final class Options {
        public boolean inJustDecodeBounds, inScaled;
        public Bitmap.Config inPreferredConfig;
        public int outWidth, outHeight;
    }

    public static Bitmap decodeByteArray(byte[] bytes, int off, int len, Options o) {
        if (simulateLowMemory) throw new OutOfMemoryError("test decode");
        try {
            var b = ImageIO.read(new ByteArrayInputStream(bytes, off, len));
            if (b == null) return null;
            int w = o.outWidth = b.getWidth(), h = o.outHeight = b.getHeight();
            return o.inJustDecodeBounds
                    ? null
                    : Bitmap.createBitmap(
                            b.getRGB(0, 0, w, h, null, 0, w), w, h, Bitmap.Config.ARGB_8888);
        } catch (IOException ex) {
            return null;
        }
    }
}
