package android.graphics;
public class Canvas {
    public int save(){return 1;} public void restoreToCount(int count){} public boolean clipRect(int l,int t,int r,int b){if(l!=0||t!=0||r!=target.getWidth()||b!=target.getHeight())throw new AssertionError();return true;}
    private final Bitmap target;
    public Canvas(Bitmap target) { this.target = target; }
    public void drawColor(int color) { target.eraseColor(color); }
    public void drawColor(int color, PorterDuff.Mode mode) { if (mode!=PorterDuff.Mode.DST_OVER) throw new AssertionError(); }
    public void drawBitmap(Bitmap src,float x,float y,Paint paint){if(x!=0||y!=0)throw new AssertionError();target.copyOpaque(src);}
    public void drawBitmap(Bitmap src, Matrix matrix, Paint paint) {
        float[] bounds = {0, 0, src.getWidth(), src.getHeight()};
        matrix.mapPoints(bounds);
        drawBitmap(src, null, new RectF(bounds[0], bounds[1], bounds[2], bounds[3]), paint);
    }
    public void drawBitmap(Bitmap src, Rect source, RectF bounds, Paint paint) {
        if (bounds.top==0 && bounds.left==0 && src.getWidth()==target.getWidth() && src.getHeight()==target.getHeight()
             && bounds.bottom==src.getHeight() && bounds.right==src.getWidth() && source==null) {
            target.copyOpaque(src);
            return;
        }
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
