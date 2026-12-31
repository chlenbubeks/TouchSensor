package android.graphics;
import java.util.Arrays;
public class Bitmap {
    public static long allocBytes, allocCount, reads, writes, readsPixels;
    void copyOpaque(Bitmap src) { System.arraycopy(src.pixels, 0, pixels, 0, pixels.length); }
    public static void reset() { allocBytes = allocCount = reads = writes = readsPixels = 0; }
    public void setPixels(int[] buf,int off,int stride, int x,int y,int w,int h) {
        writes++;
        for (int row=0; row<h; row++) System.arraycopy(buf,off+row*stride,pixels,(y+row)*width+x,w);
    }
    public boolean sameAs(Bitmap other) { return width == other.width && height == other.height && Arrays.equals(pixels, other.pixels); }

    public enum Config { ARGB_8888, HARDWARE }
    private final int width, height;
    private final int[] pixels;
    int[] hostPixels() { return pixels; }
    private Bitmap(int width, int height) {
        this.width = width;
        this.height = height;
        this.pixels = new int[width * height];
        allocBytes += (long) width * height * 4;
        allocCount++;
    }
    public static Bitmap createBitmap(int width, int height, Config config) {
        return new Bitmap(width, height);
    }
    public static Bitmap createBitmap(int[] colors, int width, int height, Config config) {
        Bitmap bitmap = new Bitmap(width, height);
        System.arraycopy(colors, 0, bitmap.pixels, 0, bitmap.pixels.length);
        return bitmap;
    }
    public static Bitmap createBitmap(Bitmap src,int x,int y,int w,int h) {
        Bitmap result=new Bitmap(w,h);
        src.getPixels(result.pixels,0,w,x,y,w,h);
        return result;
    }
    public static Bitmap createScaledBitmap(Bitmap original, int width, int height, boolean filter) {
        if (original.width == width && original.height == height) return original;
        Bitmap bitmap = new Bitmap(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                bitmap.pixels[y * width + x] = original.getPixel(x * original.width / width, y * original.height / height);
            }
        }
        return bitmap;
    }
    public Bitmap copy(Config config, boolean mutable) { return createBitmap(pixels, width, height, config); }
    public boolean isMutable(){return true;}
    public boolean isPremultiplied() { return true; }
    private boolean alpha = true;
    public void setHasAlpha(boolean alpha) { this.alpha = alpha; }
    public boolean hasAlpha() { return alpha; }
    public ColorSpace getColorSpace() { return ColorSpace.SRGB; }
    public void setPixel(int x, int y, int rgba) { pixels[y * width + x] = rgba; }
    public void eraseColor(int color) { Arrays.fill(pixels, color); }
    public void recycle() {}
    public boolean isRecycled() { return false; }
    public Config getConfig() { return Config.ARGB_8888; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public int getByteCount() { return pixels.length * Integer.BYTES; }
    public void copyPixelsToBuffer(java.nio.Buffer to) {
        ((java.nio.ByteBuffer) to).asIntBuffer().put(pixels);
        to.position(to.position() + getByteCount());
    }
    public void copyPixelsFromBuffer(java.nio.Buffer from) {
        ((java.nio.ByteBuffer) from).asIntBuffer().get(pixels);
        from.position(from.position() + getByteCount());
    }
    public enum CompressFormat { JPEG, PNG }
    public static boolean encodePreviewJpeg;
    public boolean compress(CompressFormat format, int quality, java.io.OutputStream output) {
        if (!encodePreviewJpeg || format != CompressFormat.JPEG) return false;
        var frame = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        frame.setRGB(0, 0, width, height, pixels, 0, width);
        try { return javax.imageio.ImageIO.write(frame, "jpeg", output); }
        catch (java.io.IOException ex) { return false; }
    }
    public int getAllocationByteCount() { return pixels.length * Integer.BYTES; }
    public int getPixel(int x, int y) { return pixels[y * width + x]; }
    public void getPixels(int[] output, int offset, int stride, int x, int y, int width, int height) {
        reads++; readsPixels += width*height;
        for (int row = 0; row < height; row++) {
            System.arraycopy(pixels, (y + row) * this.width + x, output, offset + row * stride, width);
        }
    }
}
