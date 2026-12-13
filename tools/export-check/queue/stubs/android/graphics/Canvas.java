package android.graphics;
public class Canvas {
    private final Bitmap target;
    public Canvas(Bitmap target) { this.target = target; }
    public void drawColor(int color) { target.eraseColor(color); }
    public void drawBitmap(Bitmap src, Matrix matrix, Paint paint) {
        float[] bounds = {0, 0, src.getWidth(), src.getHeight()};
        matrix.mapPoints(bounds);
        drawBitmap(src, null, new RectF(bounds[0], bounds[1], bounds[2], bounds[3]), paint);
    }
    public void drawBitmap(Bitmap src, Rect source, RectF bounds, Paint paint) {
        if (source != null) throw new AssertionError("Unsupported source region");
        int sw = src.getWidth(), sh = src.getHeight();
        for (int y = 0; y < target.getHeight(); y++) {
            float sy = (y + .5f - bounds.top) / (bounds.bottom - bounds.top) * sh;
            if (sy < 0 || sy >= sh) continue;
            for (int x = 0; x < target.getWidth(); x++) {
                float sx = (x + .5f - bounds.left) / (bounds.right - bounds.left) * sw;
                if (sx < 0 || sx >= sw) continue;
                int color = src.getPixel((int) sx, (int) sy);
                if ((color >>> 24) != 0) target.setPixel(x, y, color);
            }
        }
    }
}
