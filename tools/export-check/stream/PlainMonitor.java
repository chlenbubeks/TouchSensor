package com.nodeframe.mobile;

import static android.media.MediaMetadataRetriever.*;
import static com.nodeframe.mobile.TimelineCheck.ok;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaFormat;

/** Count allocations on the real preview path. The decoder emits deterministic opaque frames. */
final class PlainMonitor {
    public static void main(String[] args)throws Exception{
        Context host=new Context();
        android.os.Build.VERSION.SDK_INT=28;
        EngineOptions.current=new EngineOptions(0,0,1,false);
        w=1920;h=1080;fps=30;frames=120;
        MediaFormat.fields.put("width",w);
        MediaFormat.fields.put("height",h);
        Timeline doc=new Timeline("Monitor",w,h,fps);
        doc.add("video","movie","content://movie",0,0,frames);
        Bitmap.reset();
        RenderTrace.start();
        try(TimelineRenderer renderer=new TimelineRenderer(host,new TimelineAudio(host),false,()->false)){
            renderer.video.streaming(true);
            for(int i=0;i<frames;i++){
                var trace=RenderTrace.begin("precompute",i,w,h,fps);
                Bitmap picture=renderer.precompute(doc,i,w,h);
                RenderTrace.end(trace,"bitmap");
                ok(picture.getWidth()==w && picture.getHeight()==h && !picture.hasAlpha()
                        && (picture.getPixel(31,43)&255)==i,"opaque preview "+i);
            }
        }
        RenderTrace.stop();
        String report=RenderTrace.session().snapshot().report("test",false);
        for(String item:new String[]{"decodeWait","textureReadback","no-FX","host.decoder","n=120"})
            ok(report.contains(item),"missing decoder trace "+item);
        ok(!report.contains("content:") && !report.contains("movie"),"source uri or title");
        System.out.println("PASS debug decoder name, readback, timing and private media labels");
        long bytes=4L*w*h*frames;
        System.out.println("PASS opaque 1080p viewer 120/120 · host bitmap bytes="+Bitmap.allocBytes);
        ok(Bitmap.allocBytes==bytes*(args.length>0?2:1),"unnecessary second canvas allocation");
        // The fake decoder marks each picture with its source index. A nonzero
        // in point must be applied on both paths and end before the out point.
        EngineOptions.directVideo=true;
        var selected=new BenchInput("content://private/selected",new TemplateRange(1100,1600),
                BenchInput.Storage.ORIGINAL);
        var plan=new BenchPlan(BenchPlan.Mode.VIDEO,320,180,30,selected);
        for(var test:plan.cases){
            try(var scene=new BenchScene(host,plan,test,new BenchPattern(),()->false)){
                scene.open();
                for(int k=0;k<=plan.samples(test);k++){
                    Bitmap out=scene.frame(k);
                    ok((out.getPixel(31,43)&255)==33+k,"selected in/out "+test.key()+" "+k);
                }
                ok(!scene.decoderStats().contains("private"),"reported source URI");
            }
        }
        System.out.println("PASS selected clip, first and last requested frames in preview and export");
    }
}
