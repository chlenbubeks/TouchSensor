package com.nodeframe.mobile;
import android.content.Context;
import android.graphics.Bitmap;
import java.util.*;
import static android.media.MediaMetadataRetriever.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;
class DecodeAudit {
    static void run(String name,boolean opt,int outFPS,int sources)throws Exception {
        w=name.equals("4K")?3840:1920;
        h=w*9/16;
        fps=name.equals("60fps")?60:30;
        frames=name.equals("long")?36001:fps;
        shift=name.equals("shifted")?100000:0;
        mime=name.equals("mkv")?"video/x-matroska":"video/mp4";
        batch=returned=scaled=opens=0;
        var graph=new GraphDocument();
        GraphDocument.Node node=null;
        for(int i=0;i<sources;i++) {
            var next=graph.add(VIDEO,0,0);
            next.uri="content://probe/"+i;
            if(name.equals("interp")) next.setValue(12,1);
            if(node!=null) {
                var mix=graph.add(TOP_ADD,0,0);
                if(!graph.connect(next.id,mix.id,0)||!graph.connect(node.id,mix.id,1)) throw new AssertionError();
                node=mix;
            }else node=next;
        }
        var level=graph.add(LEVEL,0,0);
        if(!graph.connect(node.id,level.id)) throw new AssertionError();
        var program=TopProgram.compile(graph,level.id);
        if(!program.animated || program.firstVideo==null) throw new AssertionError();
        var context = new Context();
        Bitmap.reset();
        Set<Integer> distinct=new HashSet<>();
        try(var idx = opt ? new IndexedExportVideo(context,()->false) : null;
            var session = new TopProgram.Session(context,true,idx,opt)){
            for(int i=0;i<outFPS;i++){
                Bitmap output=session.render(program,320,180,1000L*i/outFPS,i,outFPS);
                distinct.add(output.getPixel(0,0));
            }
        }
        System.out.printf("%s\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n",name,opt,sources,fps,outFPS,opens,batch,returned,scaled,Bitmap.reads,Bitmap.writes,distinct.size());
    }
    public static void main(String[] args) throws Exception {
        System.out.println("case\toptimized\tsources\tsrcFPS\toutFPS\tMMRopens\tindexCalls\tindexFrames\tseekCalls\tgetPixels\tsetPixels\tcolors");
        run("FHD",false,60,1);
        run("FHD",true,60,1);
        run("FHD",true,30,1);
        run("60fps",true,30,1);
        for(String name:new String[]{"4K","long","shifted","mkv","interp"}) run(name,true,60,1);
        run("three",true,60,3);
    }
}
