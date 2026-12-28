package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import org.json.*;

import java.util.*;

/**
 * Timeline JSON is the editable state. Project and source ranges use integer frames, end excluded.
 * Track 0 is the base picture, positive tracks stack above it, audio tracks are negative.
 */
final class Timeline {
    static final String FORMAT = "TouchSensor.Timeline";
    static final int MAX = Integer.MAX_VALUE / 4;
    final JSONObject data;
    final JSONArray clips, markers;
    final int fps;

    Timeline(String name, int w, int h, int fps) {
        this(
                obj(
                        "format",
                        FORMAT,
                        "version",
                        1,
                        "name",
                        name,
                        "width",
                        w,
                        "height",
                        h,
                        "fps",
                        fps,
                        "videoTracks",
                        2,
                        "audioTracks",
                        1,
                        "clips",
                        new JSONArray(),
                        "markers",
                        new JSONArray()));
    }

    Timeline(String raw) {
        this(parse(raw));
    }

    Timeline(JSONObject state) {
        data = state;
        clips = data.optJSONArray("clips");
        markers = data.optJSONArray("markers");
        fps = data.optInt("fps");
        if (!FORMAT.equals(state.optString("format"))
                || state.optInt("version") != 1
                || clips == null
                || markers == null
                || fps < 1
                || fps > 240
                || data.optInt("width") > 8192
                || data.optInt("height") > 8192
                || video() < 1
                || audio() < 1
                || video() > MAX / 100
                || audio() > MAX / 100) throw invalid();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < clips.length(); i++) {
            JSONObject c = clips.optJSONObject(i);
            if (c == null
                    || c.optString("id").isEmpty()
                    || !ids.add(c.optString("id"))
                    || start(c) < 0
                    || len(c) < 1
                    || start(c) > MAX - len(c)
                    || track(c) >= video()
                    || track(c) < -audio()
                    || c.optJSONArray("fx") == null
                    || c.optInt("in") < 0
                    || c.optInt("in") > MAX) throw invalid();
            String kind = c.optString("kind");
            if ((track(c) < 0) != kind.equals("audio")) throw invalid();
            switch (kind) {
                case "video":
                case "image":
                case "audio":
                    if (c.isNull("uri")) put(c,"uri","");
                    if (!(c.opt("uri") instanceof String) || !c.optString("uri").isEmpty()
                            && !c.optString("uri").startsWith("content://")) throw invalid();
                    break;
                case "graphic":
                    MotionClip.validate(c);
                    JSONObject art = c.optJSONObject("art");
                    if(art.has("table")){
                        if(art.optJSONObject("table")==null)throw invalid();
                        DataTable.of(art.optJSONObject("table").optString("raw"));
                    }
                    checkCurves(art);
                    if (art.has("repeater")) {
                        JSONObject group = art.optJSONObject("repeater");
                        if (group == null
                                || !Arrays.asList("Row", "Ring", "Grid", "Spiral")
                                        .contains(group.optString("layout"))) throw invalid();
                        checkCurves(group);
                    }
                    break;
                case "adjust":
                case "solid":
                    break;
                default:
                    throw invalid();
            }
            MotionRig.validate(c);
            if(c.has("xyPad")){if(c.optJSONObject("xyPad")==null)throw invalid();checkCurves(c.optJSONObject("xyPad"));PadMapping.index(c);}
            if (c.optJSONObject("loop") != null) checkCurves(c.optJSONObject("loop"));
            if (c.optJSONObject("path") != null) checkCurves(c.optJSONObject("path"));
            if (c.has("nodes")) checkGraph(c.optJSONObject("nodes"));
            JSONArray effects = c.optJSONArray("fx");
            for (int f = 0; f < effects.length(); f++) checkGraph(effects.optJSONObject(f));
            if (c.has("transition")) {
                JSONObject tr = c.optJSONObject("transition");
                if (tr == null || tr.optInt("frames") < 2) throw invalid();
                if (tr.has("graph")) checkGraph(tr);
                else
                    try {
                        Montage.Transition.valueOf(tr.optString("type"));
                    } catch (IllegalArgumentException e) {
                        throw invalid();
                    }
            }
            JSONArray masks = c.optJSONArray("masks");
            for (int k = 0; masks != null && k < masks.length(); k++) {
                JSONObject mask = masks.optJSONObject(k);
                if (mask == null
                        || mask.optJSONArray("points") == null
                        || mask.optJSONArray("points").length() < 6
                        || mask.optJSONArray("points").length() % 2 != 0) throw invalid();
            }
            if(c.has(Retime.FIELD)) {
                if(Retime.of(c)==null)throw invalid();
                checkCurves(c.optJSONObject(Retime.FIELD));
            }
            checkCurves(c);
        }
        for (int i = 0; i < markers.length(); i++)
            if (markers.optJSONObject(i) == null) throw invalid();
        LayerMotion.validate(this);
        if(data.has("beatGrid")) new BeatGrid(this);
        settings();
    }

    private static void checkGraph(JSONObject fx) {
        if (fx == null
                || fx.optJSONObject("graph") == null
                || fx.optJSONObject("graph").optJSONArray("nodes") == null) throw invalid();
        checkCurves(fx);
    }

    private static void checkCurves(JSONObject owner) {
        JSONObject curves = owner.optJSONObject("curves");
        if (curves == null) return;
        for (Iterator<String> names = curves.keys(); names.hasNext(); ) {
            JSONArray keys = curves.optJSONArray(names.next());
            if (keys == null) throw invalid();
            for (int i = 0; i < keys.length(); i++)
                if (keys.optJSONObject(i) == null) throw invalid();
        }
    }

    static IllegalArgumentException invalid() {
        return new IllegalArgumentException(
                tr("Invalid Timeline project", "Повреждён проект Timeline"));
    }

    static JSONObject parse(String s) {
        try {
            return new JSONObject(s);
        } catch (JSONException e) {
            throw invalid();
        }
    }

    static JSONObject obj(Object... kv) {
        JSONObject o = new JSONObject();
        for (int i = 0; i < kv.length; i += 2) put(o, (String) kv[i], kv[i + 1]);
        return o;
    }

    static JSONObject put(JSONObject o, String k, Object v) {
        try {
            o.put(k, v);
            return o;
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    static JSONObject child(JSONObject o, String k) {
        JSONObject v = o.optJSONObject(k);
        if (v == null) {
            v = new JSONObject();
            put(o, k, v);
        }
        return v;
    }

    static JSONArray list(JSONObject o, String k) {
        JSONArray a = o.optJSONArray(k);
        if (a == null) {
            a = new JSONArray();
            put(o, k, a);
        }
        return a;
    }

    static float f(JSONObject o, String k, float d) {
        return o == null ? d : (float) o.optDouble(k, d);
    }

    static int start(JSONObject c) {
        return c.optInt("start");
    }

    static int len(JSONObject c) {
        return c.optInt("frames");
    }

    static int end(JSONObject c) {
        return start(c) + len(c);
    }

    static int track(JSONObject c) {
        return c.optInt("track");
    }

    static int local(JSONObject c, int frame) {
        return Math.min(len(c) - 1, Math.max(0, frame - start(c)));
    }

    static boolean active(JSONObject c, int at) {
        return start(c) <= at && at < end(c);
    }

    static int source(JSONObject c, int frame) {
        int offset = local(c, frame);
        if(c.has(Retime.FIELD)&&c.optInt("freeze",-1)<0) return (int)Retime.of(c).position(c,offset);
        return c.optInt("freeze", -1) >= 0
                ? c.optInt("freeze")
                : c.optInt("in") + (c.optBoolean("reverse") ? len(c) - 1 - offset : offset);
    }

    boolean enabled(int track) {
        JSONObject disabled = data.optJSONObject("disabledTracks");
        return disabled == null || !disabled.optBoolean(Integer.toString(track));
    }

    void toggleTrack(int track) {
        JSONObject disabled = child(data, "disabledTracks");
        if (enabled(track)) put(disabled, Integer.toString(track), true);
        else disabled.remove(Integer.toString(track));
    }

    int video() {
        return data.optInt("videoTracks");
    }

    int audio() {
        return data.optInt("audioTracks");
    }

    int duration() {
        int n = 1;
        for (int i = 0; i < clips.length(); i++) n = Math.max(n, end(clips.optJSONObject(i)));
        return n;
    }

    ProjectSettings settings() {
        return new ProjectSettings(
                data.optInt("width"),
                data.optInt("height"),
                fps,
                ProjectSettings.DurationUnit.FRAMES,
                Integer.toString(duration()));
    }

    List<JSONObject> ordered() {
        ArrayList<JSONObject> entries = new ArrayList<>();
        for (int i = 0; i < clips.length(); i++) entries.add(clips.optJSONObject(i));
        entries.sort(Comparator.comparingInt(Timeline::track).thenComparingInt(Timeline::start));
        return entries;
    }

    int index(JSONObject c) {
        for (int i = 0; i < clips.length(); i++) if (clips.optJSONObject(i) == c) return i;
        return -1;
    }

    JSONObject byId(String id) {
        for (int i = 0; i < clips.length(); i++)
            if (clips.optJSONObject(i).optString("id").equals(id)) return clips.optJSONObject(i);
        return null;
    }

    JSONObject add(String kind, String name, String uri, int track, int at, int length) {
        if (length <= 0 || at < 0 || at > MAX - length) throw invalid();
        JSONObject c =
                obj(
                        "id",
                        UUID.randomUUID().toString(),
                        "name",
                        name,
                        "kind",
                        kind,
                        "uri",
                        uri,
                        "track",
                        track,
                        "start",
                        at,
                        "frames",
                        length,
                        "in",
                        0,
                        "sourceFrames",
                        length,
                        "fx",
                        new JSONArray());
        clips.put(c);
        return c;
    }

    JSONObject duplicate(JSONObject c, int pos) {
        if (pos < 0 || pos > MAX - len(c)) throw invalid();
        JSONObject copy = parse(c.toString());
        put(copy, "id", UUID.randomUUID().toString());
        MotionCollection.detach(copy);
        copy.remove("motionRoot");
        put(copy, "start", pos);
        clips.put(copy);
        return copy;
    }

    static void trim(JSONObject c, int from, int to) {
        if (from < start(c) || to > end(c) || to <= from) throw invalid();
        int left = from - start(c), right = end(c) - to;
        put(c, "in", c.optInt("in") + (c.optBoolean("reverse") ? right : left));
        put(c, "timeOffset", c.optInt("timeOffset") + left);
        put(c, "start", from);
        put(c, "frames", to - from);
    }

    /** Change one edge without slipping the frames already visible on the other side. */
    void edge(JSONObject clip, boolean left, int target) {
        int a = start(clip), b = end(clip), from = 0, to = MAX;
        boolean finite =
                (track(clip) < 0 || clip.optString("kind").equals("video")) && !clip.has("freeze");
        int in = clip.optInt("in"),
                tail = Math.max(0, clip.optInt("sourceFrames", len(clip)) - in - len(clip));
        boolean reverse = clip.optBoolean("reverse");
        if(finite&&clip.has(Retime.FIELD)){
            Retime r=Retime.of(clip);
            int raw=clip.optInt("sourceFrames",len(clip));
            from=Math.max(0,a+(int)Math.ceil(r.offset(clip,reverse?raw:0)-1e-7));
            from=Math.min(a,from);
            to=(int)Math.min(MAX,Math.max((long)b,(long)a+r.duration(clip)));
        }else if (finite) {
            from = Math.max(0, a - (reverse ? tail : in));
            to = Math.min(MAX, b + (reverse ? in : tail));
        }
        for (int i = 0; i < clips.length(); i++) {
            JSONObject other = clips.optJSONObject(i);
            if (track(other) != track(clip) || clip == other) continue;
            if (end(other) <= a) from = Math.max(from, end(other));
            if (start(other) >= b) to = Math.min(to, start(other));
        }
        int first = left ? Math.max(from, Math.min(b - 1, target)) : a;
        int last = left ? b : Math.min(to, Math.max(a + 1, target));
        put(clip, "in", Math.max(0, in + (reverse ? b - last : first - a)));
        if (first != a) put(clip, "timeOffset", clip.optInt("timeOffset") + first - a);
        put(clip, "start", first);
        put(clip, "frames", last - first);
    }

    JSONObject split(JSONObject c, int at) {
        if (at <= start(c) || at >= end(c)) throw invalid();
        JSONObject tail = duplicate(c, start(c));
        put(tail,"motionRoot",LayerMotion.root(c));
        if (c.has("sceneId")) {
            put(tail, "sceneId", c.optString("sceneId"));
            put(tail, "sceneName", c.optString("sceneName"));
        }
        trim(tail, at, end(c));
        trim(c, start(c), at);
        for (int i = 0; i < markers.length(); i++) {
            JSONObject m = markers.optJSONObject(i);
            if (m.optBoolean("beat")
                    && m.optString("source").equals(c.optString("id"))
                    && m.optInt("at") >= at) put(m, "source", tail.optString("id"));
        }
        tail.remove("transition");
        splitMotion(c, tail, "enter");
        splitMotion(tail, c, "exit");
        return tail;
    }

    /** The second piece (in animation order) must continue the curve, even on repeated cuts. */
    private static void splitMotion(JSONObject first, JSONObject second, String side) {
        JSONObject motion = first.optJSONObject(side);
        if (motion == null) return;
        int offset = motion.optInt("splitOffset");
        int span = motion.optInt("frames", 12);
        if (!motion.has("splitOffset")) span = Math.min(span, len(first) + len(second));
        int skipped = offset + len(first);
        JSONObject curves = second.optJSONObject("curves"), bands = second.optJSONObject("bands");
        boolean trails =
                Math.round(f(second, "trail", 0)) > 0
                        || curves != null && curves.has("trail")
                        || bands != null && bands.has("trail");
        if (skipped >= span && !("enter".equals(side) && trails)) {
            second.remove(side);
            if (len(first) > 1) return;
        }
        put(motion, "frames", span);
        put(motion, "splitOffset", offset);
        JSONObject continuation = second.optJSONObject(side);
        if (continuation != null) {
            put(continuation, "frames", span);
            put(continuation, "splitOffset", skipped);
        }
    }

    /** Numeric length edits use the same trim handles as dragging the right edge. */
    void resizeRight(JSONObject c, int frames) {
        if (frames < 1
                || frames > MAX - start(c)
                || free(c, track(c), start(c), frames) != start(c)) throw invalid();
        boolean finite = (track(c) < 0 || "video".equals(c.optString("kind"))) && !c.has("freeze");
        int extra = frames - len(c);
        if(finite&&c.has(Retime.FIELD)){
            if(extra>0&&frames>Retime.of(c).duration(c))throw invalid();
        }else if (finite && extra > 0) {
            int available =
                    c.optBoolean("reverse")
                            ? c.optInt("in")
                            : c.optInt("sourceFrames", len(c)) - c.optInt("in") - len(c);
            if (extra > available) throw invalid();
        }
        if (extra != 0) edge(c, false, start(c) + frames);
    }

    int free(JSONObject except, int row, int pos, int frames) {
        for (JSONObject c : ordered())
            if (c != except && track(c) == row && pos < end(c) && pos + frames > start(c))
                pos = end(c);
        return pos;
    }

    JSONObject before(JSONObject target) {
        for (int j = 0; j < clips.length(); j++) {
            JSONObject c = clips.optJSONObject(j);
            if (track(c) == track(target) && end(c) == start(target)) return c;
        }
        return null;
    }

    void updateBeats() {
        for (int i = markers.length() - 1; i >= 0; i--) {
            JSONObject m = markers.optJSONObject(i);
            if (!m.optBoolean("beat") || !m.has("sampleFrame")) continue;
            JSONObject c = byId(m.optString("source"));
            if (c == null) {
                markers.remove(i);
                continue;
            }
            if (m.has("samplePoint")) {
                int pos = CutBeats.offset(c, m.optDouble("samplePoint", Double.NaN));
                if (!CutBeats.isMusic(c) || pos < 0 || pos >= len(c)) markers.remove(i);
                else put(m, "at", start(c) + pos);
                continue;
            }
            // Legacy projects store only integer sampleFrame and use boundary rounding.
            if(c.has(Retime.FIELD)){
                int pos=Retime.of(c).beatOffset(c,m.optInt("sampleFrame"));
                if(pos<0||pos>=len(c))markers.remove(i);else put(m,"at",start(c)+pos);
                continue;
            }
            int offset = m.optInt("sampleFrame") - c.optInt("in");
            if (offset < 0 || offset >= len(c)) {
                markers.remove(i);
                continue;
            }
            put(m, "at", start(c) + (c.optBoolean("reverse") ? len(c) - offset - 1 : offset));
        }
    }

    void marker(int at, String name, int color) {
        markers.put(obj("at", at, "name", name, "color", color));
    }

    String time(int t) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d", t / fps / 60, t / fps % 60, t % fps);
    }

    static float clamp(float v) {
        return Math.min(1, Math.max(0, v));
    }

    static float ease(String shape, float x) {
        x = clamp(x);
        switch (shape) {
            case "Ease":
                return x * x;
            case "Out":
                return x * (2 - x);
            case "Smooth":
                return x * x * (3 - 2 * x);
            case "Hold":
                return x < 1 ? 0 : 1;
            case "Elastic":
                return x == 0 || x == 1 ? x : 1 - (float) (Math.pow(2, -9 * x) * Math.cos(x * 14));
            case "Bounce":
                if (x < 1 / 2.75) return 7.5625f * x * x;
                if (x < 2 / 2.75) {
                    x -= 1.5f / 2.75f;
                    return 7.5625f * x * x + .75f;
                }
                if (x < 2.5 / 2.75) {
                    x -= 2.25f / 2.75f;
                    return 7.5625f * x * x + .9375f;
                }
                x -= 2.625f / 2.75f;
                return 7.5625f * x * x + .984375f;
            default:
                return MotionEase.extra(shape, x);
        }
    }

    static JSONObject[] around(JSONArray keys, float time) {
        JSONObject left = null, right = null;
        for (int i = 0; keys != null && i < keys.length(); i++) {
            JSONObject k = keys.optJSONObject(i);
            if (k == null) continue;
            int at = k.optInt("frame");
            if (at <= time && (left == null || left.optInt("frame") < at)) left = k;
            if (at > time && (right == null || right.optInt("frame") > at)) right = k;
        }
        return new JSONObject[] {left, right};
    }

    static void key(JSONArray keys, JSONObject key) {
        for (int i = keys.length() - 1; i >= 0; i--)
            if (keys.optJSONObject(i).optInt("frame") == key.optInt("frame")) keys.remove(i);
        keys.put(key);
    }

    static float curve(JSONArray keys, float time, float base) {
        if (keys == null || keys.length() == 0) return base;
        JSONObject[] pair = around(keys, time);
        return between(pair[0], pair[1], time, base);
    }

    static float between(JSONObject a, JSONObject b, float time, float base) {
        if (a == null) return f(b, "value", base);
        float v = f(a, "value", base);
        if (b == null) return v;
        float w = f(b, "value", base),
                p = (time - a.optInt("frame")) / (b.optInt("frame") - a.optInt("frame"));
        String shape = a.optString("shape", "Smooth");
        if (shape.equals("Bezier")) {
            p = MotionEase.parameter(p, a, b);
            float s = 1 - p;
            return s * s * s * v
                    + 3 * s * s * p * f(a, "out", v)
                    + 3 * s * p * p * f(b, "in", w)
                    + p * p * p * w;
        }
        return v + (w - v) * ease(shape, p);
    }

    /** Edit the key at the playhead if an envelope already controls this value. */
    static void writeValue(JSONObject owner, String name, int at, float next, boolean forceKey) {
        JSONObject curves = owner.optJSONObject("curves");
        JSONArray keys = curves == null ? null : curves.optJSONArray(name);
        if (!forceKey && (keys == null || keys.length() == 0)) {
            put(owner, name, next);
            return;
        }
        if (keys == null) keys = list(child(owner, "curves"), name);
        for (int i = 0; i < keys.length(); i++) {
            JSONObject key = keys.optJSONObject(i);
            if (key.optInt("frame") == at) {
                put(key, "value", next);
                return;
            }
        }
        key(keys, obj("frame", at, "value", next, "shape", "Smooth"));
    }

    static float value(JSONObject o, String name, float base, int frame, float[] bands) {
        return value(o,name,base,(float)frame,bands);
    }
    static float value(JSONObject o, String name, float base, float frame, float[] bands) {
        JSONObject curves = o.optJSONObject("curves");
        float v = curve(curves == null ? null : curves.optJSONArray(name), frame, f(o, name, base));
        if(o.has("xyRoutes"))v=PadMapping.route(o,name,v,frame,bands);
        JSONObject bindings = o.optJSONObject("bands");
        JSONObject bind = bindings == null ? null : bindings.optJSONObject(name);
        if (bind != null && bands != null) {
            int band = bind.optInt("band");
            if (band >= 0 && band < bands.length) v += bands[band] * f(bind, "gain", 1);
        }
        return v;
    }

    static float[] polygon(JSONObject clip, int at) {
        JSONArray masks = clip.optJSONArray("masks");
        if (masks == null || masks.length() == 0) return null;
        JSONObject[] keys = around(masks, at);
        JSONObject l = keys[0] == null ? keys[1] : keys[0], r = keys[1] == null ? l : keys[1];
        if (l == null) return null;
        JSONArray a = l.optJSONArray("points"), b = r.optJSONArray("points");
        if (a == null || a.length() < 6 || a.length() % 2 != 0) return null;
        float t =
                clamp(
                        (at - l.optInt("frame"))
                                / (float) Math.max(1, r.optInt("frame") - l.optInt("frame")));
        float[] xy = new float[a.length()];
        for (int i = 0; i < xy.length; i++) {
            double x = a.optDouble(i, 0);
            xy[i] =
                    (float)
                            (x
                                    + t
                                            * ((b == null || b.length() != a.length()
                                                            ? x
                                                            : b.optDouble(i, x))
                                                    - x));
        }
        return xy;
    }
}
