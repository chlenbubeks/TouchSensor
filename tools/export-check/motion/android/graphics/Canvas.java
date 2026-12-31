package android.graphics;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.util.ArrayDeque;

/** Headless host stand-in for the Canvas calls used by motion graphics. */
public class Canvas {
    private final BufferedImage target;

    private static BufferedImage image(Bitmap bitmap) {
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        int[] pixels = bitmap.hostPixels();
        DataBufferInt data = new DataBufferInt(pixels, pixels.length);
        WritableRaster raster =
                Raster.createPackedRaster(
                        data, w, h, w, new int[] {0xff0000, 0xff00, 0xff, 0xff000000}, null);
        return new BufferedImage(ColorModel.getRGBdefault(), raster, false, null);
    }

    private final ArrayDeque<Graphics2D> parents = new ArrayDeque<>();
    private Graphics2D g;

    public Canvas(Bitmap bitmap) {
        target = image(bitmap);
        g = target.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(
                RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    public int save() {
        parents.push(g);
        g = (Graphics2D) g.create();
        return parents.size();
    }

    public void restoreToCount(int count) {
        if (count<1 || count>parents.size()) throw new IllegalArgumentException("save count");
        while (parents.size()>=count) restore();
    }

    public void restore() {
        g.dispose();
        g = parents.pop();
    }

    public void translate(float x, float y) {
        g.translate(x, y);
    }

    public void rotate(float angle) {
        g.rotate(Math.toRadians(angle));
    }

    public void rotate(float angle, float x, float y) {
        g.rotate(Math.toRadians(angle), x, y);
    }

    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        drawRoundRect(r.left, r.top, r.right, r.bottom, rx, ry, p);
    }

    public void drawOval(RectF r, Paint p) {
        draw(new Ellipse2D.Float(r.left, r.top, r.right-r.left, r.bottom-r.top), p);
    }

    public void drawArc(RectF r, float a, float sweep, boolean center, Paint p) {
        drawArc(r.left, r.top, r.right, r.bottom, a, sweep, center, p);
    }

    public void scale(float x, float y) {
        g.scale(x, y);
    }

    public void drawBitmap(Bitmap b, Rect source, RectF bounds, Paint p) {
        float w = source == null ? b.getWidth() : source.right - source.left;
        float h = source == null ? b.getHeight() : source.bottom - source.top;
        if (w <= 0 || h <= 0) return;
        save();
        clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom);
        translate(bounds.left, bounds.top);
        scale((bounds.right-bounds.left)/w,(bounds.bottom-bounds.top)/h);
        drawBitmap(b, source == null ? 0 : -source.left, source == null ? 0 : -source.top, p);
        restore();
    }

    public void drawBitmap(Bitmap b, float x, float y, Paint p) {
        Composite old = g.getComposite();
        if (p != null)
            g.setComposite(
                    AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (p.color >>> 24) / 255f));
        g.drawImage(image(b), AffineTransform.getTranslateInstance(x, y), null);
        g.setComposite(old);
    }

    public void drawColor(int color) {
        g.setColor(new java.awt.Color(color,true));
        g.fillRect(0,0,target.getWidth(),target.getHeight());
    }
    public void drawBitmap(Bitmap bitmap, Matrix matrix, Paint paint) {
        g.drawImage(image(bitmap),matrix.matrix,null);
    }

    public void drawColor(int color, PorterDuff.Mode mode) {
        if (mode != PorterDuff.Mode.DST_OVER) throw new AssertionError(mode);
        g.setComposite(AlphaComposite.DstOver);
        g.setColor(new java.awt.Color(color, true));
        g.fillRect(0, 0, target.getWidth(), target.getHeight());
        g.setComposite(AlphaComposite.SrcOver);
    }

    public boolean clipRect(int l,int t,int r,int b) {return clipRect((float)l,t,r,b);}
    public void drawRect(float l,float t,float r,float b,Paint p) {
        draw(new Rectangle2D.Float(l,t,r-l,b-t),p);
    }

    public boolean clipRect(float l, float t, float r, float b) {
        g.clip(new Rectangle2D.Float(l, t, Math.max(0, r - l), Math.max(0, b - t)));
        return true;
    }

    private void draw(Shape s, Paint p) {
        g.setColor(new java.awt.Color(p.color, true));
        if (p.style == Paint.Style.STROKE) {
            g.setStroke(new BasicStroke(p.width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
        } else g.fill(s);
    }

    public void drawText(String text, float x, float y, Paint p) {
        if (p.align != Paint.Align.LEFT)
            x -= p.measureText(text) * (p.align == Paint.Align.RIGHT ? 1 : .5f);
        draw(p.font.createGlyphVector(Paint.context, text).getOutline(x, y), p);
    }

    public void drawLine(float x, float y, float a, float b, Paint p) {
        draw(new Line2D.Float(x, y, a, b), p);
    }

    public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) {
        draw(new RoundRectangle2D.Float(l, t, r - l, b - t, 2 * rx, 2 * ry), p);
    }

    public void drawCircle(float x, float y, float r, Paint p) {
        draw(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), p);
    }

    public void drawArc(
            float l, float t, float r, float b, float a, float sweep, boolean center, Paint p) {
        draw(new Arc2D.Float(l, t, r - l, b - t, -a, -sweep, center ? Arc2D.PIE : Arc2D.OPEN), p);
    }

    public void drawPath(Path path, Paint paint) {
        draw(path.p, paint);
    }
}
