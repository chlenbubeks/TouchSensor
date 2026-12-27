package com.nodeframe.mobile;

import static com.nodeframe.mobile.TopEdit.*;
import static com.nodeframe.mobile.TopRaster.mix;

import android.graphics.Bitmap;

/**
 * Stateless Impact FX sampler. All coordinates and spatial frequencies are defined relative to the
 * output, including portrait frames. The caller supplies both pulse amplitude and phase. Sampling a
 * frame after a seek or resuming an export never depends on earlier pictures.
 */
final class ImpactRaster {
    private static final float TAU = (float) (Math.PI * 2);
    private final CutStyle style;
    private final TopEdit f;
    private final int w, h, seed, tint;
    private final float power, phase, detail, cx, cy, dx, dy, edge;
    private final float r, g, b;

    static Bitmap render(TopEdit edit) {
        float amount = edit.v(1) * edit.v(2);
        if (amount <= 0) return edit.src;
        return new ImpactRaster(edit, amount).render();
    }

    private ImpactRaster(TopEdit edit, float strength) {
        f = edit;
        style = CutStyle.ALL[f.mode(CutStyle.ALL.length - 1)];
        w = f.w;
        h = f.h;
        edge = f.edge;
        power = strength;
        phase = f.v(3);
        cx = f.v(4) * (w - 1);
        cy = f.v(5) * (h - 1);
        double radians = Math.toRadians(f.v(6, -180, 180));
        dx = (float) Math.cos(radians);
        dy = (float) Math.sin(radians);
        detail = f.v(7, .25f, 3);
        seed = Math.round(f.v(8, 0, 999));
        tint = f.color(9);
        r = red(tint);
        g = green(tint);
        b = blue(tint);
    }

    private Bitmap render() {
        return switch (style) {
            case PUNCH, JOLT, ROLL, SWIPE, STRETCH -> camera();
            case WAVE, MELT, MIRROR, ZOOM -> lens();
            case RGB, ECHO, GLITCH, TAPE -> channel();
            case MANGA, NEON, INK -> print();
            case RAYS, STREAKS -> action();
            case INVERSE, LIGHT, BURN, NOIR, HALO, BARS -> film();
        };
    }

    private static float mirror(float v, int size) {
        if (size <= 1) return 0;
        float limit = size - 1;
        if (v >= 0 && v <= limit) return v;
        float m = Math.abs(v) % (2 * limit);
        return m > limit ? limit * 2 - m : m;
    }

    private int sample(Plane q, float x, float y) {
        return q.at(mirror(x, w), mirror(y, h));
    }

    private static float sin(double radians) {
        return (float) Math.sin(radians);
    }

    private static float cos(double radians) {
        return (float) Math.cos(radians);
    }

    private static float fract(float v) {
        return v - (float) Math.floor(v);
    }

    private static float sq(float x) {
        return x * x;
    }

    private static float length(float x, float y) {
        return (float) Math.sqrt(x * x + y * y);
    }

    private static float noise(int x) {
        x = (x ^ (x >>> 16)) * 0x7feb352d;
        x = (x ^ (x >>> 15)) * 0x846ca68b;
        return ((x ^ (x >>> 16)) & 0x00ffffff) / 16777216f;
    }

    /** Inverse affine sampling with a mirrored apron for off-centre pivots and very wide shots. */
    private Bitmap camera() {
        Plane src = new Plane(f.src);
        float zoom = 1, twist = 0, push = 0, cross = 0, stretch = 1;
        float travel = power * edge;
        switch (style) {
            case PUNCH -> zoom += power * (.22f + .26f * detail);
            case JOLT -> {
                float t = TAU * (phase * 3.35f * detail + noise(seed));
                push = travel * (.08f * cos(t) + .037f * sin(t * 1.73));
                cross = travel * .066f * sin(t * 1.23f + .2);
                twist = power * .065f * cos(t * .85f);
                zoom += power * .22f;
            }
            case ROLL -> {
                twist = (float) Math.atan2(dy, dx) * power * cos(phase * 3.9f * detail);
                zoom += power * .24f;
            }
            case SWIPE -> {
                push = travel * (.13f + detail * .23f);
                zoom += power * .12f;
            }
            case STRETCH -> stretch += power * (detail * .52f + .14f);
            default -> throw new AssertionError(style);
        }
        float c = cos(twist) / zoom, s = sin(twist) / zoom;
        float scale = 1 / stretch - 1;
        float a = c + dx * dx * scale,
                e = s + dx * dy * scale,
                u = -s + dx * dy * scale,
                v = c + dy * dy * scale;
        float tx = cx + push * dx - cross * dy, ty = cy + push * dy + cross * dx;
        return f.rows(
                false,
                (pixels, off, y) -> {
                    float rowX = tx + (y - cy) * e, rowY = ty + (y - cy) * v;
                    for (int x = 0; x < w; x++)
                        pixels[off + x] = sample(src, rowX + (x - cx) * a, rowY + (x - cx) * u);
                });
    }

    private Bitmap lens() {
        Plane src = new Plane(f.src);
        float waveFront = .13f + phase * .94f;
        float frequency = 37 * detail / edge;
        float ripple = power * .041f * edge;
        float focal = .34f * power * (.5f + detail * .5f);
        float slit = (.16f + .06f * phase) * edge / detail;
        return f.rows(
                false,
                (pixels, off, y) -> {
                    float ry = y - cy;
                    for (int x = 0; x < w; x++) {
                        float rx = x - cx, sx = x, sy = y;
                        int p = src.pixels[y * w + x];
                        switch (style) {
                            case WAVE -> {
                                float d = length(rx, ry) / edge;
                                float delta = (d - waveFront) * detail;
                                float k = unit(1 - Math.abs(delta) * 4.1f);
                                float gain =
                                        k
                                                * k
                                                * power
                                                * .065f
                                                * sin(delta * 26 + 1.15f)
                                                / Math.max(.05f, d);
                                sx += gain * rx;
                                sy += gain * ry;
                            }
                            case MELT -> {
                                float shift =
                                        ripple
                                                * sin(
                                                        (rx * dy + ry * dx) * frequency
                                                                - phase * TAU
                                                                + seed);
                                sx += dx * shift;
                                sy -= dy * shift;
                            }
                            case MIRROR -> {
                                float dist = rx * dx + ry * dy;
                                float delta = fold(dist + slit, slit) - dist;
                                sx += dx * delta;
                                sy += dy * delta;
                            }
                            case ZOOM -> {
                                // Average along a radial segment. Accumulate in premultiplied
                                // space.
                                float aa = 0, rr = 0, gg = 0, bb = 0;
                                for (int k = 0; k < 8; k++) {
                                    float d = focal * k / 7f;
                                    int q = src.at(x - rx * d, y - ry * d);
                                    int alpha = q >>> 24;
                                    aa += alpha;
                                    rr += red(q) * alpha;
                                    gg += green(q) * alpha;
                                    bb += blue(q) * alpha;
                                }
                                pixels[off + x] =
                                        aa < 4
                                                ? 0
                                                : rgb(
                                                        ch(aa * .125f) << 24,
                                                        rr / aa,
                                                        gg / aa,
                                                        bb / aa);
                                continue;
                            }
                            default -> throw new AssertionError(style);
                        }
                        int color = sample(src, sx, sy);
                        pixels[off + x] = style == CutStyle.MIRROR ? mix(p, color, power) : color;
                    }
                });
    }

    private static float fold(float pos, float halfWidth) {
        float q = Math.abs(pos) % (4 * halfWidth);
        return (q > 2 * halfWidth ? 4 * halfWidth - q : q) - halfWidth;
    }

    private Bitmap channel() {
        Plane src = new Plane(f.src);
        float separation = edge * power * .037f * detail;
        int ticks = (int) (phase * 16) * 1307 + seed * 9781;
        float freq = detail * 170 / edge;
        return f.rows(
                false,
                (pixels, off, y) -> {
                    int band = (int) (y * 23 * detail / edge) + ticks;
                    float offset =
                            switch (style) {
                                case GLITCH ->
                                        noise(band) > .64f
                                                ? (noise(band + 79) - .5f) * edge * .42f * power
                                                : 0;
                                case TAPE ->
                                        (sin(y * freq * .116 + phase * TAU)
                                                        + .28f * sin(y * freq * .7 - phase * TAU))
                                                * edge
                                                * .0072f
                                                * power;
                                default -> 0;
                            };
                    float stripes = .5f + .5f * cos(y * freq * TAU + phase * 4);
                    float shift =
                            separation
                                    * (style == CutStyle.TAPE
                                            ? .23f
                                            : style == CutStyle.GLITCH ? .72f : 1);
                    for (int x = 0; x < w; x++) {
                        int p = src.pixels[y * w + x];
                        if (style == CutStyle.ECHO) {
                            float d = separation * (2.2f + phase * 3.3f);
                            int ghost = sample(src, x + dx * d, y + dy * d);
                            int wash =
                                    rgb(
                                            ghost,
                                            red(ghost) * r / 255,
                                            green(ghost) * g / 255,
                                            blue(ghost) * b / 255);
                            pixels[off + x] = mix(p, wash, .5f * power);
                            continue;
                        }
                        float px = x + offset;
                        int center = offset == 0 ? p : sample(src, px, y);
                        int left = sample(src, px - dx * shift, y - dy * shift);
                        int right = sample(src, px + dx * shift, y + dy * shift);
                        // Transparent neighbours must not contribute their hidden RGB values.
                        float red = red(center) + (red(left) - red(center)) * (left >>> 24) / 255f;
                        float blue =
                                blue(center) + (blue(right) - blue(center)) * (right >>> 24) / 255f;
                        float l = 1, grain = 0;
                        if (style == CutStyle.TAPE) {
                            l = 1 - power * .34f * stripes;
                            grain = power * (noise(x * 689 + y * 1987 + ticks) - .25f) * 36;
                        }
                        pixels[off + x] =
                                rgb(
                                        center,
                                        red * l + grain,
                                        green(center) * l + grain,
                                        blue * l + grain);
                    }
                });
    }

    private Bitmap print() {
        Plane img = new Plane(f.src);
        int radius = Math.max(1, Math.round(edge * .0032f * detail));
        float dotScale = 1 / Math.max(3, edge / (52 * detail));
        return f.rows(
                false,
                (pixels, off, y) -> {
                    int up = Math.max(0, y - radius) * w, down = Math.min(h - 1, y + radius) * w;
                    for (int x = 0; x < w; x++) {
                        int p = img.pixels[y * w + x];
                        if ((p >>> 24) == 0) {
                            pixels[off + x] = 0;
                            continue;
                        }
                        float lum = luma(p) / 255f;
                        float a =
                                diff(
                                        p,
                                        img.pixels[y * w + Math.max(0, x - radius)],
                                        img.pixels[y * w + Math.min(w - 1, x + radius)]);
                        float bdiff = diff(p, img.pixels[up + x], img.pixels[down + x]);
                        float edgeInk = unit((a + bdiff) * .0053f);
                        float tone;
                        if (style == CutStyle.NEON) tone = unit(edgeInk * 1.8f + .17f * lum);
                        else if (style == CutStyle.INK)
                            tone = ramp((lum - .4f) * 8 + .55f - edgeInk * 4);
                        else {
                            float u = fract(((x - cx) * dx + (y - cy) * dy) * dotScale) - .5f;
                            float v = fract(((y - cy) * dx - (x - cx) * dy) * dotScale) - .5f;
                            tone =
                                    ramp(
                                            (u * u + v * v - (1 - lum) * .344f) * 32
                                                    + .35f
                                                    - 2 * edgeInk);
                        }
                        float k = power;
                        pixels[off + x] =
                                rgb(
                                        p,
                                        red(p) * (1 - k) + k * (8 + (r - 8) * tone),
                                        green(p) * (1 - k) + k * (8 + (g - 8) * tone),
                                        blue(p) * (1 - k) + k * (15 + (b - 15) * tone));
                    }
                });
    }

    private static float diff(int center, int left, int right) {
        int base = luma(center);
        float a = (luma(left) - base) * (left >>> 24) / 255f;
        float b = (luma(right) - base) * (right >>> 24) / 255f;
        return Math.abs(a - b) + .44f * (Math.abs(a) + Math.abs(b));
    }

    private Bitmap action() {
        int count = Math.round(162 * detail);
        float flicker = phase * TAU;
        return f.rows(
                true,
                (pixels, off, y) -> {
                    float ry = (y - cy) / edge;
                    for (int x = 0; x < w; x++) {
                        float rx = (x - cx) / edge, u = rx * dx + ry * dy, v = ry * dx - rx * dy;
                        float wgt;
                        if (style == CutStyle.RAYS) {
                            float distance = length(u, v);
                            if (distance < .105f) continue;
                            float theta = (float) Math.atan2(v, u) * (count / TAU) + count;
                            int sector = (int) theta;
                            int id = seed * 10007 + sector % count;
                            float rand = noise(id), center = .22f + .56f * noise(id + 991);
                            float radius =
                                    distance - .15f - .36f * rand - .07f * sin(flicker + rand * 17);
                            float width =
                                    .022f + unit(radius * 2) * (.09f + .29f * noise(id + 411));
                            wgt =
                                    ramp(radius * 5)
                                            * ramp(
                                                    (width - Math.abs(fract(theta) - center)) * 11
                                                            + .5f);
                        } else {
                            float lane = (v + 8) * count;
                            int id = (int) lane + seed * 17389;
                            float offset = noise(id);
                            float half = .37f * sq(offset) + .03f;
                            float point = fract(u * .48f + noise(id + 817) - phase * .66f) - .5f;
                            float strip = unit(1 - Math.abs(point) / half);
                            wgt =
                                    strip
                                            * ramp(
                                                    (strip * .43f - Math.abs(fract(lane) - .5f)) * 8
                                                            + .5f);
                            wgt *= ramp((Math.abs(v) + .45f * Math.abs(u) - .06f) * 5);
                        }
                        if (wgt <= 0) continue;
                        int p = pixels[off + x];
                        pixels[off + x] = mix(p, (p & 0xff000000) | (tint & 0xffffff), wgt * power);
                    }
                });
    }

    private Bitmap film() {
        Plane soft = style == CutStyle.HALO ? f.blur(.31f * detail) : null;
        float sweep = (.77f - 1.42f * phase);
        float height = .5f * (1 - .82f * power);
        return f.rows(
                true,
                (pixels, off, y) -> {
                    float ry = (y - cy) / edge;
                    for (int x = 0; x < w; x++) {
                        int p = pixels[off + x];
                        float rx = (x - cx) / edge;
                        int a = red(p), mid = green(p), lo = blue(p);
                        switch (style) {
                            case LIGHT -> pixels[off + x] = screen(p, r, g, b, power);
                            case INVERSE ->
                                    pixels[off + x] =
                                            rgb(
                                                    p,
                                                    a + power * (255 - 2 * a),
                                                    mid + power * (255 - 2 * mid),
                                                    lo + power * (255 - 2 * lo));
                            case NOIR -> {
                                float tone = ramp((luma(p) - 38) / 199f);
                                pixels[off + x] =
                                        mix(p, rgb(p, r * tone, g * tone, b * tone), power);
                            }
                            case BURN -> {
                                float u =
                                        (rx * dx + ry * dy)
                                                - sweep
                                                + .12f
                                                        * sin(
                                                                (ry * dx - rx * dy) * detail * 5
                                                                        + phase * TAU
                                                                        + seed);
                                float k = unit(1.38f - Math.abs(u) * 1.8f) * power;
                                float hot = ramp((k - .55f) * 2.65f);
                                pixels[off + x] =
                                        screen(
                                                p,
                                                r + hot * (255 - r),
                                                g + hot * (255 - g),
                                                b + hot * (255 - b),
                                                k);
                            }
                            case HALO -> {
                                int q = f.soft(soft, x, y);
                                float k = power * (q >>> 24) / 255f * (.36f + ramp(luma(q) / 200f));
                                pixels[off + x] =
                                        screen(
                                                p,
                                                r * red(q) / 255f,
                                                g * green(q) / 255f,
                                                b * blue(q) / 255f,
                                                k);
                            }
                            case BARS -> {
                                float s = Math.abs((y + .5f) / h - .5f);
                                float k = ramp((s - height) * h * .5f + .5f);
                                pixels[off + x] = mix(p, (p & 0xff000000) | (tint & 0xffffff), k);
                            }
                            default -> throw new AssertionError(style);
                        }
                    }
                });
    }

    private static int screen(int p, float r, float g, float b, float k) {
        return rgb(
                p,
                red(p) + (255 - red(p)) * r * k / 255f,
                green(p) + (255 - green(p)) * g * k / 255f,
                blue(p) + (255 - blue(p)) * b * k / 255f);
    }
}
