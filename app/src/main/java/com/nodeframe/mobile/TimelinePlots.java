package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.view.*;

import org.json.*;

import java.util.*;

final class TimelinePlots {
    private abstract static class Plot extends View {
        final TimelineActivity a;
        final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float pad;

        Plot(TimelineActivity a) {
            super(a);
            this.a = a;
            pad = a.dp(11);
            setBackground(a.rounded(0xff0d1117, 14));
        }

        void grid(Canvas cv) {
            pen.setColor(0xff2a353f);
            pen.setStrokeWidth(1);
            for (int i = 0; i < 5; i++) {
                cv.drawLine(x(i / 4f), pad, x(i / 4f), getHeight() - pad, pen);
                cv.drawLine(pad, y(i / 4f), getWidth() - pad, y(i / 4f), pen);
            }
        }

        float x(float t) {
            return pad + t * (getWidth() - 2 * pad);
        }

        float y(float v) {
            return getHeight() - pad - v * (getHeight() - 2 * pad);
        }

        float nx(float p) {
            return clamp((p - pad) / (getWidth() - 2 * pad));
        }

        float ny(float p) {
            return clamp((getHeight() - pad - p) / (getHeight() - 2 * pad));
        }

        void point(Canvas cv, float x, float y, int color) {
            pen.setColor(color);
            pen.setStyle(Paint.Style.FILL);
            cv.drawCircle(x, y, a.dp(5), pen);
            pen.setColor(0xff15181b);
            cv.drawCircle(x, y, a.dp(2), pen);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
                a.pause();
            }
            if (e.getAction() == MotionEvent.ACTION_DOWN
                    || e.getAction() == MotionEvent.ACTION_MOVE) {
                update(e.getX(), e.getY(), e.getAction() == MotionEvent.ACTION_DOWN);
                invalidate();
                a.edited();
            } else if (e.getAction() == MotionEvent.ACTION_UP
                    || e.getAction() == MotionEvent.ACTION_CANCEL) {
                a.changed();
                getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
            }
            return true;
        }

        abstract void update(float x, float y, boolean down);

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    static final class Wheel extends Plot {
        final JSONObject grade;
        final String k;
        final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int[] palette = new int[13];
        float r;

        Wheel(TimelineActivity a, JSONObject grade, String key) {
            super(a);
            this.grade = grade;
            k = key;
            for (int i = 0; i <= 12; i++)
                palette[i] = Color.HSVToColor(new float[] {(i * 30) % 360, .78f, .99f});
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            r = Math.max(1, Math.min(w, h) * .5f - pad);
            fill.setShader(new SweepGradient(w * .5f, h * .5f, palette, null));
            pen.setShader(
                    new RadialGradient(
                            w * .5f, h * .5f, r, 0xffd7e1ea, 0x00b2b6bf, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() * .5f, cy = getHeight() * .5f;
            cv.drawCircle(cx, cy, r, fill);
            cv.drawCircle(cx, cy, r, pen);
            line.setColor(0x50555a63);
            cv.drawLine(cx - r, cy, cx + r, cy, line);
            cv.drawLine(cx, cy - r, cx, cy + r, line);
            float x = cx + f(grade, k + "X", 0) * r, y = cy + f(grade, k + "Y", 0) * r;
            line.setColor(Color.BLACK);
            cv.drawCircle(x, y, a.dp(7), line);
            line.setColor(Color.WHITE);
            cv.drawCircle(x, y, a.dp(5), line);
        }

        void update(float x, float y, boolean down) {
            float u = (x - getWidth() / 2f) / r,
                    v = (y - getHeight() / 2f) / r,
                    d = Math.max(1f, (float) Math.hypot(u, v));
            put(grade, k + "X", u / d);
            put(grade, k + "Y", v / d);
        }
    }

    static final class Tone extends Plot {
        final JSONObject g;
        final String k;
        int point;
        final int color;

        Tone(TimelineActivity a, JSONObject g, int index) {
            super(a);
            this.g = g;
            k = TimelineGrade.RGB[index];
            color = new int[] {0xffe2efef, 0xffff8999, 0xff8af8b0, 0xff8badff}[index];
        }

        @Override
        protected void onDraw(Canvas cv) {
            grid(cv);
            for (int j = 0; j < 5; j++) {
                float at = x(j * .25f), level = y(f(g, k + j, j * .25f));
                pen.setColor(color);
                pen.setStrokeWidth(a.dp(2));
                if (j < 4)
                    cv.drawLine(
                            at,
                            level,
                            x((j + 1) * .25f),
                            y(f(g, k + (j + 1), (j + 1) * .25f)),
                            pen);
                point(cv, at, level, color);
            }
        }

        void update(float x, float y, boolean down) {
            if (down) point = Math.round(nx(x) * 4);
            put(g, k + point, ny(y));
        }
    }

    static final class Curve extends Plot {
        private final java.util.TreeMap<Integer,JSONObject> positions=new java.util.TreeMap<>();
        private void reindex(){
            positions.clear();
            for(int i=0;i<keys.length();i++){
                JSONObject key=keys.optJSONObject(i);
                positions.put(key.optInt("frame"),key);
            }
        }
        private JSONObject adjacent(int frame,boolean back){
            var entry=back?positions.lowerEntry(frame):positions.higherEntry(frame);
            return entry==null?null:entry.getValue();
        }

        private static final String[] HANDLES = {"in", "out"};
        private static final String[] TARGETS = {"value", "in", "out"};
        private final Path path = new Path();
        final JSONArray keys;
        final int start, range, last;
        float min, max;
        JSONObject held;
        String handle;

        Curve(TimelineActivity host, JSONArray keys, int offset, int range, float min, float max) {
            super(host);
            this.keys = keys;
            reindex();
            this.min = min;
            this.max = max;
            start = offset;
            last = Math.max(0, range - 1);
            this.range = Math.max(1, last);
            for (int i = 0; i < keys.length(); i++) {
                JSONObject k = keys.optJSONObject(i);
                for (String property : TARGETS) {
                    if (!k.has(property)) continue;
                    float v = f(k, property, 0);
                    this.min = Math.min(this.min, v);
                    this.max = Math.max(this.max, v);
                }
            }
            if (this.max <= this.min) this.max = this.min + 1;
        }

        float xKey(JSONObject k) {
            return x((k.optInt("frame") - start) / (float) range);
        }

        float yKey(JSONObject k, String name) {
            return y((f(k, name, f(k, "value", 0)) - min) / (max - min));
        }

        float handleX(JSONObject k, String name) {
            if ("value".equals(name)) return xKey(k);
            int at = k.optInt("frame");
            JSONObject n=adjacent(at,"in".equals(name));
            return n == null ? xKey(k) : xKey(k) + (xKey(n) - xKey(k)) * MotionEase.weight(k, name);
        }

        boolean visible(JSONObject k, String handle) {
            if ("value".equals(handle)) return true;
            JSONObject a = "in".equals(handle) ? adjacent(k.optInt("frame"),true) : k;
            return a != null
                    && "Bezier".equals(a.optString("shape"))
                    && handleX(k, handle) != xKey(k);
        }

        @Override
        protected void onDraw(Canvas cv) {
            grid(cv);
            if(a.clip()!=null&&a.project.data.has("beatGrid")){
                int begin=Timeline.start(a.clip());
                a.displayBeats().visit(begin,begin+last,a.dp(5)*range/(float)Math.max(1,getWidth()),(at,n)->{
                    float xx=x((at-begin)/(float)range);
                    pen.setColor(n==2?0x9986ffcd:0x5486ffcd);
                    cv.drawLine(xx,pad,xx,getHeight()-pad,pen);
                });
            }
            path.rewind();
            for (int j = 0; j <= 150; j++) {
                float t = j / 150f, v = curve(keys, start + range * t, min);
                if (j == 0) path.moveTo(x(t), y((v - min) / (max - min)));
                else path.lineTo(x(t), y((v - min) / (max - min)));
            }
            pen.setColor(TimelineActivity.MINT);
            pen.setStrokeWidth(a.dp(2));
            pen.setStyle(Paint.Style.STROKE);
            cv.drawPath(path, pen);
            pen.setStyle(Paint.Style.FILL);
            for (int i = 0; i < keys.length(); i++) {
                JSONObject k = keys.optJSONObject(i);
                float x = xKey(k), y = yKey(k, "value");
                for (String n : HANDLES)
                    if (visible(k, n)) {
                        float hx = handleX(k, n), hy = yKey(k, n);
                        pen.setColor(0xffffc173);
                        cv.drawLine(x, y, hx, hy, pen);
                        point(cv, hx, hy, 0xffffc173);
                    }
                point(cv, x, y, TimelineActivity.MINT);
            }
            if (a.clip() != null) {
                float at = x(local(a.clip(), a.frame) / (float) range);
                pen.setColor(Color.WHITE);
                pen.setStrokeWidth(1);
                cv.drawLine(at, pad, at, getHeight() - pad, pen);
            }
        }

        void update(float x, float y, boolean down) {
            int frame = BeatGrid.snapKey(a.project,a.clip(),start + Math.round(nx(x) * last));
            float v = min + ny(y) * (max - min);
            if (down) {
                held = null;
                handle = "value";
                double best = a.dp(16);
                for (int i = 0; i < keys.length(); i++) {
                    JSONObject k = keys.optJSONObject(i);
                    for (String h : TARGETS)
                        if (visible(k, h)) {
                            double dist = Math.hypot(handleX(k, h) - x, yKey(k, h) - y);
                            if (dist < best) {
                                held = k;
                                handle = h;
                                best = dist;
                            }
                        }
                }
                if (held == null) {
                    held = obj("frame", frame, "value", v, "shape", "Smooth");
                    key(keys, held);
                } else {
                    if (a.clip() != null) {
                        a.seek(start(a.clip()) + held.optInt("frame") - start);
                        a.strip.follow();
                    }
                    return;
                }
            }
            if ("value".equals(handle)) {
                boolean occupied = false;
                for (int i = 0; i < keys.length(); i++)
                    if (keys.optJSONObject(i) != held
                            && keys.optJSONObject(i).optInt("frame") == frame) occupied = true;
                if (!occupied) put(held, "frame", frame);
                if (a.clip() != null) {
                    a.seek(start(a.clip()) + held.optInt("frame") - start);
                    a.strip.follow();
                }
            }
            if (!"value".equals(handle)) {
                int at = held.optInt("frame");
                boolean incoming = "in".equals(handle);
                JSONObject neighbor = incoming ? around(keys, at - 1)[0] : around(keys, at)[1];
                if (neighbor != null) {
                    float distance = xKey(neighbor) - xKey(held);
                    if (Math.abs(distance) > .0001f)
                        put(
                                held,
                                incoming ? "inTime" : "outTime",
                                Math.max(.028f, Math.min(.972f, (x - xKey(held)) / distance)));
                }
            }
            put(held, handle, v);
            if("value".equals(handle))reindex();
        }
    }
}
