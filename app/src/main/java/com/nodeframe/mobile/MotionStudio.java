package com.nodeframe.mobile;

import static com.nodeframe.mobile.MotionClip.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TopRaster.mix;

import android.graphics.*;

import org.json.*;

import java.util.*;

/** All animations are functions of local time. No simulation state survives a seek. */
final class MotionStudio extends MotionArt {
    final float t, q, weight, r;
    private final int third;

    MotionStudio(Canvas c, JSONObject a, int frame, int at, int fps, int w, int h, float[] bands) {
        super(c, a, frame, at, fps, w, h, bands);
        t = clamp(progress);
        q = phase * .22f;
        weight = v("weight", 1, .05f, 5);
        r = size * .5f;
        third = art.optInt("third", INK);
    }

    @Override
    void studio(int group) {
        if (group == BACKDROPS) {
            background();
            return;
        }
        if (t <= 0) return;
        if (group == HUD || group == SYMBOLS || group == SPACE || group == SOUND)
            cv.scale(progress, progress);
        switch (group) {
            case PARTICLES -> particles();
            case SYMBOLS -> symbol();
            case HUD -> hud();
            case SOUND -> audio();
            case INK_PATH -> MotionStroke.draw(this);
            case CHARTS -> chart();
            case CAPTIONS -> caption();
            case SPACE -> MotionSpace.draw(this);
        }
    }

    void paintPath(int color, float thickness) {
        brush(color, thickness);
        cv.drawPath(path, p);
    }

    void vertex(int i, float x, float y) {
        if (i == 0) {
            path.reset();
            path.moveTo(x, y);
        } else path.lineTo(x, y);
    }

    private void poly(int color, float thickness, float... xy) {
        for (int i = 0; i < xy.length; i += 2) vertex(i, xy[i], xy[i + 1]);
        path.close();
        paintPath(color, thickness);
    }

    private void glow(float x, float y, float a, int col) {
        dot(x, y, a * 3.4f, alpha(col, .055f), 0);
        dot(x, y, a * 2, alpha(col, .16f), 0);
        dot(x, y, a, col, 0);
    }

    private void particles() {
        int n = Math.round(v("count", 68, 2, 220)), seed = art.optInt("seed", 5);
        float wind = v("wind", .1f, -3, 3), gravity = v("gravity", 1, -2, 4);
        float spread = v("spread", 1, .05f, 3);
        for (int i = 0; i < n; i++) {
            int k = seed * 1301 + i * 31;
            float a = random(k), b = random(k + 1), c = random(k + 2), d = random(k + 3);
            float life = fract(q * (.61f + 1.24f * b) + d);
            float radius = size * (.0047f + .0096f * c) * weight;
            int color = alpha(mix(ink, accent, b), t * (.52f + .48f * a));
            float x = w * (a - .5f) * spread, y = h * (b - .5f) * spread;
            float down = life;
            float drift = wind * unit * (down - .5f);
            switch (id) {
                case "snow", "confetti", "rain" -> {
                    if (id.equals("rain")) down = fract(phase * (.8f + .6f * b) + d);
                    float dx =
                            (id.equals("rain") ? 0 : sin(a + phase * .28f) * .049f * amount) * unit;
                    x = w * (fract(.5f + (x + dx + wind * unit * (down - .5f)) / w) - .5f);
                    y = (down - .5f) * (h + radius * 8);
                    if (id.equals("snow"))
                        dot(x, y, radius * (.57f + .31f * cos(phase * .4f + d)), color, 0);
                    else if (id.equals("rain")) {
                        float length = (.038f + .1f * c) * unit * amount;
                        line(x, y, x - wind * length * unit / h, y - length, color, radius * .37f);
                    } else {
                        cv.save();
                        cv.translate(x, y);
                        cv.rotate((d + phase * (.2f + .5f * c)) * 360);
                        float half = radius * (.21f + Math.abs(sin(phase * b + d)));
                        box(
                                -half,
                                -radius * 1.65f,
                                half * 2,
                                radius * 3.3f,
                                .16f * radius,
                                color,
                                0);
                        cv.restore();
                    }
                }
                case "firefly" -> {
                    float bright = .5f + .5f * cos(phase * (.49f + .44f * d) + b);
                    glow(
                            x + unit * .064f * amount * sin(a + q),
                            y + unit * .051f * amount * cos(c + q * .76f),
                            radius * (.46f + .86f * bright),
                            alpha(color, .16f + .84f * bright));
                }
                case "ember" -> {
                    x += drift + (.1f * amount * unit * sin(phase * .65f + a)) * life;
                    y = h * (.52f - life);
                    float fade = (1 - life) * (.7f + .3f * sin(phase * 1.42f + c));
                    line(
                            x,
                            y,
                            x - radius * 2 * sin(q + c),
                            y + radius * 4,
                            alpha(color, fade),
                            radius * .65f);
                    glow(x, y, radius * .62f, alpha(color, fade));
                }
                case "fountain" -> {
                    x = unit * life * ((a - .5f) * 1.32f * spread + wind);
                    y =
                            unit
                                    * (.39f
                                            - amount * (2.3f + 1.04f * c) * life
                                            + 3.2f * gravity * life * life);
                    glow(x, y, radius, alpha(color, 1 - life * life));
                }
                case "firework" -> {
                    int cluster = i % 3;
                    float age = fract(phase * .61f + cluster * .354f);
                    float rad =
                            (.22f + .125f * c)
                                    * unit
                                    * spread
                                    * (1 - (1 - age) * (1 - age))
                                    * amount;
                    float sx = (cluster - 1) * .26f * w + unit * age * wind,
                            sy =
                                    (cluster == 1 ? -.23f : 0) * unit
                                            + unit * .24f * gravity * age * age;
                    float vx = cos(a) * rad, vy = sin(a) * rad;
                    int col = alpha(color, 1 - age * age);
                    line(sx + vx * .8f, sy + vy * .8f, sx + vx, sy + vy, col, radius * .49f);
                    glow(sx + vx, sy + vy, radius * .71f, col);
                }
                case "warp" -> {
                    float angle = a + wind * .18f * phase;
                    float radial = .027f + .132f * spread * life / Math.max(.012f, 1 - life);
                    x = cos(angle) * w * radial;
                    y = sin(angle) * h * radial;
                    float length = clamp(.035f + life * life * .55f * amount);
                    line(
                            x * (1 - length),
                            y * (1 - length),
                            x,
                            y,
                            alpha(color, life),
                            radius * (.1f + life * .62f));
                }
            }
        }
    }

    private void background() {
        cv.save();
        cv.clipRect(-w / 2, -h / 2, w / 2, h / 2);
        box(-w / 2, -h / 2, w, h, 0, ink, 0);
        float f = amount * phase * .18f;
        float z = Math.max(.12f, size / unit);
        float a = w * .5f, b = h * .5f;
        switch (id) {
            case "gradient", "aurora" -> {
                // A linearly filtered color field. Its sampling budget does not grow at 4K.
                int nx = Math.max(16, Math.min(144, (int) (w * .75f)));
                int ny = Math.max(16, Math.min(112, (int) (h * .75f)));
                int[] pixels = new int[nx * ny];
                boolean aurora = id.equals("aurora");
                float px = sin(f) * .57f, py = cos(f * .71f) * .45f;
                for (int j = 0; j < ny; j++) {
                    float y = (j / (ny - 1f) - .5f) * 2 / z;
                    for (int i = 0; i < nx; i++) {
                        float x = (i / (nx - 1f) - .5f) * 2 / z;
                        float dx = x - px, dy = y - py;
                        float radius = dx * dx + dy * dy;
                        float light = 1 / (1 + radius * 1.85f);
                        float violet = .5f + .5f * sin(x * .31f - y * .25f + f * .42f);
                        if (aurora) {
                            float trail =
                                    y + .22f * sin(x * .83f + f) + .29f * sin(x * .34f - f * .7f);
                            light =
                                    (float) Math.exp(-Math.abs(trail) * (trail > 0 ? 10 : 2.6))
                                            * (.82f
                                                    + .15f * sin(x * 5 + f)
                                                    + .03f * cos(x * 27 - f));
                            violet *= .46f;
                        }
                        pixels[j * nx + i] =
                                mix(mix(ink, third, clamp(t * violet)), accent, t * light);
                    }
                }
                Bitmap field = TimelineRenderer.blank(nx, ny);
                field.setPixels(pixels, 0, nx, 0, 0, nx, ny);
                cv.save();
                cv.translate(-a, -b);
                cv.scale(w / nx, h / ny);
                cv.drawBitmap(field, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
                cv.restore();
            }
            case "gridFloor" -> {
                float horizon = -h * (.06f + sin(f * .6f) * .066f);
                for (int j = 0; j < 36; j++) {
                    float u = j / 36f;
                    box(
                            -a,
                            horizon * (1 - u) - u * b,
                            w,
                            b / 36 + 1,
                            0,
                            alpha(third, (1 - u) * (1 - u) * .55f * t),
                            0);
                }
                float shift = sin(f) * .4f;
                for (int i = -20; i <= 20; i++)
                    line(
                            shift * a,
                            horizon,
                            (i * z * .19f + shift) * a,
                            b,
                            alpha(accent, t * .74f),
                            unit * .0036f);
                for (int i = 0; i < 15; i++) {
                    float u = (i + fract(f * 5)) / 15;
                    float y = horizon + (b - horizon) * u * u;
                    line(-a, y, a, y, alpha(accent, t * (.23f + .77f * u)), unit * .0045f);
                }
                line(-a, horizon, a, horizon, alpha(third, t), unit * .009f);
            }
            case "checkers" -> {
                cv.rotate(12 * amount * sin(f * .27f));
                float side = Math.max(Math.max(w, h) / 42, unit * .195f * z);
                float limit = (float) Math.hypot(w, h) * .5f;
                int n = (int) (limit / side) + 3;
                for (int i = -n; i <= n; i++)
                    for (int j = -n; j <= n; j++)
                        if (((i + j) & 1) == 0)
                            box(
                                    (i + 2 * fract(f)) * side,
                                    (j + 2 * fract(f * .5f)) * side,
                                    side + .35f,
                                    side + .35f,
                                    0,
                                    alpha(accent, t),
                                    0);
            }
            case "rays" -> {
                int n = Math.max(5, Math.min(32, Math.round(13 / z)));
                for (int i = 0; i < n; i++) {
                    float s = i / (float) n + f * .26f, e = s + .48f / n, d = w + h;
                    poly(alpha(accent, t), 0, 0, 0, d * cos(s), d * sin(s), d * cos(e), d * sin(e));
                }
            }
            case "liquid" -> {
                int count = Math.max(4, Math.min(26, Math.round(9 / z)));
                for (int i = 0; i < count; i++) {
                    float u = i / (count - 1f);
                    for (int j = 0; j <= 96; j++) {
                        float x = j / 96f;
                        float y =
                                .15f
                                        + .72f * u
                                        + .13f * sin(f + u * .44f + x)
                                        + .048f * cos(1.7f * x - f * 2 + u * .75f);
                        vertex(j, (x - .5f) * w, (y - .5f) * h);
                    }
                    path.lineTo(a, b);
                    path.lineTo(-a, b);
                    path.close();
                    paintPath(mix(ink, mix(third, accent, u), t * (.35f + .65f * u)), 0);
                }
            }
            case "sunset" -> {
                for (int j = 0; j < 95; j++) {
                    float u = j / 95f;
                    box(-a, u * h - b, w, h / 95 + 1, 0, mix(ink, third, t * .81f * u), 0);
                }
                float radius = .3f * z * unit, cy = unit * (.12f + .17f * cos(f * .6f));
                dot(0, cy, radius, alpha(accent, t), 0);
                for (int j = 0; j < 8; j++)
                    box(
                            -radius,
                            cy + (j * .13f - .05f) * radius,
                            radius * 2,
                            .011f * radius * (j + 1),
                            0,
                            mix(ink, third, .56f),
                            0);
                for (int layer = 0; layer < 3; layer++) {
                    for (int i = 0; i <= 80; i++) {
                        float u = i / 80f;
                        float y =
                                .68f
                                        + layer * .105f
                                        + .082f * sin(u * 1.74f - layer * .32f + f * .43f)
                                        + .05f * cos(u * 3.6f + layer + f);
                        vertex(i, w * (u - .5f), h * (y - .5f));
                    }
                    path.lineTo(a, b);
                    path.lineTo(-a, b);
                    path.close();
                    paintPath(mix(ink, third, (2 - layer) * .17f), 0);
                }
            }
            case "halftone" -> {
                float gap = Math.max(Math.max(w, h) / 48, unit * z * .071f);
                for (float x = -a; x <= a + gap; x += gap)
                    for (float y = -b; y <= b + gap; y += gap) {
                        float l = .51f + .49f * sin(x / w + .45f * cos(y / h + f) - f);
                        dot(x, y, gap * l * .57f * t, mix(third, accent, l), 0);
                    }
            }
        }
        cv.restore();
    }

    private void symbol() {
        int n = Math.round(v("points", 9, 3, 28));
        float thickness = stroke * size;
        switch (id) {
            case "heart" -> {
                float s = r * (1 + amount * .126f * (float) Math.pow(Math.max(0, cos(phase)), 8));
                for (int i = 0; i < 120; i++) {
                    float a = i / 120f;
                    vertex(
                            i,
                            s * sin(a) * sin(a) * sin(a),
                            -s
                                    * (13 * cos(a)
                                            - 5 * cos(2 * a)
                                            - 2 * cos(3 * a)
                                            - cos(4 * a)
                                            + 2)
                                    / 17);
                }
                path.close();
                paintPath(ink, thickness);
            }
            case "gear" -> {
                for (int i = 0; i < 4 * n; i++) {
                    float d = i % 4 < 2 ? r : r * .78f, a = (i / (4f * n) + q * .32f);
                    vertex(i, d * cos(a), d * sin(a));
                }
                path.close();
                for (int i = 0; i < 72; i++) {
                    float a = -i / 72f;
                    if (i == 0) path.moveTo(.31f * r, 0);
                    else path.lineTo(r * .31f * cos(a), r * .31f * sin(a));
                }
                path.close();
                paintPath(ink, thickness);
                dot(0, 0, r * .44f, accent, .043f * r);
            }
            case "petal" -> {
                for (int i = 0; i < n; i++) {
                    cv.save();
                    cv.rotate(360 * (i / (float) n + q * .5f));
                    float a = r * (.84f + .13f * sin(phase + i / (float) n * 3));
                    box(
                            -r * .138f,
                            -a,
                            r * .276f,
                            a,
                            .138f * r,
                            mix(ink, accent, .5f + .5f * sin(i / (float) n)),
                            thickness);
                    cv.restore();
                }
                dot(0, 0, r * .22f, accent, 0);
            }
            case "moon" -> {
                float gap = .29f + .19f * sin(q);
                for (int i = 0; i <= 80; i++) {
                    float a = .25f + .5f * i / 80;
                    vertex(i, r * cos(a), r * sin(a));
                }
                for (int i = 0; i <= 80; i++) {
                    float a = -.25f - .5f * i / 80;
                    path.lineTo(gap * r * cos(a), r * sin(a));
                }
                path.close();
                paintPath(ink, thickness);
                glow(.35f * r, -.38f * r, r * (.064f + .035f * sin(phase)), accent);
                glow(.14f * r, .18f * r, .049f * r, accent);
            }
            case "bolt" -> {
                cv.save();
                cv.rotate(5 * sin(phase));
                for (int i = 1; i >= 0; i--) {
                    float x = i * r * (.1f + .055f * sin(phase));
                    poly(
                            i == 0 ? ink : accent,
                            thickness,
                            x + .27f * r,
                            -r,
                            x - .59f * r,
                            .095f * r,
                            x - .066f * r,
                            .095f * r,
                            x - .24f * r,
                            r,
                            x + .62f * r,
                            -.19f * r,
                            x + .12f * r,
                            -.19f * r);
                }
                cv.restore();
            }
            case "pin" -> {
                float u = fract(phase * .82f);
                cv.save();
                cv.translate(0, r * .84f);
                cv.scale(1, .31f);
                dot(0, 0, r * (.18f + .71f * u), alpha(accent, 1 - u), .045f * r);
                cv.restore();
                cv.translate(0, -.17f * r * amount * Math.abs(sin(q * 1.9f)));
                vertex(0, 0, .8f * r);
                for (int i = 0; i <= 72; i++) {
                    float a = .09f - .68f * i / 72;
                    path.lineTo(r * .60f * cos(a), r * (-.3f + .60f * sin(a)));
                }
                path.close();
                paintPath(ink, thickness);
                dot(0, -.3f * r, .215f * r, accent, 0);
            }
            case "infinity" -> {
                for (int i = 0; i <= 128; i++) {
                    float u = q + i / 128f;
                    vertex(i, 1.26f * r * sin(u), .54f * r * sin(2 * u));
                }
                path.close();
                paintPath(ink, Math.max(r * .083f, thickness));
                glow(1.26f * r * sin(q), .54f * r * sin(2 * q), .136f * r, accent);
            }
            case "blob" -> {
                for (int i = 0; i < 180; i++) {
                    float u = i / 180f;
                    float d =
                            r
                                    * (.86f
                                            + .12f * amount * sin(n * u + q * 2)
                                            + .09f * amount * sin(3 * u - phase * .8f));
                    vertex(i, d * cos(u), d * sin(u));
                }
                path.close();
                paintPath(mix(ink, accent, .5f + .5f * sin(q)), thickness);
            }
        }
    }

    private void radial(float a, float d, float e, int col, float thick) {
        line(d * cos(a), d * sin(a), e * cos(a), e * sin(a), col, thick);
    }

    private void ticks(int n, float outer, float width, float thick) {
        for (int i = 0; i < n; i++)
            radial(
                    i / (float) n,
                    outer - (i % 5 == 0 ? 1 : .53f) * width,
                    outer,
                    alpha(ink, i % 5 == 0 ? 1 : .59f),
                    thick);
    }

    private void hud() {
        float pen = r * .017f * weight;
        switch (id) {
            case "radar" -> {
                for (int i = 1; i <= 4; i++) dot(0, 0, r * i / 4, alpha(ink, .52f), pen * .68f);
                for (int i = 0; i < 8; i++) radial(i / 8f, 0, r, alpha(ink, .41f), pen * .55f);
                for (int i = 0; i < 32; i++)
                    radial(1.6f * q - i * .005f, 0, r, alpha(ink, .19f * (1 - i / 32f)), pen * 2);
                radial(1.6f * q, 0, r, accent, pen * 1.6f);
                for (int i = 0; i < 11; i++) {
                    float u = random(i), d = r * (.17f + .74f * random(i + 24));
                    glow(d * cos(u), d * sin(u), .038f * r, alpha(accent, 1 - fract(1.6f * q - u)));
                }
            }
            case "clockFace" -> {
                ticks(60, r, r * .111f, pen * 1.1f);
                radial(q * .055f + .57f, 0, r * .52f, ink, pen * 3);
                radial(q * .18f - .161f, 0, r * .75f, ink, pen * 2.1f);
                radial(q - .25f, -r * .178f, r * .816f, accent, pen * 1.33f);
                dot(0, 0, r * .066f, accent, 0);
            }
            case "focus" -> {
                float y = r * (.74f + .086f * sin(q * 2)), x = y * 1.5f;
                for (int s : new int[] {-1, 1})
                    for (int z : new int[] {-1, 1}) {
                        line(x * s, y * z, (x - .3f * r) * s, y * z, ink, pen * 2);
                        line(x * s, y * z, x * s, (y - .3f * r) * z, ink, pen * 2);
                    }
                line(-r * .15f, 0, r * .15f, 0, ink, pen);
                line(0, -r * .15f, 0, r * .15f, ink, pen);
                dot(
                        -x + .23f * r,
                        -y + .23f * r,
                        .075f * r,
                        alpha(accent, .68f + .32f * sin(phase)),
                        0);
                label(
                        "REC",
                        -x + .37f * r,
                        -y + .23f * r,
                        .16f * r,
                        r * .5f,
                        accent,
                        Paint.Align.LEFT,
                        3);
            }
            case "compass" -> {
                ticks(80, r, r * .096f, pen);
                String[] letter = {"N", "E", "S", "W"};
                for (int i = 0; i < 4; i++)
                    label(
                            letter[i],
                            r * .72f * sin(.25f * i),
                            -r * .72f * cos(.25f * i),
                            r * .22f,
                            r * .4f,
                            ink,
                            Paint.Align.CENTER,
                            0);
                cv.rotate(61 * sin(q) + 11 * sin(phase));
                for (int i = 0; i < 2; i++) {
                    poly(i == 0 ? accent : ink, 0, -r * .14f, 0, 0, -r * .68f, .14f * r, 0);
                    cv.rotate(180);
                }
            }
            case "loader" -> {
                float width = 170 + 120 * sin(phase * .64f);
                arc(.85f * r, 360 * phase * .64f, width, pen * 6, ink);
                arc(.6f * r, -360 * phase * .88f, 330 - width, pen * 3, accent);
                for (int i = 0; i < 3; i++)
                    dot(
                            (i - 1) * r * .23f,
                            0,
                            r * (.065f + .035f * sin(phase * 1.28f + i / 3f)),
                            accent,
                            0);
            }
            case "reticle" -> {
                ticks(80, r, .079f * r, pen);
                for (int i = 0; i < 4; i++) {
                    arc(.83f * r, q * 180 + 90 * i, 52, pen * 2, ink);
                    arc(.65f * r, -q * 270 + 90 * i, 27, pen * 3, accent);
                    radial(i / 4f, .12f * r, .45f * r, ink, pen);
                }
                dot(0, 0, .058f * r, accent, 0);
            }
            case "scan" -> {
                float x = r * 1.1f;
                for (int i = -6; i <= 6; i++) {
                    float u = i / 6f;
                    line(u * x, -r, u * x, r, alpha(ink, .28f), pen * .64f);
                    line(-x, r * u, x, r * u, alpha(ink, .28f), pen * .64f);
                }
                float y = r * sin(q * 2);
                for (int i = 0; i < 12; i++) line(-x, y, x, y, alpha(ink, .09f), pen * (i * 2 + 1));
                line(-x, y, x, y, accent, pen * 1.8f);
                box(-x, -r, x * 2, 2 * r, .03f * r, ink, pen);
            }
            case "horizon" -> {
                for (int i = 0; i < 2; i++) {
                    radial(i * .5f, r * .21f, r, accent, 3 * pen);
                    arc(r, 214 + i * 180, 112, pen, ink);
                }
                cv.rotate(30 * sin(q));
                for (int i = -4; i <= 4; i++) {
                    float y = r * (i * .164f + .122f * sin(q * 2));
                    float x = (i == 0 ? .96f : i % 2 == 0 ? .43f : .25f) * r;
                    line(-x, y, x, y, ink, pen * (i == 0 ? 2 : 1));
                }
                dot(0, 0, .064f * r, accent, 0);
            }
        }
    }

    private float level(int channel) {
        float signal = bands == null ? 0 : bands[channel];
        float idle =
                art.optBoolean("idle", true)
                        ? .29f + .16f * sin(phase * (.8f + .17f * channel) + channel * .4f)
                        : 0;
        return clamp((idle + signal * v("gain", 1.25f, 0, 10)) * amount);
    }

    private void audio() {
        float[] amp = {level(0), level(1), level(2)};
        float power = (amp[0] * 2 + amp[1] + amp[2]) * .25f;
        int n = Math.round(v("count", 32, 6, 96));
        float pen = r * .027f * weight;
        switch (id) {
            case "spectrumRing", "mirrorEq", "led" -> {
                if (id.equals("spectrumRing")) dot(0, 0, r * .5f, accent, pen);
                for (int i = 0; i < n; i++) {
                    float u = i / (n - 1f), k = u * 2;
                    float a =
                            k <= 1
                                    ? amp[0] + (amp[1] - amp[0]) * k
                                    : amp[1] + (amp[2] - amp[1]) * (k - 1);
                    float d =
                            clamp(
                                    a
                                            * (1.15f
                                                    + .45f * sin(3 * u + phase)
                                                    + .36f * sin(7 * u - phase * .6f)));
                    float x = 2.58f * r * (u - .5f);
                    int col = mix(ink, accent, u);
                    if (id.equals("spectrumRing")) {
                        radial(
                                i / (float) n,
                                .59f * r,
                                (.67f + .66f * d) * r,
                                col,
                                r * 2.15f * weight / n);
                    } else if (id.equals("mirrorEq")) {
                        float y = (.025f + .84f * d) * r;
                        line(x, -y, x, y, col, 1.56f * r * weight / n);
                    } else {
                        for (int j = 0; j < 12; j++) {
                            float y = (.71f - j * .12f) * r;
                            float dx = 1.79f * r * weight / n;
                            box(
                                    x - dx / 2,
                                    y,
                                    dx,
                                    .078f * r,
                                    .012f * r,
                                    j < d * 12 ? mix(ink, accent, j / 11f) : alpha(ink, .13f),
                                    0);
                        }
                    }
                }
            }
            case "waveScope", "audioTide" -> {
                boolean strands = id.equals("audioTide");
                int lines = strands ? Math.max(3, n / 3) : 1;
                for (int j = 0; j < lines; j++) {
                    float z = j / (float) lines;
                    for (int i = 0; i <= 152; i++) {
                        float u = i / 152f, x = (u - .5f) * r * 2.8f;
                        float y =
                                .87f * amp[0] * sin(u * 2 + phase + z * .5f)
                                        + .55f * amp[1] * cos(4 * u - phase * 1.3f + z)
                                        + .26f * amp[2] * sin(u * 11 + phase * 1.7f + z);
                        vertex(i, x, y * r * sin(.5f * u) + (strands ? (z - .5f) * r * .4f : 0));
                    }
                    if (!strands) paintPath(alpha(accent, .24f), pen * 4);
                    paintPath(mix(ink, accent, z), pen * (strands ? .43f : 1.55f));
                }
            }
            case "vu" -> {
                cv.translate(0, r * .42f);
                for (int i = 0; i < 33; i++)
                    radial(
                            .58f + .34f * i / 32f,
                            (i % 4 == 0 ? .94f : 1.04f) * r,
                            1.2f * r,
                            i > 23 ? accent : ink,
                            pen * .8f);
                arc(.88f * r, 208, 124, pen * .6f, ink);
                radial(.58f + .34f * power, 0, 1.072f * r, accent, pen * 1.5f);
                dot(0, 0, .074f * r, ink, 0);
                label("VU", 0, .28f * r, r * .21f, r, ink, Paint.Align.CENTER, 3);
            }
            case "bandRings" -> {
                for (int i = 0; i < 3; i++) {
                    float d = (.51f + i * .239f) * r;
                    dot(0, 0, d, alpha(ink, .14f), pen * 4.9f);
                    arc(d, -90, 358 * amp[i], pen * 4.9f, mix(ink, accent, i / 2f));
                }
            }
            case "speaker" -> {
                dot(0, 0, r * (.9f + .16f * amp[0]), ink, pen);
                for (int i = 0; i < 14; i++) {
                    float u = i / 13f;
                    dot(
                            0,
                            0,
                            r * (.42f + .18f * amp[0] + .37f * u),
                            alpha(mix(ink, accent, u), .48f + amp[1] * .4f),
                            pen * .58f);
                }
                dot(0, 0, r * (.27f + .17f * power), accent, 0);
                dot(0, 0, r * .13f, ink, pen);
            }
        }
    }

    static float[] values(String series) {
        if (series.length() > 360) throw invalid();
        String[] parts = series.trim().split("[,;\\s]+");
        if (parts.length < 2 || parts.length > 24) throw invalid();
        float[] values = new float[parts.length];
        float max = 0;
        for (int i = 0; i < parts.length; i++) {
            try {
                values[i] = Float.parseFloat(parts[i]);
            } catch (NumberFormatException e) {
                throw invalid();
            }
            if (!Float.isFinite(values[i]) || values[i] < 0 || values[i] > 1e8f) throw invalid();
            max = Math.max(max, values[i]);
        }
        if (max == 0) throw invalid();
        return values;
    }

    private void chart() {
        float[] values = art.has("table")?DataTable.chart(art.optJSONObject("table"),clock):values(art.optString("series", "40 76 54 88 43 63"));
        if(values.length==0)return;
        int n = values.length;
        float max = 0, total = 0;
        for (float value : values) {
            max = Math.max(value, max);
            total += value;
        }
        float x = r * 1.185f, y = r * .72f;
        float pen = .025f * weight * r;
        boolean numbers = art.optBoolean("numbers", false);
        if (id.equals("donut") || id.equals("pie")) {
            float start = -.25f;
            for (int i = 0; i < n; i++) {
                float angle = t * values[i] / total;
                int col = mix(ink, accent, i / (n - 1f));
                if (angle > 0) {
                    float gap = Math.min(.007f * weight, angle * .19f);
                    int steps = 2 + (int) (angle * 144);
                    float inner = id.equals("pie") ? 0 : r * v("hole", .57f, .05f, .95f);
                    for (int j = 0; j <= steps; j++) {
                        float a = start + gap + (angle - 2 * gap) * j / steps;
                        vertex(j, r * cos(a), r * sin(a));
                    }
                    for (int j = steps; j >= 0; j--) {
                        float a = start + gap + (angle - 2 * gap) * j / steps;
                        path.lineTo(inner * cos(a), inner * sin(a));
                    }
                    path.close();
                    paintPath(col, 0);
                    if (numbers && angle > .055f) {
                        float a = start + angle * .5f;
                        label(
                                Math.round(100 * values[i] / total) + "%",
                                r * 1.23f * cos(a),
                                r * 1.23f * sin(a),
                                .143f * r,
                                r * .48f,
                                col,
                                Paint.Align.CENTER,
                                3);
                    }
                }
                start += angle;
            }
            return;
        }
        boolean web = id.equals("web");
        if (web) {
            int k = Math.max(3, n);
            for (int j = 1; j <= 4; j++) {
                for (int i = 0; i < k; i++) {
                    float u = i / (float) k - .25f;
                    vertex(i, r * .25f * j * cos(u), r * .25f * j * sin(u));
                    if (j == 4) radial(u, 0, r, alpha(ink, .28f), pen * .47f);
                }
                path.close();
                paintPath(alpha(ink, .33f), pen * .55f);
            }
        } else if (!id.equals("bubbles") && !id.equals("ranking")) {
            for (int j = 0; j <= 4; j++)
                line(-x, y - j * y * .5f, x, y - j * y * .5f, alpha(ink, .18f), pen * .46f);
        }
        int count = web ? Math.max(3, n) : n;
        for (int i = 0; i < count; i++) {
            float u = i / (count - 1f);
            float z = values[i % n] / max * clamp((t - .3f * u) / .7f);
            float px = (u * 2 - 1) * x, py = y * (1 - 2 * z);
            int col = mix(ink, accent, u);
            switch (id) {
                case "columns" -> {
                    float d = x * 2 / n;
                    px = -x + (i + .5f) * d;
                    box(px - .36f * d, py, .72f * d, y - py, .13f * d, col, 0);
                }
                case "ranking" -> {
                    float d = y * 2 / n;
                    px = -x + 2 * x * z;
                    py = -y + d * (i + .5f);
                    box(-x, py - d * .32f, 2 * x, .64f * d, .32f * d, alpha(col, .13f), 0);
                    box(-x, py - d * .32f, 2 * x * z, .64f * d, .32f * d, col, 0);
                }
                case "bubbles" -> {
                    float scale = 1 / (float) Math.sqrt(n);
                    px = -x + 2 * x * (i + .5f) / n;
                    py = (i % 2 == 0 ? -.32f : .32f) * r;
                    float radius = 1.16f * scale * r * (float) Math.sqrt(z);
                    dot(px, py, radius, alpha(col, .74f), 0);
                    dot(px, py, radius, col, pen * .73f);
                    py -= radius;
                }
                default -> {
                    if (web) {
                        float angle = i / (float) count - .25f;
                        px = r * z * cos(angle);
                        py = r * z * sin(angle);
                    }
                    vertex(i, px, py);
                    dot(px, py, r * .058f, col, 0);
                }
            }
            if (numbers && i < n)
                label(
                        plain(values[i]),
                        px,
                        py - .135f * r,
                        .131f * r,
                        2.14f * r / count,
                        alpha(ink, t),
                        Paint.Align.CENTER,
                        3);
        }
        if (web || id.equals("area") || id.equals("linePlot")) {
            if (web) path.close();
            paintPath(accent, pen);
            if (!id.equals("linePlot")) {
                if (!web) {
                    path.lineTo(x, y);
                    path.lineTo(-x, y);
                    path.close();
                }
                paintPath(alpha(ink, .28f), 0);
            }
        }
    }

    private String plain(float v) {
        return v == (int) v ? Integer.toString((int) v) : Float.toString(v);
    }

    private void caption() {
        float s = size, x = Math.min(w * .45f, s * 6.4f), pen = .055f * s;
        float u = clamp(2 * t - 1);
        switch (id) {
            case "banner" -> {
                box(-x, -.85f * s, x * 2 * t, s * 1.7f, 0, third, 0);
                box(-x, -.85f * s, x * .44f * t, s * 1.7f, 0, accent, 0);
                label(
                        sub,
                        -x * .78f,
                        0,
                        s * .65f,
                        x * .38f,
                        alpha(third, u),
                        Paint.Align.CENTER,
                        font);
                label(
                        text,
                        -x * .48f,
                        0,
                        s * .91f,
                        x * 1.38f,
                        alpha(ink, u),
                        Paint.Align.LEFT,
                        font);
                box(-x, .85f * s, x * 2 * t, s * .087f, 0, accent, 0);
            }
            case "message" -> {
                cv.translate(0, s * (1 - t));
                cv.scale(progress, progress);
                box(-x, -1.23f * s, 2 * x, 2.46f * s, .65f * s, accent, 0);
                poly(accent, 0, -x, 1.62f * s, -x + .15f * s, .64f * s, -x + 1.54f * s, s);
                label(
                        text,
                        -x + .55f * s,
                        -s * .235f,
                        s,
                        x * 2 - 1.09f * s,
                        ink,
                        Paint.Align.LEFT,
                        font);
                label(
                        sub,
                        x - .46f * s,
                        s * .69f,
                        .5f * s,
                        x * 1.19f,
                        alpha(ink, .84f),
                        Paint.Align.RIGHT,
                        3);
            }
            case "location" -> {
                float dx = -x * .71f, dy = -s * (1 - t) - s * .35f;
                dot(dx, dy, s * .69f, accent, 0);
                poly(
                        accent,
                        0,
                        dx - .59f * s,
                        dy + .3f * s,
                        dx + .59f * s,
                        dy + .3f * s,
                        dx,
                        dy + 1.38f * s);
                dot(dx, dy, s * .256f, third, 0);
                float left = dx + s * 1.19f;
                label(
                        text,
                        left,
                        -s * .31f,
                        s * 1.24f,
                        x - left,
                        alpha(ink, t),
                        Paint.Align.LEFT,
                        font);
                label(
                        sub,
                        left,
                        s * .61f,
                        s * .455f,
                        x - left,
                        alpha(accent, u),
                        Paint.Align.LEFT,
                        3);
            }
            case "terminal" -> {
                box(-x, -1.68f * s, x * 2, s * 3.36f, .25f * s, third, 0);
                box(-x, -1.68f * s, x * 2, s * 3.36f, .25f * s, alpha(ink, .4f), pen);
                for (int k = 0; k < 3; k++)
                    dot(
                            -x + s * (.45f + k * .39f),
                            -1.13f * s,
                            .102f * s,
                            mix(ink, accent, k / 2f),
                            0);
                label(
                        sub,
                        x - .49f * s,
                        -1.13f * s,
                        .36f * s,
                        x * 1.04f,
                        accent,
                        Paint.Align.RIGHT,
                        3);
                String typed =
                        text.substring(
                                0,
                                text.offsetByCodePoints(
                                        0, Math.round(text.codePointCount(0, text.length()) * t)));
                label(
                        "> " + typed + (fract(phase * 1.5f) < .55f ? "_" : ""),
                        -x + .4f * s,
                        .29f * s,
                        s * .89f,
                        2 * x - .8f * s,
                        ink,
                        Paint.Align.LEFT,
                        font);
            }
            case "badge" -> {
                cv.rotate(-12 + 38 * (1 - progress));
                cv.scale(progress, progress);
                x = Math.min(x, s * 4.66f);
                box(-x, -s * 1.55f, x * 2, 3.1f * s, .13f * s, ink, pen * 2);
                box(
                        -x + .16f * s,
                        -s * 1.37f,
                        x * 2 - .32f * s,
                        2.74f * s,
                        .08f * s,
                        ink,
                        pen * .6f);
                label(text, 0, -.28f * s, s * 1.41f, 1.76f * x, ink, Paint.Align.CENTER, font);
                label(sub, 0, .78f * s, s * .56f, 1.76f * x, accent, Paint.Align.CENTER, 3);
            }
            case "credit" -> {
                line(-x * .44f * t, 0, x * .44f * t, 0, accent, pen * .94f);
                label(
                        sub,
                        0,
                        -.68f * s * t,
                        .51f * s,
                        x * 1.73f,
                        alpha(accent, t),
                        Paint.Align.CENTER,
                        3);
                label(
                        text,
                        0,
                        s * (.94f + 1 - t),
                        s * 1.53f,
                        x * 1.97f,
                        alpha(ink, t),
                        Paint.Align.CENTER,
                        font);
            }
            case "subtitle" -> {
                face(font, s);
                x = Math.min(x, p.measureText(text) * .5f + s * .58f);
                box(-x, -.82f * s, x * 2, s * 1.64f, .225f * s, alpha(third, t * .88f), 0);
                label(text, 0, 0, s, 2 * x - s * .73f, alpha(ink, t), Paint.Align.CENTER, font);
                box(-x, .76f * s, 2 * x * t, .06f * s, 0, accent, 0);
            }
            case "ticket" -> {
                cv.rotate((1 - progress) * 17 - 5);
                cv.scale(progress, progress);
                box(-x, -1.9f * s, x * 2, 3.8f * s, s * .32f, accent, 0);
                label(
                        text,
                        -x + .67f * s,
                        -.41f * s,
                        s * 1.31f,
                        x * 1.21f,
                        ink,
                        Paint.Align.LEFT,
                        font);
                label(sub, -x + .72f * s, .83f * s, s * .55f, x * 1.17f, ink, Paint.Align.LEFT, 3);
                for (int i = 0; i < 12; i++) {
                    float y = (i / 12f - .5f) * s * 3.8f;
                    line(.47f * x, y, .47f * x, y + .16f * s, ink, pen);
                }
                for (int i = 0; i < 14; i++) {
                    float d = x * (.555f + i * .026f);
                    line(d, -1.18f * s, d, 1.18f * s, ink, (.008f + .012f * random(i)) * x);
                }
            }
        }
    }
}
