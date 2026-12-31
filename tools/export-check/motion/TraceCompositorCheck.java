package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;
import android.graphics.Bitmap;
import org.json.JSONObject;

/** Compare the real compositor with and without profiling, including named effects. */
final class TraceCompositorCheck {
    public static void main(String[] args)throws Exception {
        Timeline t=new Timeline("Sensitive test title",96,54,30);
        t.add("solid","alpha-private","",0,0,15);
        JSONObject b=t.add("solid","beta-private","",0,15,15);
        b.optJSONArray("fx").put(TimelineGraph.make(GraphDocument.Type.BLUR,false));
        JSONObject c=t.add("solid","gamma-private","",0,30,15);
        c.optJSONArray("fx").put(CutCue.make(CutStyle.JOLT,c,new int[]{30},10,CutCue.Shape.HIT));
        JSONObject d=t.add("solid","delta-private","",0,45,15);
        d.optJSONArray("fx").put(TimelineGraph.make(GraphDocument.Type.INVERT,false).put("off",true));
        String json=t.data.toString();
        Bitmap[] reference=new Bitmap[60];
        try(var r=FastPathCheck.renderer(true)) {
            for(int i=0;i<60;i++)reference[i]=r.render(t,i,96,54);
        }
        RenderTrace.start();
        try(var r=FastPathCheck.renderer(true)) {
            for(int i=0;i<60;i++){
                var f=RenderTrace.begin("export",i,96,54,30);
                Bitmap picture=r.render(t,i,96,54);
                RenderTrace.end(f,"bitmap");
                ok(reference[i].sameAs(picture),"diagnostics changed a pixel");
            }
        }
        RenderTrace.stop();
        var snap=RenderTrace.session().snapshot();
        String log=snap.report("test",true);
        for(String label:new String[]{"no-FX","fx.BLUR","node.BLUR","fx.Impact.Shake","export.source"})
            ok(log.contains(label),label+" missing\n"+snap.breakdown(false)+snap.breakdown(true));
        ok(!log.contains("INVERT") && !log.contains("private") && !log.contains("Sensitive"),"disabled or private");
        ok(json.equals(t.data.toString()),"mutated document");
        System.out.println("PASS debug real Timeline renderer · BLUR, Shake, idle, bypass, no FX, 60/60 pixel-identical frames and private labels");
    }
}
