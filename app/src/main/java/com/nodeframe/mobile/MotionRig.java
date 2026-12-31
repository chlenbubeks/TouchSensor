package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;

import org.json.*;

import java.util.*;

/**
 * Transform stack for all visual clips. Position is a fraction of the canvas. Keyframes and
 * authored paths use the original clip clock, including after a split.
 */
final class MotionRig {
    private MotionRig() {}

    static final String[] STYLES = {
        "Off",
        "Float",
        "Pulse",
        "Spin",
        "Orbit",
        "Swing",
        "Bounce",
        "Drift",
        "Shake",
        "Breathe",
        "Pendulum",
        "Heartbeat",
        "Bass",
        "OrbitZoom",
        "Flutter",
        "Spring",
        "Jelly",
        "Rock",
        "Swim",
        "Vortex",
        "Glide",
        "Skip",
        "Tumble",
        "Tremor",
        "StepSpin"
    };
    static final String[] SIDES = {
        "Off", "Fade", "Zoom", "Left", "Right", "Up", "Spin", "Down", "Pop", "Whip", "FlipX",
        "FlipY", "Swing", "Rise", "Stretch", "Fall", "Roll", "Punch"
    };
    private static final float TWO_PI = (float) (2 * Math.PI);

    private static float bound(float x, float min, float max) {
        return Float.isFinite(x) ? Math.max(min, Math.min(x, max)) : min;
    }

    /** Uniform distance inside the project, even when drawn at varying finger speeds. */
    static float[] point(JSONArray list, float progress, int w, int h) {
        int n = list.length() / 2;
        float[] out = new float[] {.5f, .5f, 0};
        if (n < 2 || n > 512) return out;
        float[] coords = new float[2 * n], distances = new float[n];
        for (int i = 0; i < n; i++) {
            coords[2 * i] = (float) list.optDouble(2 * i, .5);
            coords[2 * i + 1] = (float) list.optDouble(2 * i + 1, .5);
            if (i > 0)
                distances[i] =
                        distances[i - 1]
                                + (float)
                                        Math.hypot(
                                                (coords[2 * i] - coords[2 * i - 2]) * w,
                                                (coords[2 * i + 1] - coords[2 * i - 1]) * h);
        }
        float d = distances[n - 1] * clamp(progress);
        int k = 1;
        while (k < n - 1 && (distances[k] < d || distances[k] == distances[k - 1])) k++;
        float q =
                clamp((d - distances[k - 1]) / Math.max(.00001f, distances[k] - distances[k - 1]));
        float x = coords[2 * k - 2],
                y = coords[2 * k - 1],
                dx = coords[2 * k] - x,
                dy = coords[2 * k + 1] - y;
        out[0] = x + dx * q;
        out[1] = y + dy * q;
        out[2] = (float) Math.toDegrees(Math.atan2(dy * h, dx * w));
        return out;
    }

    static void validate(JSONObject clip) {
        JSONObject path = clip.optJSONObject("path");
        if (path == null) {
            if (clip.has("path")) throw invalid();
            return;
        }
        JSONArray points = path.optJSONArray("xy");
        if (!MotionCurvePath.safe(points, 512) || path.optInt("frames") < 1) throw invalid();
        if (path.has("knots")
                && !MotionCurvePath.safe(path.optJSONArray("knots"), MotionCurvePath.CAP))
            throw invalid();
    }

    static final class Pose {
        float x, y, angle, sx, sy, ax, ay, opacity;

        boolean identity() {
            return x == 0 && y == 0 && angle == 0 && sx == 1 && sy == 1 && opacity == 1;
        }

        void transform(Canvas cv, int w, int h) {
            cv.translate((ax + x) * w, (ay + y) * h);
            cv.rotate(angle);
            cv.scale(sx, sy);
            cv.translate(-ax * w, -ay * h);
        }

        void draw(Canvas cv, Bitmap src, Paint paint, float strength) {
            if (opacity * strength <= 0 || sx == 0 || sy == 0) return;
            int w = src.getWidth(), h = src.getHeight();
            cv.save();
            transform(cv, w, h);
            paint.setAlpha(Math.round(255 * clamp(opacity * strength)));
            cv.drawBitmap(src, 0, 0, paint);
            paint.setAlpha(255);
            cv.restore();
        }
    }

    static Pose at(JSONObject c, float offset, int fps, int w, int h, float[] bands) {
        float clock = offset + c.optInt("timeOffset");
        Pose p = new Pose();
        p.opacity = clamp(value(c, "opacity", 1, clock, bands));
        p.angle = value(c, "angle", 0, clock, bands);
        float zoom = value(c, "zoom", 1, clock, bands);
        p.sx = zoom * value(c, "scaleX", 1, clock, bands);
        p.sy = zoom * value(c, "scaleY", 1, clock, bands);
        p.x = value(c, "x", 0, clock, bands);
        p.y = value(c, "y", 0, clock, bands);
        p.ax = value(c, "anchorX", .5f, clock, bands);
        p.ay = value(c, "anchorY", .5f, clock, bands);
        JSONObject path = c.optJSONObject("path");
        if (path != null) {
            float elapsed = Math.max(0, clock - path.optInt("start"));
            int frames = path.optInt("frames");
            float q = frames < 2 ? 1 : elapsed / (float) (frames - 1);
            int repeat = path.optInt("repeat");
            boolean back = false;
            if (repeat == 1 && frames > 1) q = (elapsed % frames) / (float) (frames - 1);
            else if (repeat == 2) {
                q %= 2;
                back = q > 1;
                if (back) q = 2 - q;
            }
            q = value(path, "progress", clamp(q), clock, bands);
            float[] xy =
                    point(path.optJSONArray("xy"), ease(path.optString("ease", "Linear"), q), w, h);
            p.x += xy[0] - .5f;
            p.y += xy[1] - .5f;
            if (path.optBoolean("orient")) p.angle += xy[2] + (back ? 180 : 0);
        }
        JSONObject loop = c.optJSONObject("loop");
        if (loop != null) {
            float amount = bound(value(loop, "strength", 1, clock, bands), -5, 5);
            float t =
                    (clock - loop.optInt("origin"))
                                    / (float) fps
                                    * value(loop, "rate", .65f, clock, bands)
                            + value(loop, "phase", 0, clock, bands);
            double a = t * TWO_PI;
            float s = (float) Math.sin(a), z = (float) Math.cos(a);
            float factor = 1;
            switch (loop.optString("style")) {
                case "Float" -> p.y -= .056f * s * amount;
                case "Pulse" -> factor += .12f * amount * s;
                case "Spin" -> p.angle += t * 360 * amount;
                case "Orbit" -> {
                    p.x += .145f * z * amount * h / Math.max(w, h);
                    p.y += .145f * s * amount * w / Math.max(w, h);
                }
                case "Swing" -> p.angle += 15 * s * amount;
                case "Bounce" -> {
                    p.y -= .165f * Math.abs(s) * amount;
                    p.sy *= 1 - .16f * amount * (float) Math.pow(Math.abs(z), 14);
                }
                case "Drift" -> {
                    p.x += .085f * s * amount;
                    p.y -= .04f * (float) Math.sin(2 * a) * amount;
                }
                case "Shake" -> {
                    p.x += (float) Math.cos(a * 4.77) * .018f * amount;
                    p.y += (float) Math.sin(a * 6.13) * .026f * amount;
                    p.angle += s * 2.7f * amount;
                }
                case "Breathe" -> {
                    factor += .055f * s * amount;
                    p.opacity *= clamp(1 - (1 - z) * .22f * amount);
                }
                case "Pendulum" -> {
                    p.angle -= 24 * s * amount;
                    p.x += .14f * s * amount * h / Math.max(w, h);
                    p.y -= (1 - z * z) * .064f * amount;
                }
                case "Heartbeat" -> {
                    float b = t - (float) Math.floor(t);
                    factor +=
                            .19f
                                    * amount
                                    * (float)
                                            (Math.exp(-520 * (b - .14) * (b - .14))
                                                    + .64 * Math.exp(-580 * (b - .31) * (b - .31)));
                }
                case "Bass" -> factor += .52f * amount * (bands == null ? 0 : bands[0]);
                case "OrbitZoom" -> {
                    p.x += .172f * s * amount;
                    p.y -= .036f * z * amount;
                    factor += .29f * z * amount;
                }
                case "Flutter" -> {
                    p.sx *= 1 - .62f * Math.abs(s) * amount;
                    p.angle += 7 * z * amount;
                }
                case "Spring" -> {
                    float u = t - (float) Math.floor(t);
                    float pulse = (float) (Math.sin(21 * u) * Math.exp(-5 * u));
                    p.y -= pulse * .31f * amount;
                    p.sy *= 1 + pulse * .41f * amount;
                }
                case "Jelly" -> {
                    p.sx *= 1 + .21f * s * amount;
                    p.sy *= 1 - .19f * s * amount;
                    p.angle += z * amount * 3;
                }
                case "Rock" -> {
                    p.x += .076f * s * amount;
                    p.angle += s * amount * 18;
                    p.y += .038f * (1 - z * z) * amount;
                }
                case "Swim" -> {
                    p.x += .17f * s * amount;
                    p.y += .14f * z * s * amount;
                    p.angle += 11 * (z * z - s * s) * amount;
                }
                case "Vortex" -> {
                    p.angle += 360 * t * amount;
                    factor += .35f * s * amount;
                    p.x += .097f * z * amount;
                    p.y += .097f * s * amount;
                }
                case "Glide" -> {
                    p.x += .2f * amount * (float) Math.tanh(s * 2);
                    p.angle += z * amount * 4;
                }
                case "Skip" -> {
                    p.x += .22f * s * amount;
                    p.y -= .18f * Math.abs(z * z - s * s) * amount;
                    p.angle -= amount * 12 * s;
                }
                case "Tumble" -> {
                    p.angle += 360 * t * amount;
                    p.sy *= 1 - .4f * Math.abs(z) * amount;
                }
                case "Tremor" -> {
                    p.angle += 5 * amount * (float) Math.sin(6 * a);
                    p.y += .016f * amount * (float) Math.cos(7 * a);
                }
                case "StepSpin" -> {
                    float u = t * 4;
                    float step = (float) Math.floor(u);
                    p.angle += 90 * amount * (step + ease("Smooth", (u - step) * 2));
                }
            }
            p.sx *= factor;
            p.sy *= factor;
        }
        side(c.optJSONObject("enter"), offset, len(c), p, false);
        side(c.optJSONObject("exit"), len(c) - 1 - offset, len(c), p, true);
        p.sx = bound(p.sx, -64, 64);
        p.sy = bound(p.sy, -64, 64);
        p.x = bound(p.x, -64, 64);
        p.y = bound(p.y, -64, 64);
        p.ax = bound(p.ax, -32, 32);
        p.ay = bound(p.ay, -32, 32);
        p.angle = Float.isFinite(p.angle) ? p.angle % 360 : 0;
        return p;
    }

    private static void side(JSONObject motion, float frame, int length, Pose p, boolean leaving) {
        if (motion == null) return;
        if (motion.has("splitOffset")) {
            frame += motion.optInt("splitOffset");
            length = Math.max(2, motion.optInt("frames", 12));
        }
        float t =
                length < 2
                        ? 1
                        : ease(
                                motion.optString("ease", "Smooth"),
                                frame
                                        / (float)
                                                Math.max(
                                                        1,
                                                        Math.min(
                                                                        length,
                                                                        motion.optInt("frames", 12))
                                                                - 1));
        float a = 1 - t, dir = leaving ? -1 : 1;
        float scale = 1;
        switch (motion.optString("style")) {
            case "Zoom" -> scale = Math.max(.01f, 1 - a * .85f);
            case "Left" -> p.x -= a;
            case "Right" -> p.x += a;
            case "Up" -> p.y += a;
            case "Down" -> p.y -= a;
            case "Spin" -> {
                p.angle += 180 * a;
                scale = Math.max(.01f, t);
            }
            case "Fade" -> p.opacity *= clamp(t);
            case "Pop" -> {
                scale = t + .39f * (float) Math.sin(t * Math.PI);
                p.opacity *= clamp(t * 4);
            }
            case "Whip" -> {
                p.x -= 1.4f * a * dir;
                p.angle -= a * 14 * dir;
                p.sx *= 1 + .9f * a;
            }
            case "FlipX" -> {
                p.sx *= (float) Math.sin(t * Math.PI * .5);
                p.opacity *= clamp(4 * t);
            }
            case "FlipY" -> {
                p.sy *= (float) Math.sin(t * Math.PI * .5);
                p.opacity *= clamp(4 * t);
            }
            case "Swing" -> {
                p.angle += a * 55 * dir;
                p.opacity *= clamp(t);
                p.y -= a * .24f;
            }
            case "Rise" -> {
                p.opacity *= clamp(t);
                p.y += .18f * a;
            }
            case "Stretch" -> {
                p.sx *= t;
                p.sy *= 1 + .46f * a;
                p.opacity *= clamp(t * 3);
            }
            case "Fall" -> {
                p.y -= a * a * 1.1f;
                p.angle += a * 23 * dir;
                p.opacity *= clamp(t * 2);
            }
            case "Roll" -> {
                p.angle -= a * 360 * dir;
                p.x -= a * dir;
            }
            case "Punch" -> {
                scale = 1 + 1.6f * a * a;
                p.opacity *= clamp(t);
            }
        }
        p.sx *= scale;
        p.sy *= scale;
    }

    // Titles and shapes can stay vector until the last draw operation. Avoid allocating
    // two full-size transparent bitmaps per layer when no pixel effect needs the image.
    static boolean drawGraphic(JSONObject c, Bitmap target, int frame, int fps, float[] bands) {
        if (c.has("nodes")
                || c.has("masks")
                || c.has("colorGrade")
                || c.optJSONArray("fx").length() != 0) return false;
        int offset = local(c, frame), w = target.getWidth(), h = target.getHeight();
        if (Math.round(value(c, "trail", 0, offset + c.optInt("timeOffset"), bands)) > 0)
            return false;
        Pose pose = at(c, offset, fps, w, h, bands);
        if (pose.opacity <= 0 || pose.sx == 0 || pose.sy == 0) return true;
        if (pose.opacity < 1) return false;
        Canvas cv = new Canvas(target);
        cv.save();
        if (!pose.identity()) {
            pose.transform(cv, w, h);
            cv.clipRect(0, 0, (float) w, (float) h);
        }
        MotionArt.drawOn(
                cv,
                c.optJSONObject("art"),
                MotionClip.time(c, frame),
                local(c, frame) + c.optInt("timeOffset"),
                fps,
                w,
                h,
                bands);
        cv.restore();
        return true;
    }

    static Bitmap render(
            JSONObject c,
            Bitmap src,
            Bitmap back,
            boolean adjust,
            int offset,
            int fps,
            float[] bands,
            Paint paint) {
        int w = src.getWidth(), h = src.getHeight();
        Pose pose = at(c, offset, fps, w, h, bands);
        int copies =
                Math.max(
                        0,
                        Math.min(
                                8,
                                Math.round(
                                        value(
                                                c,
                                                "trail",
                                                0,
                                                offset + c.optInt("timeOffset"),
                                                bands))));
        if (pose.identity() && copies == 0) return src;
        long motionAt=RenderTrace.tick();
        Bitmap image = TimelineRenderer.blank(w, h);
        Canvas cv = new Canvas(image);
        if (adjust) cv.drawBitmap(back, 0, 0, null);
        int lag = Math.max(1, Math.min(60, c.optInt("trailLag", 2)));
        float fade = bound(f(c, "trailFade", .68f), 0, .95f);
        for (int i = copies; i > 0; i--) {
            int when = offset - lag * i;
            if (when + c.optInt("timeOffset") < 0) continue;
            at(c, when, fps, w, h, bands).draw(cv, src, paint, (float) Math.pow(fade, i));
        }
        pose.draw(cv, src, paint, 1);
        RenderTrace.effect(copies>0?"motion.trail":"motion",motionAt);
        return image;
    }
}
