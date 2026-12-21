package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.view.MotionEvent;

import org.json.*;

/** Interactive handles over the image entering a Region FX node. Never drawn during export. */
final class TimelineRegion {
    final TimelineTools tools;
    final TimelineActivity a;
    final JSONObject clip, fx;
    final int index;
    final GraphDocument.Node node;
    final GraphDocument.Step step;
    final Runnable back;
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rect = new RectF();
    final String clipId;
    boolean resize, drag, selectTarget;
    float x, y, w, h, trackX = -1, trackY;
    int targetAt = -1;

    TimelineRegion(
            TimelineTools tools, JSONObject fx, int index, GraphDocument.Node node, Runnable back) {
        this.tools = tools;
        a = tools.a;
        this.fx = fx;
        this.index = index;
        this.node = node;
        this.step = new GraphDocument.Step(node);
        clip = a.clip();
        clipId = clip.optString("id");
        this.back = back;
    }

    int clock() {
        return clip.optInt("timeOffset") + local(clip, a.frame);
    }

    String key(int i) {
        return node.id + "." + i;
    }

    float get(int i) {
        return value(fx, key(i), step.value(i), clock(), null);
    }

    void set(int i, float v, boolean force) {
        writeValue(fx, key(i), clock(), v, force);
    }

    void show() {
        a.pause();
        a.panel(tr("Position on frame", "Область на кадре"));
        a.monitor.region = this;
        a.action(tr("‹ Back to effect", "‹ К эффекту"), back);
        a.hint(
                tr(
                        "Touch to center. Drag the orange handle to resize. This shows the image"
                            + " entering the effect.",
                        "Коснись центра объекта. Тяни за оранжевый угол для размера. На экране кадр"
                            + " до обработки этим эффектом."));
        a.action(
                tr("Key position and size", "Ключ позиции и размера"),
                () -> {
                    if (!checkFrame()) return;
                    for (int i = 1; i <= 4; i++) set(i, get(i), true);
                    a.changed();
                    a.message(tr("Key added", "Ключ добавлен"));
                });
        if ("video".equals(clip.optString("kind"))) {
            a.section(tr("Translation tracking", "Трекинг смещения"));
            a.hint(
                    tr(
                            "Choose a high-contrast detail or track from the center. Check the full"
                                + " shot before sharing.",
                            "Выбери контрастную деталь или начни с центра. Перед публикацией"
                                + " проверь весь фрагмент."));
            a.action(
                    tr("Pick a detail", "Выбрать деталь"),
                    () -> {
                        if (!checkFrame()) return;
                        a.pause();
                        selectTarget = true;
                        a.message(tr("Tap a point inside the frame", "Коснись детали на кадре"));
                    });
            a.action(
                    tr("Track forward", "Отследить вперёд"),
                    true,
                    () -> {
                        if (!checkFrame()) return;
                        if (a.frame >= end(clip) - 1) {
                            a.message(
                                    tr("Move to an earlier frame", "Перейди на более ранний кадр"));
                            return;
                        }
                        boolean picked = targetAt == a.frame && trackX >= 0;
                        selectTarget = false;
                        tools.follow(this, picked ? trackX : get(1), picked ? trackY : get(2));
                    });
        }
        if (!active(clip, a.frame)) a.seek(start(clip));
        else a.request();
        a.monitor.invalidate();
    }

    boolean checkFrame() {
        if (clip != a.clip() || !active(clip, a.frame)) {
            a.message(tr("Move to the selected clip", "Перейди к выбранному клипу"));
            return false;
        }
        return true;
    }

    void geometry(RectF bounds) {
        if (!drag) {
            x = clamp(get(1));
            y = clamp(get(2));
            w = TopEdit.clamp(get(3), .01f, 1.5f);
            h = TopEdit.clamp(get(4), .01f, 1.5f);
        }
        float cx = bounds.left + x * bounds.width(), cy = bounds.top + y * bounds.height();
        float rw = w * .5f * bounds.width(), rh = h * .5f * bounds.height();
        rect.set(cx - rw, cy - rh, cx + rw, cy + rh);
    }

    float handleX(RectF bounds) {
        return Math.min(rect.right, bounds.right - a.dp(6));
    }

    float handleY(RectF bounds) {
        return Math.min(rect.bottom, bounds.bottom - a.dp(6));
    }

    void draw(Canvas canvas, RectF bounds) {
        if (a.clip() != clip || !active(clip, a.frame)) return;
        geometry(bounds);
        float round = clamp(get(5)), radius = round * .5f * Math.min(rect.width(), rect.height());
        canvas.save();
        canvas.clipRect(bounds);
        paint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 2; i++) {
            paint.setStrokeWidth(a.dp(i == 0 ? 3 : 1));
            paint.setColor(i == 0 ? 0xc0101421 : TimelineActivity.MINT);
            if (round >= .999f) canvas.drawOval(rect, paint);
            else canvas.drawRoundRect(rect, radius, radius, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(rect.centerX(), rect.centerY(), a.dp(3), paint);
        paint.setColor(TimelineUI.ORANGE);
        canvas.drawCircle(handleX(bounds), handleY(bounds), a.dp(6), paint);
        if (trackX >= 0 && targetAt == a.frame) {
            float u = bounds.left + trackX * bounds.width(),
                    v = bounds.top + trackY * bounds.height();
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(a.dp(2));
            canvas.drawCircle(u, v, a.dp(7), paint);
        }
        canvas.restore();
    }

    boolean touch(MotionEvent e, RectF bounds) {
        if (bounds.isEmpty()) return true;
        float px = e.getX(), py = e.getY();
        float u = clamp((px - bounds.left) / bounds.width()),
                v = clamp((py - bounds.top) / bounds.height());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!bounds.contains(px, py) || !checkFrame()) return false;
                a.pause();
                if (selectTarget) {
                    trackX = u;
                    trackY = v;
                    targetAt = a.frame;
                    selectTarget = false;
                    a.monitor.invalidate();
                    return true;
                }
                geometry(bounds);
                resize =
                        Math.hypot(px - handleX(bounds), py - handleY(bounds)) < a.dp(14)
                                && Math.hypot(px - rect.centerX(), py - rect.centerY()) > a.dp(5);
                drag = true;
                trackX = -1;
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (!drag) return true;
                break;
            case MotionEvent.ACTION_CANCEL:
                drag = false;
                a.monitor.invalidate();
                return true;
            default:
                return true;
        }
        if (resize) {
            w = TopEdit.clamp(Math.abs(u - x) * 2, .025f, 1.5f);
            h = TopEdit.clamp(Math.abs(v - y) * 2, .025f, 1.5f);
        } else {
            x = u;
            y = v;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            drag = false;
            if (resize) {
                set(3, w, false);
                set(4, h, false);
            } else {
                set(1, x, false);
                set(2, y, false);
            }
            a.changed();
        }
        a.monitor.invalidate();
        return true;
    }
}
