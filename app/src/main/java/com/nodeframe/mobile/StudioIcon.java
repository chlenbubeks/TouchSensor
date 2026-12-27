package com.nodeframe.mobile;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Small, resolution-independent line icons, drawn in a 24-unit square. */
final class StudioIcon extends Drawable {
    enum Kind {
        BRAND,
        PROJECTS,
        PLUGINS,
        SETTINGS,
        NEW,
        IMPORT,
        HOME,
        SLIDERS,
        EXPORT,
        RECORD,
        THEME,
        PREVIEW,
        FIT,
        OVERLAY,
        FOLDER,
        NEXT,
        DOWN,
        CLOSE,
        CHECK,
        SEARCH,
        INFO,
        TRASH,
        KEY,
        SPARK,
        MONTAGE,
        TOP,
        MATH,
        AUDIO,
        GEO,
        MORE,
        GRID,
        PLAY,
        PAUSE,
        UNDO,
        REDO,
        BACK,
        PLUS,
        HISTORY,
        SPLIT,
        TRANSITION,
        WHEELS,
        MOTION,
        MASK,
        MARKER,
        LAYERS,
        ADVANCE,
        REWIND,
        SNAP,
        STAR,
        BAR,
        CLIP,
        EYE,
        COPY,
        CLOCK,
        MAGIC,
        SWATCH,
        MUSIC,
        PHONE,
        LOOP,
        VELOCITY,
        PULSE,
        SHAKE,
        ROTATE,
        SCAN,
        GRIP
    }

    private final Kind kind;
    private final int iconSize;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();

    StudioIcon(Kind kind, int color, int size) {
        this.kind = kind;
        this.iconSize = size;
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(1.75f);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setColor(color);
        setBounds(0, 0, size, size);
    }

    @Override
    public int getIntrinsicWidth() {
        return iconSize;
    }

    @Override
    public int getIntrinsicHeight() {
        return iconSize;
    }

    private void path(Canvas canvas, float... pairs) {
        line.rewind();
        line.moveTo(pairs[0], pairs[1]);
        for (int i = 2; i < pairs.length; i += 2) line.lineTo(pairs[i], pairs[i + 1]);
        canvas.drawPath(line, pen);
    }

    private void box(Canvas c, float x, float y, float w, float h, float radius) {
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, pen);
    }

    private void dot(Canvas c, float x, float y, float radius) {
        pen.setStyle(Paint.Style.FILL);
        c.drawCircle(x, y, radius, pen);
        pen.setStyle(Paint.Style.STROKE);
    }

    @Override
    public void draw(Canvas c) {
        int save = c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        switch (kind) {
            case BACK -> path(c, 15, 5, 8, 12, 15, 19);
            case PLUS -> {
                c.drawLine(4, 12, 20, 12, pen);
                c.drawLine(12, 4, 12, 20, pen);
            }
            case HISTORY, CLOCK -> {
                if (kind == Kind.HISTORY) {
                    c.drawArc(3, 3, 21, 21, 216, 304, false, pen);
                    path(c, 3, 3, 3, 9, 9, 9);
                } else c.drawCircle(12, 12, 9, pen);
                path(c, 12, 7, 12, 12, 16, 14);
            }
            case SPLIT -> {
                c.drawCircle(6, 6, 3, pen);
                c.drawCircle(6, 18, 3, pen);
                path(c, 8.5f, 7.8f, 20.5f, 20);
                path(c, 8, 16, 12, 12);
                path(c, 15, 9, 20, 4);
            }
            case TRANSITION -> {
                box(c, 2, 5, 20, 14, 3);
                path(c, 4, 7, 12, 12, 4, 17);
                path(c, 20, 7, 12, 12, 20, 17);
            }
            case WHEELS -> {
                c.drawCircle(12, 8, 5.4f, pen);
                c.drawCircle(7.7f, 15, 5.4f, pen);
                c.drawCircle(16.3f, 15, 5.4f, pen);
            }
            case MOTION -> {
                box(c, 3, 15, 5, 5, 1);
                box(c, 16, 3, 5, 5, 1);
                line.rewind();
                line.moveTo(5.5f, 15);
                line.cubicTo(5.5f, 7, 18, 17, 18, 8);
                c.drawPath(line, pen);
            }
            case MASK -> {
                path(c, 5, 6, 18, 4, 20, 17, 7, 20, 5, 6);
                dot(c, 5, 6, 2.6f);
                dot(c, 18, 4, 2.6f);
                dot(c, 20, 17, 2.6f);
                dot(c, 7, 20, 2.6f);
            }
            case MARKER -> path(c, 6, 21, 6, 3, 18, 3, 18, 21, 12, 16, 6, 21);
            case LAYERS -> {
                path(c, 2, 8, 12, 3, 22, 8, 12, 13, 2, 8);
                path(c, 2, 12, 12, 17, 22, 12);
                path(c, 2, 16, 12, 21, 22, 16);
            }
            case ADVANCE, REWIND -> {
                if (kind == Kind.REWIND) c.scale(-1, 1, 12, 12);
                path(c, 5, 5, 14, 12, 5, 19, 5, 5);
                c.drawLine(18, 5, 18, 19, pen);
            }
            case SNAP -> {
                path(c, 4, 13, 4, 4, 9, 4, 9, 13);
                path(c, 15, 13, 15, 4, 20, 4, 20, 13);
                c.drawArc(4, 5, 20, 21, 0, 180, false, pen);
                c.drawArc(9, 10, 15, 16, 0, 180, false, pen);
                c.drawLine(4, 8, 9, 8, pen);
                c.drawLine(15, 8, 20, 8, pen);
            }
            case STAR ->
                    path(
                            c, 12, 2, 15, 8, 22, 9, 17, 14, 18, 21, 12, 17.7f, 6, 21, 7, 14, 2, 9,
                            9, 8, 12, 2);
            case BAR -> {
                c.drawLine(5, 18, 5, 12, pen);
                c.drawLine(12, 18, 12, 8, pen);
                c.drawLine(19, 18, 19, 4, pen);
            }
            case CLIP -> {
                box(c, 2, 4, 20, 16, 3);
                path(c, 10, 8, 16, 12, 10, 16, 10, 8);
            }
            case EYE -> {
                line.rewind();
                line.moveTo(2, 12);
                line.cubicTo(8, 3, 16, 3, 22, 12);
                line.cubicTo(16, 21, 8, 21, 2, 12);
                c.drawPath(line, pen);
                c.drawCircle(12, 12, 3, pen);
            }
            case COPY -> {
                box(c, 7, 7, 14, 14, 3);
                path(c, 3, 16, 3, 4, 4, 3, 16, 3);
            }
            case MAGIC -> {
                path(c, 3, 17, 16, 4, 20, 8, 7, 21, 3, 17);
                path(c, 12, 8, 16, 12);
                path(c, 6, 3, 6, 9);
                path(c, 3, 6, 9, 6);
                dot(c, 19, 17, 1.5f);
            }
            case SWATCH -> {
                box(c, 3, 3, 18, 18, 5);
                c.drawCircle(12, 12, 4, pen);
            }
            case MUSIC -> {
                path(c, 8, 17, 8, 6, 20, 3, 20, 15);
                path(c, 8, 10, 20, 7);
                dot(c, 5.8f, 18, 3);
                dot(c, 17.8f, 15, 3);
            }
            case PHONE -> {
                box(c, 6, 2, 12, 20, 3);
                path(c, 10.5f, 18.6f, 13.5f, 18.6f);
                path(c, 9.5f, 13, 14.5f, 8);
                path(c, 9.5f, 9, 10, 9);
                path(c, 14, 12, 14.5f, 12);
            }
            case LOOP -> {
                path(c, 3, 10, 3, 7, 5, 5, 20, 5, 17, 2);
                path(c, 20, 5, 17, 8);
                path(c, 21, 14, 21, 17, 19, 19, 4, 19, 7, 22);
                path(c, 4, 19, 7, 16);
            }
            case VELOCITY -> {
                line.rewind();
                line.moveTo(2, 17);
                line.cubicTo(9, 17, 6, 5, 11, 5);
                line.cubicTo(16, 5, 12, 17, 22, 17);
                c.drawPath(line, pen);
                c.drawCircle(11, 5, 2, pen);
            }
            case ROTATE -> {
                c.save(); c.rotate(36,12,12);
                c.drawRoundRect(7.8f,5,16.2f,19,2,2,pen);
                c.restore();
                c.drawArc(1.5f,1.5f,22.5f,22.5f,190,68,false,pen);
                path(c,1.1f,6,1.5f,10,5.5f,9);
                c.drawArc(1.5f,1.5f,22.5f,22.5f,10,68,false,pen);
                path(c,22.9f,18,22.5f,14,18.5f,15);
            }
            case SHAKE -> {
                c.save();
                c.rotate(-12,12,12);
                c.drawRoundRect(6,5,18,19,3,3,pen);
                path(c, 9.5f,13,11.5f,10,13,14,15,11);
                c.restore();
                path(c,3,8,2,12,4,16);
                path(c,20,7,22,11,21,15);
            }
            case PULSE -> path(c, 2, 12, 5, 12, 8, 6, 12, 19, 16, 3, 19, 12, 22, 12);
            case SCAN -> {
                path(c, 3, 9, 3, 4, 8, 4);
                path(c, 21, 9, 21, 4, 16, 4);
                path(c, 3, 15, 3, 20, 8, 20);
                path(c, 21, 15, 21, 20, 16, 20);
                c.drawCircle(12, 12, 3.5f, pen);
            }
            case GRIP -> {
                for (int i = 0; i < 3; i++) {
                    dot(c, 9, 6 + 6 * i, 1.45f);
                    dot(c, 15, 6 + 6 * i, 1.45f);
                }
            }
            case BRAND -> {
                box(c, 2, 3, 7, 7, 2);
                box(c, 2, 15, 7, 6, 2);
                box(c, 15, 7, 7, 10, 2);
                path(c, 9, 6, 11, 6, 13, 10, 15, 10);
                path(c, 9, 18, 11, 18, 13, 14, 15, 14);
                dot(c, 18.5f, 12, 1.2f);
            }
            case PROJECTS, GRID -> {
                box(c, 3, 3, 7, 7, 2);
                box(c, 14, 3, 7, 7, 2);
                box(c, 3, 14, 7, 7, 2);
                box(c, 14, 14, 7, 7, 2);
            }
            case PLUGINS -> {
                path(c, 8, 3, 8, 8, 16, 8, 16, 3);
                path(c, 5, 8, 19, 8, 19, 12, 15, 16, 9, 16, 5, 12, 5, 8);
                path(c, 12, 16, 12, 21);
            }
            case SETTINGS -> {
                c.drawCircle(12, 12, 3, pen);
                c.drawCircle(12, 12, 7.8f, pen);
                for (int i = 0; i < 8; i++) {
                    c.drawLine(12, 2, 12, 4, pen);
                    c.rotate(45, 12, 12);
                }
            }
            case NEW -> {
                box(c, 2, 2, 20, 20, 5);
                c.drawLine(7, 12, 17, 12, pen);
                c.drawLine(12, 7, 12, 17, pen);
            }
            case HOME ->
                    path(
                            c, 3, 10, 12, 3, 21, 10, 21, 21, 15, 21, 15, 14, 9, 14, 9, 21, 3, 21, 3,
                            10);
            case SLIDERS -> {
                for (int i = 0; i < 3; i++) {
                    int x = i == 1 ? 16 : 8, y = 5 + 7 * i;
                    c.drawLine(3, y, x - 2, y, pen);
                    c.drawCircle(x, y, 2, pen);
                    c.drawLine(x + 2, y, 21, y, pen);
                }
            }
            case EXPORT, IMPORT -> {
                path(c, 3, 15, 3, 20, 21, 20, 21, 15);
                c.drawLine(12, 3, 12, 15, pen);
                if (kind == Kind.EXPORT) path(c, 7, 8, 12, 3, 17, 8);
                else path(c, 7, 10, 12, 15, 17, 10);
            }
            case RECORD -> {
                c.drawCircle(12, 12, 9, pen);
                dot(c, 12, 12, 4);
            }
            case THEME -> {
                c.drawCircle(12, 12, 9, pen);
                pen.setStyle(Paint.Style.FILL);
                c.drawArc(3, 3, 21, 21, 90, 180, true, pen);
                pen.setStyle(Paint.Style.STROKE);
            }
            case PREVIEW -> {
                box(c, 2, 4, 20, 14, 3);
                c.drawLine(8, 21, 16, 21, pen);
            }
            case OVERLAY -> {
                box(c, 3, 3, 14, 12, 2);
                box(c, 8, 8, 13, 13, 2);
            }
            case FIT -> {
                for (int i = 0; i < 4; i++) {
                    path(c, 3, 9, 3, 3, 9, 3);
                    c.rotate(90, 12, 12);
                }
            }
            case FOLDER -> path(c, 2, 5, 9, 5, 11, 8, 22, 8, 22, 20, 2, 20, 2, 5);
            case NEXT -> path(c, 9, 6, 15, 12, 9, 18);
            case DOWN -> path(c, 6, 9, 12, 15, 18, 9);
            case CLOSE -> {
                c.drawLine(6, 6, 18, 18, pen);
                c.drawLine(6, 18, 18, 6, pen);
            }
            case CHECK -> path(c, 4, 12, 9.5f, 17.5f, 20, 6);
            case SEARCH -> {
                c.drawCircle(10, 10, 6.6f, pen);
                c.drawLine(15, 15, 21, 21, pen);
            }
            case INFO -> {
                c.drawCircle(12, 12, 9, pen);
                dot(c, 12, 8, 1.1f);
                c.drawLine(12, 12, 12, 16, pen);
            }
            case TRASH -> {
                path(c, 5, 7, 6, 21, 18, 21, 19, 7);
                c.drawLine(3, 6, 21, 6, pen);
                path(c, 9, 6, 9, 3, 15, 3, 15, 6);
                c.drawLine(10, 10, 10, 17, pen);
                c.drawLine(14, 10, 14, 17, pen);
            }
            case KEY -> {
                path(c, 12, 3, 21, 12, 12, 21, 3, 12, 12, 3);
                dot(c, 12, 12, 2.4f);
            }
            case SPARK -> {
                path(c, 10, 4, 12, 10, 18, 12, 12, 14, 10, 20, 8, 14, 2, 12, 8, 10, 10, 4);
                c.drawLine(19, 2, 19, 8, pen);
                c.drawLine(16, 5, 22, 5, pen);
                dot(c, 19, 19, 1.2f);
            }
            case TOP -> {
                box(c, 2, 4, 20, 16, 3);
                dot(c, 8, 9, 1.7f);
                path(c, 4, 18, 9, 13, 12, 16, 17, 10, 22, 15);
            }
            case MATH -> path(c, 2, 15, 7, 15, 12, 5, 16, 19, 19, 12, 22, 12);
            case AUDIO -> {
                for (int i = 0; i < 5; i++) {
                    float extent = i == 2 ? 9 : i % 2 == 1 ? 6 : 2;
                    c.drawLine(4 + i * 4, 12 - extent, 4 + i * 4, 12 + extent, pen);
                }
            }
            case GEO -> {
                path(c, 3, 7, 12, 2, 21, 7, 21, 17, 12, 22, 3, 17, 3, 7, 12, 12, 21, 7);
                c.drawLine(12, 12, 12, 22, pen);
            }
            case MORE -> {
                dot(c, 5, 12, 1.65f);
                dot(c, 12, 12, 1.65f);
                dot(c, 19, 12, 1.65f);
            }
            case MONTAGE -> {
                box(c, 2, 4, 20, 16, 3);
                c.drawLine(2, 12, 22, 12, pen);
                c.drawLine(9, 4, 9, 12, pen);
                c.drawLine(15, 12, 15, 20, pen);
            }
            case PLAY -> {
                line.rewind();
                line.moveTo(6, 3);
                line.lineTo(21, 12);
                line.lineTo(6, 21);
                line.close();
                pen.setStyle(Paint.Style.FILL);
                c.drawPath(line, pen);
                pen.setStyle(Paint.Style.STROKE);
            }
            case PAUSE -> {
                pen.setStyle(Paint.Style.FILL);
                box(c, 5, 3, 5, 18, 1.5f);
                box(c, 14, 3, 5, 18, 1.5f);
                pen.setStyle(Paint.Style.STROKE);
            }
            case UNDO, REDO -> {
                if (kind == Kind.REDO) c.scale(-1, 1, 12, 12);
                path(c, 8, 4, 3, 9, 8, 14);
                line.rewind();
                line.moveTo(4, 9);
                line.lineTo(14, 9);
                line.cubicTo(20, 9, 21, 13, 21, 19);
                c.drawPath(line, pen);
            }
        }
        c.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        pen.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        pen.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
