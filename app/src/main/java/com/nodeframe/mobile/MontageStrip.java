package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Alternating lanes make overlaps visible. A drag scrubs, a tap selects the lane under the finger. */
final class MontageStrip extends View {
    interface Listener { void seek(int frame, int lane, boolean finished); }
    private final MontageDraft draft;
    private final Listener listener;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path pointer = new Path();
    private final float d;
    private final int[] ink = {0xff8de5c4, 0xffacbfff, 0xffffbd85, 0xffd8b6ff, 0xff8cd8ee, 0xffffa7b6};
    private final int fps;
    private final int background;
    private final int marker;

    MontageStrip(MainActivity ui, MontageDraft draft, int fps, Listener callback) {
        super(ui);
        this.draft = draft;
        listener = callback;
        this.fps = fps;
        d = ui.dp(10) / 10f;
        background = ui.palette().input();
        marker = ui.palette().onSurface();
        pen.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setContentDescription(tr("Clip timeline. Drag to scrub", "Монтажная лента. Проведи пальцем для перемотки"));
        setFocusable(true);
        setClickable(true);
    }

    private float x(int frame) {
        return 7 * d + (getWidth() - 14 * d) * (frame / (float) draft.edit().frames);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        Montage edit = draft.edit();
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(background);
        c.drawRoundRect(0, 0, getWidth(), getHeight(), 12 * d, 12 * d, pen);
        float top = 15 * d, lane = (getHeight() - top - 5 * d) / 2;
        pen.setTextSize(9 * d);
        pen.setColor(marker);
        pen.setAlpha(160);
        int ticks = Math.max(2, (int) (getWidth() / (62 * d)));
        for (int i = 0; i < ticks; i++) {
            int frame = (int) (edit.frames * (double) i / ticks);
            String stamp = frame / fps + tr("s", "с");
            c.drawText(frame % fps == 0 ? stamp : (frame + 1) + tr("f", "к"), x(frame), 11 * d, pen);
        }
        pen.setTextSize(11 * d);
        for (int i = 0; i < edit.size(); i++) {
            Montage.Shot shot = edit.shot(i);
            float l = x(edit.start(i)), r = x(edit.start(i) + shot.frames());
            float t = top + (i & 1) * lane;
            box.set(l, t, Math.max(l + 1, r), t + lane - 2 * d);
            int tint = ink[shot.port()];
            pen.setColor(tint);
            pen.setAlpha(i == draft.selected ? 255 : 155);
            c.drawRoundRect(box, 5 * d, 5 * d, pen);
            if (i == draft.selected) {
                pen.setStyle(Paint.Style.STROKE);
                pen.setColor(marker);
                pen.setStrokeWidth(1.4f * d);
                c.drawRoundRect(box, 5 * d, 5 * d, pen);
                pen.setStyle(Paint.Style.FILL);
            }
            if (edit.overlap(i) > 0) {
                pen.setColor(0x66402064);
                float begin = x(edit.start(i + 1));
                int saved = c.save();
                c.clipRect(begin, box.top, box.right, box.bottom);
                for (float x = begin; x < r + lane; x += d * 5) {
                    c.drawLine(x, box.top, x - lane, box.bottom, pen);
                }
                c.restoreToCount(saved);
            }
            if (r - l > d * 14) {
                int saved = c.save();
                c.clipRect(l, box.top, r - 2 * d, box.bottom);
                pen.setColor(0xff101923);
                GraphDocument.Node source = draft.source(shot.port());
                String label = draft.node.inputLabel(shot.port());
                if (r - l > 42 * d) label += "  " + (source == null ? "—" : source.name());
                c.drawText(label, l + 4 * d, box.centerY() + 4 * d, pen);
                c.restoreToCount(saved);
            }
        }
        float head = x(draft.cursor);
        pen.setColor(marker);
        pen.setStrokeWidth(1.8f * d);
        c.drawLine(head, 2 * d, head, getHeight() - 3 * d, pen);
        pointer.rewind();
        pointer.moveTo(head - 5 * d, 0);
        pointer.lineTo(head + 5 * d, 0);
        pointer.lineTo(head, 7 * d);
        pointer.close();
        c.drawPath(pointer, pen);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL) return true;
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP) return true;
        getParent().requestDisallowInterceptTouchEvent(true);
        double fraction = (event.getX() - 7 * d) / Math.max(1, getWidth() - 14 * d);
        int frame = (int) Math.floor(fraction * draft.edit().frames);
        int lane = event.getY() < 15 * d ? -1 : event.getY() < (getHeight() + 10 * d) / 2 ? 0 : 1;
        listener.seek(frame, lane, action == MotionEvent.ACTION_UP);
        if (action == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setScrollable(true);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                1, draft.edit().frames, draft.cursor + 1));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle args) {
        if (action != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && action != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            return super.performAccessibilityAction(action, args);
        }
        listener.seek(draft.cursor + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : -1), -1, true);
        return true;
    }
}
