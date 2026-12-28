package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;

import org.json.*;

import java.io.File;
import java.nio.file.Files;
import java.util.*;

/** Regression cases for saved graphics, playhead-relative edits and source-frame timing. */
public final class EditTimingCheck {
    static void cuts() throws Exception {
        for (String style : MotionRig.SIDES) {
            for (int span : new int[] {1, 7, 22, 120}) {
                Timeline t = new Timeline("Animation", 320, 180, 30);
                JSONObject clip = t.add("solid", style, "", 0, 0, 30);
                put(clip, "enter", obj("frames", span, "style", style, "ease", "Smooth"));
                put(clip, "exit", obj("frames", span, "style", style, "ease", "Out"));
                put(clip, "trail", 3);
                put(clip, "trailLag", 2);
                Timeline original = new Timeline(t.data.toString());
                for (int i : new int[] {1, 5, 14, 26, 29}) clip = t.split(clip, i);
                Timeline saved = new Timeline(t.data.toString());
                JSONObject full = original.clips.optJSONObject(0);
                for (JSONObject c : saved.ordered()) {
                    for (int f = Math.max(0, start(c) - 6); f < end(c); f++) {
                        MotionRig.Pose before = MotionRig.at(full, f, 30, 160, 90, null);
                        MotionRig.Pose after = MotionRig.at(c, f - start(c), 30, 160, 90, null);
                        ok(
                                before.x == after.x
                                        && before.y == after.y
                                        && before.angle == after.angle
                                        && before.sx == after.sx
                                        && before.sy == after.sy
                                        && before.opacity == after.opacity,
                                "cut " + style + " span " + span + " frame " + f + " part "
                                        + start(c));
                    }
                }
            }
        }
        System.out.println(
                "PASS Repeated cuts, one-frame pieces, overlapping in/out motion and trails");
    }

    static void reverse() {
        for (String kind : new String[] {"audio", "video"}) {
            Timeline t = new Timeline("Reverse", 320, 180, 30);
            JSONObject c =
                    t.add(kind, "Clip", "content://test", kind.equals("audio") ? -1 : 0, 5, 60);
            put(c, "reverse", true);
            t.resizeRight(c, 25);
            ok(c.optInt("in") == 35 && source(c, 5) == 59, "reversed trim");
            t.resizeRight(c, 60);
            ok(c.optInt("in") == 0 && source(c, 5) == 59 && source(c, 64) == 0, "reverse extend");
            t.edge(c, true, 20);
            String before = c.toString();
            try {
                t.resizeRight(c, 48);
                throw new AssertionError("allowed invalid reversed extension");
            } catch (IllegalArgumentException expected) {
                ok(before.equals(c.toString()), "reject without mutation");
            }
        }
        System.out.println("PASS Numeric trim and extension of reversed audio and video");
    }

    static void templates() throws Exception {
        Timeline src = new Timeline("Template", 320, 180, 30);
        JSONObject c = MotionClip.add(src, MotionClip.LIBRARY[MotionClip.index("wave")], 0, 60);
        put(c, "templateFps", 30);
        put(c, "enter", obj("frames", 6, "style", "Fade"));
        JSONObject art = c.optJSONObject("art");
        put(art, "intro", 12);
        put(art, "delay", 4);
        writeValue(art, "size", 10, .1f, true);
        writeValue(art, "size", 25, .35f, true);
        key(list(c, "masks"), obj("frame", 15, "points", new JSONArray("[0,0,1,0,0,1]")));
        JSONObject fx = obj("graph", obj("nodes", new JSONArray()));
        writeValue(fx, "mix", 9, .5f, true);
        c.optJSONArray("fx").put(fx);
        String prior = c.toString();
        Timeline dst = new Timeline("60", 320, 180, 60);
        JSONObject copy = MotionClip.insert(dst, c, 10);
        ok(start(copy) == 10 && len(copy) == 120 && !copy.has("templateFps"), "template clock");
        ok(copy.optJSONObject("enter").optInt("frames") == 12, "scaled fade");
        ok(
                copy.optJSONObject("art").optInt("intro") == 24
                        && copy.optJSONObject("art").optInt("delay") == 8,
                "intro and delay");
        ok(value(copy.optJSONObject("art"), "size", 0, 20, null) == .1f, "retimed art keys");
        ok(copy.optJSONArray("masks").optJSONObject(0).optInt("frame") == 30, "mask time");
        ok(
                copy.optJSONArray("fx")
                                .optJSONObject(0)
                                .optJSONObject("curves")
                                .optJSONArray("mix")
                                .optJSONObject(0)
                                .optInt("frame")
                        == 18,
                "stack time");
        ok(prior.equals(c.toString()), "immutable template");
        c.remove("templateFps");
        ok(len(MotionClip.insert(dst, c, 130)) == 60, "legacy template");
        new Timeline(dst.data.toString());
        Timeline unordered = new Timeline("Reverse order", 320, 180, 30);
        unordered.add("solid", "second", "", 0, 60, 30);
        unordered.add("solid", "first", "", 0, 0, 60);
        Timeline adapted = MotionCollection.adapt(unordered, dst);
        ok(
                adapted.duration() == 180 && start(adapted.ordered().get(0)) == 0,
                "nonchronological JSON");

        JSONArray line =
                new JSONArray()
                        .put(obj("frame", 0, "value", 0, "shape", "Linear"))
                        .put(obj("frame", 100, "value", 1));
        JSONArray fit = TimelineLooks.fitKeys(line, 25, 51, 8, 21);
        ok(
                fit.length() == 2 && curve(fit, 8, 0) == .25f && curve(fit, 28, 0) == .75f,
                "visible values of trimmed curve");
        ok(TimelineLooks.fitKeys(line, 25, 51, 8, 1).length() == 1, "one-frame target");
        ok(line.optJSONObject(1).optInt("frame") == 100, "no change to copied keys");
        System.out.println(
                "PASS Graphic timing, masks, effect curves, legacy presets, unordered scenes and"
                    + " trimmed keys");
    }

    static void audio() throws Exception {
        Context ctx = new Context();
        String src = "content://test/" + UUID.randomUUID();
        TimelineAudio sound = new TimelineAudio(ctx);
        File file = sound.cacheFile(src);
        Timeline t = new Timeline("Hit", 320, 180, 25);
        JSONObject c = t.add("audio", "Hit", src, -1, 5, 25);
        try {
            // The spectral tracker reads real samples. Put an 8 ms pulse into
            // the last 10 ms of frame 4, then isolate that bin for the bands test.
            byte[] stereo=new byte[TimelineAudio.RATE * TimelineAudio.STRIDE];
            for(int i=0;i<352;i++){
                int p=(TimelineAudio.RATE*19/100+i)*TimelineAudio.STRIDE;
                short x=(short)(18000*Math.cos(i*2*Math.PI*72/TimelineAudio.RATE));
                stereo[p]=stereo[p+2]=(byte)x;
                stereo[p+1]=stereo[p+3]=(byte)(x>>8);
            }
            Files.write(file.toPath(),stereo);
            sound.load(c, () -> false);
            TimelineAudio.Sound s = sound.get(c);
            for(float[] levels:s.levels)java.util.Arrays.fill(levels,0);
            s.levels[1][19] = .5f;
            ok(s.beats(c, 25).equals(List.of(9)), "beat at end of source frame");
            ok(
                    sound.bands(t, 9)[0] == 1 && sound.bands(t, 10)[0] == 0,
                    "impulse visible in one frame");
            put(c, "reverse", true);
            ok(s.beats(c, 25).equals(List.of(25)), "same beat in reverse");
            ok(sound.bands(t, 25)[0] == 1 && sound.bands(t, 24)[0] == 0, "reverse band clock");
            ok(s.peak(1, 46, 240) == .5f && s.peak(1, 250, 240) == 0, "high fps and EOF");
        } finally {
            file.delete();
        }
        System.out.println(
                "PASS Audio transient, beat marker, reverse bands and high-FPS sampling");
    }

    public static void main(String[] args) throws Exception {
        cuts();
        reverse();
        templates();
        audio();
    }
}
