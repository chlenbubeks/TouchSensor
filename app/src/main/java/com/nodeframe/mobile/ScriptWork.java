package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.GraphDocument.Type.MATH_PYTHON;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.*;
import org.json.*;

/** An immutable editor snapshot and a single, UI-thread commit callback. */
final class ScriptWork {
    interface Apply {void apply(GraphDocument graph,Timeline timeline,String selected);}
    enum Mode { TEST, APPLY, BAKE, ATTACH }
    record Result(GraphDocument graph,Timeline timeline,String selected,String text,Bitmap preview) {}
    final Context app;
    final String graph,cut,clipId,nodeId,selected;
    final ProjectSettings settings;
    final int frame;
    final String draft;
    final boolean transition;
    final Apply commit;
    final Bitmap preview;
    final float x,y;

    ScriptWork(Context app,GraphDocument g,Timeline t,ProjectSettings settings,int frame,
            String selected,String nodeId,String clipId,JSONObject draft,boolean transition,
            float x,float y,Bitmap preview,Apply commit) {
        this.app=app;
        this.settings=settings;
        this.frame=frame;
        this.selected=selected;
        this.nodeId=nodeId;
        this.clipId=clipId;
        this.draft=draft==null?null:draft.toString();
        this.transition=transition;
        this.preview=preview;
        this.commit=commit;
        this.x=x;this.y=y;
        graph=g==null?null:g.toJson();
        cut=t==null?null:t.data.toString();
    }

    static boolean signal(String code){
        return java.util.regex.Pattern.compile("(?m)^def\\s+process\\s*\\(").matcher(code).find();
    }
    JSONArray attached() {
        JSONObject project=parse(draft!=null||graph==null?cut:graph);
        JSONArray list=project.optJSONArray("scripts");
        return list==null?new JSONArray():list;
    }

    Result run(String name,String code,float[] parameters,Mode mode,Python.Task task,ScriptBake.Progress progress)
            throws Exception {
        task.check();
        GraphDocument g=graph==null?null:GraphDocument.fromJson(graph);
        Timeline t=cut==null?null:new Timeline(cut);
        if(mode==Mode.ATTACH) {
            if(draft!=null)throw invalid();
            JSONArray files=attached();
            int k=0;
            while(k<files.length()){
                JSONObject item=files.optJSONObject(k);
                if(item!=null&&item.optString("name").equals(name))break;
                k++;
            }
            if(k>=32)throw new IllegalArgumentException("32 scripts");
            files.put(k,obj("name",name,"code",code));
            if(g!=null)g.scripts=files;else put(t.data,"scripts",files);
            return new Result(g,t,selected,name,null);
        }
        if(g!=null && (nodeId!=null || signal(code))) {
            GraphDocument.Node n=nodeId==null?g.add(MATH_PYTHON,x,y):g.find(nodeId);
            if(n==null || n.type!=MATH_PYTHON)throw invalid();
            if(nodeId==null && g.find(selected)!=null && g.find(selected).type.category().isNumeric())
                g.connect(selected,n.id,0);
            n.text=code;
            n.take=null;
            for(int i=0;i<6;i++)n.setValue(i,parameters[i]);
            JSONObject fx=draft==null?null:put(parse(draft),"graph",parse(g.toJson()));
            if(fx!=null)for(int i=0;i<6;i++)
                if(fx.has(n.id+"."+i))put(fx,n.id+"."+i,n.value(i));
            ScriptBake.Clock range=fx==null?new ScriptBake.Clock(0,(int)settings.durationFrames(),0,false):
                    ScriptBake.clock(t,t.byId(clipId),transition,fx);
            try(TimelineGraph effect=fx==null?null:new TimelineGraph(app,fx)){
                TimelineAudio audio=null;
                if(t!=null) {
                    audio=new TimelineAudio(app);
                    for(JSONObject c:t.ordered())if(track(c)<0 && t.enabled(track(c)) && !c.optString("uri").isEmpty())
                        audio.load(c,()->task.cancelled);
                }
                if(mode==Mode.BAKE){
                    new ScriptBake(app,settings,task,progress).single(g,n,range,effect,t,audio,true);
                    if(g.toJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>7*1024*1024)
                        throw new IllegalArgumentException(tr("Bake too large to save. Shorten the range.","Слишком много данных. Сократи диапазон."));
                    return new Result(g,t,n.id,tr("Baked ","Запечено ")+range.length(),null);
                }
                int delta=Math.min(range.length()-1,Math.max(0,frame-range.projectStart()));
                int at=range.first()+delta;
                float[] bands=audio==null?null:audio.bands(t,Math.max(0,range.projectStart()+delta));
                if(effect!=null)effect.updateValues(delta/(float)Math.max(1,range.length()-1),at,bands);
                float[] out;
                try(TopProgram.Session player=new TopProgram.Session(app)) {
                    out=player.sampleSignal(TopProgram.compile(g,n.id),at,settings.frameRate,settings.width,settings.height,
                            effect==null?null:effect.values,bands);
                }
                Python.Trace trace=Python.trace(n.id);
                String summary;
                synchronized(trace){
                    summary=String.format(Locale.ROOT,"%d  ·  %.2f ms\n",at,trace.ms)+Arrays.toString(out)+"\n"+trace.message;
                }
                return new Result(g,t,n.id,summary,ScriptScope.draw(n.id,out,480,270,false));
            }
        }
        if(signal(code)) throw new IllegalArgumentException(tr("Open a Python node in the clip graph","Открой ноду Python в графе клипа"));
        JSONObject packet=ScriptActions.packet(settings,frame,selected,code,parameters);
        if(g!=null){
            ScriptActions.describe(g,packet);
            if(code.contains("op(")){
                JSONObject data=new JSONObject();
                try(TopProgram.Session worker=new TopProgram.Session(app)){
                    for(var n:g.nodes()){
                        if (!n.type.category().isNumeric() || (!code.contains("'"+n.name()+"'")&&!code.contains("\""+n.name()+"\""))) continue;
                        TopProgram source=TopProgram.compile(g,n.id);
                        if(source!=null)put(data,n.name(),Python.input(worker.sampleSignal(source,frame,
                                settings.frameRate,settings.width,settings.height,null,null)));
                    }
                }
                put(packet,"signals",data);
            }
        }else ScriptActions.describe(t,packet);
        Python.Reply reply=Python.run(code,packet,false);
        JSONArray edits=ScriptActions.commands(reply);
        if(g!=null)g=ScriptActions.graph(graph,edits);
        else t=ScriptActions.timeline(cut,selected,edits);
        task.check();
        Bitmap sample=null;
        if(mode==Mode.TEST && edits.length()>0){
            int[] size=settings.previewSize(480);
            try {
                if(g!=null) {
                    TopProgram top=TopProgram.compile(g,g.previewId());
                    if(top!=null && !top.liveInput)try(TopProgram.Session worker=new TopProgram.Session(app)){
                        worker.scriptCanvas(settings.width,settings.height);
                        sample=worker.render(top,size[0],size[1],frame*1000L/settings.frameRate,frame,settings.frameRate);
                    }
                }else {
                    TimelineAudio audio=new TimelineAudio(app);
                    try(TimelineRenderer renderer=new TimelineRenderer(app,audio,false,()->task.cancelled)){
                        sample=renderer.preview(t,frame,size[0],size[1],null);
                    }
                }
            }catch(Exception ignored){ /* The source can be offline. The edits are still inspectable. */ }
        }
        String summary=String.format(Locale.ROOT,"%d ×  ·  %.2f ms\n",edits.length(),reply.millis())+reply.log();
        for(int i=0;i<Math.min(edits.length(),6);i++)summary+=edits.opt(i)+"\n";
        return new Result(g,t,selected,summary,sample);
    }
}
