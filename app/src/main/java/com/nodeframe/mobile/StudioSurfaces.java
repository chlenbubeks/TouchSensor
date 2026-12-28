package com.nodeframe.mobile;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.view.View;
import android.widget.*;

/** Chrome lives outside the preview. Never tint the film, waveform or export pixels. */
final class StudioSurfaces {
    private StudioSurfaces() {}

    static GradientDrawable plate(int base, float radius, int stroke, int width) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(base);
        bg.setCornerRadius(radius);
        if (stroke != 0) bg.setStroke(Math.max(1, width), stroke);
        return bg;
    }

    static void describe(View v, String name) {
        v.setContentDescription(name);
        v.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 26) v.setTooltipText(name);
    }

    static void scrub(SeekBar s, int accent, int track, int ring) {
        float d = s.getResources().getDisplayMetrics().density;
        GradientDrawable knob = plate(accent, 10 * d, ring, Math.round(1.5f * d));
        int size = Math.round(13 * d);
        knob.setSize(size, size);
        s.setSplitTrack(false);
        s.setThumb(knob);
        s.setThumbOffset(size / 2);
        s.setProgressTintList(ColorStateList.valueOf(accent));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(track));
    }

    /** Compact original artwork for the two creation actions, drawn at display resolution. */
    static final class Blueprint extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int fill, tint;
        private final boolean film;
        private final float radius;
        private int opacity = 255;

        Blueprint(boolean film, boolean light, float radius) {
            this.film = film;
            this.radius = radius;
            fill = film ? (light ? 0xffe2e8ff : 0xff212d4a) : (light ? 0xffccf2e7 : 0xff123c35);
            tint = film ? (light ? 0xff33488a : 0xffaac5ff) : (light ? 0xff006249 : 0xff7cf0c8);
        }

        @Override
        public void draw(Canvas c) {
            Rect r = getBounds();
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            p.setAlpha(opacity);
            c.drawRoundRect(r.left, r.top, r.right, r.bottom, radius, radius, p);
            if (r.height() < 1 || r.width() < 3.65f * r.height()) return;
            int save = c.save();
            float k = r.height() / 48f;
            c.translate(r.right - 74 * k, r.top);
            c.scale(k, k);
            p.setColor(tint);
            if (film) {
                for (int i = 0; i < 18; i++) {
                    float height =
                            (float)
                                    (7
                                            + 20
                                                    * Math.pow(Math.sin(.42 * i + .4), 2)
                                                    * (.6 + .4 * Math.cos(.22 * i)));
                    float x = 3.4f * i + 4;
                    p.setAlpha(opacity * (48 + 6 * i) / 255);
                    c.drawRoundRect(x, 24 - height / 2, x + 2, 24 + height / 2, 1, 1, p);
                }
                p.setAlpha(opacity * 4 / 5);
                c.drawRect(43, 9, 44.5f, 39, p);
                path.rewind();
                path.moveTo(40, 8);
                path.lineTo(47.5f, 8);
                path.lineTo(43.75f, 14);
                path.close();
                c.drawPath(path, p);
            } else {
                p.setStrokeWidth(1.4f);
                p.setStyle(Paint.Style.STROKE);
                for (int i = 0; i < 4; i++) {
                    p.setAlpha(opacity * (55 + 33 * i) / 255);
                    path.rewind();
                    path.moveTo(6, 32 - i * 4);
                    path.cubicTo(32, 32 - i * 4, 32, 12 + i * 7, 60, 12 + i * 7);
                    c.drawPath(path, p);
                }
                p.setStyle(Paint.Style.FILL);
                p.setAlpha(opacity);
                c.drawCircle(6, 20, 2.4f, p);
                c.drawCircle(60, 12, 2.4f, p);
                c.drawCircle(60, 33, 2.4f, p);
            }
            c.restoreToCount(save);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public void setAlpha(int a) {
            opacity = a;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter f) {
            p.setColorFilter(f);
            invalidateSelf();
        }
    }
}
