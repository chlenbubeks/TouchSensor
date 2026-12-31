package com.nodeframe.mobile;

import static com.nodeframe.mobile.TopRaster.mix;

import android.graphics.Bitmap;

import com.nodeframe.mobile.GraphDocument.Step;

/**
 * Timeline tools are ordinary CPU TOPs. Coordinates are fractions of the picture, with (0,0) at top
 * left. Effects never mutate their input, which can be a cached still or a shared graph branch.
 * Rows are streamed to the output, including at full export resolution.
 */
final class TopEdit {
    final int w, h, edge;
    final Bitmap src;
    final Step s;

    private TopEdit(Bitmap src, Step step) {
        this.src = src;
        s = step;
        w = src.getWidth();
        h = src.getHeight();
        edge = Math.min(w, h);
    }

    static Bitmap apply(Bitmap src, Step step, long ms) {
        if (src == null) return null;
        TopEdit f = new TopEdit(src, step);
        return switch (step.type) {
            case TOP_REGION -> f.region();
            case TOP_BALANCE -> EditColor.balance(f);
            case TOP_CLEANUP -> EditColor.cleanup(f);
            case TOP_HUE_RANGE -> EditColor.hue(f);
            case TOP_MOTION_BLUR -> f.lens();
            case TOP_CARD -> f.card();
            case TOP_MATTE_BARS -> f.matte();
            case TOP_CAMERA_MOVE -> f.camera(ms);
            case TOP_IMPACT -> ImpactRaster.render(f);
            default -> throw new IllegalArgumentException(step.type.name());
        };
    }

    // Only spatial transforms need a full random-access input array.
    interface Row {
        void draw(int[] pixels, int start, int y);
    }

    Bitmap filtered(int operation, Plane src, Plane extra, float... params) {
        if (!NativeRaster.canFilter(w * h)) return null;
        int[] out = new int[w * h];
        if (!NativeRaster.filter(operation, src.pixels, out, w, h,
                extra == null ? null : extra.pixels, params)) return null;
        Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        result.setPixels(out, 0, w, 0, 0, w, h);
        return result;
    }

    Bitmap rows(boolean copy, Row draw) {
        int chunk = Math.min(h, Math.max(1, 65536 / w));
        int[] buf = new int[chunk * w];
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < h; y += chunk) {
            int n = Math.min(chunk, h - y);
            if (copy) src.getPixels(buf, 0, w, 0, y, w, n);
            for (int j = 0; j < n; j++) draw.draw(buf, j * w, y + j);
            out.setPixels(buf, 0, w, 0, y, w, n);
        }
        return out;
    }

    static float clamp(float x, float min, float max) {
        return Math.max(min, Math.min(x, max));
    }

    static float unit(float x) {
        return clamp(x, 0, 1);
    }

    static int clip(int x, int last) {
        return Math.max(0, Math.min(x, last));
    }

    static int ch(float v) {
        return clip(Math.round(v), 255);
    }

    static int red(int p) {
        return (p >> 16) & 255;
    }

    static int green(int p) {
        return (p >> 8) & 255;
    }

    static int blue(int p) {
        return p & 255;
    }

    static int luma(int p) {
        return (54 * red(p) + 183 * green(p) + 19 * blue(p) + 128) >> 8;
    }

    static int rgb(int src, float r, float g, float b) {
        return (src & 0xff000000) | (ch(r) << 16) | (ch(g) << 8) | ch(b);
    }

    static int dim(int p, float v) {
        return rgb(p, red(p) * v, green(p) * v, blue(p) * v);
    }

    static int opaque(int r, int g, int b) {
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    static float ramp(float t) {
        t = unit(t);
        return t * t * (3 - 2 * t);
    }

    float v(int i, float min, float max) {
        return clamp(s.safeValue(i), min, max);
    }

    float v(int i) {
        return v(i, 0, 1);
    }

    int mode(int last) {
        return clip(Math.round(s.safeValue(0)), last);
    }

    int color(int i) {
        return opaque(ch(255 * v(i)), ch(255 * v(i + 1)), ch(255 * v(i + 2)));
    }

    // Straight ARGB input. Sampling and compositing are weighted by alpha.
    static int over(int base, int fg, float opacity) {
        float a = (fg >>> 24) * unit(opacity);
        if (a <= 0) return base;
        if (a >= 255) return fg;
        float b = (base >>> 24) * (1 - a / 255f), total = a + b;
        return rgb(
                ch(total) << 24,
                (red(fg) * a + red(base) * b) / total,
                (green(fg) * a + green(base) * b) / total,
                (blue(fg) * a + blue(base) * b) / total);
    }

    static final class Plane {
        final int[] pixels;
        final int width, height;

        Plane(Bitmap b) {
            width = b.getWidth();
            height = b.getHeight();
            pixels = TopRaster.pixels(b);
        }

        int at(float x, float y) {
            x = clamp(x, 0, width - 1);
            y = clamp(y, 0, height - 1);
            int i = (int) x, j = (int) y, k = j * width + i;
            int right = k + (i + 1 < width ? 1 : 0), next = j + 1 < height ? width : 0;
            return mix(
                    mix(pixels[k], pixels[right], x - i),
                    mix(pixels[k + next], pixels[right + next], x - i),
                    y - j);
        }

        int near(float x, float y) {
            return pixels[clip(Math.round(y), height - 1) * width + clip(Math.round(x), width - 1)];
        }
    }

    // Two separable box passes in a bounded working buffer. Divide RGB by the window's
    // total alpha so translucent images do not pick up a dark edge from empty space.
    static void sweep(int[] in, int[] out, int n, int lines, int dx, int dy, int r) {
        if ((dx == 1 && dy == n || dy == 1 && dx == lines) &&
                NativeRaster.filter(NativeRaster.SWEEP, in, out, n, lines, null,
                        dx == 1 ? 0 : 1, r)) return;
        int k = 2 * r + 1;
        for (int j = 0; j < lines; j++) {
            int base = j * dy, a = 0, rr = 0, g = 0, b = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[base + clip(i, n - 1) * dx], alpha = p >>> 24;
                a += alpha;
                rr += red(p) * alpha;
                g += green(p) * alpha;
                b += blue(p) * alpha;
            }
            for (int i = 0; i < n; i++) {
                int alpha = (a + r) / k;
                out[base + i * dx] =
                        alpha == 0
                                ? 0
                                : (alpha << 24)
                                        | (((rr + a / 2) / a) << 16)
                                        | (((g + a / 2) / a) << 8)
                                        | ((b + a / 2) / a);
                int p = in[base + clip(i - r, n - 1) * dx],
                        q = in[base + clip(i + r + 1, n - 1) * dx];
                int x = p >>> 24, y = q >>> 24;
                a += y - x;
                rr += red(q) * y - red(p) * x;
                g += green(q) * y - green(p) * x;
                b += blue(q) * y - blue(p) * x;
            }
        }
    }

    Plane blur(float amount) {
        float scale = Math.min(1, 640f / Math.max(w, h));
        int dw = Math.max(1, Math.round(w * scale)), dh = Math.max(1, Math.round(h * scale));
        Bitmap small = dw == w && dh == h ? src : Bitmap.createScaledBitmap(src, dw, dh, true);
        Plane p = new Plane(small);
        if (small != src) small.recycle();
        int[] tmp = new int[dw * dh];
        int rad = Math.max(1, Math.round(Math.min(dw, dh) * amount * .091f));
        for (int pass = 0; pass < 2; pass++) {
            sweep(p.pixels, tmp, dw, dh, 1, dw, rad);
            sweep(tmp, p.pixels, dh, dw, dw, 1, rad);
        }
        return p;
    }

    int soft(Plane p, int x, int y) {
        return p.at((x + .5f) * p.width / w - .5f, (y + .5f) * p.height / h - .5f);
    }

    static float distance(float x, float y, float halfW, float halfH, float r) {
        float dx = Math.abs(x) - halfW + r, dy = Math.abs(y) - halfH + r;
        if (dx <= 0 || dy <= 0) return Math.max(dx, dy) - r;
        return (float) Math.sqrt(dx * dx + dy * dy) - r;
    }

    private Bitmap region() {
        int mode = mode(7);
        float cx = w * v(1),
                cy = h * v(2),
                rx = w * v(3, .01f, 1.5f) * .5f,
                ry = h * v(4, .01f, 1.5f) * .5f;
        boolean oval = v(5) >= .999f;
        float round = v(5) * Math.min(rx, ry),
                feather = Math.max(1, v(6) * Math.min(rx, ry)),
                amount = v(7);
        if (amount <= 0) return src;
        int tint = color(8), block = Math.max(2, Math.round(edge * (.015f + amount * .14f)));
        float mag = 1 + amount * 4, stroke = Math.max(1, edge * (.003f + .032f * amount));
        Plane soft = mode == 0 || mode == 5 ? blur(amount) : null;
        Plane image = mode == 4 || mode == 1 ? new Plane(src) : null;
        boolean outside = mode == 3 || mode == 5 || mode == 7;
        int x0 = outside ? 0 : Math.max(0, (int) (cx - rx - stroke - 2));
        int x1 = outside ? w : Math.min(w, (int) Math.ceil(cx + rx + stroke + 2));
        return rows(
                true,
                (buf, start, y) -> {
                    float dy = y + .5f - cy;
                    if (!outside && Math.abs(dy) > ry + stroke + 1) return;
                    for (int x = x0; x < x1; x++) {
                        int i = start + x, p = buf[i];
                        float dx = x + .5f - cx;
                        float d =
                                oval
                                        ? ((float)
                                                                Math.sqrt(
                                                                        dx * dx / (rx * rx)
                                                                                + dy * dy
                                                                                        / (ry * ry))
                                                        - 1)
                                                * Math.min(rx, ry)
                                        : distance(dx, dy, rx, ry, round);
                        float mask =
                                mode == 6
                                        ? ramp(.5f + (stroke * .5f - Math.abs(d)) / feather)
                                        : ramp((.5f - d) / feather);
                        if (outside) mask = 1 - mask;
                        if (mask <= 0) continue;
                        int q =
                                switch (mode) {
                                    case 0, 5 -> soft(soft, x, y);
                                    case 1 ->
                                            image.near(
                                                    x / block * block + block / 2,
                                                    y / block * block + block / 2);
                                    case 2 -> mix(p, tint, amount);
                                    case 3 -> dim(p, 1 - amount);
                                    case 4 ->
                                            mix(
                                                    image.at(
                                                            cx - .5f + dx / mag,
                                                            cy - .5f + dy / mag),
                                                    tint,
                                                    ramp(d + Math.max(1, edge * .008f)));
                                    case 6 -> tint;
                                    case 7 -> {
                                        int l = luma(p);
                                        yield mix(p, rgb(p, l, l, l), amount);
                                    }
                                    default -> p;
                                };
                        buf[i] = mix(p, q, mask);
                    }
                });
    }

    private Bitmap lens() {
        int mode = mode(3);
        float amount = v(1), cx = v(3) * w - .5f, cy = v(4) * h - .5f;
        if (amount == 0) return src;
        double rad = Math.toRadians(v(2, -180, 180));
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        if (mode == 3) {
            float band = edge * v(5) * .5f, fade = Math.max(1, v(6) * edge);
            Plane soft = blur(amount);
            return ImpactRows.render(this,
                    true,
                    (row, i, y) -> {
                        for (int x = 0; x < w; x++) {
                            float d = Math.abs((y - cy) * cos - (x - cx) * sin);
                            if (d > band)
                                row[i + x] =
                                        mix(row[i + x], soft(soft, x, y), ramp((d - band) / fade));
                        }
                    });
        }
        int n = Math.round(v(7, 2, 24));
        float[] a = new float[n], b = new float[n];
        for (int i = 0; i < n; i++) {
            float t = (i / (n - 1f) - .5f) * amount;
            if (mode == 0) {
                a[i] = t * .32f * edge * cos;
                b[i] = t * .32f * edge * sin;
            }
            if (mode == 1) {
                a[i] = 1 + t * .47f;
            }
            if (mode == 2) {
                a[i] = (float) Math.cos(t * .71f);
                b[i] = (float) Math.sin(t * .71f);
            }
        }
        Plane in = new Plane(src);
        if (NativeRaster.canFilter(w * h)) {
            float[] params = new float[4 + 2 * n];
            params[0] = mode;
            params[1] = cx;
            params[2] = cy;
            params[3] = n;
            System.arraycopy(a, 0, params, 4, n);
            System.arraycopy(b, 0, params, 4 + n, n);
            Bitmap fast = filtered(NativeRaster.MOTION, in, null, params);
            if (fast != null) return fast;
        }
        return ImpactRows.render(this,
                false,
                (row, j, y) -> {
                    for (int x = 0; x < w; x++) {
                        int alpha = 0, r = 0, g = 0, blue = 0;
                        float dx = x - cx, dy = y - cy;
                        for (int i = 0; i < n; i++) {
                            int p =
                                    mode == 0
                                            ? in.near(x + a[i], y + b[i])
                                            : in.near(
                                                    cx + a[i] * dx - b[i] * dy,
                                                    cy + b[i] * dx + a[i] * dy);
                            int z = p >>> 24;
                            alpha += z;
                            r += red(p) * z;
                            g += green(p) * z;
                            blue += blue(p) * z;
                        }
                        int opacity = (alpha + n / 2) / n;
                        row[j + x] =
                                opacity == 0
                                        ? 0
                                        : (opacity << 24)
                                                | (((r + alpha / 2) / alpha) << 16)
                                                | (((g + alpha / 2) / alpha) << 8)
                                                | ((blue + alpha / 2) / alpha);
                    }
                });
    }

    private Bitmap camera(long ms) {
        double t = (ms * .001 * v(5, 0, 18) + v(6)) * Math.PI * 2;
        float shake = v(4);
        double angle = Math.toRadians(v(3, -45, 45) + shake * 2.7 * Math.sin(t * .71 + .21));
        float cs = (float) Math.cos(angle), sn = (float) Math.sin(angle);
        float zoom = v(0, 1, 3);
        float shiftX = (v(1) - .5f) * (zoom - 1) * w;
        float shiftY = (v(2) - .5f) * (zoom - 1) * h;
        float jitterX =
                (float)
                        (shake
                                * edge
                                * .045
                                * (.65 * Math.sin(t) + .35 * Math.sin(2.33 * t + .91)));
        float jitterY =
                (float) (shake * edge * .043 * (.7 * Math.cos(t * 1.17) + .3 * Math.sin(2.71 * t)));
        boolean fill = v(7) >= .5f;
        // A constant overscan margin avoids a pumping zoom while the angle changes.
        float margin =
                Math.abs((float) Math.sin(Math.toRadians(Math.abs(v(3, -45, 45)) + shake * 2.7)));
        float scale =
                fill
                        ? Math.max(
                                zoom,
                                1 + margin * Math.max(w / (float) h, h / (float) w) + shake * .091f)
                        : zoom;
        float halfX = (w - 1) * .5f, halfY = (h - 1) * .5f;
        float mx = Math.max(0, (scale - Math.abs(cs)) * halfX - Math.abs(sn) * halfY);
        float my = Math.max(0, (scale - Math.abs(cs)) * halfY - Math.abs(sn) * halfX);
        float dx = fill ? clamp(shiftX + jitterX, -mx, mx) : shiftX + jitterX;
        float dy = fill ? clamp(shiftY + jitterY, -my, my) : shiftY + jitterY;
        if (dx == 0 && dy == 0 && scale == 1 && sn == 0) return src;
        Plane in = new Plane(src);
        Bitmap fast = filtered(NativeRaster.CAMERA, in, null, cs, sn, scale, dx, dy, fill ? 1 : 0);
        if (fast != null) return fast;
        return ImpactRows.render(this,
                false,
                (buf, j, y) -> {
                    float u = halfX + (dx - cs * halfX - sn * (y - halfY)) / scale;
                    float z = halfY + (dy - sn * halfX + cs * (y - halfY)) / scale;
                    for (int x = 0; x < w; x++) {
                        float sx = u + x * cs / scale, sy = z + x * sn / scale;
                        buf[j + x] =
                                !fill && (sx < -.5f || sy < -.5f || sx > w - .5f || sy > h - .5f)
                                        ? 0
                                        : in.at(sx, sy);
                    }
                });
    }

    private Bitmap matte() {
        int mode = mode(2), ink = color(5);
        float ratio = v(1, .3f, 4),
                height = v(2) * h,
                fade = Math.max(1, v(3) * height),
                amount = v(4);
        float padX = Math.max(0, (w - h * ratio) * .5f), padY = Math.max(0, (h - w / ratio) * .5f);
        return ImpactRows.render(this,
                true,
                (buf, j, y) -> {
                    float ny = Math.min(y + .5f, h - y - .5f);
                    float strength =
                            mode == 0
                                    ? unit(padY - ny + .5f)
                                    : ramp((height - (mode == 1 ? h - y - .5f : y + .5f)) / fade);
                    if (strength == 0 && mode != 0) return;
                    for (int x = 0; x < w; x++) {
                        float a =
                                mode == 0
                                        ? Math.max(strength, unit(padX - Math.min(x, w - 1 - x)))
                                        : strength;
                        if (a > 0) buf[j + x] = mix(buf[j + x], ink, a * amount);
                    }
                });
    }

    private Bitmap card() {
        int mode = mode(2), tint = color(9);
        float scale = v(1, .05f, 1),
                ax = v(2),
                ay = v(3),
                outline = v(5) * edge,
                shade = v(6),
                exposure = v(8);
        Plane in = new Plane(src);
        // Fit mode leaves transparent padding on portrait and landscape media.
        int left = w, top = h, right = -1, bottom = -1;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                if ((in.pixels[y * w + x] >>> 24) == 0) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = y;
            }
        if (right < left) return src;
        final float l = left, t = top, sw = right - left + 1, sh = bottom - top + 1;
        float fit = scale * Math.min(w / sw, h / sh), rw = sw * fit * .5f, rh = sh * fit * .5f;
        float cx = rw + (w - rw * 2) * ax, cy = rh + (h - rh * 2) * ay, r = Math.min(rw, rh) * v(4);
        float backScale = Math.max(w / sw, h / sh), spread = Math.max(1, edge * .045f);
        Plane blurred = mode == 0 && v(7) > 0 ? blur(v(7)) : null;
        return rows(
                false,
                (buf, j, y) -> {
                    float dy = y + .5f - cy;
                    float sy = t + sh * .5f + (y + .5f - h * .5f) / backScale - .5f;
                    for (int x = 0; x < w; x++) {
                        float dx = x + .5f - cx, d = distance(dx, dy, rw, rh, r);
                        int p = mode == 2 ? tint : 0;
                        if (mode == 0) {
                            float sx = l + sw * .5f + (x + .5f - w * .5f) / backScale - .5f;
                            int bg =
                                    blurred == null
                                            ? in.at(sx, sy)
                                            : blurred.at(
                                                    (sx + .5f) * blurred.width / w - .5f,
                                                    (sy + .5f) * blurred.height / h - .5f);
                            p = dim(bg | 0xff000000, exposure);
                        }
                        if (shade > 0 && d >= -outline - 1 && d < spread * 2 + outline) {
                            float away = distance(dx, dy - .35f * spread, rw, rh, r) - outline;
                            p = over(p, 0xff000000, shade * ramp(1 - away / spread));
                        }
                        if (outline > 0 && d < outline + .5f && d >= -1)
                            p = over(p, tint, unit(.5f + outline - d));
                        if (d < .5f) {
                            float u = l + clamp((dx + rw) / fit - .5f, 0, sw - 1);
                            float v = t + clamp((dy + rh) / fit - .5f, 0, sh - 1);
                            p = over(p, in.at(u, v), unit(.5f - d));
                        }
                        buf[j + x] = p;
                    }
                });
    }
}
