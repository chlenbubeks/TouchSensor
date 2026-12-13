package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.Locale;

/** Shared curve drawing for the editor and the numeric node's live thumbnail. */
final class CurvePlot {
    final RectF rect = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private double lower, upper;
    private int last;

    void fit(AnimationCurve curve, int end) {
        last = Math.max(0, end);
        double span = (double) curve.high - curve.low;
        double pad = span == 0 ? Math.max(.5, Math.abs(curve.low) * .5) : span * .17;
        lower = curve.low - pad;
        upper = curve.high + pad;
    }

    float x(double frame) { return rect.left + (float) (rect.width() * (frame / Math.max(1, last))); }
    float y(double value) { return rect.bottom - (float) (rect.height() * ((value - lower) / (upper - lower))); }

    int frame(float x) {
        double f = (double) (x - rect.left) / Math.max(1, rect.width());
        return (int) Math.round(Math.max(0, Math.min(1, f)) * last);
    }

    float value(float y) {
        double v = lower + (rect.bottom - y) / (double) Math.max(1, rect.height()) * (upper - lower);
        return (float) Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, v));
    }

    void draw(Canvas canvas, AnimationCurve curve, int before, int after, double cursor,
              float value, float unit, int accent, int grid, int marker, int surface, boolean labels) {
        if (rect.width() <= 0 || rect.height() <= 0) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, .7f * unit));
        paint.setColor(grid);
        for (int i = 0; i <= 4; i++) {
            float y = rect.top + i * rect.height() / 4f;
            canvas.drawLine(rect.left, y, rect.right, y, paint);
        }
        for (int i = 0; i <= 8; i++) {
            float x = rect.left + i * rect.width() / 8f;
            canvas.drawLine(x, rect.top, x, rect.bottom, paint);
        }
        int samples = Math.max(2, Math.min(1400, (int) rect.width()));
        path.rewind();
        for (int i = 0; i <= samples; i++) {
            double frame = last * (i / (double) samples);
            float cx = rect.left + rect.width() * (i / (float) samples);
            float py = y(curve.sample(frame, before, after));
            if (i == 0) path.moveTo(cx, py);
            else path.lineTo(cx, py);
        }
        int save = canvas.save();
        canvas.clipRect(rect);
        paint.setColor(accent);
        paint.setStrokeWidth(2 * unit);
        paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(path, paint);
        path.lineTo(rect.right, rect.bottom);
        path.lineTo(rect.left, rect.bottom);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(25);
        canvas.drawPath(path, paint);
        canvas.restoreToCount(save);
        float px = x(Math.min(last, Math.max(0, cursor)));
        paint.setStrokeWidth(1.25f * unit);
        paint.setColor(marker);
        canvas.drawLine(px, rect.top, px, rect.bottom, paint);
        for (int i = 0; i < curve.size(); i++) {
            AnimationCurve.Key key = curve.key(i);
            float cx = x(key.frame()), cy = y(key.value());
            boolean selected = cursor == key.frame();
            float r = (selected ? 7f : 5f) * unit;
            path.rewind();
            path.moveTo(cx, cy - r);
            path.lineTo(cx + r, cy);
            path.lineTo(cx, cy + r);
            path.lineTo(cx - r, cy);
            path.close();
            paint.setColor(selected ? marker : accent);
            canvas.drawPath(path, paint);
            paint.setColor(surface);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(unit);
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        if (cursor != Math.rint(cursor) || curve.indexAt((int) cursor) < 0) {
            paint.setColor(marker);
            canvas.drawCircle(px, Math.min(rect.bottom, Math.max(rect.top, y(value))), 4.5f * unit, paint);
        }
        if (labels) {
            paint.setColor(marker);
            paint.setTextSize(11 * unit);
            paint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText("1", rect.left, rect.bottom + 17 * unit, paint);
            canvas.drawText("↑ " + compact(curve.high), rect.left, rect.top - 6 * unit, paint);
            paint.setTextAlign(Paint.Align.RIGHT);
            if (last > 0) canvas.drawText(Integer.toString(last + 1), rect.right, rect.bottom + 17 * unit, paint);
            canvas.drawText("↓ " + compact(curve.low), rect.right, rect.top - 6 * unit, paint);
        }
    }

    static String compact(float number) {
        if (Math.abs(number) < 1e5 && number == Math.rint(number)) return Integer.toString((int) number);
        return String.format(Locale.ROOT, "%.4g", number);
    }

    static Bitmap thumbnail(GraphDocument.Step step, double frame, float value, int width, int height) {
        Bitmap bitmap = TopProgram.blank(width, height);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xff141922);
        CurvePlot p = new CurvePlot();
        float unit = Math.min(width / 178f, height / 94f);
        p.rect.set(10 * unit, 27 * unit, width - 10 * unit, height - 10 * unit);
        p.fit(step.curve, step.curve.end());
        int before = Math.round(step.value(0)), after = Math.round(step.value(1));
        double cursor = step.curve.mapFrame(frame, before, after);
        p.draw(canvas, step.curve, before, after, cursor, value, unit, 0xff91ebc9, 0xff283642,
                0xffffce8a, 0xff141922, false);
        p.paint.setColor(0xff91ebc9);
        p.paint.setTextSize(14 * unit);
        canvas.drawText(compact(value), 9 * unit, 18 * unit, p.paint);
        p.paint.setTextAlign(Paint.Align.RIGHT);
        p.paint.setTextSize(10 * unit);
        canvas.drawText("chan1", width - 9 * unit, 17 * unit, p.paint);
        return bitmap;
    }
}
