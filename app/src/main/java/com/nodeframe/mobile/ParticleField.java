package com.nodeframe.mobile;

import android.graphics.Bitmap;

/**
 * Two-dimensional, seekable emitter. A particle's trajectory is evaluated at its
 * age, including drag, gravity and rotation. No previous playback state is needed.
 * Raster math uses premultiplied RGBA until the final Android bitmap upload.
 */
final class ParticleField {
    private static final double TAU = Math.PI * 2;
    private static final int MAX_PARTICLES = 8192;
    private final int width, height, side;
    private final int[] pixels;
    private final float centerX, centerY, gravity, glow;
    private final boolean additive;
    private final double drag, spin, wave;
    private double originX, originY, vx, vy, waveAngle, waveFrequency, waveStart;
    private float px, py;
    private int state;

    static void applyPreset(GraphDocument.Node node, int preset) {
        if (node.type != GraphDocument.Type.TOP_PARTICLES) throw new IllegalArgumentException();
        for (int i = 0; i < node.parameters().size(); i++) {
            if (node.binding(i) == null) node.setValue(i, node.parameters().get(i).defaultValue);
        }
        // Each override is an index/value pair. Leave user expressions and their gains intact.
        switch (preset) {
            case 1 -> configure(node, 0, 0, 1, 320, 2, 1.55f, 3, 1, 7, .39f, 11, .55f,
                    12, .65f, 13, .33f, 14, 0, 15, 1.4f, 16, .005f, 17, 4, 19, .145f,
                    20, 1.2f, 24, 1, 25, .94f, 26, .55f, 27, 1, 28, .09f, 29, .16f);
            case 2 -> configure(node, 0, 3, 1, 520, 2, 5, 7, -.1f, 8, 1.25f, 9, 90, 10, 7, 11, .31f,
                    12, .3f, 13, .012f, 14, 0, 15, .12f, 16, .018f, 17, 3, 18, .8f, 19, 0, 20, .42f,
                    24, 1, 25, 1, 26, 1, 27, .48f, 28, .76f, 29, 1);
            case 3 -> configure(node, 0, 0, 1, 500, 2, 1.5f, 7, .92f, 9, -90, 10, 38, 11, 1.55f,
                    12, .22f, 13, 1.9f, 14, 0, 15, .12f, 16, .008f, 17, 3.2f, 19, .04f, 20, .65f,
                    24, .51f, 25, .63f, 26, 1, 27, 1, 28, .25f, 29, .63f);
            default -> { /* Vortex uses the defaults. */ }
        }
    }

    private static void configure(GraphDocument.Node node, float... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            int index = (int) pairs[i];
            if (node.binding(index) == null) node.setValue(index, pairs[i + 1]);
        }
    }

    private ParticleField(GraphDocument.Step s, int w, int h) {
        width = w;
        height = h;
        side = Math.min(width, height);
        pixels = new int[w * h];
        centerX = clamp(s.value(6), -16, 16) * w;
        centerY = clamp(s.value(7), -16, 16) * h;
        gravity = clamp(s.value(13), -100, 100) * side;
        spin = Math.toRadians(clamp(s.value(14), -3600, 3600));
        drag = clamp(s.value(15), 0, 100);
        wave = clamp(s.value(16), 0, 4) * side;
        glow = clamp(s.value(20), 0, 3);
        additive = s.value(21) < .5f;
    }

    private static float clamp(float value, float lo, float hi) {
        return Math.max(lo, Math.min(hi, value));
    }

    static Bitmap render(GraphDocument.Step step, float[] drive, double seconds, int width, int height) {
        int count = Math.min(MAX_PARTICLES, Math.max(0, Math.round(step.value(1))));
        float energy = drive == null || drive.length == 0 ? 1 :
                clamp(step.value(30) + drive[0] * step.value(31), 0, 4);
        if (count == 0 || step.value(22) <= 0 || energy <= 0 || !Float.isFinite(energy)
                || step.value(17) <= 0) return TopProgram.blank(width, height);

        // Bound the cost of dense, oversized glowing sprites without discarding particles.
        double side = Math.min(width, height);
        double diameter = 2 * clamp(step.value(17), 0, 108) * side / 1080d
                * (1 + clamp(step.value(20), 0, 3) * 3);
        double cost = count * diameter * diameter * (step.value(19) > 0 ? 4 : 1);
        double scale = Math.min(1, Math.sqrt(18_000_000d / Math.max(1, cost)));
        int w = Math.max(1, (int) Math.round(width * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        ParticleField field = new ParticleField(step, w, h);
        field.draw(step, count, energy, seconds);
        Bitmap result = field.finish();
        return w == width && h == height ? result : Bitmap.createScaledBitmap(result, width, height, true);
    }

    private void draw(GraphDocument.Step s, int count, float energy, double seconds) {
        int emitter = Math.round(s.value(0));
        double lifetime = clamp(s.value(2), .01f, 600);
        boolean burst = s.value(3) >= .5f;
        double time = seconds * clamp(s.value(4), -1000, 1000) / lifetime + s.value(5) % 1;
        time -= Math.floor(time);
        double radius = clamp(s.value(8), 0, 16) * side;
        double angle = Math.toRadians(s.value(9) % 360);
        double spread = Math.toRadians(clamp(s.value(10), 0, 360));
        double speed = clamp(s.value(11), -50, 50) * side;
        float variance = clamp(s.value(12), 0, 1);
        float size = clamp(s.value(17), 0, 108) * side / 1080f * (.5f + .5f * (float) Math.sqrt(energy));
        float jitter = clamp(s.value(18), 0, 1);
        double tail = clamp(s.value(19), 0, 2);
        float opacity = clamp(s.value(22), 0, 1) * Math.min(2, energy);
        int seed = Math.round(s.value(23));
        float r0 = clamp(s.value(24), 0, 1), g0 = clamp(s.value(25), 0, 1), b0 = clamp(s.value(26), 0, 1);
        float dr = clamp(s.value(27), 0, 1) - r0;
        float dg = clamp(s.value(28), 0, 1) - g0;
        float db = clamp(s.value(29), 0, 1) - b0;
        for (int i = 0; i < count; i++) {
            state = seed * 0x9e3779b9 + i * 0x632be5ab;
            double offset = random();
            double age = time + (burst ? 0 : offset);
            age -= Math.floor(age);
            double t = age * lifetime;
            float fade = (float) Math.min(1, (1 - age) * 4);
            if (!burst) fade *= (float) Math.min(1, age * 20);
            if (fade <= 0) continue;
            double theta = angle + (random() - .5) * spread;
            double cos = Math.cos(theta), sin = Math.sin(theta);
            double distance = radius * (emitter == 2 ? Math.sqrt(random()) : 1);
            originX = switch (emitter) {
                case 1, 2 -> distance * cos;
                case 3, 4 -> (2 * random() - 1) * radius;
                default -> 0;
            };
            originY = switch (emitter) {
                case 1, 2 -> distance * sin;
                case 4 -> (2 * random() - 1) * radius;
                default -> 0;
            };
            double velocity = speed * (1 + variance * (random() * 2 - 1));
            vx = cos * velocity;
            vy = sin * velocity;
            waveAngle = random() * TAU;
            waveFrequency = (random() * 1.4 + .45) * TAU;
            waveStart = Math.sin(waveAngle);
            float dot = size * (1 + jitter * (random() * 2 - 1)) * (1 - .55f * (float) age);
            float alpha = opacity * fade * Math.min(1, dot * 2);
            if (alpha < .002f) continue;
            float r = r0 + (float) age * dr, g = g0 + (float) age * dg, b = b0 + (float) age * db;
            position(t);
            float headX = px, headY = py;
            double trail = Math.min(t, tail);
            if (trail > 0) {
                int parts = Math.min(7, 1 + (int) (trail * (10 + 3 * Math.abs(spin))));
                for (int j = 0; j < parts; j++) {
                    float x0 = px, y0 = py;
                    position(t - trail * (j + 1) / parts);
                    if (Math.abs(px - x0) + Math.abs(py - y0) < .1f) continue;
                    float a = 1 - (float) j / parts;
                    float bEnd = 1 - (float) (j + 1) / parts;
                    paint(x0, y0, px, py, dot * (.22f + .43f * a), alpha * .65f * a, alpha * .65f * bEnd, r, g, b, false);
                }
            }
            paint(headX, headY, headX, headY, dot, alpha, alpha, r, g, b, true);
        }
    }

    private void position(double t) {
        double advance = drag < .00001 ? t : -Math.expm1(-drag * t) / drag;
        double x = originX + vx * advance;
        double y = originY + vy * advance;
        if (wave != 0) {
            double phase = waveFrequency * t;
            x += wave * (Math.sin(waveAngle + phase) - waveStart);
            y += wave * (Math.sin(waveAngle - phase * 1.31) - waveStart);
        }
        double rotation = spin * t;
        double c = Math.cos(rotation), s = Math.sin(rotation);
        px = centerX + (float) (c * x - s * y);
        py = centerY + (float) (s * x + c * y + .5 * gravity * t * t);
    }

    private float random() {
        int z = state += 0x9e3779b9;
        z = (z ^ (z >>> 16)) * 0x7feb352d;
        z = (z ^ (z >>> 15)) * 0x846ca68b;
        return ((z ^ (z >>> 16)) >>> 8) * 0x1.0p-24f;
    }

    private void paint(float x, float y, float toX, float toY, float radius, float a, float endAlpha,
                       float r, float g, float b, boolean head) {
        float core = Math.max(.43f, radius);
        float outer = core * (1 + (head ? 3f : 1f) * glow) + .55f;
        int left = Math.max(0, (int) (Math.min(x, toX) - outer));
        int right = Math.min(width - 1, (int) (Math.max(x, toX) + outer));
        int first = Math.max(0, (int) (Math.min(y, toY) - outer));
        int last = Math.min(height - 1, (int) (Math.max(y, toY) + outer));
        if (right < left || last < first) return;
        float dx = toX - x, dy = toY - y;
        float inverse = head ? 0 : 1f / (dx * dx + dy * dy);
        float outer2 = outer * outer;
        float falloff = 1f / outer;
        float halo = (head ? .45f : .22f) * glow;
        // Narrow the horizontal scan for long diagonal streaks.
        boolean diagonal = Math.abs(dy) > outer;
        float slope = diagonal ? dx / dy : 0;
        float reach = outer * (1 + Math.abs(slope));
        for (int row = first; row <= last; row++) {
            float yy = row + .5f - y;
            int lo = left, hi = right;
            if (diagonal) {
                float center = x + yy * slope;
                lo = Math.max(lo, (int) (center - reach));
                hi = Math.min(hi, (int) (center + reach));
            }
            for (int column = lo; column <= hi; column++) {
                float xx = column + .5f - x;
                float t = clamp((xx * dx + yy * dy) * inverse, 0, 1);
                float rx = xx - dx * t, ry = yy - dy * t;
                float dist2 = rx * rx + ry * ry;
                if (dist2 > outer2) continue;
                float dist = (float) Math.sqrt(dist2);
                float soft = 1 - dist * falloff;
                float intensity = Math.min(1, Math.max(0, core + .5f - dist) + halo * soft * soft);
                float coverage = Math.min(1, (a + (endAlpha - a) * t) * intensity);
                int alpha = Math.round(coverage * 255);
                if (alpha == 0) continue;
                int index = row * width + column;
                int background = pixels[index];
                int remain = additive ? 255 : 255 - alpha;
                int al = Math.min(255, alpha + ((background >>> 24) * remain + 127) / 255);
                int red = Math.min(255, Math.round(alpha * r) + (((background >>> 16) & 255) * remain + 127) / 255);
                int green = Math.min(255, Math.round(alpha * g) + (((background >>> 8) & 255) * remain + 127) / 255);
                int blue = Math.min(255, Math.round(alpha * b) + ((background & 255) * remain + 127) / 255);
                pixels[index] = al << 24 | red << 16 | green << 8 | blue;
            }
        }
    }

    private Bitmap finish() {
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            int a = color >>> 24;
            if (a == 0 || a == 255) continue;
            int red = ((color >> 16 & 255) * 255 + a / 2) / a;
            int green = ((color >> 8 & 255) * 255 + a / 2) / a;
            int blue = ((color & 255) * 255 + a / 2) / a;
            pixels[i] = a << 24 | red << 16 | green << 8 | blue;
        }
        Bitmap result = TopProgram.blank(width, height);
        result.setPixels(pixels, 0, width, 0, 0, width, height);
        return result;
    }
}
