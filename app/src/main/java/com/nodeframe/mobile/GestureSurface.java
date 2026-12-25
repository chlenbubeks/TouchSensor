package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.clamp;

import android.content.Context;
import android.graphics.*;
import android.view.*;

import java.util.Locale;

/** Single-pointer XY monitor. The host supplies the media clock so drawing never advances time. */
@android.annotation.SuppressLint(
        "ViewConstructor") // Built in code with a required live editor, never inflated.
final class GestureSurface extends View {
    interface Host {
        float read(int axis);

        void down(float x, float y);

        boolean hold(float x, float y);

        void up(float x, float y, boolean cancelled);

        boolean playing();
    }

    private final Host host;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final boolean armed;
    private float x, y;
    private int pointer = -1;

    GestureSurface(Context context, Host host, boolean armed) {
        super(context);
        this.host = host;
        this.armed = armed;
        d = context.getResources().getDisplayMetrics().density;
        setContentDescription(
                tr(
                        "XY pad. Right increases X, up increases Y.",
                        "Пульт XY. Вправо растёт X, вверх растёт Y."));
        setFocusable(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        r.set(18 * d, 28 * d, w - 18 * d, h - 16 * d);
    }

    @Override
    protected void onDraw(Canvas cv) {
        p.setColor(0xff101620);
        cv.drawRoundRect(0, 0, getWidth(), getHeight(), 17 * d, 17 * d, p);
        if (pointer < 0) {
            x = clamp(host.read(0));
            y = clamp(host.read(1));
        }
        p.setStrokeWidth(d);
        for (int i = 0; i <= 8; i++) {
            p.setColor(i == 4 ? 0xff415163 : 0xff243040);
            float px = r.left + i * r.width() / 8, py = r.top + i * r.height() / 8;
            cv.drawLine(px, r.top, px, r.bottom, p);
            cv.drawLine(r.left, py, r.right, py, p);
        }
        float px = r.left + x * r.width(), py = r.bottom - y * r.height();
        int tint = armed ? 0xffff947e : 0xff9eeadd;
        p.setColor(tint);
        p.setTextSize(12 * d);
        cv.drawText(String.format(Locale.ROOT, "X  %.3f     Y  %.3f", x, y), r.left, 18 * d, p);
        if (armed) cv.drawCircle(r.right - 3 * d, 14 * d, 4 * d, p);
        cv.drawLine(r.left, py, r.right, py, p);
        cv.drawLine(px, r.top, px, r.bottom, p);
        p.setAlpha(52);
        cv.drawCircle(px, py, 14 * d, p);
        p.setAlpha(255);
        cv.drawCircle(px, py, 6 * d, p);
        if (pointer >= 0 || host.playing()) postInvalidateOnAnimation();
    }

    private final Runnable tick =
            new Runnable() {
                @Override
                public void run() {
                    if (pointer < 0) return;
                    if (!host.hold(x, y)) {
                        finish(false);
                        return;
                    }
                    postOnAnimation(this);
                }
            };

    private void update(MotionEvent e, int i) {
        x = clamp((e.getX(i) - r.left) / Math.max(1, r.width()));
        y = clamp((r.bottom - e.getY(i)) / Math.max(1, r.height()));
    }

    private void finish(boolean cancel) {
        if (pointer < 0) return;
        pointer = -1;
        removeCallbacks(tick);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        host.up(x, y, cancel);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        finish(true);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            pointer = e.getPointerId(0);
            update(e, 0);
            host.down(x, y);
            postOnAnimation(tick);
        } else if (pointer >= 0) {
            int index = e.findPointerIndex(pointer);
            if (index < 0 || action == MotionEvent.ACTION_CANCEL) finish(true);
            else {
                update(e, index);
                if (action == MotionEvent.ACTION_UP
                        || (action == MotionEvent.ACTION_POINTER_UP
                                && index == e.getActionIndex())) {
                    performClick();
                    finish(false);
                }
            }
        }
        invalidate();
        return true;
    }
}
