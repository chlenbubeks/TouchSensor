package com.nodeframe.mobile;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** A compact signal graph for the title in Credits. */
final class SignalBanner extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float w = bounds.width(), h = bounds.height();
        if (h <= 0 || w <= 0) return;
        int save = canvas.save();
        canvas.translate(bounds.left, bounds.top);
        path.rewind();
        path.addRoundRect(0, 0, w, h, h * .18f, h * .18f, Path.Direction.CW);
        canvas.clipPath(path);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff112d2c);
        canvas.drawPath(path, paint);
        paint.setColor(0xff355452);
        for (float x = w * .54f; x < w; x += h * .115f) {
            for (float y = h * .065f; y < h; y += h * .115f) canvas.drawCircle(x, y, h * .009f, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(h * .014f);
        for (int i = 0; i < 8; i++) {
            float shift = i * h * .043f;
            paint.setColor(i == 0 ? 0xffa0f4d6 : 0x80449885);
            path.rewind();
            path.moveTo(w * .55f, h * .64f + shift);
            path.cubicTo(w * .68f, h * .64f + shift, w * .62f, h * .18f + shift, w * .73f, h * .18f + shift);
            path.cubicTo(w * .84f, h * .18f + shift, w * .80f, h * .62f - shift, w * .92f, h * .62f - shift);
            path.lineTo(w, h * .62f - shift);
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffa0f4d6);
        canvas.drawCircle(w * .55f, h * .64f, h * .038f, paint);
        canvas.drawCircle(w * .73f, h * .18f, h * .045f, paint);
        paint.setColor(0xffffbf82);
        canvas.drawCircle(w * .92f, h * .62f, h * .045f, paint);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
