package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.view.*;

import org.json.*;

import java.util.*;

final class TimelineMonitor extends View {
    final TimelineActivity host;
    final Path shape = new Path();
    final Matrix m = new Matrix();
    final RectF bounds = new RectF();
    final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final GestureDetector taps;
    Bitmap picture, audition;
    boolean direct;
    TimelineRegion region;
    CutFocus focus;
    MotionGizmo gizmo;
    WarpEditor warp;
    final StudioIcon addIcon = new StudioIcon(StudioIcon.Kind.NEW, TimelineActivity.MINT, 24);
    int mode; // 1 draw, 2 track, 3..5 scopes
    final ArrayList<PointF> points = new ArrayList<>();
    float targetX = -1, targetY;
    int targetFrame = -1;

    TimelineMonitor(TimelineActivity a) {
        super(a);
        host = a;
        taps =
                new GestureDetector(
                        a,
                        new GestureDetector.SimpleOnGestureListener() {
                            @Override
                            public boolean onDown(MotionEvent e) {
                                return true;
                            }

                            @Override
                            public boolean onDoubleTap(MotionEvent e) {
                                host.fullscreen();
                                return true;
                            }

                            @Override
                            public boolean onSingleTapConfirmed(MotionEvent e) {
                                return performClick();
                            }
                        });
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (host.project.clips.length() == 0) host.addMedia();
        else if (host.full || host.cut.active) host.toggle();
        else if (host.clip() != null) host.inspect();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (direct && audition==null && mode==0 && gizmo==null && focus==null && region==null && warp==null) return;
        canvas.drawColor(0xff07090c);
        int w = getWidth(), h = getHeight();
        if (host.project.clips.length() == 0) {
            float cy = h * .5f;
            int icon = host.dp(26), top = Math.max(host.dp(2), Math.round(cy - host.dp(35)));
            if (h > host.dp(79)) {
                addIcon.setBounds((w - icon) / 2, top, (w + icon) / 2, top + icon);
                addIcon.draw(canvas);
                cy += host.dp(13);
            }
            brush.setTextAlign(Paint.Align.CENTER);
            brush.setTypeface(TimelineUI.MEDIUM);
            brush.setColor(TimelineActivity.WHITE);
            brush.setTextSize(host.dp(15));
            canvas.drawText(tr("Add media", "Добавить медиа"), w * .5f, cy, brush);
            brush.setTypeface(Typeface.DEFAULT);
            brush.setColor(TimelineActivity.MUTED);
            brush.setTextSize(host.dp(11));
            if (cy + host.dp(20) < h)
                canvas.drawText(
                        tr("Video, graphics, photos or audio", "Видео, графика, фото или звук"),
                        w * .5f,
                        cy + host.dp(18),
                        brush);
            brush.setTextAlign(Paint.Align.LEFT);
            return;
        }
        Bitmap picture = audition == null ? this.picture : audition;
        if (picture == null) return;
        // Preserve the authored aspect even when a fractional size rounds to odd pixels.
        int pw = host.project.data.optInt("width", picture.getWidth());
        int ph = host.project.data.optInt("height", picture.getHeight());
        float s = Math.min(w / (float) pw, h / (float) ph);
        float l = (w - pw * s) / 2, top = (h - ph * s) / 2;
        bounds.set(l, top, w - l, h - top);
        brush.setColor(Color.WHITE);
        canvas.drawBitmap(picture, null, bounds, brush);
        if(focus!=null){focus.draw(canvas,bounds);return;}
        if(warp!=null){warp.draw(canvas,bounds);return;}
        if (gizmo != null) {
            gizmo.draw(canvas, bounds);
            return;
        }
        if (region != null) {
            region.draw(canvas, bounds);
            return;
        }
        if (mode >= 3) {
            scope(canvas, picture, mode);
            return;
        }
        JSONObject c = host.clip();
        if (mode == 0 || c == null) return;
        shape.rewind();
        float[] mask = polygon(c, local(c, host.frame) + c.optInt("timeOffset"));
        if (!points.isEmpty()) {
            for (int i = 0; i < points.size(); i++) {
                PointF p = points.get(i);
                if (i == 0) shape.moveTo(p.x, p.y);
                else shape.lineTo(p.x, p.y);
            }
        } else if (mask != null) {
            for (int i = 0; i < mask.length; i += 2) {
                if (i == 0) shape.moveTo(mask[i], mask[i + 1]);
                else shape.lineTo(mask[i], mask[i + 1]);
            }
        }
        shape.close();
        m.setScale(bounds.width(), bounds.height());
        m.postTranslate(l, top);
        shape.transform(m);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(host.dp(2));
        brush.setColor(0xff8af8c7);
        canvas.drawPath(shape, brush);
        if (mode == 2 && targetX >= 0) {
            float x = bounds.left + targetX * bounds.width(),
                    y = bounds.top + targetY * bounds.height(),
                    r = host.dp(14);
            brush.setColor(0xffffc67b);
            canvas.drawRect(x - r, y - r, x + r, y + r, brush);
            canvas.drawCircle(x, y, host.dp(3), brush);
        }
        brush.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if(focus!=null)return focus.touch(e,bounds);
        if(warp!=null)return warp.touch(e,bounds);
        if (gizmo != null) return gizmo.touch(e, bounds);
        if (region != null) return region.touch(e, bounds);
        if (mode != 1 && mode != 2) {
            taps.onTouchEvent(e);
            return true;
        }
        JSONObject c = host.clip();
        if (c == null || bounds.width() <= 0) return true;
        float x = clamp((e.getX() - bounds.left) / bounds.width()),
                y = clamp((e.getY() - bounds.top) / bounds.height());
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            if (!active(c, host.frame)) {
                host.message(tr("Move to the selected clip", "Перейди к выбранному клипу"));
                return false;
            }
            host.pause();
            points.clear();
            if (mode == 2) {
                targetX = x;
                targetY = y;
                targetFrame = host.frame;
            } else points.add(new PointF(x, y));
        } else if (e.getAction() == MotionEvent.ACTION_MOVE && mode == 1 && points.size() < 512) {
            if (points.isEmpty()
                    || Math.hypot(
                                    x - points.get(points.size() - 1).x,
                                    y - points.get(points.size() - 1).y)
                            > .006) points.add(new PointF(x, y));
        } else if (e.getAction() == MotionEvent.ACTION_UP && mode == 1) {
            if (points.size() >= 3) {
                int clock = local(c, host.frame) + c.optInt("timeOffset");
                key(list(c, "masks"), obj("frame", clock, "points", sample(points)));
                host.changed();
            }
            points.clear();
        } else if (e.getAction() == MotionEvent.ACTION_CANCEL) points.clear();
        invalidate();
        return true;
    }

    static JSONArray sample(List<PointF> points) {
        // Equal-distance resampling gives every hand-drawn key the same number of vertices.
        float[] distances = new float[points.size() + 1];
        int start = 0;
        for (int i = 0; i < points.size(); i++)
            if (points.get(i).y < points.get(start).y) start = i;
        Collections.rotate(points, -start);
        float area = 0;
        for (int i = 0; i < points.size(); i++) {
            PointF a = points.get(i), b = points.get((i + 1) % points.size());
            area += a.x * b.y - b.x * a.y;
        }
        if (area < 0) Collections.reverse(points.subList(1, points.size()));
        points.add(points.get(0));
        for (int i = 1; i < points.size(); i++) {
            PointF a = points.get(i - 1), b = points.get(i);
            distances[i] = distances[i - 1] + (float) Math.hypot(b.x - a.x, b.y - a.y);
        }
        JSONArray data = new JSONArray();
        int at = 1;
        for (int j = 0; j < 48; j++) {
            float d = j * distances[distances.length - 1] / 48;
            while (at < distances.length - 1 && distances[at] < d) at++;
            float t =
                    (d - distances[at - 1]) / Math.max(.00001f, distances[at] - distances[at - 1]);
            PointF a = points.get(at - 1), b = points.get(at);
            data.put((Object) (a.x + (b.x - a.x) * t));
            data.put((Object) (a.y + (b.y - a.y) * t));
        }
        return data;
    }

    private void scope(Canvas cv, Bitmap b, int kind) {
        int width = getWidth(), height = getHeight(), w = b.getWidth(), h = b.getHeight();
        int[] hist = new int[256];
        brush.setColor(0xd8070d16);
        cv.drawRect(0, 0, width, height, brush);
        brush.setStrokeWidth(1);
        brush.setColor(0xff364350);
        for (int i = 1; i < 4; i++) {
            cv.drawLine(0, i * height / 4f, width, i * height / 4f, brush);
            cv.drawLine(i * width / 4f, 0, i * width / 4f, height, brush);
        }
        int size = Math.min(width, height);
        if (kind == 5) {
            brush.setStyle(Paint.Style.STROKE);
            cv.drawCircle(width / 2f, height / 2f, size * .45f, brush);
            brush.setStyle(Paint.Style.FILL);
        }
        int stride = Math.max(1, Math.max(w, h) / 180);
        int[] line = new int[w];
        brush.setStrokeWidth(host.dp(1.4f));
        for (int y = 0; y < h; y += stride) {
            b.getPixels(line, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x += stride) {
                int p = line[x], r = p >> 16 & 255, g = p >> 8 & 255, blue = p & 255;
                int l = (54 * r + 183 * g + 19 * blue) >> 8;
                if (kind == 3) hist[l]++;
                if (kind == 4) {
                    brush.setColor(0x7093f4ca);
                    cv.drawPoint(
                            x * (float) width / w, height - 1 - l * (height - 2) / 255f, brush);
                }
                if (kind == 5) {
                    brush.setColor(p | 0xff000000);
                    cv.drawPoint(
                            width * .5f + size * (blue - l) / 490f,
                            height * .5f - size * (r - l) / 390f,
                            brush);
                }
            }
        }
        if (kind == 3) {
            int peak = 1;
            for (int v : hist) peak = Math.max(v, peak);
            brush.setColor(0xff9ce9d0);
            for (int i = 0; i < 256; i++)
                cv.drawRect(
                        i * width / 256f,
                        height - height * .9f * (float) Math.sqrt(hist[i] / (double) peak),
                        (i + 1) * width / 256f,
                        height,
                        brush);
        }
    }
}
