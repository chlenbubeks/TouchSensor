package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.util.LruCache;

import org.json.*;

import java.io.*;
import java.lang.ref.WeakReference;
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
        this(context,sound,export,stopped,true);
    }

    // The private benchmark scene never writes proxies or prunes the editor's cache.
    static TimelineRenderer benchmark(Context context, boolean video, BooleanSupplier stop) {
        return new TimelineRenderer(context,new TimelineAudio(context),!video,stop,false);
    }

    private TimelineRenderer(Context context,TimelineAudio sound,boolean export,BooleanSupplier stopped,
                             boolean maintainProxies) {
        app = context.getApplicationContext();
        audio = sound;
        this.export = export;
        stopping = stopped;
        video = new IndexedExportVideo(app, stopped);
        video.streaming(export && options.mode != EngineOptions.COMPATIBLE);
        proxyDir = new File(app.getCacheDir(), "timeline-proxies");
        if (!export && maintainProxies) {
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
    // Pure pulse graphs carry tiny parameter plans; keep them for the lifetime of a snapshot.
    // They must not evict one another from the 12-session texture cache on long FX stacks.
    private final IdentityHashMap<JSONObject, TimelineGraph.Impact> impacts = new IdentityHashMap<>();
    private WeakReference<Bitmap> lastImpact;
    private Timeline lastProject;
    private TimelineFrames schedule;
    private final EngineOptions.Frames screens = new EngineOptions.Frames();
    private final EngineOptions.Frames plates = new EngineOptions.Frames();
    private int soundVersion = -1, heldFrom, heldUntil;
    private boolean preferScreen;
    long previewHits;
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

    // Written and sampled on the render worker, independently of debug recording.
    long videoLoadNanos;

    private Bitmap rawFrame(
            JSONObject c, int frame, int fps, int w, int h, int proxy, float[] bands)
            throws IOException {
        boolean measure = !export && "video".equals(c.optString("kind"));
        long loaded = measure ? System.nanoTime() : RenderTrace.tick();
        try { return loadPicture(c,frame,fps,w,h,proxy,bands); }
        finally {
            if (measure) videoLoadNanos += System.nanoTime() - loaded;
            RenderTrace.span("source",loaded);
        }
    }

    private Bitmap loadPicture(JSONObject c,int frame,int fps,int w,int h,int proxy,float[] bands)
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
        if(path.isEmpty()&&!export)return blank(w,h);
        if (!"content".equals(Uri.parse(path).getScheme()))
            throw new IOException("Select media with the file picker");
        boolean image = kind.equals("image");
        // During a dissolve use real trim handles if available. Hold only at a physical media edge.
        int sample = image ? 0 : source(c, frame);
        if (!image && !c.optBoolean("templateTrim") && c.optInt("freeze", -1) < 0 && !active(c, frame)) {
            int offset = frame - start(c);
            int raw = c.optInt("in") + (c.optBoolean("reverse") ? len(c) - 1 - offset : offset);
            sample = c.has(Retime.FIELD) ? (int)Retime.of(c).position(c,offset)
                    : Math.max(0, Math.min(c.optInt("sourceFrames", len(c)) - 1, raw));
        }
        int edge = Math.max(w, h);
        if (!export && (proxy == 360 || proxy == 540 || proxy == 720)) edge = Math.min(edge, proxy);
        else proxy = 0;
        boolean cover = export && !c.optBoolean("fit");
        String profile = cover ? "fill:" + w + "x" + h + ":" : "";
        String key = profile + "v3:" + options.decoder + ":" + path + "@" + edge + "#" + sample + "/" + fps;
        long us = (long) sample * 1_000_000 / fps;
        String cachePath=profile + path;
        Bitmap raw = image ? stills.get(key) : seekCache.get(cachePath, us, edge, edge);
        RenderTrace.flag(image?"image":"video");
        if(raw!=null)RenderTrace.flag("sourceCache");
        File file = null;
        if (proxy > 0 && raw == null) {
            file =
                    new File(
                            proxyDir,
                            UUID.nameUUIDFromBytes(
                                            key.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                                    + ".jpg");
            if (file.isFile()) raw = BitmapFactory.decodeFile(file.toString());
            if(raw!=null)RenderTrace.flag("proxy");
        }
        if (raw == null) {
            if (image) raw = cover ? VideoPreview.decodeCoverImage(app, Uri.parse(path), w, h, false)
                    : VideoPreview.decodeLocalImage(app, Uri.parse(path), edge);
            else {
                if (options.decoder != EngineOptions.SOFTWARE)
                    raw = cover ? video.frame(path, us / 1000, w, h, true)
                            : video.frame(path, us / 1000, edge, edge);
                if (raw == null) {
                    MovieSource movie = fallback.get(path);
                    if (movie == null) {
                        movie = new MovieSource(app, Uri.parse(path), options.decoder);
                        fallback.put(path, movie);
                    }
                    RenderTrace.flag("fallback");
                    raw = movie.at(us, cover ? movie.coverEdge(w, h, false) : edge);
                }
                if (raw != null && !preferScreen) seekCache.put(cachePath, us, edge, edge, raw);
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
        else {
            if (file!=null && !preferScreen)seekCache.put(cachePath,us,edge,edge,raw);
            if(video.streaming() && options.decoder!=EngineOptions.SOFTWARE
                    && active(c,frame) && frame+1<end(c) && !c.has("freeze")){
                int next=source(c,frame+1);
                if (sample!=next) video.ahead(path, (long)next*1000/fps, cover?w:edge, cover?h:edge,cover);
            }
        }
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
        if (raw.getWidth() == w && raw.getHeight() == h) {
            lastFraming=CutFraming.place(w,h,w,h,contain,x,y);
            return raw;
        }
        Bitmap result = blank(w, h);
        place(raw, result, contain, x, y);
        return result;
    }

    private void place(Bitmap raw, Bitmap result, boolean contain, float x, float y) {
        CutFraming box=CutFraming.place(raw.getWidth(),raw.getHeight(),result.getWidth(),result.getHeight(),
                contain,contain?.5f:x,contain?.5f:y);
        lastFraming=box;
        paint.setAlpha(255);
        new Canvas(result).drawBitmap(raw,null,new RectF(box.left(),box.top(),
                box.left()+box.width(),box.top()+box.height()),paint);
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
            impacts.clear();
            lastProject = t;
            lanes = t.ordered();
            schedule = null;
            plates.clear();
            screens.clear();
            heldUntil = 0;
        }
    }

    // Only the immutable playback/export snapshot opts in. Editors and tracking tools can still
    // call render() with a document under construction, or request a pre-effect input.
    void prepare(Timeline t) {
        beginPicture(t);
        if (schedule == null) schedule = new TimelineFrames(t, lanes);
    }

    int runLength(Timeline t, int at, int limit) {
        prepare(t);
        return schedule.run(at, limit);
    }

    /** The spool owns the composited frame. Don't also retain its source in the seek LRU. */
    Bitmap precompute(Timeline t, int at, int w, int h) throws IOException {
        if (export) throw new IllegalStateException("Export cannot prepare viewer frames");
        prepare(t);
        preferScreen = true;
        try {
            return monitorFrame(t,at,w,h);
        } finally {
            preferScreen = false;
        }
    }

    /** Read-only monitor frames. Encoder frames must always have separate ownership. */
    Bitmap preview(Timeline t, int at, int w, int h, CutLoop loop) throws IOException {
        if (stopping.getAsBoolean()) throw new InterruptedIOException();
        prepare(t);
        int sounds = audio.loadedSources();
        if (soundVersion != sounds) {
            screens.clear();
            soundVersion = sounds;
            heldUntil = 0;
        }
        long bytes = 4L * w * h;
        long capacity = EngineOptions.Frames.budget() / bytes;
        if (capacity == 0 || export) return monitorFrame(t,at,w,h);
        int key = at >= heldFrom && at < heldUntil ? heldFrom : at;
        Bitmap cached = screens.get("monitor", key, w, h);
        if (cached != null) {
            previewHits++;
            RenderTrace.cacheHit();
            RenderTrace.flag("monitorCache");
            return cached;
        }
        // Don't let sequential misses evict an entire loop just because it is one frame longer
        // than the budget. While looping retain the first window, with no duplicate decoded copy.
        preferScreen = loop != null && loop.contains(at);
        try {
            Bitmap picture = monitorFrame(t,at,w,h);
            if (sounds == audio.loadedSources() && (!preferScreen || at - loop.first() < capacity)) {
                int n = schedule.run(at, Math.min(MAX, at + t.fps * 4));
                heldFrom = at;
                heldUntil = at + n;
                screens.put("monitor", at, w, h, picture);
            }
            return picture;
        } finally {
            preferScreen = false;
        }
    }

    private Bitmap monitorFrame(Timeline t,int at,int w,int h)throws IOException {
        // These two clients borrow immutable pictures. Never hand one to the encoder,
        // a tracking tool or a downstream effect that mutates/recycles its input.
        if(!export && schedule!=null){
            JSONObject c=VideoLane.alone(schedule,at);
            if(c!=null && !c.has("bands") && directLayer(c,at,w,h,t.fps,null)){
                Bitmap raw=rawFrame(c,at,t.fps,w,h,t.data.optInt("proxy"),null);
                if (!raw.hasAlpha() && raw.getWidth()==w && raw.getHeight()==h) return raw;
                Bitmap result=blank(w,h);
                result.eraseColor(Color.BLACK);
                long fitAt=RenderTrace.tick();
                drawPlain(c, raw, result, at, w, h, null);
                RenderTrace.span("place",fitAt);
                result.setHasAlpha(false);
                return result;
            }
        }
        return render(t,at,w,h);
    }

    // Android retriever frames can advertise alpha even on opaque video. Use the
    // compositor's identical placement here without requesting the same frame twice.
    private void drawPlain(JSONObject c, Bitmap raw, Bitmap result, int at, int w, int h, float[] levels) {
        if (raw.getWidth() == w && raw.getHeight() == h) {
            paint.setAlpha(255);
            new Canvas(result).drawBitmap(raw, 0, 0, paint);
        } else {
            int clock = local(c, at) + c.optInt("timeOffset");
            if (!raw.hasAlpha()) {
                place(raw, result, c.optBoolean("fit"), value(c,"cropX",.5f,clock,levels),
                        value(c,"cropY",.5f,clock,levels));
            } else {
                // Preserve Skia's two-stage premultiplied rounding for translucent edges.
                Bitmap fitted = frameFit(c,raw,w,h,clock,levels);
                new Canvas(result).drawBitmap(fitted, 0, 0, paint);
            }
        }
    }

    private Bitmap renderUntil(Timeline t, int at, int w, int h, boolean transparent,
                               JSONObject stopBefore) throws IOException {
        beginPicture(t);
        TimelineFrames plan = stopBefore == null ? schedule : null;
        if (plan != null) plan.seek(at);
        long audioAt=RenderTrace.tick();
        float[] levels = audio.bands(t, at, plan == null ? null : plan.audio);
        RenderTrace.span("audioBands",audioAt);
        Bitmap result = blank(w, h);
        if (!transparent) result.eraseColor(Color.BLACK);
        // Drawing source-over on an opaque canvas cannot open transparent holes. Only an
        // adjustment replaces the whole image; a final black underlay is needed in that case.
        boolean underlay = false;
        List<JSONObject> sorted = lanes;
        List<JSONObject> active = plan == null ? sorted : plan.visible;
        layers.begin(t, active, at);
        for (int pos = 0; pos < active.size(); pos++) {
            if (stopping.getAsBoolean()) throw new InterruptedIOException();
            JSONObject c = active.get(pos);
            int i = plan == null ? pos : plan.index(c);
            if (c == stopBefore) return result;
            if (track(c) < 0 || !active(c, at) || !t.enabled(track(c)) || layers.hidden(c))
                continue;
            if(RenderTrace.recording()) RenderTrace.flag("V"+track(c));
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
            if (a == null && plan != null && directLayer(c, at, w, h, t.fps, levels)) {
                // The plain layer is already in final coordinates. Its crop can be drawn
                // straight onto the composition, without a full-size staging bitmap.
                Bitmap raw = rawFrame(c, at, t.fps, w, h, t.data.optInt("proxy"), levels);
                long placement=RenderTrace.tick();
                drawPlain(c, raw, result, at, w, h, levels);
                RenderTrace.span("place",placement);
                continue;
            }
            long graphicStart=RenderTrace.tick();
            if (a == null
                    && MotionClip.graphic(c)
                    && !LayerMotion.extra(c)
                    && !MotionLayers.enabled(c)
                    && MotionRig.drawGraphic(c, result, at, t.fps, levels)) {
                RenderTrace.effect("graphic",graphicStart);
                continue;
            }
            Bitmap layer;
            if (a != null) {
                JSONObject trans = b.optJSONObject("transition");
                int n = span(a, b);
                float p = clamp((at - start(b) + n / 2) / (float) Math.max(1, n - 1));
                Bitmap l = clip(t, a, at, result, w, h, levels),
                        r = clip(t, b, at, result, w, h, levels);
                long transitionAt=RenderTrace.tick();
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
                if (transitionAt!=0 && !trans.has("graph"))
                    RenderTrace.effect("transition."+Montage.Transition.valueOf(trans.optString("type")).name(),transitionAt);
            } else layer = clip(t, c, at, result, w, h, levels);
            if ("adjust".equals(c.optString("kind"))) {
                if (layer != result) {
                    // ImpactRaster outputs are private allocations. Anything else might be a
                    // cached graph input, which must not be recycled by the encoder.
                    result = lastImpact != null && lastImpact.get() == layer && layer.isMutable()
                            ? layer : layer.copy(Bitmap.Config.ARGB_8888, true);
                    underlay = true;
                }
            } else if (MotionLayers.enabled(c)) {
                JSONObject source = layers.mask(c);
                Bitmap matte = source == null ? null : clip(t, source, at, result, w, h, levels);
                long blendAt=RenderTrace.tick();
                layers.blend(c, result, layer, matte);
                RenderTrace.effect("layerBlend",blendAt);
            } else {
                paint.setAlpha(255);
                new Canvas(result).drawBitmap(layer, 0, 0, paint);
            }
        }
        if (!result.isMutable()) result = result.copy(Bitmap.Config.ARGB_8888, true);
        if(!transparent) {
            if (underlay) new Canvas(result).drawColor(Color.BLACK, PorterDuff.Mode.DST_OVER);
            result.setHasAlpha(false);
        }
        return result;
    }

    VideoLane videoLane(Timeline t,int at,int w,int h) {
        prepare(t);
        JSONObject c=VideoLane.alone(schedule,at);
        if(c==null)return null;
        float[] bands=c.has("bands")?audio.bands(t,at,schedule.audio):null;
        return VideoLane.frame(c,at,w,h,t.fps,bands);
    }

    static boolean directLayer(JSONObject c, int at, int w, int h, int fps, float[] levels) {
        String kind = c.optString("kind");
        if (!("video".equals(kind) || "image".equals(kind) || "solid".equals(kind))
                || c.has("nodes") || c.has("colorGrade") || c.has("masks")
                || c.optJSONArray("fx").length()!=0 || LayerMotion.extra(c)
                || MotionLayers.enabled(c)) return false;
        int offset = local(c,at);
        return Math.round(value(c,"trail",0,offset+c.optInt("timeOffset"),levels)) <= 0
                && MotionRig.at(c, offset, fps, w, h, levels).identity();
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

    Bitmap effectRange(JSONArray fx, int start, int count, Bitmap cur, int clock, int fps,
                               float[] bands) throws IOException {
        int stop = fx == null ? 0 : Math.min(count, fx.length());
        if (stop <= start) return cur;
        boolean exact = options.mode == EngineOptions.AUTO;
        boolean batch = options.mode != EngineOptions.COMPATIBLE && GpuChain.available(exact)
                && (!exact || (long) cur.getWidth() * cur.getHeight() >= 65536);
        for (int j = start; j < stop;) {
            JSONObject current = fx.optJSONObject(j);
            if (current.optBoolean("off")) {
                j++;
                continue;
            }
            if (current.has("cutNode")) {
                float strength = clamp(value(current, "mix", 1, clock, bands));
                if (strength == 0) {
                    j++;
                    continue;
                }
                TimelineGraph.Impact pulse = impact(current);
                if (pulse != null) {
                    long pulseAt=RenderTrace.tick();
                    Bitmap out = pulse.render(current, cur, clock, fps, bands);
                    Bitmap mixed = mix(cur, out, strength);
                    if(pulseAt!=0 && out!=cur)RenderTrace.effect(pulse.traceName(),pulseAt);
                    else if(out==cur)RenderTrace.flag("impactIdle");
                    if (mixed != cur) lastImpact = new WeakReference<>(mixed);
                    cur = mixed;
                    j++;
                    continue;
                }
            }
            if (batch && j + 1 < stop) {
                List<GraphDocument.Step> steps = new ArrayList<>();
                int end = j;
                while (end < stop) {
                    JSONObject spec = fx.optJSONObject(end);
                    if (spec == null || spec.optBoolean("off") || spec.optBoolean("fitMedia")
                            || !(value(spec, "mix", 1, clock, bands) >= 1)
                            || (spec.has("cutNode") && impact(spec) != null)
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
                        long batchAt=RenderTrace.tick();
                        Bitmap combined = chain.run(cur);
                        if (combined != null) {
                            if(batchAt!=0)RenderTrace.effect(TraceLabels.batch("GPU",steps),batchAt);
                            j = end;
                            cur = combined;
                            continue;
                        }
                        RenderTrace.span("gpuFallback",batchAt);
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
        boolean keep = schedule != null && !preferScreen
                && 4L*w*h <= EngineOptions.Frames.budget()/2 && schedule.plate(c);
        if (keep) {
            Bitmap plate = plates.get("layer",schedule.index(c),w,h);
            if (plate != null) { RenderTrace.flag("plateCache"); return plate; }
        }
        int offset = local(c, at), clock = offset + c.optInt("timeOffset");
        Bitmap raw = adjust ? back : rawFrame(c, at, t.fps, w, h, t.data.optInt("proxy"), bands);
        long fitting=RenderTrace.tick();
        Bitmap base = frameFit(c,raw,w,h,clock,bands);
        RenderTrace.span("fit",fitting);
        Bitmap cur = frameStack(t, c, raw, base, clock, bands, Integer.MAX_VALUE);
        JSONObject grade = c.optJSONObject("colorGrade");
        if (grade != null && grade.length() > 0) {
            long gradeAt=RenderTrace.tick();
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
            RenderTrace.effect(grade.has("lut")?"grade.LUT":"grade",gradeAt);
        }
        float[] mask = polygon(c, clock);
        if (mask != null) {
            Path path = new Path();
            long maskAt=RenderTrace.tick();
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
            RenderTrace.effect("mask",maskAt);
        }
        if(LayerMotion.extra(c)){
            long motionAt=RenderTrace.tick();
            try { return LayerMotion.render(t,c,cur,back,offset,bands,paint); }
            finally { RenderTrace.effect("layerMotion",motionAt); }
        }
        Bitmap out = MotionRig.render(c, cur, back, adjust, offset, t.fps, bands, paint);
        if (keep) plates.put("layer",schedule.index(c),w,h,out);
        return out;
    }

    Bitmap effect(
            JSONObject spec, Bitmap src, Bitmap b, float p, int offset, int fps, float[] bands)
            throws IOException {
        float power = clamp(value(spec, "mix", 1, offset, bands));
        if (power == 0 || spec.optBoolean("off")) return src;
        return renderEffect(spec, src, b, p, offset, fps, bands, power, src);
    }

    private TimelineGraph.Impact impact(JSONObject spec) {
        if (impacts.containsKey(spec)) return impacts.get(spec);
        // Do not turn a large array of timed keys into a JSON string for the session-cache key.
        TimelineGraph.Impact pulse;
        try (TimelineGraph graph = new TimelineGraph(app, spec)) {
            pulse = graph.directImpact();
        }
        impacts.put(spec, pulse);
        return pulse;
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
        long effectAt=RenderTrace.tick();
        TimelineGraph graph = graphFor(spec);
        if(lastProject!=null)graph.session.scriptCanvas(lastProject.data.optInt("width"),lastProject.data.optInt("height"));
        Bitmap out =
                fit(
                        graph.render(src, b, p, offset, fps, bands, null),
                        src.getWidth(),
                        src.getHeight(),
                        false);
        Bitmap blended=mix(normal, out, power);
        if(effectAt!=0) RenderTrace.effect((b==null?"":"transition.")+TraceLabels.graph(graph.program),effectAt);
        return blended;
    }

    private static Bitmap mix(Bitmap normal, Bitmap out, float power) {
        if (power >= 1) return out;
        // Blending a picture with itself is the identity. Keep the original conversion path
        // for wide-gamut or non-ARGB inputs that are normalized by MontagePixels.
        if (normal == out && out.getConfig() == Bitmap.Config.ARGB_8888
                && (android.os.Build.VERSION.SDK_INT < 26 || out.getColorSpace() != null
                && out.getColorSpace().isSrgb())) return out;
        return MontagePixels.blend(normal, out, Montage.Transition.DISSOLVE, power, 0);
    }

    @Override
    public void close() {
        impacts.clear();
        graphKeys.clear();
        lastImpact = null;
        seekCache.clear();
        plates.clear();
        screens.clear();
        schedule = null;
        lastProject = null;
        lanes = null;
        video.close();
        graphs.evictAll();
        fallback.evictAll();
        stills.clear();
        grades.evictAll();
        cubes.evictAll();
    }
}
