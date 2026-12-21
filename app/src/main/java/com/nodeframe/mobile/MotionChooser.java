package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.graphics.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import org.json.*;

import java.util.Arrays;
import java.util.function.IntConsumer;

/** Samples the same poses and curves as the renderer without accessing clip media. */
final class MotionChooser {
    enum Family {
        ENTER,
        EXIT,
        LOOP,
        PATH,
        EASE
    }

    private MotionChooser() {}

    static void ease(
            TimelineActivity a, String title, String active, boolean keys, IntConsumer select) {
        show(
                a,
                title,
                Family.EASE,
                MotionEase.labels(keys),
                Arrays.asList(MotionEase.KEYS).indexOf(active),
                select);
    }

    static void show(
            TimelineActivity a,
            String title,
            Family family,
            String[] names,
            int current,
            IntConsumer select) {
        a.pause();
        Sheet dialog = new Sheet(a, title, false);
        boolean animate = TimelineUI.motion(a);
        long opened = android.os.SystemClock.uptimeMillis();
        boolean off = family != Family.PATH && family != Family.EASE;
        if (off)
            dialog.add(
                    a.button(
                            names[0],
                            current == 0,
                            () -> {
                                dialog.dismiss();
                                select.accept(0);
                            }),
                    38);
        LinearLayout row = null;
        int first = off ? 1 : 0;
        for (int i = first; i < names.length; i++) {
            int which = i;
            if ((i - first) % 2 == 0) {
                row = a.layout(true);
                dialog.add(row, 89);
            }
            boolean active = i == current;
            LinearLayout panel = a.layout(false);
            panel.setBackground(ripple(a, active ? TINT : SOFT, 13));
            panel.setOnClickListener(
                    v -> {
                        dialog.dismiss();
                        select.accept(which);
                    });
            panel.setSelected(active);
            panel.setContentDescription(names[i]);
            panel.setClipToOutline(true);
            panel.addView(new Tile(a, family, i, animate, opened), -1, a.dp(58));
            TextView label = a.text((active ? "✓  " : "") + names[i], 11, active ? MINT : WHITE);
            label.setSingleLine();
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setTypeface(MEDIUM);
            label.setPadding(a.dp(3), 0, a.dp(3), a.dp(3));
            panel.addView(label, -1, a.dp(30));
            cell(a, row, panel, 89, 6);
        }
        if (row != null && row.getChildCount() == 1) cell(a, row, new Space(a), 89, 6);
        dialog.show();
        if (current > first + 3)
            dialog.body.post(() -> dialog.body.scrollTo(0, a.dp((current - first) / 2 * 94)));
    }

    private static final class Tile extends View {
        final TimelineActivity a;
        final Family family;
        final int index;
        final boolean animate;
        final long opened;
        final Rect visible = new Rect();
        final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path line = new Path();
        final JSONObject clip = obj("frames", 72);
        final float[] audio = {0, 0, 0};
        JSONArray points;
        int color;

        Tile(TimelineActivity a, Family family, int index, boolean animate, long opened) {
            super(a);
            this.a = a;
            this.family = family;
            this.index = index;
            this.animate = animate;
            this.opened = opened;
            color =
                    switch (family) {
                        case ENTER -> TEAL;
                        case EXIT -> ORANGE;
                        case LOOP -> LILAC;
                        case EASE, PATH -> MINT;
                    };
            switch (family) {
                case LOOP ->
                        put(
                                clip,
                                "loop",
                                obj(
                                        "style",
                                        MotionRig.STYLES[index],
                                        "rate",
                                        60d / 72,
                                        "strength",
                                        1.17));
                case ENTER, EXIT ->
                        put(
                                clip,
                                family == Family.ENTER ? "enter" : "exit",
                                obj("style", MotionRig.SIDES[index], "frames", 53));
                case PATH -> {
                    points = new JSONArray();
                    for (float v :
                            MotionPaths.preset(
                                    index,
                                    a.project.data.optInt("width"),
                                    a.project.data.optInt("height"))) points.put((Object) v);
                }
                default -> {}
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            line.rewind();
            if (points != null) {
                for (int i = 0; i < points.length(); i += 2) {
                    float x = w * (float) points.optDouble(i),
                            y = h * (float) points.optDouble(i + 1);
                    if (i == 0) line.moveTo(x, y);
                    else line.lineTo(x, y);
                }
            } else if (family == Family.EASE) {
                for (int i = 0; i <= 100; i++) {
                    float t = i * .01f;
                    if (i == 0) line.moveTo(px(t), py(t));
                    else line.lineTo(px(t), py(t));
                }
            }
        }

        float px(float t) {
            return getWidth() * (.13f + .74f * t);
        }

        float py(float t) {
            String key = MotionEase.KEYS[index];
            return getHeight()
                    * (.803f - .606f * Timeline.ease(key.equals("Bezier") ? "Smooth" : key, t));
        }

        @Override
        protected void onDraw(Canvas c) {
            if (!isShown()) return;
            if (animate && !getLocalVisibleRect(visible)) {
                if (isAttachedToWindow() && a.started && !a.destroyed) postInvalidateDelayed(250);
                return;
            }
            int w = getWidth(), h = getHeight();
            boolean live = animate && a.started && !a.destroyed;
            float progress =
                    live ? (android.os.SystemClock.uptimeMillis() - opened) % 1400 / 1400f : .46f;
            float radius = h * .211f;
            pen.setColor(0x488ba6c6);
            pen.setStrokeWidth(a.dp(1));
            if (family == Family.PATH || family == Family.EASE) {
                if (family == Family.EASE) c.drawLine(px(0), py(0), px(1), py(1), pen);
                pen.setStyle(Paint.Style.STROKE);
                pen.setStrokeWidth(a.dp(1.7f));
                pen.setColor(0xff81a5c1);
                c.drawPath(line, pen);
                float x, y;
                if (family == Family.PATH) {
                    float[] marker = MotionRig.point(points, progress, w, h);
                    x = w * marker[0];
                    y = h * marker[1];
                } else {
                    x = px(progress);
                    y = py(progress);
                }
                pen.setStyle(Paint.Style.FILL);
                pen.setColor(TEAL);
                c.drawCircle(x, y, h * .081f, pen);
            } else {
                audio[0] = (float) Math.pow(Math.max(0, MotionArt.cos(progress * 2)), 6);
                MotionRig.Pose pose =
                        MotionRig.at(clip, Math.round(progress * 71), 60, w, h, audio);
                pen.setStyle(Paint.Style.STROKE);
                c.drawRoundRect(
                        w * .5f - radius,
                        h * .5f - radius,
                        w * .5f + radius,
                        h * .5f + radius,
                        radius * .37f,
                        radius * .37f,
                        pen);
                int restore = c.save();
                pose.transform(c, w, h);
                c.translate(w * .5f, h * .5f);
                pen.setStyle(Paint.Style.FILL);
                pen.setColor(MotionArt.alpha(color, pose.opacity));
                c.drawRoundRect(
                        -radius, -radius, radius, radius, radius * .37f, radius * .37f, pen);
                pen.setColor(MotionArt.alpha(INK, pose.opacity));
                c.drawCircle(radius * .39f, -radius * .38f, .26f * radius, pen);
                c.restoreToCount(restore);
            }
            if (live) postInvalidateDelayed(44);
        }
    }
}
