package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

import org.json.JSONObject;

/**
 * An isolated monitor edit. Reframing uses the decoded picture with its correct orientation. Effect
 * centers are placed before later effects, the grade, masks and clip transforms.
 */
final class CutFocus {
    final TimelineActivity a;
    final JSONObject c, owner;
    final String clipId, x, y;
    final boolean crop;
    final int stage;
    final Runnable back;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float dx, dy, initialX, initialY;
    private boolean dragging, dirty;
    private int frame;
    float overflowX = -1, overflowY = -1;

    private CutFocus(
            TimelineActivity a,
            JSONObject clip,
            JSONObject owner,
            String x,
            String y,
            boolean crop,
            Runnable back) {
        this.a = a;
        this.c = clip;
        this.owner = owner;
        this.crop = crop;
        this.back = back;
        this.x = x;
        this.y = y;
        clipId = clip.optString("id");
        int idx = 0;
        for (int i = 0; i < clip.optJSONArray("fx").length(); i++)
            if (clip.optJSONArray("fx").optJSONObject(i) == owner) {
                idx = i + 1;
                break;
            }
        stage = idx;
    }

    static void start(
            TimelineActivity a,
            JSONObject c,
            JSONObject owner,
            String x,
            String y,
            boolean crop,
            Runnable back) {
        a.pause();
        if (a.clip() != c) return;
        if (!active(c, a.frame)) a.seek(Timeline.start(c));
        if (!crop) {
            int hit = CutCue.closest(owner, c, a.frame);
            if (hit >= 0
                    && value(
                                    owner,
                                    owner.optString("cutNode") + ".2",
                                    1,
                                    CutCue.clock(c, a.frame),
                                    null)
                            <= 0) a.seek(hit);
        }
        CutFocus mode = new CutFocus(a, c, owner, x, y, crop, back);
        a.panel(crop ? tr("Reframe", "Кадрирование") : tr("Effect center", "Центр эффекта"));
        if (!crop) a.lab.activeFx = owner;
        a.monitor.focus = mode;
        a.cut.panels.pair(
                "‹ " + tr("Back", "Назад"),
                true,
                back,
                tr("Center", "По центру"),
                false,
                () -> {
                    if (a.clip() != c || !active(c, a.frame)) return;
                    a.pause();
                    mode.write(.5f, .5f);
                    mode.finish();
                });
        a.hint(
                crop
                        ? tr(
                                "Drag the picture to reframe. Only excess width or height can move."
                                        + " A matching aspect ratio has no excess.",
                                "Потяни изображение. Сдвигается только обрезанная часть. Если"
                                        + " пропорции совпадают, сдвиг не нужен.")
                        : tr(
                                "Touch or drag to move the crosshair. The preview isolates this"
                                        + " stage where possible.",
                                "Тяни прицел или коснись нужной точки. По возможности показан"
                                        + " только этот этап обработки."));
        a.action(
                tr("Key this position", "Поставить ключ позиции"),
                () -> {
                    if (a.clip() != c || !active(c, a.frame)) return;
                    a.pause();
                    int clock = CutCue.clock(c, a.frame);
                    for (String key : new String[] {x, y})
                        writeValue(owner, key, clock, value(owner, key, .5f, clock, null), true);
                    a.changed();
                    a.message(
                            tr("Position keyed", "Ключ позиции добавлен")
                                    + " · "
                                    + a.project.time(a.frame));
                });
        a.hint(
                tr(
                        "With keys, dragging updates the current frame. The guides are preview"
                                + " only.",
                        "Если уже есть ключи, движение меняет текущий кадр. Направляющие видны"
                                + " только здесь."));
        a.monitor.invalidate();
        a.request();
    }

    void draw(Canvas canvas, RectF b) {
        if (a.clip() != c || !active(c, a.frame) || b.isEmpty() || a.playing) return;
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(Math.max(1, a.dp(1)));
        brush.setColor(0x99a8ffdf);
        canvas.drawRect(b, brush);
        if (crop) {
            brush.setColor(0x6affffff);
            for (int i = 1; i <= 2; i++) {
                float xx = b.left + i * b.width() / 3, yy = b.top + i * b.height() / 3;
                canvas.drawLine(xx, b.top, xx, b.bottom, brush);
                canvas.drawLine(b.left, yy, b.right, yy, brush);
            }
            return;
        }
        int at = CutCue.clock(c, a.frame);
        float px = b.left + b.width() * clamp(value(owner, x, .5f, at, null));
        float py = b.top + b.height() * clamp(value(owner, y, .5f, at, null));
        int r = a.dp(10);
        for (int pass = 0; pass < 2; pass++) {
            brush.setColor(pass == 0 ? 0xab000000 : TimelineUI.TEAL);
            brush.setStrokeWidth(a.dp(pass == 0 ? 3 : 1.5f));
            canvas.drawCircle(px, py, r, brush);
            canvas.drawLine(px - r * 1.5f, py, px + r * 1.5f, py, brush);
            canvas.drawLine(px, py - r * 1.5f, px, py + r * 1.5f, brush);
        }
    }

    private void write(float px, float py) {
        int at = CutCue.clock(c, a.frame);
        if (!crop || overflowX > .0001f) writeValue(owner, x, at, clamp(px), false);
        if (!crop || overflowY > .0001f) writeValue(owner, y, at, clamp(py), false);
        dirty = true;
        a.edited();
        a.monitor.invalidate();
    }

    void finish() {
        dragging = false;
        if (dirty && a.clip() == c) {
            dirty = false;
            a.changed();
        }
    }

    boolean touch(MotionEvent e, RectF b) {
        if (b.isEmpty() || a.clip() != c) return true;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!b.contains(e.getX(), e.getY())) return true;
            a.pause();
            if (!active(c, a.frame)) {
                a.message(tr("Move to this clip", "Поставь курсор на этот клип"));
                return true;
            }
            if (crop && overflowX < .0001f && overflowY < .0001f) {
                if (overflowX >= 0)
                    a.message(tr("Picture already fits", "Пропорции кадра совпадают"));
                return true;
            }
            frame = a.frame;
            int at = CutCue.clock(c, frame);
            initialX = clamp(value(owner, x, .5f, at, null));
            initialY = clamp(value(owner, y, .5f, at, null));
            dx = e.getX();
            dy = e.getY();
            dragging = true;
        }
        if (!dragging) return true;
        if (action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN
                || frame != a.frame) {
            finish();
            return true;
        }
        if (crop) {
            if (e.getX() != dx || e.getY() != dy || dirty)
                write(
                        CutFraming.drag(initialX, (e.getX() - dx) / b.width(), overflowX),
                        CutFraming.drag(initialY, (e.getY() - dy) / b.height(), overflowY));
        } else write((e.getX() - b.left) / b.width(), (e.getY() - b.top) / b.height());
        if (action == MotionEvent.ACTION_UP) finish();
        return true;
    }
}
