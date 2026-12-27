package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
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
    final TopProgram.Session.BitmapCache<String> stills = new TopProgram.Session.BitmapCache<>(
            4, Math.min(64L << 20, Runtime.getRuntime().maxMemory() / 5));
    final EngineOptions options = EngineOptions.effective();
    final EngineOptions.Frames seekCache = new EngineOptions.Frames();
    final LruCache<String, MovieSource> fallback =
            new LruCache<>(3) {
                @Override protected void entryRemoved(boolean evicted, String key, MovieSource old, MovieSource next) {
                    old.close();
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
    private final MotionLayers layers = new MotionLayers();

    Bitmap sourceFrame(JSONObject c, int frame, int fps, int w, int h, int proxy)
            throws IOException {
        return frameFit(c,rawFrame(c, frame, fps, w, h, proxy, null), w,h,CutCue.clock(c,frame),null);
    }

    Bitmap reframe(Timeline t,JSONObject c,int at,int w,int h)throws IOException{
        video.beginPicture();
        float[] bands=audio.bands(t,at);
        return frameFit(c,rawFrame(c,at,t.fps,w,h,0,bands),w,h,CutCue.clock(c,at),bands);
    }

    private Bitmap rawFrame(
            JSONObject c, int frame, int fps, int w, int h, int proxy, float[] bands)
            throws IOException {
        String path = c.optString("uri"), kind = c.optString("kind");
        if (MotionClip.graphic(c))
            return MotionArt.render(
                    c.optJSONObject("art"),
                    MotionClip.time(c, frame),
                    local(c, frame) + c.optInt("timeOffset"),
                    fps,
                    w,
                    h,
                    bands);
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
            sample = c.has(Retime.FIELD) ? (int)Retime.of(c).position(c,offset)
                    : Math.max(0, Math.min(c.optInt("sourceFrames", len(c)) - 1, raw));
        }
        int edge = Math.max(w, h);
        if (!export && (proxy == 360 || proxy == 540 || proxy == 720)) edge = proxy;
        else proxy = 0;
        boolean cover = export && !c.optBoolean("fit");
        String profile = cover ? "fill:" + w + "x" + h + ":" : "";
        String key = profile + "v3:" + options.decoder + ":" + path + "@" + edge + "#" + sample + "/" + fps;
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
            if (image) raw = cover ? VideoPreview.decodeCoverImage(app, Uri.parse(path), w, h, false)
                    : VideoPreview.decodeLocalImage(app, Uri.parse(path), edge);
            else {
                long us = (long) sample * 1000000 / fps;
                raw = seekCache.get(profile + path, us, edge, edge);
                if (raw == null && options.decoder != EngineOptions.SOFTWARE)
                    raw = cover ? video.frame(path, us / 1000, w, h, true)
                            : video.frame(path, us / 1000, edge, edge);
                if (raw == null) {
                    MovieSource movie = fallback.get(path);
                    if (movie == null) {
                        movie = new MovieSource(app, Uri.parse(path), options.decoder);
                        fallback.put(path, movie);
                    }
                    raw = movie.at(us, cover ? movie.coverEdge(w, h, false) : edge);
                }
                if (raw != null) seekCache.put(profile + path, us, edge, edge, raw);
            }
            if (raw == null) throw new IOException("Media unavailable: " + c.optString("name"));
            if (file != null) {
                try (FileOutputStream dest = new FileOutputStream(file)) {
                    if (!raw.compress(
                            raw.hasAlpha()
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
        if (image) stills.remember(key, raw);
        return raw;
    }

    CutFraming lastFraming;

    Bitmap frameFit(JSONObject c,Bitmap raw,int w,int h,int clock,float[] bands) {
        boolean contain=c.optBoolean("fit");
        return fit(raw,w,h,contain,
                contain?.5f:value(c,"cropX",.5f,clock,bands),
                contain?.5f:value(c,"cropY",.5f,clock,bands));
    }

    Bitmap fit(Bitmap raw, int w, int h, boolean contain) {
        return fit(raw,w,h,contain,.5f,.5f);
    }

    Bitmap fit(Bitmap raw,int w,int h,boolean contain,float x,float y) {
        CutFraming box=CutFraming.place(raw.getWidth(),raw.getHeight(),w,h,contain,x,y);
        lastFraming=box;
        if (raw.getWidth() == w && raw.getHeight() == h) return raw;
        Bitmap result = blank(w, h);
        paint.setAlpha(255);
        new Canvas(result).drawBitmap(raw,null,new RectF(box.left(),box.top(),
                box.left()+box.width(),box.top()+box.height()),paint);
        return result;
    }

    static Bitmap blank(int w, int h) {
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    }

    Bitmap render(Timeline t, int at, int w, int h) throws IOException {
        return render(t,at,w,h,false);
    }

    Bitmap render(Timeline t,int at,int w,int h,boolean transparent)throws IOException {
        return renderUntil(t, at, w, h, transparent, null);
    }

    // Graph thumbnails and tracking use snapshots too. Release their JSON keys on snapshot changes.
    void beginPicture(Timeline t) {
        video.beginPicture();
        if (t != lastProject || lanes.size() != t.clips.length()) {
            graphKeys.clear();
            lastProject = t;
            lanes = t.ordered();
        }
    }

    private Bitmap renderUntil(Timeline t, int at, int w, int h, boolean transparent,
                               JSONObject stopBefore) throws IOException {
        beginPicture(t);
        float[] levels = audio.bands(t, at);
        Bitmap result = blank(w, h);
        if (!transparent) result.eraseColor(Color.BLACK);
        List<JSONObject> sorted = lanes;
        layers.begin(t, sorted, at);
        for (int i = 0; i < sorted.size(); i++) {
            if (stopping.getAsBoolean()) throw new InterruptedIOException();
            JSONObject c = sorted.get(i);
            if (c == stopBefore) return result;
            if (track(c) < 0 || !active(c, at) || !t.enabled(track(c)) || layers.hidden(c))
                continue;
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
            if (a == null
                    && MotionClip.graphic(c)
                    && !LayerMotion.extra(c)
                    && !MotionLayers.enabled(c)
                    && MotionRig.drawGraphic(c, result, at, t.fps, levels)) continue;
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
            } else if (MotionLayers.enabled(c)) {
                JSONObject source = layers.mask(c);
                Bitmap matte = source == null ? null : clip(t, source, at, result, w, h, levels);
                layers.blend(c, result, layer, matte);
            } else {
                paint.setAlpha(255);
                new Canvas(result).drawBitmap(layer, 0, 0, paint);
            }
        }
        if (!result.isMutable()) result = result.copy(Bitmap.Config.ARGB_8888, true);
        if(!transparent) {
            new Canvas(result).drawColor(Color.BLACK, PorterDuff.Mode.DST_OVER);
            result.setHasAlpha(false);
        }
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
        return c.optBoolean("fit") || firstCard(c, clock, bands) >= 0;
    }

    private static int firstCard(JSONObject c, int clock, float[] bands) {
        JSONArray effects = c.optJSONArray("fx");
        for (int i = 0; effects != null && i < effects.length(); i++) {
            JSONObject spec = effects.optJSONObject(i);
            if (spec.optBoolean("fitMedia")
                    && !spec.optBoolean("off")
                    && value(spec, "mix", 1, clock, bands) > 0) return i;
        }
        return -1;
    }

    /** Input before effect index, or before the clip graph for index -1. */
    Bitmap effectInput(Timeline t, JSONObject c, int at, int index, int w, int h)
            throws IOException {
        int clock = local(c, at) + c.optInt("timeOffset");
        float[] bands = audio.bands(t, at);
        Bitmap raw;
        if ("adjust".equals(c.optString("kind"))) {
            // The adjustment sees the layers below it only, before final output compositing.
            raw = renderUntil(t, at, w, h, false, c);
        } else {
            beginPicture(t);
            raw = rawFrame(c, at, t.fps, w, h, 0, bands);
        }
        int card = firstCard(c, clock, bands);
        if (card >= 0 && index <= card) {
            // The card and preceding effects run on the fitted branch, even for a partial mix.
            Bitmap fitted = fit(raw, w, h, true);
            return index < 0 ? fitted : stack(t, c, fitted, clock, bands, index);
        }
        Bitmap base = frameFit(c, raw, w, h, clock, bands);
        return index < 0 ? base : frameStack(t, c, raw, base, clock, bands, index);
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
            return effectRange(fx, i + 1, count, cur, clock, t.fps, bands);
        }
        return stack(t, c, base, clock, bands, count);
    }

    private Bitmap stack(Timeline t, JSONObject c, Bitmap cur, int clock, float[] bands, int count)
            throws IOException {
        if (c.has("nodes"))
            cur = effect(c.optJSONObject("nodes"), cur, null, 0, clock, t.fps, bands);
        return effectRange(c.optJSONArray("fx"), 0, count, cur, clock, t.fps, bands);
    }

    private Bitmap effectRange(JSONArray fx, int start, int count, Bitmap cur, int clock, int fps,
                               float[] bands) throws IOException {
        int stop = fx == null ? 0 : Math.min(count, fx.length());
        boolean exact = options.mode == EngineOptions.AUTO;
        boolean batch = options.mode != EngineOptions.COMPATIBLE && GpuChain.available(exact)
                && (!exact || (long) cur.getWidth() * cur.getHeight() >= 65536);
        for (int j = start; j < stop;) {
            if (batch && j + 1 < stop) {
                List<GraphDocument.Step> steps = new ArrayList<>();
                int end = j;
                while (end < stop) {
                    JSONObject spec = fx.optJSONObject(end);
                    if (spec == null || spec.optBoolean("off") || spec.optBoolean("fitMedia")
                            || !(value(spec, "mix", 1, clock, bands) >= 1)
                            || !graphFor(spec).appendSteps(steps, clock, bands, exact)) break;
                    end++;
                }
                if (end - j >= 2) {
                    GpuChain chain = new GpuChain(exact);
                    boolean ok = true;
                    for (GraphDocument.Step step : steps) {
                        if (!chain.append(step, cur.getWidth(), cur.getHeight())) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        Bitmap combined = chain.run(cur);
                        if (combined != null) {
                            j = end;
                            cur = combined;
                            continue;
                        }
                        // Skip repeated uploads of a transparent or incompatible source.
                        batch = false;
                    }
                }
            }
            cur = effect(fx.optJSONObject(j++), cur, null, 0, clock, fps, bands);
        }
        return cur;
    }

    Bitmap clip(Timeline t, JSONObject c, int at, Bitmap back, int w, int h, float[] bands)
            throws IOException {
        boolean adjust = c.optString("kind").equals("adjust");
        int offset = local(c, at), clock = offset + c.optInt("timeOffset");
        Bitmap raw = adjust ? back : rawFrame(c, at, t.fps, w, h, t.data.optInt("proxy"), bands);
        Bitmap base = frameFit(c,raw,w,h,clock,bands);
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
        if(LayerMotion.extra(c))return LayerMotion.render(t,c,cur,back,offset,bands,paint);
        return MotionRig.render(c, cur, back, adjust, offset, t.fps, bands, paint);
    }

    Bitmap effect(
            JSONObject spec, Bitmap src, Bitmap b, float p, int offset, int fps, float[] bands)
            throws IOException {
        float power = clamp(value(spec, "mix", 1, offset, bands));
        if (power == 0 || spec.optBoolean("off")) return src;
        return renderEffect(spec, src, b, p, offset, fps, bands, power, src);
    }

    private TimelineGraph graphFor(JSONObject spec) {
        String key = graphKeys.computeIfAbsent(spec, JSONObject::toString);
        TimelineGraph graph = graphs.get(key);
        if (graph == null) {
            graph = new TimelineGraph(app, spec);
            graphs.put(key, graph);
        }
        return graph;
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
        TimelineGraph graph = graphFor(spec);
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
        seekCache.clear();
        video.close();
        graphs.evictAll();
        fallback.evictAll();
        stills.clear();
        grades.evictAll();
        cubes.evictAll();
    }
}
