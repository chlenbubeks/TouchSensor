package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionArt.*;

/** Presets expand into regular editable normalized path coordinates. */
final class MotionPaths {
    static final String[] EN = {
        "Arc",
        "Circle",
        "Figure eight",
        "Heart",
        "Spiral",
        "S-curve",
        "Zigzag",
        "Rectangle",
        "Star",
        "Sine",
        "Loop",
        "Steps",
        "Petals",
        "Rhombus",
        "Bounce",
        "Lissajous"
    };
    static final String[] RU = {
        "Дуга",
        "Окружность",
        "Восьмёрка",
        "Сердце",
        "Спираль",
        "S-образная",
        "Зигзаг",
        "Прямоугольник",
        "Звезда",
        "Синусоида",
        "Петля",
        "Ступени",
        "Лепестки",
        "Ромб",
        "Отскоки",
        "Лиссажу"
    };

    static float[] preset(int index, int width, int height) {
        float dx = .31f * Math.min(1, height / (float) width),
                dy = .31f * Math.min(1, width / (float) height);
        int count = 160;
        float[] points = new float[2 * (count + 1)];
        for (int i = 0; i <= count; i++) {
            float u = i / (float) count, s = sin(u), c = cos(u), x = 0, y = 0;
            switch (index) {
                case 0 -> {
                    x = .58f * (u - .5f);
                    y = .14f - .36f * sin(u * .5f);
                }
                case 1 -> {
                    x = dx * c;
                    y = dy * s;
                }
                case 2 -> {
                    x = .29f * s;
                    y = .19f * sin(2 * u);
                }
                case 3 -> {
                    x = dx * s * s * s;
                    y = -dy * (13 * c - 5 * cos(2 * u) - 2 * cos(3 * u) - cos(4 * u) + 2) / 17;
                }
                case 4 -> {
                    x = dx * u * cos(u * 2.75f);
                    y = dy * u * sin(u * 2.75f);
                }
                case 5 -> {
                    x = .7f * (u - .5f);
                    y = .25f * sin(u);
                }
                case 6 -> {
                    x = .66f * (u - .5f);
                    y = .51f * (Math.abs(fract(4 * u) * 2 - 1) - .5f);
                }
                case 7 -> {
                    x = .64f * (Math.abs(fract(u) * 2 - 1) - .5f);
                    y = .44f * (Math.abs(fract(u + .25f) * 2 - 1) - .5f);
                    float z = Math.max(Math.abs(x / .32f), Math.abs(y / .22f));
                    x /= z;
                    y /= z;
                }
                case 8 -> {
                    int j = Math.min(9, i / 16);
                    float k = u * 10 - j,
                            a = j * .1f - .25f,
                            b = a + .1f,
                            r = j % 2 == 0 ? 1 : .43f;
                    x = dx * (cos(a) * r * (1 - k) + cos(b) * (1.43f - r) * k);
                    y = dy * (sin(a) * r * (1 - k) + sin(b) * (1.43f - r) * k);
                }
                case 9 -> {
                    x = .72f * (u - .5f);
                    y = .2f * sin(2.4f * u);
                }
                case 10 -> {
                    x = .72f * (u - .5f) + .209f * sin(u);
                    y = .17f + .29f * (c - 1);
                }
                case 11 -> {
                    float j = (float) Math.floor(5 * u), p = fract(5 * u);
                    x = .128f * (j + Math.min(1, p * 2) - 2.5f);
                    y = -.099f * (j + Math.max(0, p * 2 - 1) - 2.5f);
                }
                case 12 -> {
                    x = dx * c * cos(3 * u);
                    y = dy * s * cos(3 * u);
                }
                case 13 -> {
                    x = .32f * (Math.abs(2 * u - 1) * 2 - 1);
                    y = .25f * (Math.abs(2 * fract(u + .25f) - 1) * 2 - 1);
                }
                case 14 -> {
                    x = .74f * (u - .5f);
                    y = .23f - .54f * (1 - .82f * u) * Math.abs(sin(2 * u));
                }
                case 15 -> {
                    x = .32f * sin(3 * u + .25f);
                    y = .244f * sin(u * 2);
                }
            }
            points[i * 2] = .5f + x;
            points[i * 2 + 1] = .5f + y;
        }
        return points;
    }
}
