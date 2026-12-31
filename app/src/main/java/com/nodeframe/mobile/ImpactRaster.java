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
            case PUNCH,
                            JOLT,
                            ROLL,
                            SWIPE,
                            STRETCH,
                            KICK,
                            HANDHELD,
                            SPIN,
                            BASS,
                            JITTER,
                            QUAKE,
                            SNAP ->
                    camera();
            case DRAG -> drag();
            case GHOST -> ghost();
            case SLITS, ELASTIC, SCAN -> warp();
            case SORT -> sort();
            case PRISM -> prism();
            case STARS -> stars();
            case PIXELS -> pixels();
            case DUOTONE -> duotone();
            case LASER -> laser();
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

    // Match Math.round(a + (b - a) * t) for byte values, including half ties. The addition
    // of 0.5 uses double precision so 0.49999997f cannot round up before the cast.
    private static int lerpByte(int a, int b, float t) {
        return (int) ((a + (b - a) * t) + .5);
    }

    private static int pack(int p, float r, float g, float b) {
        int x = (int) (r + .5), y = (int) (g + .5), z = (int) (b + .5);
        if (((x | y | z) >>> 8) != 0) return rgb(p, r, g, b);
        return (p & 0xff000000) | (x << 16) | (y << 8) | z;
    }

    static int opaqueMix(int a, int b, float t) {
        return 0xff000000
                | (lerpByte(red(a), red(b), t) << 16)
                | (lerpByte(green(a), green(b), t) << 8)
                | lerpByte(blue(a), blue(b), t);
    }

    private static int rowMix(int a, int b, float t) {
        return ((a & b) >>> 24) != 255 ? mix(a, b, t) : opaqueMix(a, b, t);
    }

    // Mirror already keeps coordinates in bounds. Keep the original two rounding stages
    // and alpha-weighted interpolation for a translucent footprint.
    private static int at(Plane q, float x, float y) {
        int i = (int) x, j = (int) y, w = q.width, k = j * w + i;
        float fx = x - i, fy = y - j;
        int[] p = q.pixels;
        if (fy == 0) return fx == 0 ? p[k] : rowMix(p[k], p[k + 1], fx);
        if (fx == 0) return rowMix(p[k], p[k + w], fy);
        int a = p[k], b = p[k + 1], c = p[k + w], d = p[k + w + 1];
        if (((a & b & c & d) >>> 24) == 255)
            return opaqueMix(opaqueMix(a, b, fx), opaqueMix(c, d, fx), fy);
        return mix(mix(a, b, fx), mix(c, d, fx), fy);
    }

    private int sample(Plane q, float x, float y) {
        return at(q, mirror(x, w), mirror(y, h));
    }

    // Prism and RGB split need only one channel from each displaced neighbour.
    private float channelTap(Plane q, float x, float y, int shift, int base) {
        x = mirror(x, w);
        y = mirror(y, h);
        int i = (int) x, j = (int) y, k = j * w + i;
        int right = i + 1 < w ? 1 : 0, below = j + 1 < h ? w : 0;
        float fx = x - i, fy = y - j;
        int[] p = q.pixels;
        int a = p[k], b = p[k + right];
        if (fy == 0 && ((a & b) >>> 24) == 255)
            return lerpByte((a >>> shift) & 255, (b >>> shift) & 255, fx);
        int c = p[k + below], d = p[k + below + right];
        if (((a & b & c & d) >>> 24) == 255) {
            int upper = lerpByte((a >>> shift) & 255, (b >>> shift) & 255, fx);
            int lower = lerpByte((c >>> shift) & 255, (d >>> shift) & 255, fx);
            return lerpByte(upper, lower, fy);
        }
        int color = mix(mix(a, b, fx), mix(c, d, fx), fy);
        return base + (((color >>> shift) & 255) - base) * (color >>> 24) / 255f;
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

    /** Reproducible, smoothly interpolated shake. No dependency on wall time or frame rate. */
    private static float path(float t, int key) {
        int base = (int) t;
        float blend = ramp(t - base);
        return (noise(base + key) * (1 - blend) + noise(base + key + 1) * blend) * 2 - 1;
    }

    /** Inverse affine sampling with a mirrored apron for off-centre pivots and very wide shots. */
    private Bitmap camera() {
        Plane src = new Plane(f.src);
        float zoom = 1, twist = 0, push = 0, cross = 0, stretch = 1;
        float travel = power * edge;
        float time = phase * detail;
        switch (style) {
            case KICK -> {
                // A strong push followed by a much smaller return on the same axis.
                float rebound = cos(TAU * time * 1.57) / (1 + time * 3);
                push = travel * .141f * rebound;
                twist = .038f * power * sin(TAU * time * 1.73);
                zoom += power * (.09f + .22f * Math.abs(rebound));
            }
            case HANDHELD -> {
                float t = time * 4.65f;
                int key = seed * 541;
                push = travel * (.041f * path(t, key) + .008f * path(t * 3.8f, key + 109));
                cross = travel * (.036f * path(t, key + 221) + .007f * path(t * 3.4f, key + 324));
                twist = .032f * power * path(t * .81f, key + 437);
                zoom += .102f * power;
            }
            case SPIN -> {
                twist = power * (float) Math.atan2(dy, dx) * cos(TAU * time * 1.84) / (1 + time);
                zoom += .055f * power + .93f * Math.abs(sin(twist));
            }
            case BASS -> {
                float hop = cos(TAU * time * 1.72);
                push = travel * .106f * hop;
                zoom += power * (.135f + .163f * Math.max(0, hop));
                stretch += power * (.093f + .224f * Math.max(0, -hop));
            }
            case JITTER -> {
                // Stepped sample-and-hold contrasts with the smooth handheld trajectory.
                int step = (int) (time * 13.5f) + seed * 2367;
                push = travel * .121f * (noise(step) - .5f);
                cross = travel * .087f * (noise(step + 847) - .5f);
                twist = power * .077f * (noise(step + 1913) - .5f);
                zoom += power * .137f;
            }
            case QUAKE -> {
                float clock = TAU * time + noise(seed) * 2;
                push = travel * (.064f * cos(4.5f * clock) + .029f * sin(7.7f * clock));
                cross = travel * .051f * sin(3.21f * clock + .5f);
                twist = power * .042f * cos(clock * 2.67f);
                zoom += power * .205f;
            }
            case SNAP -> {
                // Offset, skew and squash in one sampling pass for the initial jerk.
                float pulse = power * cos(TAU * time * 1.18) / (1 + time * 2.6f);
                push = edge * .184f * pulse;
                twist = -.109f * pulse;
                zoom += power * .14f + .20f * Math.abs(pulse);
                stretch += .45f * pulse;
            }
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
        if (style != CutStyle.QUAKE) {
            Bitmap fast = f.filtered(NativeRaster.SHAKE, src, null, tx, ty, cx, cy, a, e, u, v);
            if (fast != null) return fast;
        }
        return ImpactRows.render(
                f,
                false,
                (pixels, off, y) -> {
                    float rowX = tx + (y - cy) * e, rowY = ty + (y - cy) * v;
                    if (style == CutStyle.QUAKE) {
                        float roll =
                                travel * .039f * sin((y - cy) * 12.1f / edge - time * 32 + seed);
                        rowX += dx * roll;
                        rowY += dy * roll;
                    }
                    for (int x = 0; x < w; x++)
                        pixels[off + x] = sample(src, rowX + (x - cx) * a, rowY + (x - cx) * u);
                });
    }

    /**
     * Single-sided motion smear. Each pixel belongs to one digital line. Slide a running
     * premultiplied average along it in the chosen direction. Work is O(width * height) even at the
     * largest shutter length. Reuse the plane, with a short history per independent slice.
     */
    private Bitmap drag() {
        int[] data = TopRaster.pixels(f.src);
        boolean horizontal = Math.abs(dx) >= Math.abs(dy);
        int width = horizontal ? w : h, height = horizontal ? h : w;
        int major = (horizontal ? 1 : w) * ((horizontal ? dx : dy) < 0 ? -1 : 1);
        int minor = (horizontal ? w : 1) * ((horizontal ? dy : dx) < 0 ? -1 : 1);
        int origin = (major < 0 ? (1 - width) * major : 0) + (minor < 0 ? (1 - height) * minor : 0);
        float speed = Math.max(Math.abs(dx), Math.abs(dy));
        float slope = Math.min(Math.abs(dx), Math.abs(dy)) / speed;
        int[] offset = new int[width];
        for (int i = 0; i < width; i++) offset[i] = Math.round(i * slope);
        int size = Math.max(2, Math.round(edge * power * speed * detail * (.15f + phase * .16f)));
        // Each diagonal line owns a disjoint subset of pixels and its own sliding history.
        ImpactRows.ranges(
                height + offset[width - 1],
                w * h,
                (first, limit) -> {
                    int[] history = new int[size];
                    int start = 0, end = 0;
                    for (int line = height - 1 - first; line >= height - limit; line--) {
                        while (start < width && line + offset[start] < 0) start++;
                        while (end < width && line + offset[end] < height) end++;
                        int aa = 0, rr = 0, gg = 0, bb = 0, slot = 0;
                        for (int i = start; i < end; i++) {
                            int index = origin + major * i + minor * (line + offset[i]);
                            int point = data[index], a = point >>> 24;
                            if (i - start >= size) {
                                int old = history[slot], last = old >>> 24;
                                aa -= last;
                                rr -= red(old) * last;
                                gg -= green(old) * last;
                                bb -= blue(old) * last;
                            }
                            history[slot] = point;
                            if (++slot == size) slot = 0;
                            aa += a;
                            rr += red(point) * a;
                            gg += green(point) * a;
                            bb += blue(point) * a;
                            int count = Math.min(size, i - start + 1);
                            int smear =
                                    aa == 0
                                            ? 0
                                            : pack(
                                                    ((aa + count / 2) / count) << 24,
                                                    (float) rr / aa,
                                                    (float) gg / aa,
                                                    (float) bb / aa);
                            data[index] = rowMix(point, smear, power);
                        }
                    }
                });
        return TopRaster.bitmap(data, w, h);
    }

    /**
     * Two fading, tinted silhouettes traced from the current image for repeatable reverse seeks.
     */
    private Bitmap ghost() {
        Plane src = new Plane(f.src);
        float gap = edge * detail * (.07f + phase * .11f);
        float ox = dx * gap, oy = dy * gap;
        return ImpactRows.render(
                f,
                false,
                (pixels, off, y) -> {
                    for (int x = 0; x < w; x++) {
                        int p = src.pixels[y * w + x];
                        int near = sample(src, x - ox, y - oy);
                        int far = sample(src, x - 2 * ox, y - 2 * oy);
                        int traces = rowMix(near, far, .38f);
                        int wash =
                                pack(
                                        traces,
                                        red(traces) * r / 255,
                                        green(traces) * g / 255,
                                        blue(traces) * b / 255);
                        int doubled = rowMix(p, wash, .54f * power);
                        float light = power * (wash >>> 24) / 255f * .52f;
                        pixels[off + x] =
                                screen(doubled, red(wash), green(wash), blue(wash), light);
                    }
                });
    }

    private float slit(int band) {
        float weight = .33f + noise(band + seed * 8923) * .67f;
        float sign = (band & 1) == 0 ? 1 : -1;
        return sign * power * edge * .2f * weight * cos(phase * (3 + 4 * weight));
    }

    private Bitmap warp() {
        Plane src = new Plane(f.src);
        float density = 17 * detail / edge;
        if (style == CutStyle.SLITS && NativeRaster.canFilter(w * h)) {
            // A band has one offset for the entire frame. Use the same trig as the reference.
            int limit = (int) Math.ceil((w + h) * density) + 2;
            if (limit > 0 && limit <= 4096) {
                int[] offsets = new int[2 * limit + 1];
                for (int k = -limit; k <= limit; k++)
                    offsets[k + limit] = Float.floatToRawIntBits(slit(k));
                int[] out = new int[w * h];
                if (NativeRaster.filter(NativeRaster.SLITS, src.pixels, out, w, h, offsets,
                        cx, cy, dx, dy, density, limit))
                    return TopRaster.bitmap(out, w, h);
            }
        }
        float wave = power * cos(TAU * phase * detail * 1.45f);
        float sweep = (phase * 1.6f - .28f) * edge;
        float span = (.19f + detail * .26f) * edge;
        return ImpactRows.render(
                f,
                false,
                (pixels, off, y) -> {
                    float ry = y - cy;
                    int lastBand = Integer.MIN_VALUE;
                    float lastMove = 0;
                    for (int x = 0; x < w; x++) {
                        float rx = x - cx;
                        float u = rx * dx + ry * dy;
                        float v = ry * dx - rx * dy;
                        float move;
                        switch (style) {
                            case SLITS -> {
                                int band = (int) Math.floor(v * density);
                                if (lastBand == band) {
                                    move = lastMove;
                                    break;
                                }
                                lastBand = band;
                                move = slit(band);
                                lastMove = move;
                            }
                            case ELASTIC -> {
                                // Directional rubber-sheet pull, strongest near the selected pin.
                                float k = 1 / (1 + (11 * u * u + 2.5f * v * v) / (edge * edge));
                                move = -.99f * u * k * wave;
                            }
                            case SCAN -> {
                                // Hold a scan line and stretch it over the band moving behind it.
                                float distance = sweep - u;
                                move =
                                        distance < 0 || distance >= span
                                                ? 0
                                                : distance
                                                        * power
                                                        * ramp((1 - distance / span) * 3.5f);
                            }
                            default -> throw new AssertionError(style);
                        }
                        pixels[off + x] =
                                move == 0
                                        ? src.pixels[y * w + x]
                                        : sample(src, x + dx * move, y + dy * move);
                    }
                });
    }

    /**
     * Stable luma ordering in offset horizontal runs. Translucent pixels retain their masks. Each
     * row uses the same scratch arrays, even when the sort spans most of the picture.
     */
    private Bitmap sort() {
        int length = Math.max(3, Math.round(.28f * edge * detail));
        int[] counts = new int[128], ranked = new int[length];
        int stripe = Math.max(1, Math.round(edge / 115));
        // This scan reuses a single counting-sort table. Keep its scratch local to one thread.
        return f.rows(
                true,
                (pixels, off, y) -> {
                    int id = y / stripe + seed * 1013;
                    float fraction = fract(noise(id) + phase * .64f);
                    boolean backwards = noise(id + 4861) < .5f;
                    for (int j = -Math.round(length * fraction); j < w; j += length) {
                        int first = Math.max(0, j), last = Math.min(w, j + length);
                        if (last - first < 2) continue;
                        java.util.Arrays.fill(counts, 0);
                        for (int x = first; x < last; x++) {
                            int c = pixels[off + x];
                            if ((c >>> 24) > 0) counts[luma(c) >> 1]++;
                        }
                        int n = 0;
                        for (int i = 0; i < counts.length; i++) {
                            int count = counts[i];
                            counts[i] = n;
                            n += count;
                        }
                        for (int x = first; x < last; x++) {
                            int c = pixels[off + x];
                            if ((c >>> 24) > 0) ranked[counts[luma(c) >> 1]++] = c;
                        }
                        int k = backwards ? n - 1 : 0;
                        for (int x = first; x < last; x++) {
                            int c = pixels[off + x];
                            if ((c >>> 24) == 0) continue;
                            int q = ranked[k];
                            // Do not let barely visible pixels paint opaque ones.
                            float fade = Math.min(1, (q >>> 24) / (float) (c >>> 24));
                            pixels[off + x] =
                                    rowMix(c, (c & 0xff000000) | (q & 0xffffff), power * fade);
                            k += backwards ? -1 : 1;
                        }
                    }
                });
    }

    private Bitmap prism() {
        Plane src = new Plane(f.src);
        float shift = .144f * power * detail * (1 + phase * .49f);
        return ImpactRows.render(
                f,
                false,
                (pixels, off, y) -> {
                    float ry = y - cy;
                    for (int x = 0; x < w; x++) {
                        float rx = x - cx;
                        float rr = (rx * rx + ry * ry) / (edge * edge);
                        float bend = shift * rr / (.24f + rr);
                        float u = (rx * dx - ry * dy) * bend, v = (ry * dx + rx * dy) * bend;
                        int p = src.pixels[y * w + x];
                        pixels[off + x] =
                                pack(
                                        p,
                                        channelTap(src, x + u, y + v, 16, red(p)),
                                        green(p),
                                        channelTap(src, x - u, y - v, 0, blue(p)));
                    }
                });
    }

    /** Put four-point glints on real highlights. The search grid is stable as phase advances. */
    private Bitmap stars() {
        int[] data = TopRaster.pixels(f.src);
        int cell = Math.max(6, Math.round(edge * .184f / detail));
        int step = Math.max(1, Math.round(edge / 580));
        int rows = (h + cell - 1) / cell, cols = (w + cell - 1) / cell;
        int[] centers = new int[rows * cols];
        for (int j = 0; j < centers.length; j++) {
            int x0 = (j % cols) * cell, y0 = (j / cols) * cell;
            int id = j + seed * 311;
            int best = -1;
            float highest = 102f;
            int xmax = Math.min(w, x0 + cell), ymax = Math.min(h, y0 + cell);
            float focusX = x0 + noise(id) * cell, focusY = y0 + noise(id + 1291) * cell;
            for (int y = y0; y < ymax; y += step)
                for (int x = x0; x < xmax; x += step) {
                    int at = y * w + x, c = data[at];
                    float score =
                            luma(c) * (c >>> 24) / 255f
                                    - 128 * (sq(x - focusX) + sq(y - focusY)) / (cell * cell);
                    if (score > highest) {
                        highest = score;
                        best = at;
                    }
                }
            centers[j] = best;
        }

        for (int j = 0; j < centers.length; j++) {
            int at = centers[j];
            if (at < 0) continue;
            int x0 = at % w, y0 = at / w;
            float blink = .5f + .5f * sin(TAU * (phase + noise(j + seed * 3967)));
            float radius = Math.max(2, cell * (.21f + .29f * blink));
            float gain = power * (.22f + .78f * blink);
            int pad = (int) Math.ceil(radius);
            float thickness = Math.max(.69f, radius * .048f);
            int xmax = Math.min(x0 + pad, w - 1), ymax = Math.min(y0 + pad, h - 1);
            for (int y = Math.max(0, y0 - pad); y <= ymax; y++) {
                for (int x = Math.max(0, x0 - pad); x <= xmax; x++) {
                    float u = Math.abs((x - x0) * dx + (y - y0) * dy);
                    float v = Math.abs((y - y0) * dx - (x - x0) * dy);
                    float fall = unit(1 - Math.max(u, v) / radius);
                    float core = sq(unit(1 - (u + v) * 2.45f / radius));
                    float beam = unit(fall * 1.63f - Math.min(u, v) / thickness) * fall;
                    int i = y * w + x;
                    data[i] = screen(data[i], r, g, b, unit(beam * gain + core * gain * 2));
                }
            }
        }
        return TopRaster.bitmap(data, w, h);
    }

    private Bitmap pixels() {
        // Average each cell in premultiplied space, with a soft dark gap at the display seams.
        int[] data = TopRaster.pixels(f.src);
        int size = Math.max(2, Math.round(edge / 67 * detail * (1 + phase)));
        ImpactRows.ranges(
                (h + size - 1) / size,
                w * h,
                (first, limit) -> {
                    for (int y0 = size * first; y0 < size * limit; y0 += size) {
                        for (int x0 = 0; x0 < w; x0 += size) {
                            int xmax = Math.min(w, x0 + size), ymax = Math.min(h, y0 + size);
                            long aa = 0, rr = 0, gg = 0, bb = 0;
                            for (int y = y0; y < ymax; y++)
                                for (int x = x0; x < xmax; x++) {
                                    int c = data[y * w + x], alpha = c >>> 24;
                                    aa += alpha;
                                    rr += red(c) * alpha;
                                    gg += green(c) * alpha;
                                    bb += blue(c) * alpha;
                                }
                            if (aa == 0) continue;
                            float cr = (float) rr / aa, cg = (float) gg / aa, cb = (float) bb / aa;
                            float scan =
                                    1 - .16f * sq(.5f + .5f * cos(TAU * (phase * 2 - y0 * 4f / h)));
                            for (int y = y0; y < ymax; y++)
                                for (int x = x0; x < xmax; x++) {
                                    int i = y * w + x;
                                    float u = (x - x0 + .5f) * 2 / size - 1,
                                            v = (y - y0 + .5f) * 2 / size - 1;
                                    float shape = sq(sq(u)) + sq(sq(v));
                                    float light = scan * (1.19f - .73f * ramp(shape * 1.72f));
                                    if (size <= 4 && (x == x0 || y == y0)) light *= .61f;
                                    data[i] =
                                            rowMix(
                                                    data[i],
                                                    pack(
                                                            data[i],
                                                            cr * light,
                                                            cg * light,
                                                            cb * light),
                                                    power);
                                }
                        }
                    }
                });
        return TopRaster.bitmap(data, w, h);
    }

    private Bitmap duotone() {
        float contrast = (.38f + detail * .94f) / 255;
        float offset = .49f - .14f * phase;
        float sr = 12 + .15f * (255 - r), sg = 4 + .1f * (255 - g), sb = 31 + .52f * (255 - b);
        return ImpactRows.render(
                f,
                true,
                (pixels, off, y) -> {
                    for (int x = 0; x < w; x++) {
                        int c = pixels[off + x];
                        float k = ramp((luma(c) - 125) * contrast + offset);
                        int tone = pack(c, sr + k * (r - sr), sg + k * (g - sg), sb + k * (b - sb));
                        pixels[off + x] = rowMix(c, tone, power);
                    }
                });
    }

    /** Lit contours travel across the picture. The matte never grows into transparent pixels. */
    private Bitmap laser() {
        Plane img = new Plane(f.src);
        int radius = Math.max(1, Math.round((.5f + edge * .0045f) * detail));
        float sweep = (phase - .23f) * 1.41f;
        return ImpactRows.render(
                f,
                false,
                (pixels, off, y) -> {
                    int up = Math.max(0, y - radius) * w, down = Math.min(h - 1, y + radius) * w;
                    for (int x = 0; x < w; x++) {
                        int p = img.pixels[y * w + x];
                        float gx =
                                diff(
                                        p,
                                        img.pixels[y * w + Math.max(0, x - radius)],
                                        img.pixels[y * w + Math.min(w - 1, x + radius)]);
                        float gy = diff(p, img.pixels[up + x], img.pixels[down + x]);
                        float k = unit((gx + gy) * .0072f);
                        float dist = ((x - cx) * dx + (y - cy) * dy) / edge - sweep;
                        float beam = 1 / (1 + 43 * dist * dist);
                        float glow = unit(k * (.6f + .95f * beam) + .09f * beam);
                        float white = ramp((k * beam - .44f) * 2.7f);
                        int base = dim(p, 1 - .5f * power);
                        pixels[off + x] =
                                screen(
                                        base,
                                        r + (255 - r) * white,
                                        g + (255 - g) * white,
                                        b + (255 - b) * white,
                                        glow * power);
                    }
                });
    }

    private Bitmap lens() {
        Plane src = new Plane(f.src);
        float waveFront = .13f + phase * .94f;
        float frequency = 37 * detail / edge;
        float ripple = power * .041f * edge;
        float focal = .34f * power * (.5f + detail * .5f);
        if (style == CutStyle.ZOOM && w >= 8 && h >= 8 && RadialSampler.opaque(src.pixels))
            return new RadialSampler(src, cx, cy, focal).render();
        float slit = (.16f + .06f * phase) * edge / detail;
        return ImpactRows.render(
                f,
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
                                if (k == 0) {
                                    pixels[off + x] = p;
                                    continue;
                                }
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
                                    // d lies in [0, .68]. These coordinates are always on the
                                    // segment from this pixel to the in-bounds focal point.
                                    int q = at(src, x - rx * d, y - ry * d);
                                    int alpha = q >>> 24;
                                    aa += alpha;
                                    rr += red(q) * alpha;
                                    gg += green(q) * alpha;
                                    bb += blue(q) * alpha;
                                }
                                pixels[off + x] =
                                        aa < 4
                                                ? 0
                                                : pack(
                                                        ch(aa * .125f) << 24,
                                                        rr / aa,
                                                        gg / aa,
                                                        bb / aa);
                                continue;
                            }
                            default -> throw new AssertionError(style);
                        }
                        int color = sample(src, sx, sy);
                        pixels[off + x] =
                                style == CutStyle.MIRROR ? rowMix(p, color, power) : color;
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
        if (style == CutStyle.RGB) {
            Bitmap fast = f.filtered(NativeRaster.IMPACT_RGB, src, null, dx * separation, dy * separation);
            if (fast != null) return fast;
        }
        int ticks = (int) (phase * 16) * 1307 + seed * 9781;
        float freq = detail * 170 / edge;
        return ImpactRows.render(
                f,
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
                                    pack(
                                            ghost,
                                            red(ghost) * r / 255,
                                            green(ghost) * g / 255,
                                            blue(ghost) * b / 255);
                            pixels[off + x] = rowMix(p, wash, .5f * power);
                            continue;
                        }
                        float px = x + offset;
                        int center = offset == 0 ? p : sample(src, px, y);
                        float red =
                                channelTap(src, px - dx * shift, y - dy * shift, 16, red(center));
                        float blue =
                                channelTap(src, px + dx * shift, y + dy * shift, 0, blue(center));
                        float l = 1, grain = 0;
                        if (style == CutStyle.TAPE) {
                            l = 1 - power * .34f * stripes;
                            grain = power * (noise(x * 689 + y * 1987 + ticks) - .25f) * 36;
                        }
                        pixels[off + x] =
                                pack(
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
        return ImpactRows.render(
                f,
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
                                pack(
                                        p,
                                        red(p) * (1 - k) + k * (8 + (r - 8) * tone),
                                        green(p) * (1 - k) + k * (8 + (g - 8) * tone),
                                        blue(p) * (1 - k) + k * (15 + (b - 15) * tone));
                    }
                });
    }

    private static float diff(int center, int left, int right) {
        int base = luma(center);
        if (((left & right) >>> 24)==255) {
            int a = luma(left)-base, b = luma(right)-base;
            return Math.abs(a-b)+.44f*(Math.abs(a)+Math.abs(b));
        }
        float a = (luma(left) - base) * (left >>> 24) / 255f;
        float b = (luma(right) - base) * (right >>> 24) / 255f;
        return Math.abs(a - b) + .44f * (Math.abs(a) + Math.abs(b));
    }

    private Bitmap action() {
        int count = Math.round(162 * detail);
        // Each ray is a function of the sector only, not the pixel. Precompute the shape
        // and the animated onset for the entire frame rather than inside the angle loop.
        float[] centers = new float[count], delay = new float[count];
        float[] widths = new float[count], pulse = new float[count];
        if (style == CutStyle.RAYS) {
            float flicker = phase * TAU;
            for (int i = 0; i < count; i++) {
                int id = seed * 10007 + i;
                float rand = noise(id);
                centers[i] = .22f + .56f * noise(id + 991);
                widths[i] = .09f + .29f * noise(id + 411);
                delay[i] = .36f * rand;
                pulse[i] = .07f * sin(flicker + rand * 17);
            }
        }
        return ImpactRows.render(
                f,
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
                            int id = sector % count;
                            float center = centers[id];
                            float radius = distance - .15f - delay[id] - pulse[id];
                            if (radius <= 0) continue;
                            float width = .022f + unit(radius * 2) * widths[id];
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
                        pixels[off + x] =
                                rowMix(p, (p & 0xff000000) | (tint & 0xffffff), wgt * power);
                    }
                });
    }

    private Bitmap exposure() {
        int[] red = new int[256], green = new int[256], blue = new int[256];
        for (int j = 0; j <= 255; j++) {
            int v = style == CutStyle.LIGHT ? screen(j*0x10101,r,g,b,power)
                    : ch(j+power*(255-2*j))*0x10101;
            red[j]=v&0xff0000;
            green[j]=v&0xff00;
            blue[j]=v&255;
        }
        if (NativeRaster.canFilter(w * h)) {
            int[] img = TopRaster.pixels(f.src);
            int[] lut = new int[256];
            for (int j = 0; j < 256; j++) lut[j] = red[j] | green[j] | blue[j];
            if (NativeRaster.filter(NativeRaster.EXPOSURE, img, img, w, h, lut))
                return TopRaster.bitmap(img, w, h);
        }
        return ImpactRows.render(f,true,(pixels,off,y)-> {
            for (int i=off;i<off+w;i++){
                int p=pixels[i];
                pixels[i]=(p&0xff000000)|red[(p>>>16)&255]|green[(p>>>8)&255]|blue[p&255];
            }
        });
    }

    private Bitmap film() {
        if(style==CutStyle.LIGHT||style==CutStyle.INVERSE) return exposure();
        Plane soft = style == CutStyle.HALO ? f.blur(.31f * detail) : null;
        float sweep = (.77f - 1.42f * phase);
        float height = .5f * (1 - .82f * power);
        return ImpactRows.render(
                f,
                true,
                (pixels, off, y) -> {
                    float ry = (y - cy) / edge;
                    for (int x = 0; x < w; x++) {
                        int p = pixels[off + x];
                        float rx = (x - cx) / edge;
                        switch (style) {
                            case NOIR -> {
                                float tone = ramp((luma(p) - 38) / 199f);
                                pixels[off + x] =
                                        rowMix(p, pack(p, r * tone, g * tone, b * tone), power);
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
                                pixels[off + x] =
                                        rowMix(p, (p & 0xff000000) | (tint & 0xffffff), k);
                            }
                            default -> throw new AssertionError(style);
                        }
                    }
                });
    }

    private static int screen(int p, float r, float g, float b, float k) {
        return pack(
                p,
                red(p) + (255 - red(p)) * r * k / 255f,
                green(p) + (255 - green(p)) * g * k / 255f,
                blue(p) + (255 - blue(p)) * b * k / 255f);
    }
}
