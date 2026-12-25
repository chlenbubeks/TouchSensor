package android.graphics;

import java.awt.Font;
import java.awt.font.FontRenderContext;

public final class Paint {
    public enum Style {
        FILL,
        STROKE
    }

    public enum Align {
        LEFT,
        CENTER,
        RIGHT
    }

    public enum Join {
        ROUND
    }

    public enum Cap {
        ROUND
    }

    static final FontRenderContext context = new FontRenderContext(null, true, true);
    int color = 0xff000000;
    float width = 1, size = 16;
    Typeface face = Typeface.create("sans-serif", 0);
    Font font = face.font;
    Style style = Style.FILL;
    Align align = Align.LEFT;

    public Paint() {}

    public Paint(int flags) {}

    public void setAlpha(int a) {
        color = (color & 0xffffff) | (a << 24);
    }

    public int getColor() {
        return color;
    }

    public void setColor(int c) {
        color = c;
    }

    public void setStyle(Style s) {
        style = s;
    }

    public void setStrokeJoin(Join j) {}

    public void setStrokeCap(Cap c) {}

    public void setStrokeWidth(float w) {
        width = w;
    }

    public void setTextAlign(Align a) {
        align = a;
    }

    public Typeface setTypeface(Typeface t) {
        face = t;
        font = face.font.deriveFont(size);
        return t;
    }

    public void setTextSize(float z) {
        size = z;
        font = face.font.deriveFont(z);
    }

    public float measureText(String t) {
        return (float) font.getStringBounds(t, context).getWidth();
    }

    public float ascent() {
        return -font.getLineMetrics("Tg", context).getAscent();
    }

    public float descent() {
        return font.getLineMetrics("Tg", context).getDescent();
    }
}
