package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

import java.util.Locale;

/** Reads snapshots published by the normal node card renderer on the main thread. */
@android.annotation.SuppressLint(
        "ViewConstructor") // Built in code with a required live editor, never inflated.
final class WireViewer extends View {
    private final NodePreviews previews;
    private final GraphDocument.Node node;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve = new Path();
    private final RectF area = new RectF();
    private final float d;
    boolean alpha;
    int channel;
    private String displayed;
    private long sampleAt = Long.MIN_VALUE;
    private int sampledChannel = -1;
    private static final int INK = 0xff9deadc;

    WireViewer(MainActivity a, NodePreviews previews, GraphDocument.Node src) {
        super(a);
        this.previews = previews;
        node = src;
        d = a.dp(10) / 10f;
        pen.setTypeface(Typeface.MONOSPACE);
        setBackgroundColor(0xff10151f);
    }

    @Override
    public void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        area.set(0, 0, w, h);
        NodePreviews.Frame frame = previews.getPreview(node.id);
        WireSignal wire = previews.trace(node.id);
        pen.setTextSize(13 * d);
        pen.setColor(INK);
        pen.setStyle(Paint.Style.FILL);
        if (node.type.signalChannelCount() > 0
                && wire != null
                && !wire.history.isEmpty()
                && channel < wire.history.getLast().values().length) {
            long now = SystemClock.elapsedRealtime();
            float latest = wire.history.getLast().values()[channel];
            float lo = Math.min(0, latest), hi = Math.max(0, latest);
            for (WireSignal.Sample item : wire.history)
                if (item.time() >= now - 2000) {
                    float v = item.values()[channel];
                    lo = Math.min(lo, v);
                    hi = Math.max(hi, v);
                }
            float span = Math.max(.01f, hi - lo),
                    left = 12 * d,
                    right = w - left,
                    top = 37 * d,
                    bottom = h - 28 * d;
            if (sampleAt != wire.history.getLast().time() || sampledChannel != channel) {
                sampledChannel = channel;
                sampleAt = wire.history.getLast().time();
                displayed =
                        BindingChannelMenu.channelName(node.type, channel)
                                + "   "
                                + String.format(
                                        Locale.ROOT,
                                        Math.abs(latest) > 99999
                                                        || (Math.abs(latest) > 0
                                                                && Math.abs(latest) < .00001f)
                                                ? "%.5g"
                                                : "%.5f",
                                        latest);
            }
            cv.drawText(displayed, left, 22 * d, pen);
            pen.setColor(0xff324251);
            pen.setStrokeWidth(d);
            for (int i = 0; i <= 4; i++) {
                float x = left + (right - left) * i / 4, y = top + (bottom - top) * i / 4;
                cv.drawLine(left, y, right, y, pen);
                cv.drawLine(x, top, x, bottom, pen);
            }
            curve.reset();
            boolean first = true;
            float y = bottom - (latest - lo) / span * (bottom - top);
            for (WireSignal.Sample point : wire.history) {
                if (now - point.time() > 2000) continue;
                float px = right - (now - point.time()) / 2000f * (right - left);
                float py = bottom - (point.values()[channel] - lo) / span * (bottom - top);
                if (first) curve.moveTo(px, py);
                else curve.lineTo(px, py);
                first = false;
            }
            if (first) curve.moveTo(left, y);
            curve.lineTo(right, y);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(2 * d);
            pen.setColor(INK);
            cv.drawPath(curve, pen);
            pen.setStyle(Paint.Style.FILL);
            cv.drawCircle(right, y, 3 * d, pen);
            pen.setColor(0xffb3c0d1);
            pen.setTextSize(11 * d);
            cv.drawText(tr("−2 s", "−2 с"), left, h - 9 * d, pen);
            cv.drawText(tr("Now", "Сейчас"), w - 60 * d, h - 9 * d, pen);
        } else if (frame != null) {
            if (!alpha)
                for (int j = 0, s = Math.max(4, (int) (d * 10)); j < h; j += s)
                    for (int i = 0; i < w; i += s) {
                        pen.setColor(((i / s + j / s) & 1) == 0 ? 0xff303641 : 0xff20262f);
                        cv.drawRect(i, j, i + s, j + s, pen);
                    }
            frame.draw(cv, area, true, alpha);
        } else {
            cv.drawText(tr("Waiting for input", "Ожидаю входной сигнал"), 16 * d, h * .5f, pen);
        }
        if (isShown()) postInvalidateDelayed(33);
    }
}
