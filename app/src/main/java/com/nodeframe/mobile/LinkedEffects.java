package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import org.json.*;

import java.util.*;

/**
 * Each clip carries a self-contained graph. Sync structure and static defaults only. Strength,
 * curves, bypass and audio stay on individual copies. No global preset is modified.
 */
final class LinkedEffects {
    static JSONObject find(JSONObject clip, String id) {
        if (id.isEmpty()) return null;
        JSONArray fx = clip.optJSONArray("fx");
        for (int i = 0; fx != null && i < fx.length(); i++) {
            JSONObject item = fx.optJSONObject(i);
            if (id.equals(item.optString("linkId"))) return item;
        }
        return null;
    }

    static int count(Timeline project, JSONObject item) {
        int n = 0;
        String id = item.optString("linkId");
        if (!id.isEmpty())
            for (int i = 0; i < project.clips.length(); i++)
                if (find(project.clips.optJSONObject(i), id) != null) n++;
        return n;
    }

    static JSONObject attach(JSONObject src, JSONObject effect, JSONObject dest) {
        if (src == dest || track(dest) < 0) throw invalid();
        if (effect.optString("linkId").isEmpty())
            put(effect, "linkId", UUID.randomUUID().toString());
        String id = effect.optString("linkId");
        JSONObject existing = find(dest, id);
        if (existing != null) return existing;
        JSONObject clone =
                TimelineLooks.paste(
                        TimelineLooks.capture(effect, src), dest.optInt("timeOffset"), len(dest));
        put(clone, "linkId", id);
        list(dest, "fx").put(clone);
        return clone;
    }

    private static boolean shared(String key) {
        return key.equals("graph")
                || key.equals("name")
                || key.equals("look")
                || key.equals("fitMedia")
                || key.contains(".");
    }

    static void sync(Timeline t, JSONObject src, JSONObject master) {
        if (master == null || src == null || !master.has("linkId")) return;
        String id = master.optString("linkId");
        if (find(src, id) != master) return;
        for (int i = 0; i < t.clips.length(); i++) {
            JSONObject c = t.clips.optJSONObject(i);
            JSONObject fx = find(c, id);
            if (fx == null || fx == master) continue;
            ArrayList<String> gone = new ArrayList<>();
            for (Iterator<String> it = fx.keys(); it.hasNext(); ) {
                String k = it.next();
                if (shared(k) && !master.has(k)) gone.add(k);
            }
            for (String k : gone) fx.remove(k);
            for (Iterator<String> it = master.keys(); it.hasNext(); ) {
                String k = it.next();
                if (shared(k)) put(fx, k, master.opt(k));
            }
        }
    }

    static void unlink(JSONObject fx) {
        fx.remove("linkId");
        if (fx.has("graph")) put(fx, "graph", parse(fx.optString("graph")));
    }
}
