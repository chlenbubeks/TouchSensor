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
    boolean pen;
    private JSONArray handles;
    private boolean smooth, closed, editingPoint;
    private int selectedHandle = -1;
    private String previousPath;
    private Runnable reportSelection;
    private float gripX, gripY;

    void points(Runnable onChange) {
        reportSelection = onChange;
        JSONObject route = c.optJSONObject("path");
        handles =
                MotionCurvePath.handles(
                        route, a.project.data.optInt("width"), a.project.data.optInt("height"));
        smooth =
                route.optBoolean(
                        "smooth", !route.has("knots") && route.optJSONArray("xy").length() > 32);
        closed = route.optBoolean("closed", MotionCurvePath.closes(route.optJSONArray("xy")));
    }

    boolean isSmooth() {
        return smooth;
    }

    boolean isClosed() {
        return closed;
    }

    int pointCount() {
        return handles.length() / 2;
    }

    int selection() {
        return selectedHandle;
    }

    void setPointMode(boolean smoothing, boolean closing) {
        if (handles == null || !activeHere()) return;
        if (closing && pointCount() < 3) {
            a.message(tr("Add a third point first", "Сначала добавь третью точку"));
            return;
        }
        smooth = smoothing;
        closed = closing;
        MotionCurvePath.store(c.optJSONObject("path"), handles, smooth, closed);
        a.changed();
        reportSelection.run();
    }

    void deletePoint() {
        if (handles == null || !activeHere()) return;
        if (selectedHandle < 0) {
            a.message(tr("Tap a point", "Коснись точки"));
            return;
        }
        if (pointCount() == 2) {
            a.message(tr("Keep at least two points", "Нужно хотя бы две точки"));
            return;
        }
        handles = MotionCurvePath.edit(handles, selectedHandle, 0, 0, false, true);
        selectedHandle = -1;
        setPointMode(smooth, closed && pointCount() >= 3);
    }

    private boolean pointTouch(MotionEvent e, RectF b) {
        int action = e.getActionMasked();
        float px = (e.getX() - b.left) / b.width(), py = (e.getY() - b.top) / b.height();
        float x = px - offset(true), y = py - offset(false);
        if (action == MotionEvent.ACTION_DOWN) {
            if (!b.contains(e.getX(), e.getY()) || !activeHere()) return false;
            a.pause();
            selectedHandle =
                    MotionCurvePath.nearest(handles, x, y, b.width(), b.height(), a.dp(13));
            boolean insert = selectedHandle < 0;
            if (insert && pointCount() >= MotionCurvePath.CAP) {
                a.message(tr("Up to 48 points", "До 48 точек"));
                return true;
            }
            previousPath = c.optJSONObject("path").toString();
            moved = false;
            editingPoint = true;
            if (insert) {
                selectedHandle =
                        MotionCurvePath.insertion(
                                handles, x, y, (int) b.width(), (int) b.height(), closed);
                handles = MotionCurvePath.edit(handles, selectedHandle, x, y, true, false);
                MotionCurvePath.store(c.optJSONObject("path"), handles, smooth, closed);
                moved = true;
                a.edited();
            }
            gripX = (float) handles.optDouble(selectedHandle * 2) - x;
            gripY = (float) handles.optDouble(selectedHandle * 2 + 1) - y;
            reportSelection.run();
            a.monitor.invalidate();
        } else if (editingPoint && action == MotionEvent.ACTION_MOVE) {
            float nextX = snap(clamp(px + gripX), b.width()) - offset(true);
            float nextY = snap(clamp(py + gripY), b.height()) - offset(false);
            handles = MotionCurvePath.edit(handles, selectedHandle, nextX, nextY, false, false);
            MotionCurvePath.store(c.optJSONObject("path"), handles, smooth, closed);
            moved = true;
            a.edited();
            a.monitor.invalidate();
        } else if (editingPoint && action == MotionEvent.ACTION_CANCEL) {
            editingPoint = false;
            if (moved) {
                put(c, "path", parse(previousPath));
                points(reportSelection);
                selectedHandle = -1;
                a.edited();
                reportSelection.run();
            }
            a.monitor.invalidate();
        } else if (editingPoint && action == MotionEvent.ACTION_UP) {
            editingPoint = false;
            if (moved) a.changed();
        }
        return true;
    }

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
        writeValue(c, k, BeatGrid.snapKey(a.project,c,clock()), val, keys);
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
            writeValue(c, name, BeatGrid.snapKey(a.project,c,clock()), read(name, name.equals("zoom") ? 1 : 0), true);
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
        JSONObject track = pen ? null : c.optJSONObject("path");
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
        if (handles != null) {
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < pointCount(); i++) {
                float xx = b.left + ((float) handles.optDouble(2 * i) + offset(true)) * b.width();
                float yy =
                        b.top + ((float) handles.optDouble(2 * i + 1) + offset(false)) * b.height();
                float rad = i == selectedHandle ? a.dp(6) : a.dp(4);
                p.setColor(0xe7081222);
                cv.drawCircle(xx, yy, rad + a.dp(1), p);
                p.setColor(
                        i == selectedHandle
                                ? 0xffdbff78
                                : i == 0
                                        ? 0xff71f2de
                                        : i == pointCount() - 1 ? TimelineUI.ORANGE : 0xffd5ecff);
                cv.drawCircle(xx, yy, rad, p);
            }
            cv.restore();
            return;
        }
        if (pen) {
            cv.restore();
            return;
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
        if (handles != null) return pointTouch(e, b);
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
        float[] points =
                MotionPaths.preset(
                        preset, a.project.data.optInt("width"), a.project.data.optInt("height"));
        for (int i = 0; i < points.length; i += 2)
            samples.add(new PointF(points[i], points[i + 1]));
        commitPath();
        samples.clear();
    }

    private void commitPath() {
        if (samples.size() < 2) return;
        JSONArray list = new JSONArray();
        float x = offset(true), y = offset(false);
        int width = a.project.data.optInt("width"), height = a.project.data.optInt("height");
        MotionRig.Pose transform =
                pen ? MotionRig.at(c, local(c, a.frame), a.project.fps, width, height, null) : null;
        if (pen && (Math.abs(transform.sx) < .001f || Math.abs(transform.sy) < .001f)) {
            a.message(
                    tr("Move to a frame with nonzero scale", "Выбери кадр с ненулевым масштабом"));
            return;
        }
        for (int i = 0; i < samples.size(); i++) {
            PointF pt = samples.get(i);
            float px = pt.x, py = pt.y;
            if (i > 0 && i < samples.size() - 1) {
                PointF prev = samples.get(i - 1), next = samples.get(i + 1);
                px = (prev.x + px * 2 + next.x) * .25f;
                py = (prev.y + py * 2 + next.y) * .25f;
            }
            if (pen) {
                float[] point =
                        MotionStroke.fromScreen(c, clock(), transform, width, height, px, py);
                px = point[0];
                py = point[1];
                x = y = 0;
            }
            list.put((Object) Math.max(-8, Math.min(8, px - x)));
            list.put((Object) Math.max(-8, Math.min(8, py - y)));
        }
        if (pen) {
            JSONObject art = c.optJSONObject("art");
            JSONArray lines = Timeline.list(art, "lines");
            if (lines.length() >= MotionStroke.LIMIT) {
                a.message(tr("24 strokes per layer", "До 24 штрихов на слой"));
                return;
            }
            lines.put(list);
            a.changed();
            int preview = art.optInt("delay") + art.optInt("intro") - 1;
            if (preview > clock() && !c.optBoolean("reverse") && !c.has("freeze")) {
                a.seek(start(c) + Math.min(len(c) - 1, preview - c.optInt("timeOffset")));
                a.strip.follow();
            }
            reload.run();
            return;
        }
        JSONObject route = child(c, "path");
        route.remove("knots");
        route.remove("smooth");
        route.remove("closed");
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
