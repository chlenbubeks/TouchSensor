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
        try(TimelineRenderer renderer=new TimelineRenderer(host,new TimelineAudio(host),false,()->false)){
            renderer.video.streaming(true);
            for(int i=0;i<frames;i++){
                Bitmap picture=renderer.precompute(doc,i,w,h);
                ok(picture.getWidth()==w && picture.getHeight()==h && !picture.hasAlpha()
                        && (picture.getPixel(31,43)&255)==i,"opaque preview "+i);
            }
        }
        long bytes=4L*w*h*frames;
        System.out.println("PASS opaque 1080p viewer 120/120 · host bitmap bytes="+Bitmap.allocBytes);
        ok(Bitmap.allocBytes==bytes*(args.length>0?2:1),"unnecessary second canvas allocation");
    }
}
