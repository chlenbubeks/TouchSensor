package android.graphics;
import java.util.Arrays;
public class Bitmap {
    public enum Config { ARGB_8888, HARDWARE }
    private final int width, height;
    private final int[] pixels;
    private Bitmap(int width, int height) {
        this.width = width;
        this.height = height;
        this.pixels = new int[width * height];
    }
    public static Bitmap createBitmap(int width, int height, Config config) {
        return new Bitmap(width, height);
    }
    public static Bitmap createBitmap(int[] colors, int width, int height, Config config) {
        Bitmap bitmap = new Bitmap(width, height);
        System.arraycopy(colors, 0, bitmap.pixels, 0, bitmap.pixels.length);
        return bitmap;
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
    public boolean hasAlpha() {
        for (int color : pixels) if ((color >>> 24) != 255) return true;
        return false;
    }
    public ColorSpace getColorSpace() { return null; }
    public void setPixel(int x, int y, int rgba) { pixels[y * width + x] = rgba; }
    public void eraseColor(int color) { Arrays.fill(pixels, color); }
    public void recycle() {}
    public boolean isRecycled() { return false; }
    public Config getConfig() { return Config.ARGB_8888; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public int getAllocationByteCount() { return pixels.length * Integer.BYTES; }
    public int getPixel(int x, int y) { return pixels[y * width + x]; }
    public void getPixels(int[] output, int offset, int stride, int x, int y, int width, int height) {
        for (int row = 0; row < height; row++) {
            System.arraycopy(pixels, (y + row) * this.width + x, output, offset + row * stride, width);
        }
    }
}
