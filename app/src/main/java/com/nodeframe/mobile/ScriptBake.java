package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import android.content.Context;
import java.io.IOException;
import java.util.*;
import org.json.*;

/** Sample numeric dependencies only. Video decode and pixel effects stay out of the bake pass. */
final class ScriptBake {
    interface Progress { void step(String name, int done, int total); }
    record Clock(int first,int length,int projectStart,boolean transition) {}
    private final Context app;
    private final ProjectSettings settings;
    final Python.Task task;
    private final Progress progress;

    ScriptBake(Context app,ProjectSettings settings,Python.Task task,Progress progress) {
        this.app=app;
        this.settings=settings;
        this.task=task;
        this.progress=progress;
    }

    private static void walk(TopProgram.Operation op,Set<TopProgram.Operation> seen,Set<String> ids) {
        if(op==null || !seen.add(op))return;
        for(var n:op.inputs)walk(n,seen,ids);
        for(var n:op.channels.values())walk(n,seen,ids);
        if(op.step.type==GraphDocument.Type.MATH_PYTHON && op.take==null && op.common[0]<.5f)ids.add(op.id);
    }
    static Set<String> activeNodes(TopProgram graph) {
        Set<String> ids=new LinkedHashSet<>();
        if(graph!=null){
            Set<TopProgram.Operation> seen=Collections.newSetFromMap(new IdentityHashMap<>());
            walk(graph.root,seen,ids);
            for(var n:graph.feedbackTargets.values())walk(n,seen,ids);
        }
        return ids;
    }

    static boolean relevant(JSONObject fx) {
        return fx!=null && !fx.optBoolean("off") && fx.optString("graph").contains("MATH_PYTHON");
    }
    static boolean hasScripts(Timeline t) {
        if(t==null)return false;
        for(int i=0;i<t.clips.length();i++) {
            JSONObject c=t.clips.optJSONObject(i);
            if(relevant(c.optJSONObject("nodes"))||relevant(c.optJSONObject("transition")))return true;
            JSONArray list=c.optJSONArray("fx");
            for(int j=0;list!=null&&j<list.length();j++)if(relevant(list.optJSONObject(j)))return true;
        }
        return false;
    }

    static Clock clock(Timeline t,JSONObject c,boolean transition,JSONObject fx) {
        if(!transition)return new Clock(c.optInt("timeOffset"),len(c),start(c),false);
        JSONObject prev=CutOps.under(t,track(c),start(c)-1);
        int duration=Math.max(2,fx.optInt("frames",12));
        if(prev!=null)duration=Math.min(duration,Math.min(len(c),len(prev)));
        return new Clock(0,duration,start(c)-duration/2,true);
    }

    void graph(GraphDocument g,String output) throws Exception {
        TopProgram route=TopProgram.compile(g,output);
        Clock time=new Clock(0,(int)settings.durationFrames(),0,false);
        for(String id:activeNodes(route)) single(g,g.find(id),time,null,null,null,false);
    }

    void timeline(Timeline t) throws Exception {
        TimelineAudio audio=new TimelineAudio(app);
        for(JSONObject c:t.ordered())if(track(c)<0 && !c.optString("uri").isEmpty()
                && t.enabled(track(c))) audio.load(c,()->task.cancelled);
        for(JSONObject c:t.ordered()){
            task.check();
            if(track(c)<0 || !t.enabled(track(c)))continue;
            effect(t,c,c.optJSONObject("nodes"),false,audio);
            effect(t,c,c.optJSONObject("transition"),true,audio);
            JSONArray fx=c.optJSONArray("fx");
            for(int j=0;fx!=null&&j<fx.length();j++)effect(t,c,fx.optJSONObject(j),false,audio);
        }
    }

    private void effect(Timeline t,JSONObject c,JSONObject fx,boolean transition,TimelineAudio audio) throws Exception {
        if(!relevant(fx))return;
        Clock range=clock(t,c,transition,fx);
        GraphDocument g=GraphDocument.fromJson(fx.optString("graph"));
        for(String id:activeNodes(TopProgram.compile(g,g.outputId()))) {
            try(TimelineGraph graph=new TimelineGraph(app,fx)){
                single(g,g.find(id),range,graph,t,audio,false);
            }
            put(fx,"graph",parse(g.toJson()));
        }
    }

    void single(GraphDocument g,GraphDocument.Node n,Clock clock, TimelineGraph effect,
                Timeline timeline, TimelineAudio mix,boolean capture) throws Exception {
        task.check();
        if(!Python.allowed(n.text))throw new IllegalStateException(n.name()+" · "+
                tr("Open the script and allow Live first","Открой скрипт и разреши Live"));
        long total=clock.length();
        for(var other:g.nodes())if(other!=n && other.take!=null)total+=other.take.frames;
        if(total>PythonTake.MAX)throw new IllegalArgumentException("Python · 600000 frames");
        n.take=null;
        TopProgram program=TopProgram.compile(g,n.id);
        if(program.liveInput && !capture)throw new IllegalArgumentException(
                tr("Record this live signal first","Сначала запиши живой сигнал"));
        int fps=settings.frameRate;
        PythonTake result=new PythonTake(clock.first,clock.length);
        Python.executing.set(task);
        try(TopProgram.Session worker=new TopProgram.Session(app)){
            long start=System.nanoTime(),last=0;
            for(int f=0;f<clock.length;f++){
                task.check();
                if(program.liveInput){
                    long delay=start+f*1000000000L/fps-System.nanoTime();
                    if(delay>=1000000)Thread.sleep(delay/1000000);
                }
                int at=clock.first+f;
                float[] levels=mix==null?null:mix.bands(timeline,Math.max(0,clock.projectStart+f));
                if(effect!=null)effect.updateValues(f/(float)Math.max(1,clock.length-1),at,levels);
                result.set(at,worker.sampleSignal(program,at,fps,settings.width,settings.height,
                        effect==null?null:effect.values,levels));
                long now=System.nanoTime();
                if(now-last>120000000L||f+1==clock.length){
                    progress.step(n.name(),f+1,clock.length);
                    last=now;
                }
            }
            task.check();
            n.take=result;
        }finally{Python.executing.remove();}
    }
}
