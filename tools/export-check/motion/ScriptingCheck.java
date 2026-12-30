package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;
import static com.nodeframe.mobile.GraphDocument.Type.*;

import android.content.Context;
import java.nio.file.*;
import java.util.*;
import org.json.*;

public final class ScriptingCheck {
    static Path scripts=Path.of("../../app/src/main/assets/python");
    static Context context=new Context();
    static int runs;
    static String script(String name)throws Exception {
        return Files.readString(scripts.resolve("templates/"+name+".py"));
    }
    static JSONObject packet(Timeline t,String selected,String source){
        return ScriptActions.packet(t.settings(),0,selected,source,Python.defaults(source));
    }
    static JSONArray commands(JSONObject data,String source) {
        Python.trust(source);
        return ScriptActions.commands(Python.run(source,data,false));
    }
    static void refused(Runnable r,String text) {
        try {r.run();throw new AssertionError("Not rejected "+text);}
        catch(RuntimeException ex) {
            ok(ex.getMessage().contains(text),String.valueOf(ex.getMessage()));
        }
    }
    static void isolation() {
        String test="print('Привет!')";
        refused(()->Python.run(test,obj(),false),"Python");
        Python.trust(test);
        ok(Python.run(test,obj(),false).log().contains("Привет!"),"UTF-8");
        for(String line:new String[]{"import os","import sys","import socket","import machine",
                "import java","open('forbidden')","import micropython","eval('42')","unknown_name",
                "while True: pass","a = 1 / 0","a = [0] * 8000000"}) {
            Python.trust(line);
            refused(()->Python.run(line,obj(),true), "script.py");
            ok(Python.run(test,obj(),false).log().contains("Привет!"),"recovery");
        }
        System.out.println("PASS MicroPython · explicit allow, UTF-8, 12 denied calls or failures, VM recovers after each");
    }
    static Timeline movie() {
        Timeline t=new Timeline("Scripts",1920,1080,30);
        t.add("solid","A","",0,0,30);
        t.add("solid","B","",0,30,90);
        for(int f:new int[]{32,42,52,62,72,82,92,102})t.markers.put(obj("at",f,"name","Test","beat",true));
        return t;
    }
    static void actions()throws Exception {
        Timeline t=movie();
        String id=t.clips.optJSONObject(1).optString("id");
        String original=t.data.toString();
        for(String name:List.of("auto_beat_cut","beat_shake","flash_on_beat","auto_zoom","motion_keyframes","transition_builder")){
            String source=script(name);
            JSONObject data=packet(t,id,source);
            ScriptActions.describe(t,data);
            Timeline result=ScriptActions.timeline(original,id,commands(data,source));
            JSONObject c=result.byId(id);
            boolean applied=switch(name) {
                case "auto_beat_cut"->result.clips.length()==6;
                case "auto_zoom"->c.getJSONObject("curves").getJSONArray("zoom").length()>1;
                case "motion_keyframes"->c.getJSONObject("curves").getJSONArray("x").length()==7;
                case "transition_builder"->c.getJSONObject("transition").getInt("frames")==10;
                default->c.getJSONArray("fx").length()==1;
            };
            ok(applied && original.equals(t.data.toString()),name);
        }
        String combined="for beat in timeline.beats:\n    timeline.split(beat)\n    timeline.add_effect('Shake', beat)\n    timeline.add_effect('Flash', beat)";
        JSONObject data=packet(t,id,combined);
        ScriptActions.describe(t,data);
        JSONArray cmds=commands(data,combined);
        Timeline result=ScriptActions.timeline(original,id,cmds);
        ok(result.clips.length()==10,"multi edit");
        for(int i=2;i<10;i++)ok(result.clips.optJSONObject(i).getJSONArray("fx").length()==2,"impact");
        cmds.put(new JSONArray().put("bad"));
        refused(()->ScriptActions.timeline(original,id,cmds),"");
        ok(original.equals(t.data.toString()),"rollback");
        for(String name:List.of("geo_array","parameter_linker","procedural_graph")){
            GraphDocument g=new GraphDocument();
            String code=script(name);
            JSONObject packet=packet(t,"",code);
            ScriptActions.describe(g,packet);
            GraphDocument edited=ScriptActions.graph(g.toJson(),commands(packet,code));
            ok(g.nodes().isEmpty() && edited.nodes().size()>=3 && TopProgram.compile(edited,edited.outputId())!=null,name);
        }
        System.out.println("PASS Scripts · 9 actions, cuts plus two effects per beat, valid graphs, atomic rollback");
    }
    static void signals()throws Exception {
        Timeline t=movie();
        for(String name:List.of("wave_generator","random_animation","audio_reactive")) {
            GraphDocument g=new GraphDocument();
            var n=g.add(MATH_PYTHON,0,0);
            var input=g.add(MATH_CONSTANT,0,0);
            input.setValue(3,.5f);g.connect(input.id,n.id);
            n.text=script(name);
            Python.trust(n.text);
            float[] p=Python.defaults(n.text);
            for(int i=0;i<6;i++)n.setValue(i,p[i]);
            float[][] samples=new float[120][];
            TopProgram live=TopProgram.compile(g,n.id);
            try(var s=new TopProgram.Session(context)) {
                for(int i=0;i<120;i++)samples[i]=s.sampleSignal(live,i,30,1920,1080,null,null);
                if(name.equals("audio_reactive"))ok(Math.abs(samples[42][0]-1.225)<.0001,"bass mapping");
                else ok(samples[0][0]!=samples[18][0],"varying "+name);
            }
            var baker=new ScriptBake(context,t.settings(),new Python.Task(),(label,f,count)->{});
            baker.graph(g,n.id);
            ok(n.take!=null && n.take.frames==120,"baked");
            int before=runs;
            Python.revoke(n.text);
            var saved=GraphDocument.fromJson(g.toJson());
            try(var s=new TopProgram.Session(context)){
                TopProgram program=TopProgram.compile(saved,n.id);
                for(int i=119;i>=0;i--)ok(Arrays.equals(samples[i],s.sampleSignal(program,i,30,1920,1080,null,null)),"bake "+i);
            }
            ok(before==runs,"VM ran during baked playback");
        }
        System.out.println("PASS Python signals · 360/360 live vs baked, reverse seeks, six channels, audio mapping and zero Python calls on replay");
    }
    static void timelineBake()throws Exception{
        Timeline t=movie();
        JSONObject c=t.clips.getJSONObject(1);
        put(c,"timeOffset",12);
        JSONObject fx=TimelineGraph.make(BLUR,false);
        GraphDocument g=GraphDocument.fromJson(fx.optString("graph"));
        GraphDocument.Node py=g.add(MATH_PYTHON,0,0);
        py.text="def process(ctx): return [ctx.frame, ctx.time]";
        for(var n:g.nodes())if(n.type==BLUR)ok(g.bindParameter(n.id,0,py.id,"chan1"),"bind");
        put(fx,"graph",parse(g.toJson()));
        c.getJSONArray("fx").put(fx);
        var bake=new ScriptBake(context,t.settings(),new Python.Task(),(label,f,count)->{});
        try{bake.timeline(t);throw new AssertionError("untrusted baked");}catch(IllegalStateException expected){}
        Python.trust(py.text);
        bake.timeline(t);
        GraphDocument after=GraphDocument.fromJson(fx.optString("graph"));
        ok(after.find(py.id).take.at(46)[0]==46 && after.find(py.id).take.first==12,"local offset");
        ok(g.find(py.id).take==null,"live editor intact");
        System.out.println("PASS Timeline Python · export permission, animated FX, local frame offset, source project retained");
    }
    static void studio()throws Exception{
        Timeline t=movie();
        GraphDocument g=new GraphDocument();
        var n=g.add(MATH_PYTHON,0,0);
        ScriptWork w=new ScriptWork(context,g,null,t.settings(),17,n.id,n.id,null,null,false,
                0,0,null,(edited,cut,id)->{throw new AssertionError("Must be explicit");});
        String source="def process(ctx):\n    return [ctx.frame,ctx.width,ctx.height,ctx.fps,ctx.time,ctx.inputs[1]['chan1']]";
        Python.Task task=new Python.Task();
        ScriptBake.Progress quiet=(name,f,total)->{};
        float[] params=Python.defaults(source);
        int first=runs;
        ScriptWork.Result attached=w.run("Test",source,params,ScriptWork.Mode.ATTACH,task,quiet);
        String project=TextProject.write("demo",n.id,attached.graph(),t.settings());
        GraphDocument reloaded=TextProject.read(project).document;
        ok(reloaded.scripts.getJSONObject(0).getString("code").equals(source)
                && !Python.allowed(source) && runs==first,"no auto-execution");
        Python.trust(source);
        var check=w.run("demo",source,params,ScriptWork.Mode.TEST,task,quiet);
        ok(check.text().contains("17.0, 1920.0, 1080.0, 30.0") && check.preview()!=null,"studio card · "+check.text());
        ok(n.text.equals(Python.DEFAULT),"no mutation during test");
        var saved=w.run("demo",source,params,ScriptWork.Mode.BAKE,task,quiet);
        var restored=TextProject.read(TextProject.write("test",n.id,saved.graph(),t.settings()));
        ok(restored.document.find(n.id).take.at(17)[1]==1920 && n.take==null,"saved channels");
        Python.Task stop=new Python.Task();
        try{
            w.run("demo",source,params,ScriptWork.Mode.BAKE,stop,(name,f,total)->stop.cancel());
            throw new AssertionError("Did not stop");
        }catch(IllegalStateException expected){ok(stop.cancelled && n.take==null,"cancel");}
        String custom="# @param test 3 -3 5\ndef process(ctx): return params['test']";
        n.text=custom;n.resetParameters();
        ok(n.value(0)==3 && n.value(1)==0,"parameter reset");
        refused(()->Python.params("# @param test 4 1 0"),"test");
        refused(()->Python.params("# @param test 1 0 2\n# @param test 1 0 2"),"param");
        System.out.println("PASS Python studio · no auto-run, dry run with chart, saved scripts + samples, stop, dynamic controls");
    }
    static JSONObject animation()throws Exception{
        JSONObject fx=TimelineGraph.make(TRANSFORM,false);
        GraphDocument g=GraphDocument.fromJson(fx.getString("graph"));
        var py=g.add(MATH_PYTHON,0,176);
        py.text=script("wave_generator");
        Python.trust(py.text);
        py.resetParameters();
        py.setValue(0,.5f);
        for(var n:g.nodes())if(n.type==TRANSFORM){
            ok(g.bindParameter(n.id,1,py.id,"chan1"),"rotation");
            n.setBindingGain(1,11);
            ok(g.bindParameter(n.id,0,py.id,"chan3"),"scale");
            n.setBindingGain(0,.07f);n.setBindingOffset(0,1);
        }
        return put(fx,"graph",parse(g.toJson()));
    }
    static Timeline demoTimeline()throws Exception{
        Timeline t=new Timeline("Python · Pulse",1280,720,30);
        put(t.add("solid","Midnight","",0,0,180),"color",0xff0c1420);
        MotionClip.add(t,MotionClip.LIBRARY[17],0,180);
        var title=MotionClip.add(t,MotionClip.LIBRARY[6],0,180);
        put(title.getJSONObject("art"),"text","PULSE");
        put(title.getJSONObject("art"),"accent",0xff92ffcc);
        String id=title.optString("id");
        put(title,"nodes",animation());
        JSONArray files=new JSONArray();
        for(int f=15;f<180;f+=15)t.markers.put(obj("at",f,"name","Pulse","beat",true));
        for(String name:List.of("auto_zoom","beat_shake")){
            String code=script(name);
            files.put(obj("name",name,"code",code));
            JSONObject data=packet(t,id,code);
            ScriptActions.describe(t,data);
            t=ScriptActions.timeline(t.data.toString(),id,commands(data,code));
        }
        put(t.data,"scripts",files);
        return t;
    }
    static void demos(boolean write)throws Exception{
        Path dir=Path.of("../../examples");
        Timeline t=demoTimeline();
        var baker=new ScriptBake(context,t.settings(),new Python.Task(),(label,f,count)->{});
        Timeline frozen=new Timeline(t.data.toString());
        baker.timeline(frozen);
        String src=frozen.data.toString(2);
        frozen=new Timeline(src);
        try(var live=new TimelineRenderer(context,new TimelineAudio(context),false,()->false);
            var saved=new TimelineRenderer(context,new TimelineAudio(context),false,()->false)){
            int first=runs;
            Set<Integer> frames=new HashSet<>();
            for(int f:new int[]{0,18,43,61,102,154,179,10}){
                var a=live.render(t,f,224,126);
                int before=runs;
                var b=saved.render(frozen,f,224,126);
                ok(runs==before,"no scripting on baked timeline");
                int[] pixels=new int[224*126], other=new int[224*126];
                a.getPixels(pixels,0,224,0,0,224,126);b.getPixels(other,0,224,0,0,224,126);
                ok(Arrays.equals(pixels,other),"timeline pixels "+f);
                frames.add(Arrays.hashCode(pixels));
            }
            ok(frames.size()>=6 && runs>first,"animated samples");
        }
        GraphDocument g=new GraphDocument();
        var py=g.add(MATH_PYTHON,0,180);
        py.text=script("wave_generator");py.resetParameters();py.setValue(0,.5f);
        var boxes=g.add(GEO_BOX,0,0);
        for(int i=0;i<3;i++)boxes.setValue(i,.36f);
        var copies=g.add(GEO_COPY,238,0);
        copies.setValue(0,7);copies.setValue(1,.43f);
        g.connect(boxes.id,copies.id);
        ok(g.bindParameter(copies.id,6,py.id,"chan1"),"phase");copies.setBindingGain(6,36);
        var geo=g.add(GEO_RENDER,476,0);g.connect(copies.id,geo.id);
        var out=g.add(OUTPUT,714,0);g.connect(geo.id,out.id);
        g.setOutput(out.id);g.setPreview(out.id);
        for(String key:List.of("geo_array","procedural_graph"))g.scripts.put(obj("name",key,"code",script(key)));
        baker.graph(g,out.id);
        String graph=TextProject.write("Python · Phase",py.id,g,t.settings());
        var loaded=TextProject.read(graph);
        ok(loaded.document.find(py.id).take!=null && loaded.document.scripts.length()==2,"baked GEO project");
        if(write){
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("python-pulse.touchsensor.json"),src);
            Files.writeString(dir.resolve("python-phase.touchsensor.json"),graph);
        }else{
            for(String file:new String[]{"python-phase.touchsensor.json","python-pulse.touchsensor.json"})
                Studio16Examples.plan(Files.readString(dir.resolve(file)),file);
        }
        System.out.println("PASS Python demos · GEO and Timeline, 8/8 identical live and baked frames including reverse seek");
    }
    public static void main(String[] args)throws Exception {
        byte[] api=Files.readAllBytes(scripts.resolve("touchsensor.py")),finish=Files.readAllBytes(scripts.resolve("result.py"));
        Python.runner=(code,data,budget)->{runs++;return PyNative.execute(api,code,data,finish,budget);};
        isolation();actions();signals();timelineBake();studio();demos(Arrays.asList(args).contains("--write"));
    }
}
