package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type;
import static com.nodeframe.mobile.Timeline.*;

import java.util.*;
import org.json.*;

/** Commands are untrusted even when the user ran the script. Validate on a fresh snapshot. */
final class ScriptActions {
    private static final Set<String> KEYS = new HashSet<>(Arrays.asList(
            "opacity","angle","zoom","scaleX","scaleY","x","y","anchorX","anchorY"));
    static JSONObject packet(ProjectSettings ps, int frame, String selected, String code, float[] controls) {
        return obj("width",ps.width,"height",ps.height,"fps",ps.frameRate,"frame",frame,
                "selected",selected==null?"":selected,"params", Python.controls(code,controls));
    }

    static void describe(GraphDocument g, JSONObject packet) {
        JSONArray nodes=new JSONArray();
        for (GraphDocument.Node n:g.nodes())
            nodes.put(obj("id",n.id,"name",n.name(),"type",n.type.name(),"x",n.x,"y",n.y));
        put(packet,"nodes",nodes);
    }

    static void describe(Timeline t, JSONObject packet) {
        JSONObject c=t.byId(packet.optString("selected"));
        int start=c==null?0:start(c),end=c==null?t.duration():end(c);
        put(packet,"start",start);
        put(packet,"end",end);
        JSONArray clips=new JSONArray(),markers=new JSONArray(),beats=new JSONArray(),tracks=new JSONArray();
        TreeSet<Integer> positions=new TreeSet<>();
        for(int i=-t.audio();i<t.video();i++)tracks.put(i);
        for(int i=0;i<t.clips.length();i++) {
            JSONObject clip=t.clips.optJSONObject(i);
            clips.put(obj("id",clip.optString("id"),"track",track(clip),"kind",clip.optString("kind"),
                    "start",start(clip),"end",end(clip)));
        }
        for(int i=0;i<t.markers.length();i++) {
            JSONObject m=t.markers.optJSONObject(i);
            int at=m.optInt("at");
            if(at<start || at>=end)continue;
            if(m.optBoolean("beat"))positions.add(at);
            markers.put(obj("at",at,"name",m.optString("name"),"beat",m.optBoolean("beat")));
        }
        for(int f:positions)beats.put(f);
        put(packet,"clips",clips);put(packet,"markers",markers);put(packet,"tracks",tracks);put(packet,"beats",beats);
    }

    private static float number(JSONArray row,int i) {
        if(!(row.opt(i) instanceof Number))throw invalid();
        float value=(float)row.optDouble(i);
        if(!Float.isFinite(value)) throw invalid();
        return value;
    }
    private static int integer(JSONArray row,int i) {
        double n=row.optDouble(i);
        if(!(row.opt(i) instanceof Number) || n!=(int)n || Math.abs(n)>MAX) throw invalid();
        return (int)n;
    }
    private static String key(JSONArray row,int i) {
        if(!(row.opt(i) instanceof String) || row.optString(i).length()>256) throw invalid();
        return row.optString(i);
    }
    static JSONArray commands(Python.Reply result) {
        JSONArray edits=result.json().optJSONArray("edits");
        if(edits==null || edits.length()>2048)throw invalid();
        for(int i=0;i<edits.length();i++)if(edits.optJSONArray(i)==null)throw invalid();
        return edits;
    }
    private static GraphDocument.Node resolve(GraphDocument g,Map<String,GraphDocument.Node> refs,String label) {
        GraphDocument.Node n=refs.get(label);
        if(n==null)n=g.find(label);
        if(n==null)n=g.findByName(label);
        if(n==null)throw new IllegalArgumentException(tr("Node not found · ","Нет ноды · ")+label);
        return n;
    }

    private static int slot(GraphDocument.Node n,JSONArray row) {
        int index;
        if (row.opt(2) instanceof Number) index=integer(row,2);
        else {
            String id=key(row,2);
            if(n.type==Type.TRANSFORM)index=Arrays.asList("scale","rotation","x","y","scaleX","scaleY","pivotX","pivotY").indexOf(id);
            else if(n.type==Type.BLUR && id.equals("size"))index=0;
            else index=-1;
        }
        if(index<0 || index>=new GraphDocument.Step(n).valueCount())
            throw new IllegalArgumentException(tr("Invalid parameter · ","Нет параметра · ")+n.name()+" ["+row.opt(2)+"]");
        return index;
    }
    private static void set(GraphDocument.Node n,int i,float v) {
        if(n.type==Type.TRANSFORM){
            switch(i) {
                case 0 -> n.scale=v;
                case 1 -> n.rotation=v;
                case 2 -> n.offsetX=v;
                case 3 -> n.offsetY=v;
                case 4 -> n.scaleX=v;
                case 5 -> n.scaleY=v;
                case 6 -> n.pivotX=v;
                case 7 -> n.pivotY=v;
                default -> throw invalid();
            }
        } else {
            if(n.take!=null)throw new IllegalArgumentException("Python · Live");
            n.setValue(i,v);
        }
    }
    private static Type type(String name) {
        Type t=Type.valueOf(name.toUpperCase(Locale.ROOT));
        switch(t) {
            case PLUGIN, SCREEN_IN, SCREEN_OUT, DEVICE_IN, AUDIO_IN, TOP_SCREEN_GRAB, TOP_WEB_RENDER,
                    TOP_MOVIE_FILE_OUT, TOP_VIDEO_STREAM_IN, TOP_VIDEO_STREAM_OUT, MATH_GYRO -> throw invalid();
            default -> {return t;}
        }
    }

    static GraphDocument graph(String original,JSONArray edits) {
        GraphDocument g=GraphDocument.fromJson(original);
        Map<String,GraphDocument.Node> refs=new HashMap<>();
        int created=0;
        float origin=0;
        for(GraphDocument.Node n:g.nodes())origin=Math.max(origin,n.x+245);
        for(int i=0;i<edits.length();i++){
            JSONArray cmd=edits.optJSONArray(i);
            String action=key(cmd,0);
            if(action.equals("create")){
                if(++created>128)throw invalid();
                String id=key(cmd,1),name=key(cmd,3);
                if(!id.startsWith("$")||refs.containsKey(id))throw invalid();
                GraphDocument.Node n=g.add(type(key(cmd,2)),
                        cmd.isNull(4)?origin+((created-1)%5)*235:number(cmd,4),
                        cmd.isNull(5)?((created-1)/5)*165:number(cmd,5));
                if(!name.isEmpty() && !name.equals(n.name()) && !g.renameNode(n.id,name))throw invalid();
                refs.put(id,n);
                continue;
            }
            GraphDocument.Node n=resolve(g,refs,key(cmd,1));
            switch(action){
                case "set" -> set(n,slot(n,cmd),number(cmd,3));
                case "bind" -> {
                    int index=slot(n,cmd);
                    GraphDocument.Node source=resolve(g,refs,key(cmd,3));
                    if(!g.bindParameter(n.id,index,source.id,key(cmd,4)))throw invalid();
                    n.setBindingGain(index,number(cmd,5));
                    n.setBindingOffset(index,number(cmd,6));
                }
                case "connect" -> {
                    GraphDocument.Node dest=resolve(g,refs,key(cmd,2));
                    int port=integer(cmd,3);
                    String error=g.connectionError(n.id,dest.id,port);
                    if(error!=null)throw new IllegalArgumentException(error);
                    if(!n.id.equals(dest.input(port))&&!g.connect(n.id,dest.id,port))throw invalid();
                }
                case "output" -> {
                    if(n.type.category()!=GraphDocument.Category.TOP)throw invalid();
                    if(n.type!=Type.OUTPUT) {
                        GraphDocument.Node out=g.add(Type.OUTPUT,n.x+235,n.y);
                        if(!g.connect(n.id,out.id))throw invalid();
                        n=out;
                    }
                    if(!g.setOutput(n.id)||!g.setPreview(n.id))throw invalid();
                }
                default -> throw invalid();
            }
        }
        return GraphDocument.fromJson(g.toJson());
    }

    private static CutStyle style(String id) {
        for(CutStyle s:CutStyle.values())if(s.name().equalsIgnoreCase(id)||s.en.equalsIgnoreCase(id))return s;
        throw new IllegalArgumentException(tr("Unknown Impact effect · ","Неизвестный эффект · ")+id);
    }

    // Scope follows the original clip through any number of cuts. A command cannot spill
    // into an unrelated neighbour. All frame positions use project time, end excluded.
    static Timeline timeline(String original,String selected,JSONArray edits){
        Timeline t=new Timeline(original);
        JSONObject selectedClip=t.byId(selected);
        int lane=selectedClip==null?0:track(selectedClip);
        int from=selectedClip==null?0:start(selectedClip),until=selectedClip==null?0:end(selectedClip);
        int splits=0;
        long growth=0;
        Map<String,JSONObject> effects=new LinkedHashMap<>();
        Map<String,TreeSet<Integer>> hits=new LinkedHashMap<>();
        for(int i=0;i<edits.length();i++) {
            JSONArray row=edits.optJSONArray(i);
            String action=key(row,0);
            if(action.equals("marker")){
                int at=integer(row,1);
                if(at<0||at>=t.duration())throw invalid();
                t.marker(at,key(row,2),0xff72ecd1);
                continue;
            }
            if(action.equals("select")||action.equals("track")){
                if(action.equals("select")){
                    selectedClip=t.byId(key(row,1));
                    if(selectedClip==null)throw invalid();
                    lane=track(selectedClip);
                    from=start(selectedClip);until=end(selectedClip);
                }else{
                    lane=integer(row,1);
                    if(lane>=t.video()||lane< -t.audio())throw invalid();
                    from=0;until=t.duration();
                }
                continue;
            }
            if(from==until)throw new IllegalArgumentException(tr("Select a clip first","Сначала выбери клип"));
            int at=action.equals("transition")?from:integer(row,action.equals("split")?1:2);
            if(at<from||at>=until)throw invalid();
            JSONObject c=CutOps.under(t,lane,at);
            if(c==null)throw new IllegalArgumentException(tr("No clip at frame ","Нет клипа в кадре ")+at);
            switch(action){
                case "split" -> {
                    if(at==start(c))continue;
                    if((growth+=c.toString().length())>6L*1024*1024)throw CutOps.tooMany();
                    CutOps.checkSplits(c,++splits);
                    t.split(c,at);
                }
                case "key" -> {
                    String name=key(row,1);
                    if(lane<0?!name.equals("gain"):!KEYS.contains(name))throw invalid();
                    writeValue(c,name,c.optInt("timeOffset")+at-start(c),number(row,3),true);
                }
                case "effect" -> {
                    if(lane<0)throw invalid();
                    CutStyle s=style(key(row,1));
                    int duration=integer(row,4);
                    float strength=number(row,3);
                    if(duration<1||duration>3600||strength<0||strength>4)throw invalid();
                    String group=s+":"+duration+":"+strength+":"+lane;
                    effects.put(group,obj("style",s.name(),"duration",duration,"strength",strength,"lane",lane));
                    hits.computeIfAbsent(group,k -> new TreeSet<>()).add(at);
                }
                case "transition" -> {
                    int frames=integer(row,1);
                    JSONObject previous=CutOps.under(t,lane,start(c)-1);
                    if(lane<0||previous==null||end(previous)!=start(c))
                        throw new IllegalArgumentException(tr("Choose the clip after a cut","Выбери клип после склейки"));
                    if(frames<2||Math.min(len(c),len(previous))<2)throw invalid();
                    put(c,"transition",obj("type","DISSOLVE","frames",Math.min(frames,Math.min(len(c),len(previous)))));
                }
                default -> throw invalid();
            }
        }
        // Group hits after splitting, so existing keys and clips keep their normal semantics.
        int added=0;
        for(Map.Entry<String,JSONObject> entry:effects.entrySet()){
            JSONObject spec=entry.getValue();
            int track=spec.optInt("lane");
            Map<JSONObject,List<Integer>> groups=new LinkedHashMap<>();
            for(int at:hits.get(entry.getKey())) {
                JSONObject piece=CutOps.under(t,track,at);
                if(piece==null) throw invalid();
                groups.computeIfAbsent(piece,k->new ArrayList<>()).add(at);
            }
            for(var item:groups.entrySet()) {
                if(++added>256) throw CutOps.tooMany();
                JSONObject clip=item.getKey();
                int[] points=item.getValue().stream().mapToInt(Integer::intValue).toArray();
                JSONObject fx=CutCue.make(CutStyle.valueOf(spec.optString("style")),clip,points,
                        spec.optInt("duration"),CutCue.Shape.HIT);
                put(fx,fx.optString("cutNode")+".1",spec.optDouble("strength"));
                clip.optJSONArray("fx").put(fx);
            }
        }
        t.updateBeats();
        return new Timeline(t.data.toString());
    }
}
