package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.view.*;

import org.json.*;

import java.util.ArrayList;

/** Manipulators live in the monitor only. Project data is committed once per gesture. */
final class MotionGizmo {
    final TimelineActivity a;
    final JSONObject c;
    final boolean pathMode, guides, keys;
    final Runnable back, reload;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final ArrayList<PointF> samples = new ArrayList<>();
    private boolean dragging, pinch, moved;
    private float x, y, zoom, angle, startX, startY, distance, direction;
    private String before;

    MotionGizmo(
            TimelineActivity a,
            JSONObject clip,
            boolean path,
            Runnable back,
            Runnable reload,
            boolean guides,
            boolean keys) {
        this.a = a;
        c = clip;
        pathMode = path;
        this.back = back;
        this.reload = reload;
        this.guides = guides;
        this.keys = keys;
    }

    private int clock() {
        return c.optInt("timeOffset") + local(c, a.frame);
    }

    private float read(String k, float d) {
        return value(c, k, d, clock(), null);
    }

    private void write(String k, float val) {
        writeValue(c, k, clock(), val, keys);
    }

    private float offset(boolean horizontal) {
        return horizontal
                ? read("anchorX", .5f) + read("x", 0) - .5f
                : read("anchorY", .5f) + read("y", 0) - .5f;
    }

    private boolean activeHere() {
        if (a.clip() != c || !active(c, a.frame)) {
            a.message(tr("Move to the selected clip", "Перейди к выбранному клипу"));
            return false;
        }
        return true;
    }

    void keyNow() {
        if (!activeHere()) return;
        a.pause();
        for (String name : new String[] {"x", "y", "zoom", "angle"})
            writeValue(c, name, clock(), read(name, name.equals("zoom") ? 1 : 0), true);
        a.changed();
        a.message(tr("Key added", "Ключ добавлен"));
    }

    void reset() {
        if (activeHere()) {
            write("x", 0);
            write("y", 0);
            a.changed();
        }
    }

    void draw(Canvas cv, RectF b) {
        if (!active(c, a.frame) || a.clip() != c) return;
        cv.save();
        cv.clipRect(b);
        p.setStrokeWidth(Math.max(1, a.dp(.8f)));
        if (guides) {
            p.setColor(0x55ffffff);
            p.setStyle(Paint.Style.STROKE);
            cv.drawRect(
                    b.left + .06f * b.width(),
                    b.top + .07f * b.height(),
                    b.right - .06f * b.width(),
                    b.bottom - .07f * b.height(),
                    p);
            for (float q : new float[] {1 / 3f, .5f, 2 / 3f}) {
                p.setColor(q == .5f ? 0x55ffffff : 0x28ffffff);
                float x = b.left + q * b.width(), y = b.top + q * b.height();
                cv.drawLine(x, b.top, x, b.bottom, p);
                cv.drawLine(b.left, y, b.right, y, p);
            }
        }
        JSONObject track = c.optJSONObject("path");
        JSONArray xy = track == null ? null : track.optJSONArray("xy");
        boolean drawing = pathMode && !samples.isEmpty();
        int n = drawing ? samples.size() : xy != null ? xy.length() / 2 : 0;
        if (n > 0) {
            path.reset();
            float firstX = 0,
                    firstY = 0,
                    lastX = 0,
                    lastY = 0,
                    dx = offset(true),
                    dy = offset(false);
            for (int i = 0; i < n; i++) {
                float sx = drawing ? samples.get(i).x : (float) xy.optDouble(2 * i) + dx;
                float sy = drawing ? samples.get(i).y : (float) xy.optDouble(2 * i + 1) + dy;
                lastX = b.left + sx * b.width();
                lastY = b.top + sy * b.height();
                if (i == 0) {
                    path.moveTo(lastX, lastY);
                    firstX = lastX;
                    firstY = lastY;
                } else path.lineTo(lastX, lastY);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(a.dp(3));
            p.setColor(0x990c1022);
            cv.drawPath(path, p);
            p.setStrokeWidth(Math.max(1, a.dp(1.3f)));
            p.setColor(0xff91ddff);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(firstX, firstY, a.dp(4), p);
            p.setColor(TimelineUI.ORANGE);
            cv.drawCircle(lastX, lastY, a.dp(4), p);
        }
        MotionRig.Pose pose =
                MotionRig.at(
                        c,
                        local(c, a.frame),
                        a.project.fps,
                        (int) b.width(),
                        (int) b.height(),
                        null);
        float px = b.left + (pose.x + pose.ax) * b.width(),
                py = b.top + (pose.y + pose.ay) * b.height();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(a.dp(3));
        p.setColor(0xa5070e1a);
        cv.drawCircle(px, py, a.dp(8), p);
        p.setStrokeWidth(Math.max(1, a.dp(1.5f)));
        p.setColor(0xff81f4d0);
        cv.drawCircle(px, py, a.dp(8), p);
        p.setStyle(Paint.Style.FILL);
        cv.drawCircle(px, py, a.dp(2), p);
        cv.restore();
    }

    private float snap(float z, float extent) {
        if (guides)
            for (float t : new float[] {.5f, 1 / 3f, 2 / 3f})
                if (Math.abs(z - t) * extent < a.dp(4)) return t;
        return z;
    }

    private void seed(MotionEvent e) {
        pinch = e.getPointerCount() >= 2;
        startX = e.getX();
        startY = e.getY();
        x = read("x", 0);
        y = read("y", 0);
        zoom = read("zoom", 1);
        angle = read("angle", 0);
        if (pinch) {
            float dx = e.getX(1) - startX, dy = e.getY(1) - startY;
            distance = Math.max(1, (float) Math.hypot(dx, dy));
            direction = (float) Math.toDegrees(Math.atan2(dy, dx));
            startX += dx * .5f;
            startY += dy * .5f;
        }
    }

    boolean touch(MotionEvent e, RectF b) {
        if (b.width() <= 0 || b.height() <= 0) return false;
        int action = e.getActionMasked();
        float px = e.getX(), py = e.getY();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!b.contains(px, py) || !activeHere()) return false;
            a.pause();
            samples.clear();
            moved = false;
            dragging = true;
            before = c.toString();
            seed(e);
        }
        if (!dragging) return true;
        if (action == MotionEvent.ACTION_CANCEL) {
            if (moved && !pathMode) {
                JSONObject original = parse(before);
                for (String k : new String[] {"curves", "x", "y", "angle", "zoom"})
                    if (original.has(k)) put(c, k, original.opt(k));
                    else c.remove(k);
                a.edited();
            }
            dragging = false;
            samples.clear();
            a.monitor.invalidate();
            return true;
        }
        if (pathMode) {
            if (action == MotionEvent.ACTION_DOWN
                    || action == MotionEvent.ACTION_MOVE
                    || action == MotionEvent.ACTION_UP) {
                PointF p =
                        new PointF(
                                clamp((px - b.left) / b.width()), clamp((py - b.top) / b.height()));
                if (samples.isEmpty()) samples.add(p);
                else {
                    PointF prev = samples.get(samples.size() - 1);
                    if (samples.size() < 512
                            && Math.hypot((p.x - prev.x) * b.width(), (p.y - prev.y) * b.height())
                                    >= a.dp(1.5f)) samples.add(p);
                }
                if (action == MotionEvent.ACTION_UP) {
                    dragging = false;
                    commitPath();
                    samples.clear();
                }
            }
            a.monitor.invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            seed(e);
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            pinch = false;
            int left = e.getActionIndex() == 0 ? 1 : 0;
            startX = e.getX(left);
            startY = e.getY(left);
            x = read("x", 0);
            y = read("y", 0);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (pinch && e.getPointerCount() >= 2) {
                float dx = e.getX(1) - px, dy = e.getY(1) - py;
                float ratio = (float) Math.hypot(dx, dy) / distance;
                float degrees = (float) Math.toDegrees(Math.atan2(dy, dx));
                angle += (degrees - direction + 540) % 360 - 180;
                direction = degrees;
                write("angle", angle);
                write("zoom", Math.max(.01f, Math.min(16, zoom * ratio)));
                px += dx * .5f;
                py += dy * .5f;
            }
            float ax = read("anchorX", .5f), ay = read("anchorY", .5f);
            float nx = x + (px - startX) / b.width(), ny = y + (py - startY) / b.height();
            if (c.has("path")) {
                write("x", nx);
                write("y", ny);
            } else {
                write("x", snap(ax + nx, b.width()) - ax);
                write("y", snap(ay + ny, b.height()) - ay);
            }
            moved = true;
            a.edited();
            a.monitor.invalidate();
        } else if (action == MotionEvent.ACTION_UP) {
            dragging = false;
            if (moved) a.changed();
        }
        return true;
    }

    void preset(int preset) {
        samples.clear();
        for (int i = 0; i <= 64; i++) {
            double t = i / 64d, k = 2 * Math.PI * t;
            float radius = .28f,
                    aspect =
                            a.project.data.optInt("width")
                                    / (float) a.project.data.optInt("height");
            float dx = radius / Math.max(1, aspect), dy = radius * Math.min(1, aspect);
            double x =
                    preset == 0
                            ? .24 + .52 * t
                            : preset == 1 ? .5 + dx * Math.cos(k) : .5 + .29 * Math.sin(k);
            double y =
                    preset == 0
                            ? .61 - .30 * Math.sin(t * Math.PI)
                            : preset == 1 ? .5 + dy * Math.sin(k) : .5 + .19 * Math.sin(2 * k);
            samples.add(new PointF((float) x, (float) y));
        }
        commitPath();
        samples.clear();
    }

    private void commitPath() {
        if (samples.size() < 2) return;
        JSONArray list = new JSONArray();
        float x = offset(true), y = offset(false);
        for (int i = 0; i < samples.size(); i++) {
            PointF pt = samples.get(i);
            float px = pt.x, py = pt.y;
            if (i > 0 && i < samples.size() - 1) {
                PointF prev = samples.get(i - 1), next = samples.get(i + 1);
                px = (prev.x + px * 2 + next.x) * .25f;
                py = (prev.y + py * 2 + next.y) * .25f;
            }
            list.put((Object) Math.max(-8, Math.min(8, px - x)));
            list.put((Object) Math.max(-8, Math.min(8, py - y)));
        }
        JSONObject route = child(c, "path");
        put(route, "xy", list);
        if (!route.has("frames")) {
            put(route, "frames", len(c));
            put(route, "start", c.optInt("timeOffset"));
            put(route, "ease", "Linear");
        }
        a.changed();
        reload.run();
    }
}
