package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.util.LruCache;

import org.json.*;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Single worker renderer, shared by the timeline monitor and the foreground MP4 exporter. */
final class TimelineRenderer implements AutoCloseable {
    final Context app;
    final TimelineAudio audio;
    final boolean export;
    final BooleanSupplier stopping;
    final IndexedExportVideo video;
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final LruCache<String, Bitmap> stills = new LruCache<>(4);
    final LruCache<String, MediaMetadataRetriever> fallback =
            new LruCache<>(3) {
                @Override
                protected void entryRemoved(
                        boolean evicted,
                        String key,
                        MediaMetadataRetriever a,
                        MediaMetadataRetriever b) {
                    try {
                        a.release();
                    } catch (Exception ignored) {
                    }
                }
            };
    final LruCache<String, TimelineGraph> graphs =
            new LruCache<>(12) {
                @Override
                protected void entryRemoved(
                        boolean e, String k, TimelineGraph old, TimelineGraph next) {
                    old.close();
                }
            };
    final LruCache<String, TimelineGrade> grades = new LruCache<>(6);
    final LruCache<String, TimelineGrade.Cube> cubes = new LruCache<>(2);
    private final File proxyDir;

    TimelineRenderer(
            Context context, TimelineAudio sound, boolean export, BooleanSupplier stopped) {
        app = context.getApplicationContext();
        audio = sound;
        this.export = export;
        stopping = stopped;
        video = new IndexedExportVideo(app, stopped);
        proxyDir = new File(app.getCacheDir(), "timeline-proxies");
        if (!export) {
            proxyDir.mkdirs();
            prune();
        }
    }

    void prune() {
        File[] all = proxyDir.listFiles();
        if (all == null || all.length < 800) return;
        Arrays.sort(all, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < all.length - 600; i++) all[i].delete();
    }

    private final IdentityHashMap<JSONObject, String> graphKeys = new IdentityHashMap<>();
    private Timeline lastProject;
    private List<JSONObject> lanes;
    private int proxies = 0;

    Bitmap sourceFrame(JSONObject c, int frame, int fps, int w, int h, int proxy)
            throws IOException {
        return fit(rawFrame(c, frame, fps, w, h, proxy), w, h, c.optBoolean("fit"));
    }

    private Bitmap rawFrame(JSONObject c, int frame, int fps, int w, int h, int proxy)
            throws IOException {
        String path = c.optString("uri"), kind = c.optString("kind");
        if (kind.equals("solid")) {
            Bitmap b = blank(w, h);
            b.eraseColor(c.optInt("color", 0xff648de0));
            return b;
        }
        if (!"content".equals(Uri.parse(path).getScheme()))
            throw new IOException("Select media with the file picker");
        boolean image = kind.equals("image");
        // During a dissolve use real trim handles if available. Hold only at a physical media edge.
        int sample = image ? 0 : source(c, frame);
        if (!image && c.optInt("freeze", -1) < 0 && !active(c, frame)) {
            int offset = frame - start(c);
            int raw = c.optInt("in") + (c.optBoolean("reverse") ? len(c) - 1 - offset : offset);
            sample = Math.max(0, Math.min(c.optInt("sourceFrames", len(c)) - 1, raw));
        }
        int edge = Math.max(w, h);
        if (!export && (proxy == 360 || proxy == 540 || proxy == 720)) edge = proxy;
        else proxy = 0;
        String key = path + "@" + edge + "#" + sample + "/" + fps;
        Bitmap raw = image ? stills.get(key) : null;
        File file = null;
        if (proxy > 0 && raw == null) {
            file =
                    new File(
                            proxyDir,
                            UUID.nameUUIDFromBytes(
                                            key.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                                    + ".jpg");
            if (file.isFile()) raw = BitmapFactory.decodeFile(file.toString());
        }
        if (raw == null) {
            if (image) raw = VideoPreview.decodeLocalImage(app, Uri.parse(path), edge);
            else {
                long us = (long) sample * 1000000 / fps;
                raw = video.frame(path, us / 1000, edge, edge);
                if (raw == null) {
                    MediaMetadataRetriever retriever = fallback.get(path);
                    if (retriever == null) {
                        retriever = new MediaMetadataRetriever();
                        fallback.put(path, retriever);
                        try {
                            retriever.setDataSource(app, Uri.parse(path));
                        } catch (RuntimeException fail) {
                            fallback.remove(path);
                            throw fail;
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 27)
                        raw =
                                retriever.getScaledFrameAtTime(
                                        us, MediaMetadataRetriever.OPTION_CLOSEST, edge, edge);
                    if (raw == null)
                        raw = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST);
                }
            }
            if (raw == null) throw new IOException("Media unavailable: " + c.optString("name"));
            if (file != null) {
                try (FileOutputStream dest = new FileOutputStream(file)) {
                    if (!raw.compress(
                            image && raw.hasAlpha()
                                    ? Bitmap.CompressFormat.PNG
                                    : Bitmap.CompressFormat.JPEG,
                            89,
                            dest)) throw new IOException("Proxy write");
                } catch (IOException err) {
                    file.delete();
                }
                if (++proxies % 200 == 0) prune();
            }
        }
        if (image) stills.put(key, raw);
        return raw;
    }

    Bitmap fit(Bitmap raw, int w, int h, boolean contain) {
        if (raw.getWidth() == w && raw.getHeight() == h) return raw;
        Bitmap result = blank(w, h);
        float x = w / (float) raw.getWidth(),
                y = h / (float) raw.getHeight(),
                scale = contain ? Math.min(x, y) : Math.max(x, y);
        float dx = (w - scale * raw.getWidth()) * .5f, dy = (h - scale * raw.getHeight()) * .5f;
        paint.setAlpha(255);
        new Canvas(result).drawBitmap(raw, null, new RectF(dx, dy, w - dx, h - dy), paint);
        return result;
    }

    static Bitmap blank(int w, int h) {
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    }

    Bitmap render(Timeline t, int at, int w, int h) throws IOException {
        video.beginPicture();
        float[] levels = audio.bands(t, at);
        Bitmap result = blank(w, h);
        result.eraseColor(Color.BLACK);
        if (t != lastProject || lanes.size() != t.clips.length()) {
            graphKeys.clear();
            lastProject = t;
            lanes = t.ordered();
        }
        List<JSONObject> sorted = lanes;
        for (int i = 0; i < sorted.size(); i++) {
            if (stopping.getAsBoolean()) throw new InterruptedIOException();
            JSONObject c = sorted.get(i);
            if (track(c) < 0 || !active(c, at) || !t.enabled(track(c))) continue;
            JSONObject next = i + 1 < sorted.size() ? sorted.get(i + 1) : null,
                    prev = i > 0 ? sorted.get(i - 1) : null;
            JSONObject a = null, b = null;
            if (join(c, next, at)) {
                a = c;
                b = next;
            } else if (join(prev, c, at)) {
                a = prev;
                b = c;
            }
            Bitmap layer;
            if (a != null) {
                JSONObject trans = b.optJSONObject("transition");
                int n = span(a, b);
                float p = clamp((at - start(b) + n / 2) / (float) Math.max(1, n - 1));
                Bitmap l = clip(t, a, at, result, w, h, levels),
                        r = clip(t, b, at, result, w, h, levels);
                if (trans.has("graph"))
                    layer = effect(trans, l, r, p, at - start(b) + n / 2, t.fps, levels);
                else
                    layer =
                            MontagePixels.blend(
                                    l,
                                    r,
                                    Montage.Transition.valueOf(trans.optString("type")),
                                    p,
                                    .05f);
            } else layer = clip(t, c, at, result, w, h, levels);
            if ("adjust".equals(c.optString("kind"))) {
                // Never hand a graph cache entry to Media3, which may recycle the queued image.
                if (layer != result) result = layer.copy(Bitmap.Config.ARGB_8888, true);
            } else {
                paint.setAlpha(255);
                new Canvas(result).drawBitmap(layer, 0, 0, paint);
            }
        }
        if (!result.isMutable()) result = result.copy(Bitmap.Config.ARGB_8888, true);
        new Canvas(result).drawColor(Color.BLACK, PorterDuff.Mode.DST_OVER);
        result.setHasAlpha(false);
        return result;
    }

    static int span(JSONObject a, JSONObject b) {
        return Math.min(
                Math.min(len(a), len(b)), b.optJSONObject("transition").optInt("frames", 12));
    }

    static boolean join(JSONObject a, JSONObject b, int frame) {
        if (a == null
                || b == null
                || track(a) != track(b)
                || end(a) != start(b)
                || b.optJSONObject("transition") == null
                || a.optString("kind").equals("adjust")
                || b.optString("kind").equals("adjust")) return false;
        int n = span(a, b), k = frame - start(b) + n / 2;
        return n >= 2 && k >= 0 && k < n;
    }

    // A picture-frame preset can request an uncropped source without changing the clip.
    // Turning the preset off (or deleting it) restores the user's framing.
    static boolean contain(JSONObject c, int clock, float[] bands) {
        if (c.optBoolean("fit")) return true;
        JSONArray effects = c.optJSONArray("fx");
        for (int i = 0; effects != null && i < effects.length(); i++) {
            JSONObject spec = effects.optJSONObject(i);
            if (spec.optBoolean("fitMedia")
                    && !spec.optBoolean("off")
                    && value(spec, "mix", 1, clock, bands) > 0) return true;
        }
        return false;
    }

    /** Preview and track in the same coordinates as the effect, before motion, mask and grade. */
    Bitmap effectInput(Timeline t, JSONObject c, int at, int index, int w, int h)
            throws IOException {
        video.beginPicture();
        int clock = local(c, at) + c.optInt("timeOffset");
        float[] bands = audio.bands(t, at);
        Bitmap raw = rawFrame(c, at, t.fps, w, h, 0);
        return frameStack(t, c, raw, fit(raw, w, h, c.optBoolean("fit")), clock, bands, index);
    }

    // For a partial-strength card blend against the original crop, not the padded
    // foreground. Decode only once. The extra branch is needed only for a mixed card.
    Bitmap frameStack(
            Timeline t, JSONObject c, Bitmap raw, Bitmap base, int clock, float[] bands, int count)
            throws IOException {
        int w = base.getWidth(), h = base.getHeight();
        if (c.optBoolean("fit")
                || (long) raw.getWidth() * h == (long) raw.getHeight() * w
                || !contain(c, clock, bands)) return stack(t, c, base, clock, bands, count);
        JSONArray fx = c.optJSONArray("fx");
        for (int i = 0; i < Math.min(count, fx.length()); i++) {
            JSONObject spec = fx.optJSONObject(i);
            if (!spec.optBoolean("fitMedia") || spec.optBoolean("off")) continue;
            float power = clamp(value(spec, "mix", 1, clock, bands));
            if (power <= 0) continue;
            Bitmap normal = power >= 1 ? null : stack(t, c, base, clock, bands, i);
            Bitmap fitted = stack(t, c, fit(raw, w, h, true), clock, bands, i);
            Bitmap cur = renderEffect(spec, fitted, null, 0, clock, t.fps, bands, power, normal);
            for (int j = i + 1; j < Math.min(count, fx.length()); j++)
                cur = effect(fx.optJSONObject(j), cur, null, 0, clock, t.fps, bands);
            return cur;
        }
        return stack(t, c, base, clock, bands, count);
    }

    private Bitmap stack(Timeline t, JSONObject c, Bitmap cur, int clock, float[] bands, int count)
            throws IOException {
        if (c.has("nodes"))
            cur = effect(c.optJSONObject("nodes"), cur, null, 0, clock, t.fps, bands);
        JSONArray fx = c.optJSONArray("fx");
        for (int j = 0; j < Math.min(count, fx.length()); j++)
            cur = effect(fx.optJSONObject(j), cur, null, 0, clock, t.fps, bands);
        return cur;
    }

    Bitmap clip(Timeline t, JSONObject c, int at, Bitmap back, int w, int h, float[] bands)
            throws IOException {
        boolean adjust = c.optString("kind").equals("adjust");
        int offset = local(c, at), clock = offset + c.optInt("timeOffset");
        Bitmap raw = adjust ? back : rawFrame(c, at, t.fps, w, h, t.data.optInt("proxy"));
        Bitmap base = fit(raw, w, h, c.optBoolean("fit"));
        Bitmap cur = frameStack(t, c, raw, base, clock, bands, Integer.MAX_VALUE);
        JSONObject grade = c.optJSONObject("colorGrade");
        if (grade != null && grade.length() > 0) {
            String key = grade.toString();
            TimelineGrade transform = grades.get(key);
            if (transform == null) {
                TimelineGrade.Cube cube = null;
                if (grade.has("lut")) {
                    String id = UUID.fromString(grade.optString("lut")).toString();
                    cube = cubes.get(id);
                    if (cube == null) {
                        try (Reader in =
                                new FileReader(new File(app.getFilesDir(), id + ".cube"))) {
                            cube = new TimelineGrade.Cube(in);
                        }
                        cubes.put(id, cube);
                    }
                }
                transform = new TimelineGrade(grade, cube);
                grades.put(key, transform);
            }
            cur = transform.apply(cur);
        }
        float[] mask = polygon(c, clock);
        if (mask != null) {
            Path path = new Path();
            path.moveTo(mask[0] * w, mask[1] * h);
            for (int i = 2; i < mask.length; i += 2) path.lineTo(mask[i] * w, mask[i + 1] * h);
            path.close();
            Bitmap out = blank(w, h);
            Canvas cv = new Canvas(out);
            if (!c.optBoolean("cutout")) cv.drawBitmap(base, 0, 0, null);
            if (c.optBoolean("inverse")) path.setFillType(Path.FillType.INVERSE_EVEN_ODD);
            cv.clipPath(path);
            cv.drawColor(0, PorterDuff.Mode.CLEAR);
            cv.drawBitmap(cur, 0, 0, null);
            cur = out;
        }
        float opacity = clamp(value(c, "opacity", 1, clock, bands));
        float scale = value(c, "zoom", 1, clock, bands), angle = value(c, "angle", 0, clock, bands);
        float x = value(c, "x", 0, clock, bands), y = value(c, "y", 0, clock, bands);
        for (int side = 0; side < 2; side++) {
            JSONObject motion = c.optJSONObject(side == 0 ? "enter" : "exit");
            if (motion == null) continue;
            int step = side == 0 ? offset : len(c) - 1 - offset;
            float progress =
                    ease(
                            motion.optString("ease", "Smooth"),
                            step
                                    / (float)
                                            Math.max(
                                                    1,
                                                    Math.min(len(c), motion.optInt("frames", 12))
                                                            - 1));
            float amount = 1 - progress;
            switch (motion.optString("style")) {
                case "Zoom":
                    scale *= Math.max(.01f, 1 - amount * .85f);
                    break;
                case "Left":
                    x -= amount;
                    break;
                case "Right":
                    x += amount;
                    break;
                case "Up":
                    y += amount;
                    break;
                case "Spin":
                    angle += 180 * amount;
                    scale *= Math.max(.01f, progress);
                    break;
                case "Fade":
                    opacity *= clamp(progress);
                    break;
            }
        }
        if (opacity == 1 && scale == 1 && x == 0 && y == 0 && angle == 0) return cur;
        Bitmap out = blank(w, h);
        Canvas cv = new Canvas(out);
        if (adjust) cv.drawBitmap(back, 0, 0, null);
        cv.translate((.5f + x) * w, (.5f + y) * h);
        cv.rotate(angle);
        cv.scale(scale, scale);
        paint.setAlpha(Math.round(255 * opacity));
        cv.drawBitmap(cur, -w * .5f, -h * .5f, paint);
        paint.setAlpha(255);
        return out;
    }

    Bitmap effect(
            JSONObject spec, Bitmap src, Bitmap b, float p, int offset, int fps, float[] bands)
            throws IOException {
        float power = clamp(value(spec, "mix", 1, offset, bands));
        if (power == 0 || spec.optBoolean("off")) return src;
        return renderEffect(spec, src, b, p, offset, fps, bands, power, src);
    }

    private Bitmap renderEffect(
            JSONObject spec,
            Bitmap src,
            Bitmap b,
            float p,
            int offset,
            int fps,
            float[] bands,
            float power,
            Bitmap normal)
            throws IOException {
        String key = graphKeys.computeIfAbsent(spec, JSONObject::toString);
        TimelineGraph graph = graphs.get(key);
        if (graph == null) {
            graph = new TimelineGraph(app, spec);
            graphs.put(key, graph);
        }
        Bitmap out =
                fit(
                        graph.render(src, b, p, offset, fps, bands, null),
                        src.getWidth(),
                        src.getHeight(),
                        false);
        return power >= 1
                ? out
                : MontagePixels.blend(normal, out, Montage.Transition.DISSOLVE, power, 0);
    }

    @Override
    public void close() {
        video.close();
        graphs.evictAll();
        fallback.evictAll();
        stills.evictAll();
        grades.evictAll();
        cubes.evictAll();
    }
}
