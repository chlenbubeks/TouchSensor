package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;

final class TransformTop {
    private TransformTop() { }

    static Bitmap render(Bitmap source, GraphDocument.Step step) {
        if (source == null) return null;
        int width = source.getWidth();
        int height = source.getHeight();
        int background = Color.argb(color(step.value(17)), color(step.value(14)),
                color(step.value(15)), color(step.value(16)));
        Matrix matrix = step.matrix(width, height);
        if (matrix.isIdentity() && Color.alpha(background) == 0) return source;

        Bitmap readable = source;
        if (Build.VERSION.SDK_INT >= 26 && source.getConfig() == Bitmap.Config.HARDWARE) {
            readable = source.copy(Bitmap.Config.ARGB_8888, false);
            if (readable == null) return source;
        }
        try {
            Bitmap result = TopProgram.blank(width, height);
            Canvas canvas = new Canvas(result);
            canvas.drawColor(background);
            boolean linear = step.value(8) >= .5f;
            Paint paint = new Paint(linear ? Paint.FILTER_BITMAP_FLAG : 0);
            Shader.TileMode extend = switch (Math.round(step.value(13))) {
                case 1 -> Shader.TileMode.CLAMP;
                case 2 -> Shader.TileMode.REPEAT;
                case 3 -> Shader.TileMode.MIRROR;
                default -> null;
            };
            if (extend == null || matrix.isIdentity()) {
                canvas.drawBitmap(readable, matrix, paint);
            } else if (matrix.invert(new Matrix())) {
                BitmapShader shader = new BitmapShader(readable, extend, extend);
                shader.setLocalMatrix(matrix);
                if (Build.VERSION.SDK_INT >= 33) {
                    shader.setFilterMode(linear ? BitmapShader.FILTER_MODE_LINEAR : BitmapShader.FILTER_MODE_NEAREST);
                }
                paint.setShader(shader);
                canvas.drawRect(0, 0, width, height, paint);
            }
            return result;
        } finally {
            if (readable != source) readable.recycle();
        }
    }

    private static int color(float value) {
        return Math.round(255f * Math.max(0f, Math.min(1f, value)));
    }
}
