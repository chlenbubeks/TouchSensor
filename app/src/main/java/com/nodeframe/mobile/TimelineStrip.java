package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.view.*;

import org.json.*;

import java.util.*;

/** Pinch around a frame, scroll in two axes, drag the body or either edge of a clip. */
final class TimelineStrip extends View {
    final TimelineActivity host;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float gutter, row, ruler, dp;
    float zoom, scroll, top, downX, downY, originY, originX;
    int action, from, to, oldIn, oldOffset, oldTrack;
    JSONObject hit;
    boolean moved, consumed;
    final ScaleGestureDetector scale;
    final Runnable hold = () -> held();

    TimelineStrip(TimelineActivity host) {
        super(host);
        this.host = host;
        dp = getResources().getDisplayMetrics().density;
        gutter = 44 * dp;
        row = 39 * dp;
        ruler = 25 * dp;
        zoom = 60 * dp / host.project.fps;
        scale =
                new ScaleGestureDetector(
                        host,
                        new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                            @Override
                            public boolean onScale(ScaleGestureDetector s) {
                                float center = Math.max(0, s.getFocusX() - gutter);
                                float anchor = (scroll + center) / zoom;
                                zoom =
                                        Math.max(
                                                .06f * dp / host.project.fps,
                                                Math.min(60 * dp, zoom * s.getScaleFactor()));
                                scroll = anchor * zoom - center;
                                clampView();
                                invalidate();
                                return true;
                            }
                        });
    }

    void clampView() {
        Timeline t = host.project;
        scroll =
                Math.max(
                        0,
                        Math.min(
                                scroll,
                                Math.max(
                                        0,
                                        (t.duration() + t.fps * 4f) * zoom
                                                - (getWidth() - gutter) * .6f)));
        top =
                Math.max(
                        0,
                        Math.min(
                                top,
                                Math.max(0, (t.video() + t.audio()) * row + ruler - getHeight())));
    }

    int lane(float y) {
        return Math.max(
                -host.project.audio(),
                Math.min(
                        host.project.video() - 1,
                        host.project.video() - 1 - (int) Math.floor((y + top - ruler) / row)));
    }

    float y(int lane) {
        return ruler + (host.project.video() - 1 - lane) * row - top;
    }

    float x(int frame) {
        return gutter + frame * zoom - scroll;
    }

    int at(float x) {
        return Math.min(MAX - 1, Math.max(0, Math.round((x - gutter + scroll) / zoom)));
    }

    void show(int lane) {
        float y = y(lane);
        if (y < ruler) top += y - ruler;
        else if (y + row > getHeight()) top += y + row - getHeight();
        clampView();
        invalidate();
    }

    void follow() {
        if (x(host.frame) > getWidth() - 12 * dp || x(host.frame) < gutter)
            scroll = host.frame * zoom - (getWidth() - gutter) * .22f;
        clampView();
        invalidate();
    }

    void fit() {
        zoom =
                Math.max(
                        .00001f,
                        Math.min(
                                40 * dp,
                                (getWidth() - gutter - 18 * dp)
                                        / (float) Math.max(1, host.project.duration())));
        scroll = 0;
        invalidate();
    }

    void text(Canvas cv, String str, float x, float y, int color, float size) {
        p.setTextSize(size * dp);
        p.setColor(color);
        cv.drawText(str, x, y, p);
    }

    @Override
    protected void onDraw(Canvas cv) {
        Timeline t = host.project;
        cv.drawColor(0xff11151a);
        clampView();
        int first = lane(ruler + 1), last = lane(getHeight());
        for (int i = first; i >= last; i--) {
            float py = y(i);
            p.setColor(i == host.lane ? 0xff222e38 : 0xff191e25);
            cv.drawRect(0, py, getWidth(), py + row - 1 * dp, p);
            text(
                    cv,
                    i < 0 ? "A" + (-i) : "V" + (i + 1),
                    9 * dp,
                    py + 24 * dp,
                    i == host.lane ? 0xff90f3d1 : 0xff9ca9b9,
                    12);
        }
        cv.save();
        cv.clipRect(gutter, ruler, getWidth(), getHeight());
        p.setColor(0xff39434c);
        cv.drawLine(gutter, 0, gutter, getHeight(), p);
        JSONObject selectedClip = host.clip();
        for (int j = 0; j < t.clips.length(); j++) {
            JSONObject c = t.clips.optJSONObject(j);
            float left = x(start(c)),
                    right = x(end(c)),
                    py = y(track(c)) + 2 * dp,
                    bottom = py + row - 5 * dp;
            if (right < gutter || left > getWidth() || bottom < ruler || py > getHeight()) continue;
            boolean selected = selectedClip == c, a = track(c) < 0;
            int color =
                    a ? 0xff235247 : c.optString("kind").equals("adjust") ? 0xff584566 : 0xff2c456c;
            float l = Math.max(-100 * dp, left),
                    r = Math.min(getWidth() + 100 * dp, Math.max(left + dp, right));
            p.setColor(color);
            cv.drawRoundRect(l, py, r - 1, bottom, 6 * dp, 6 * dp, p);
            cv.save();
            cv.clipRect(l, py, r, bottom);
            if (a) {
                TimelineAudio.Sound snd = host.sound.get(c);
                if (snd != null) {
                    p.setColor(0xff89e7c3);
                    p.setStrokeWidth(dp);
                    for (float col = Math.max(gutter, left);
                            col < Math.min(getWidth(), right);
                            col += dp * 1.6f) {
                        int frame = source(c, at(col));
                        long sample = (long) frame * TimelineAudio.RATE / t.fps;
                        int span = Math.min(64, Math.max(1, (int) (100 * dp / (t.fps * zoom))));
                        float level = 0;
                        for (int s = 0; s < span; s++)
                            level =
                                    Math.max(
                                            level,
                                            snd.level(0, (int) sample + s * TimelineAudio.STEP));
                        float h = dp * (1 + 9 * level);
                        cv.drawLine(col, py + 22 * dp - h, col, py + 22 * dp + h, p);
                    }
                }
            }
            String prefix =
                    c.has("transition")
                            ? "◇  "
                            : c.optBoolean("reverse") ? "←  " : c.has("freeze") ? "Ⅱ  " : "";
            text(
                    cv,
                    prefix + c.optString("name"),
                    Math.max(l, gutter) + 7 * dp,
                    py + (a ? 12 : 21) * dp,
                    0xffedf6ff,
                    11);
            if (!a && c.optJSONArray("fx").length() > 0) {
                p.setColor(0xff9fbdff);
                cv.drawRect(l + 4 * dp, bottom - 4 * dp, r - 4 * dp, bottom - 2 * dp, p);
            }
            cv.restore();
            if (selected) {
                p.setColor(0xffa1ffda);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.6f * dp);
                cv.drawRoundRect(l + dp, py + dp, r - dp, bottom - dp, 6 * dp, 6 * dp, p);
                p.setStyle(Paint.Style.FILL);
                if (right - left > 36 * dp) {
                    cv.drawRect(l + 4 * dp, py + 10 * dp, l + 5.6f * dp, bottom - 10 * dp, p);
                    cv.drawRect(r - 5 * dp, py + 10 * dp, r - 3.4f * dp, bottom - 10 * dp, p);
                }
            }
        }
        cv.restore();
        p.setColor(0xff13181e);
        cv.drawRect(0, 0, getWidth(), ruler, p);
        text(cv, tr("Fit", "Всё"), 9 * dp, 17 * dp, 0xff96ebcd, 12);
        cv.save();
        cv.clipRect(gutter, 0, getWidth(), getHeight());
        long unit = 1;
        while (unit * zoom < 62 * dp && unit < MAX) unit *= 2;
        if (unit > t.fps) unit = ((unit + t.fps - 1) / t.fps) * t.fps;
        for (long f = at(gutter) / unit * unit; f <= at(getWidth()); f += unit) {
            float at = x((int) f);
            text(cv, t.time((int) f), at + 4 * dp, 16 * dp, 0xff9ca9b6, 10);
            p.setColor(0xff333b46);
            p.setStrokeWidth(1);
            cv.drawLine(at, 5 * dp, at, getHeight(), p);
        }
        for (int i = 0; i < t.markers.length(); i++) {
            JSONObject m = t.markers.optJSONObject(i);
            float xx = x(m.optInt("at"));
            if (xx < gutter - 60 * dp || xx > getWidth()) continue;
            int color = m.optInt("color");
            p.setColor(color);
            cv.drawCircle(xx, ruler - 4 * dp, 4 * dp, p);
            p.setColor((color & 0xffffff) | 0x66000000);
            cv.drawLine(xx, ruler, xx, getHeight(), p);
            if (!m.optBoolean("beat"))
                text(cv, m.optString("name"), xx + 5 * dp, ruler - 1 * dp, color, 10);
        }
        float line = x(host.frame);
        p.setColor(0xffa3ffdc);
        p.setStrokeWidth(1.5f * dp);
        cv.drawLine(line, 2 * dp, line, getHeight(), p);
        cv.drawRoundRect(line - 5 * dp, dp, line + 5 * dp, 8 * dp, 3 * dp, 3 * dp, p);
        cv.restore();
    }

    void held() {
        if (moved || consumed) return;
        consumed = true;
        if (downY < ruler) {
            host.seek(at(downX));
            host.markerAt(host.frame);
            return;
        }
        if (hit != null) {
            host.seek(Math.max(start(hit), Math.min(end(hit) - 1, at(downX))));
            host.select(hit);
            host.contextMenu();
        } else host.addMedia();
    }

    void cancelDrag() {
        if (hit == null || !moved) return;
        put(hit, "start", from);
        put(hit, "in", oldIn);
        put(hit, "timeOffset", oldOffset);
        put(hit, "frames", to - from);
        put(hit, "track", oldTrack);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scale.onTouchEvent(e);
        float px = e.getX(), py = e.getY();
        int what = e.getActionMasked();
        if (e.getPointerCount() > 1 || what == MotionEvent.ACTION_POINTER_DOWN) {
            if (!consumed) cancelDrag();
            removeCallbacks(hold);
            consumed = true;
            invalidate();
            return true;
        }
        if (what == MotionEvent.ACTION_DOWN) {
            host.pause();
            consumed = moved = false;
            downX = px;
            downY = py;
            originX = scroll;
            originY = top;
            action = py < ruler ? 1 : 0;
            hit = null;
            if (action == 0) {
                host.lane = lane(py);
                if (px >= gutter)
                    for (int j = host.project.clips.length() - 1; j >= 0; j--) {
                        JSONObject c = host.project.clips.optJSONObject(j);
                        if (host.lane == track(c) && px >= x(start(c)) && px <= x(end(c))) {
                            hit = c;
                            from = start(c);
                            to = end(c);
                            oldIn = c.optInt("in");
                            oldTrack = track(c);
                            oldOffset = c.optInt("timeOffset");
                            action =
                                    len(c) * zoom > 36 * dp && px - x(from) < 12 * dp
                                            ? 2
                                            : len(c) * zoom > 36 * dp && x(to) - px < 12 * dp
                                                    ? 3
                                                    : 4;
                            break;
                        }
                    }
            }
            postDelayed(hold, 480);
        } else if (!consumed && what == MotionEvent.ACTION_MOVE) {
            float dx = px - downX, dy = py - downY;
            if (!moved && Math.hypot(dx, dy) < 5 * dp) return true;
            removeCallbacks(hold);
            moved = true;
            if (action == 1) host.seek(at(px));
            else if (action == 0) {
                scroll = originX - dx;
                top = originY - dy;
                clampView();
            } else {
                int delta = Math.round(dx / zoom);
                cancelDrag();
                if (action == 4) {
                    int target = lane(py);
                    if ((oldTrack >= 0) != (target >= 0)) target = oldTrack;
                    int pos = Math.max(0, Math.min(MAX - len(hit), from + delta));
                    if (host.snap) pos = snap(pos, target);
                    put(hit, "track", target);
                    put(hit, "start", pos);
                } else if (action == 2)
                    trim(hit, Math.min(to - 1, Math.max(from, from + delta)), to);
                else trim(hit, from, Math.max(from + 1, Math.min(to, to + delta)));
            }
        } else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(hold);
            if (consumed) return true;
            if (what == MotionEvent.ACTION_CANCEL) {
                cancelDrag();
                invalidate();
                return true;
            }
            if (moved && hit != null) {
                if (host.project.free(hit, track(hit), start(hit), len(hit)) != start(hit))
                    cancelDrag();
                host.select(hit);
                host.changed();
            } else if (!moved) {
                if (px < gutter && action == 1) fit();
                else if (action == 1) {
                    for (int i = 0; i < host.project.markers.length(); i++) {
                        JSONObject m = host.project.markers.optJSONObject(i);
                        if (Math.abs(x(m.optInt("at")) - px) < 8 * dp) {
                            host.seek(m.optInt("at"));
                            host.marker(m);
                            return true;
                        }
                    }
                    host.seek(at(px));
                } else if (hit != null) {
                    host.seek(Math.min(end(hit) - 1, at(px)));
                    host.select(hit);
                } else {
                    host.deselect();
                    if (px > gutter) host.seek(at(px));
                }
                performClick();
            }
        }
        invalidate();
        return true;
    }

    private int snap(int pos, int target) {
        int best = pos;
        float d = 9 * dp / zoom;
        for (JSONObject c : host.project.ordered())
            if (c != hit && track(c) == target) {
                for (int a : new int[] {end(c), start(c) - len(hit)})
                    if (a >= 0 && Math.abs(a - pos) < d) {
                        d = Math.abs(a - pos);
                        best = a;
                    }
            }
        return best;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
