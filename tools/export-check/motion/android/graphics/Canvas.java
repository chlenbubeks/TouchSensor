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

    public void scale(float x, float y) {
        g.scale(x, y);
    }

    public void drawBitmap(Bitmap b, float x, float y, Paint p) {
        Composite old = g.getComposite();
        if (p != null)
            g.setComposite(
                    AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (p.color >>> 24) / 255f));
        g.drawImage(image(b), AffineTransform.getTranslateInstance(x, y), null);
        g.setComposite(old);
    }

    public void drawColor(int color, PorterDuff.Mode mode) {
        if (mode != PorterDuff.Mode.DST_OVER) throw new AssertionError(mode);
        g.setComposite(AlphaComposite.DstOver);
        g.setColor(new java.awt.Color(color, true));
        g.fillRect(0, 0, target.getWidth(), target.getHeight());
        g.setComposite(AlphaComposite.SrcOver);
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
