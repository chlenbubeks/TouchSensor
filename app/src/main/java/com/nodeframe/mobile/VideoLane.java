package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import org.json.JSONObject;

/** A decision for one specific frame. Negative answers must render the complete composition. */
record VideoLane(String uri, long timeUs, boolean fit, float cropX, float cropY) {
    static boolean plain(JSONObject c) {
        return "video".equals(c.optString("kind")) && c.optString("uri").startsWith("content://")
                && !c.has("nodes") && !c.has("colorGrade") && !c.has("masks")
                && c.optJSONArray("fx")!=null && c.optJSONArray("fx").length()==0
                && !LayerMotion.extra(c) && !MotionLayers.enabled(c);
    }

    static JSONObject alone(TimelineFrames plan,int at) {
        plan.seek(at);
        if(plan.visible.size()!=1)return null;
        JSONObject c=plan.visible.get(0);
        if(!plain(c))return null;
        int index=plan.index(c);
        if(index>0 && TimelineRenderer.join(plan.ordered.get(index-1),c,at))return null;
        if(index+1<plan.ordered.size() && TimelineRenderer.join(c,plan.ordered.get(index+1),at))return null;
        return c;
    }

    static VideoLane frame(JSONObject c,int at,int w,int h,int fps,float[] bands) {
        if(c==null || c.optBoolean("reverse") ||
                !TimelineRenderer.directLayer(c,at,w,h,fps,bands))return null;
        int clock=local(c,at)+c.optInt("timeOffset");
        boolean fit=c.optBoolean("fit");
        // Preserve the existing indexed renderer's millisecond seek grid.
        long time=source(c,at)*1000L/fps*1000L;
        if(time<0)return null;
        return new VideoLane(c.optString("uri"),time,fit,
                fit?.5f:value(c,"cropX",.5f,clock,bands),fit?.5f:value(c,"cropY",.5f,clock,bands));
    }

    static boolean plainGraph(GraphDocument.RenderPlan p) {
        if(p==null || p.program!=null || p.uri==null || !p.uri.startsWith("content://")
                || p.sourceType!=GraphDocument.Type.VIDEO)return false;
        for(GraphDocument.Step s:p.steps()){
            if(s.type!=GraphDocument.Type.TRANSFORM)return false;
            if(s.value(0)!=1 || s.value(1)!=0 || s.value(2)!=0 || s.value(3)!=0 ||
                    s.value(4)!=1 || s.value(5)!=1 || s.value(12)!=0 || s.value(17)!=0)return false;
        }
        return true;
    }

    static boolean needsAnalysis(Timeline t) {
        if(f(t.data.optJSONObject("mixer"),"duck",0)>0)return true;
        for(int i=0;i<t.clips.length();i++){
            JSONObject c=t.clips.optJSONObject(i);
            if(track(c)<0||!t.enabled(track(c)))continue;
            if(!plain(c)||c.has("bands")||c.has("xyPad")||c.has("xyRoutes")||c.has("loop")
                    ||c.has("enter")||c.has("exit")||c.has("path")||c.has("transition"))return true;
        }
        return false;
    }

    static String original(Timeline t) {
        // Only a single contiguous, unretimed track with no visible change can be copied.
        JSONObject c=null;
        for(JSONObject n:t.ordered()){
            if(track(n)<0||!t.enabled(track(n)))continue;
            if(c!=null)return null;
            c=n;
        }
        if(c==null||!plain(c)||start(c)!=0||len(c)!=t.duration()||c.optInt("in")!=0
                ||c.has("transition")||c.has(Retime.FIELD)||c.optInt("freeze",-1)>=0
                ||c.optBoolean("reverse")||c.has("curves")||c.has("bands")||c.has("xyRoutes")||c.has("xyPad")
                ||c.has("enter")||c.has("exit")||c.has("loop")||c.has("path"))return null;
        return TimelineRenderer.directLayer(c,0,t.data.optInt("width"),t.data.optInt("height"),t.fps,null)
                ?c.optString("uri"):null;
    }
}
