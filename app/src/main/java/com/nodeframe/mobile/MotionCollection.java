package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/** User scenes contain portable artwork and transforms only. No project, URI or graph links. */
final class MotionCollection {
    private MotionCollection() {}

    static boolean eligible(JSONObject c) {
        return c != null && (MotionClip.graphic(c) || c.optString("kind").equals("solid"));
    }

    static void detach(JSONObject c) {
        c.remove("sceneId");
        c.remove("sceneName");
        c.remove("primaryTitle");
    }

    static List<JSONObject> members(Timeline src, JSONObject lead) {
        String id = lead.optString("sceneId");
        List<JSONObject> result = new ArrayList<>();
        if (!id.isEmpty())
            for (JSONObject c : src.ordered())
                if (eligible(c) && id.equals(c.optString("sceneId"))) result.add(c);
        return result;
    }

    /** Move only if the whole group fits its current lanes. Do not shift another edit. */
    static boolean move(Timeline project, JSONObject lead, int at) {
        List<JSONObject> members = members(project, lead);
        if (members.isEmpty() || at < 0) return false;
        int first = MAX;
        for (JSONObject c : members) first = Math.min(first, start(c));
        final int shift = at - first;
        Set<JSONObject> group = new HashSet<>(members);
        for (JSONObject c : members) {
            if (shift > MAX - end(c)) return false;
            for (int i = 0; i < project.clips.length(); i++) {
                JSONObject other = project.clips.optJSONObject(i);
                if (track(other) == track(c)
                        && !group.contains(other)
                        && start(c) + shift < end(other)
                        && end(c) + shift > start(other)) return false;
            }
        }
        for (JSONObject c : members) put(c, "start", start(c) + shift);
        return true;
    }

    static Timeline capture(Timeline src, Set<String> selected, String name) {
        if (name.trim().isEmpty()) throw invalid();
        Timeline scene =
                new Timeline(name, src.data.optInt("width"), src.data.optInt("height"), src.fps);
        Map<Integer, Integer> lanes = new HashMap<>();
        Set<Integer> graphicTracks = new HashSet<>();
        List<JSONObject> clips = new ArrayList<>();
        int first = MAX;
        for (JSONObject c : src.ordered()) {
            if (!selected.contains(c.optString("id")) || !eligible(c)) continue;
            first = Math.min(first, start(c));
            if (!lanes.containsKey(track(c))) lanes.put(track(c), lanes.size());
            if (MotionClip.graphic(c)) graphicTracks.add(track(c));
            clips.add(c);
        }
        if (graphicTracks.isEmpty()) throw invalid();
        put(scene.data, "videoTracks", Math.max(1, lanes.size()));
        JSONObject fallback = null;
        boolean primary = false;
        for (JSONObject source : clips) {
            JSONObject c =
                    scene.add(
                            source.optString("kind"),
                            source.optString("name"),
                            "",
                            lanes.get(track(source)),
                            start(source) - first,
                            len(source));
            MotionTransfer.copy(c, source);
            for (String key :
                    new String[] {
                        "in",
                        "timeOffset",
                        "sourceFrames",
                        "reverse",
                        "freeze",
                        "blend",
                        "color",
                        "art",
                        "primaryTitle"
                    }) {
                if (source.has(key)) put(c, key, source.opt(key));
            }
            if (MotionClip.graphic(c)) {
                fallback = c;
                primary |= source.optBoolean("primaryTitle");
            }
            int target = MotionLayers.trackOfMask(source);
            if (graphicTracks.contains(target)) {
                put(c, "matteTrack", lanes.get(target));
                put(c, "matteMode", source.optString("matteMode", "Alpha"));
            }
        }
        if (!primary) put(fallback, "primaryTitle", true);
        return new Timeline(scene.data.toString());
    }

    private static int scale(int frame, double ratio) {
        long result = Math.round(frame * ratio);
        if (Math.abs(result) > MAX) throw invalid();
        return (int) result;
    }

    private static void timing(JSONObject part, double ratio, String... fields) {
        if (part == null) return;
        for (String key : fields) if (part.has(key)) put(part, key, scale(part.optInt(key), ratio));
        MotionTransfer.keys(part, ratio, 0, 0);
    }

    // Single-graphic presets saved before 1.41 did not record their authoring FPS.
    static JSONObject graphicForProject(JSONObject source, int fps) {
        JSONObject c = parse(source.toString());
        int original = c.optInt("templateFps", fps);
        c.remove("templateFps");
        if (original < 1 || original > 240 || len(source) < 1) throw invalid();
        if (original != fps) {
            double ratio = fps / (double) original;
            retime(c, ratio, 0, Math.max(1, scale(len(source), ratio)));
        }
        return c;
    }

    private static void retime(JSONObject c, double ratio, int first, int last) {
        int sourceFrames = c.optInt("sourceFrames", len(c));
        put(c, "start", first);
        put(c, "frames", last - first);
        timing(c, ratio, "timeOffset", "in", "trailLag");
        if (c.optInt("freeze", -1) >= 0) put(c, "freeze", scale(c.optInt("freeze"), ratio));
        put(c, "sourceFrames", Math.max(len(c) + c.optInt("in"), scale(sourceFrames, ratio)));
        timing(c.optJSONObject("loop"), ratio, "origin");
        timing(c.optJSONObject("path"), ratio, "start", "frames");
        if (c.has("path") && c.optJSONObject("path").optInt("frames") < 1)
            put(c.optJSONObject("path"), "frames", 1);
        for (String side : new String[] {"enter", "exit"}) {
            JSONObject e = c.optJSONObject(side);
            if (e != null) {
                put(e, "frames", Math.max(1, scale(e.optInt("frames", 12), ratio)));
                timing(e, ratio, "splitOffset");
            }
        }
        JSONObject art = c.optJSONObject("art");
        if (art != null) {
            timing(art, ratio, "delay", "intro");
            timing(art.optJSONObject("repeater"), ratio, "lag");
        }
        timing(c.optJSONObject("nodes"), ratio);
        JSONArray effects = c.optJSONArray("fx");
        for (int i = 0; effects != null && i < effects.length(); i++)
            timing(effects.optJSONObject(i), ratio);
        JSONArray masks = c.optJSONArray("masks");
        if (masks != null) {
            // When reducing FPS multiple mask keys may land on the same frame. Keep the last.
            TreeMap<Integer, JSONObject> retimed = new TreeMap<>();
            for (int i = 0; i < masks.length(); i++) {
                JSONObject key = masks.optJSONObject(i);
                int frame = scale(key.optInt("frame"), ratio);
                retimed.put(frame, put(key, "frame", frame));
            }
            JSONArray values = new JSONArray();
            for (JSONObject key : retimed.values()) values.put(key);
            put(c, "masks", values);
        }
    }

    /** Keep durations in seconds. Mark both ends on the same clock to avoid seams at edits. */
    static Timeline adapt(Timeline stored, Timeline destination) {
        JSONObject data = parse(stored.data.toString());
        put(data, "width", destination.data.optInt("width"));
        put(data, "height", destination.data.optInt("height"));
        put(data, "fps", destination.fps);
        double ratio = destination.fps / (double) stored.fps;
        Map<Integer, Integer> tails = new HashMap<>();
        for (JSONObject c : new Timeline(data).ordered()) {
            if (!eligible(c)) throw invalid();
            if (stored.fps == destination.fps) continue;
            int first = Math.max(tails.getOrDefault(track(c), 0), scale(start(c), ratio));
            int last = Math.max(first + 1, scale(end(c), ratio));
            tails.put(track(c), last);
            retime(c, ratio, first, last);
        }
        return new Timeline(data);
    }
}
