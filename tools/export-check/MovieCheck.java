package com.nodeframe.mobile;
import android.content.Context;
import android.graphics.Bitmap;
import static android.media.MediaMetadataRetriever.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;
final class MovieCheck {
    public static void main(String[] args)throws Exception{
        var c=new Context();
        w=320;h=180;fps=30;frames=30;
        int n=0;
        for(var effect:new GraphDocument.Type[]{LEVEL,BLUR,TOP_PROJECTION,FEEDBACK,OPTICAL_FLOW,CACHE,TEXTURE_3D,TOP_TONE_MAP}){
            for(boolean bind:new boolean[]{false,true}){
                if(bind&&effect!=LEVEL&&effect!=TOP_TONE_MAP&&effect!=TOP_PROJECTION)continue;
                var g=new GraphDocument();
                var video=g.add(VIDEO,0,0);
                video.uri="content://test";
                var e=g.add(effect,0,0);
                ExportRegression.check(g.connect(video.id,e.id));
                if(bind)ExportRegression.check(g.bindParameter(e.id,effect==LEVEL?0:1,g.add(LFO,0,0).id,"chan1"));
                var out=g.add(OUTPUT,0,0);
                ExportRegression.check(g.connect(e.id,out.id));
                var p=TopProgram.compile(g,out.id);
                try(var idxA=new IndexedExportVideo(c,()->false);var idxB=new IndexedExportVideo(c,()->false);
                    var reference=new TopProgram.Session(c,true,idxA,false);var opt=new TopProgram.Session(c,true,idxB,true)){
                    for(int i=0;i<60;i++){
                        long time=i*1000L/60;
                        int width=i<40?96:144;
                        int height=i<40?54:122;
                        Bitmap a=reference.render(p,width,height,time,i,60);
                        Bitmap b=opt.render(p,width,height,time,i,60);
                        if(!a.sameAs(b))throw new AssertionError(effect+" "+bind+" "+i);
                        n++;
                    }
                }
            }
        }
        ExportRegression.check(IndexedExportVideo.batchLimit(3840*2160,128L<<20)==0);
        ExportRegression.check(IndexedExportVideo.batchLimit(3840*2160,256L<<20)==1);
        for(int mode=0;mode<2;mode++){
            frames=30;w=3840;h=2160;
            scaled=batch=returned=0;
            failIndex=mode==1;
            try(var idx=new IndexedExportVideo(c,()->false)){
                for(int i=0;i<60;i++)ExportRegression.check(idx.frame("content://4K",i*1000L/60,320,180)!=null);
                ExportRegression.check(scaled+returned==30);
                if(failIndex)ExportRegression.check(scaled==30&&batch==1);
            }
        }
        System.out.println("PASS "+n+" movie frames, bindings, temporal nodes, resize, UHD fallback");
    }
}
