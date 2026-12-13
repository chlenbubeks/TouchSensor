package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** One gesture edits a private working curve. Only release commits a new document revision. */
@android.annotation.SuppressLint("ViewConstructor") // Built in code with a required graph node and theme.
final class KeyframeGraph extends View {
    interface Listener {
        void seek(int frame);
        void moving(AnimationCurve draft, int frame, float value);
        void commit(AnimationCurve curve, int frame);
    }

    private final CurvePlot plot = new CurvePlot();
    private final GraphDocument.Node node;
    private final TouchSensorTheme.Palette colors;
    private final float unit;
    private final int slop;
    private final Listener listener;
    private int cursor, end, duration;
    private int grabbed = -1;
    private float downX, downY;
    private boolean moved;
    private AnimationCurve draft;

    KeyframeGraph(Context context, GraphDocument.Node node, TouchSensorTheme.Palette colors, float unit,
                  Listener listener) {
        super(context);
        this.node = node;
        this.listener = listener;
        this.colors = colors;
        this.unit = unit;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription(tr("Keyframes. Drag a diamond to edit, or tap the curve to seek.",
                "Ключевые кадры. Перетащи ромб для правки или коснись кривой для перемотки."));
    }

    void update(int frame, int frameCount) {
        if (grabbed >= 0) return;
        duration = frameCount;
        end = Math.max(frameCount - 1, node.curve().end());
        cursor = frame;
        plot.fit(node.curve(), end);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float pad = Math.min(20 * unit, h * .22f);
        plot.rect.set(15 * unit, pad, w - 15 * unit, h - pad);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        AnimationCurve curve = draft == null ? node.curve() : draft;
        int left = Math.round(node.value(0)), right = Math.round(node.value(1));
        boolean labels = listener != null && getHeight() >= 95 * unit;
        plot.draw(canvas, curve, left, right, cursor, curve.sample(cursor, left, right),
                unit, colors.primary(), colors.outline(), colors.onSurface(), colors.input(), labels);
    }

    private int closest(float x, float y) {
        double best = 19 * unit;
        int index = -1;
        AnimationCurve curve = node.curve();
        for (int i = 0; i < curve.size(); i++) {
            AnimationCurve.Key key = curve.key(i);
            double distance = Math.hypot(x - plot.x(key.frame()), y - plot.y(key.value()));
            if (distance < best) {
                best = distance;
                index = i;
            }
        }
        return index;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (listener == null) return super.onTouchEvent(event);
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                grabbed = closest(x, y);
                downX = x;
                downY = y;
                moved = false;
                cursor = grabbed < 0 ? Math.min(duration - 1, plot.frame(x)) : node.curve().key(grabbed).frame();
                listener.seek(cursor);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!moved && Math.hypot(x - downX, y - downY) <= slop) return true;
                moved = true;
                if (grabbed < 0) {
                    int frame = Math.min(duration - 1, plot.frame(x));
                    if (frame != cursor) listener.seek(frame);
                    cursor = frame;
                } else {
                    AnimationCurve original = node.curve();
                    AnimationCurve.Key key = original.key(grabbed);
                    int min = grabbed == 0 ? 0 : original.key(grabbed - 1).frame() + 1;
                    int max = grabbed == original.size() - 1 ? end : original.key(grabbed + 1).frame() - 1;
                    int f = Math.abs(x - downX) < slop ? key.frame() : plot.frame(plot.x(key.frame()) + x - downX);
                    cursor = Math.max(min, Math.min(max, f));
                    float value = Math.abs(y - downY) < slop ? key.value() : plot.value(plot.y(key.value()) + y - downY);
                    draft = original.replace(grabbed, new AnimationCurve.Key(cursor, value, key.shape()));
                    listener.moving(draft, cursor, value);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean cancel = event.getActionMasked() == MotionEvent.ACTION_CANCEL;
                int originalFrame = grabbed < 0 ? cursor : node.curve().key(grabbed).frame();
                AnimationCurve change = draft;
                draft = null;
                grabbed = -1;
                getParent().requestDisallowInterceptTouchEvent(false);
                if (cancel) listener.seek(originalFrame);
                else if (change != null) listener.commit(change, cursor);
                else if (!moved) performClick();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
