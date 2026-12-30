package com.nodeframe.mobile;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.TimelineCheck.ok;
import android.content.Context;
import java.util.concurrent.*;
public class GraphVideoProbe {
  public static void main(String[] args)throws Exception{
    Context ctx=new Context();
    android.os.Build.VERSION.SDK_INT=28;
    EngineOptions.current=new EngineOptions(0,0,1,false);
    EngineOptions.directVideo=true;
    var g=new GraphDocument();
    var video=g.add(VIDEO,0,0);
    video.uri="content://movie";
    var trans=g.add(TRANSFORM,0,0);
    var output=g.add(OUTPUT,0,0);
    ok(g.connect(video.id,trans.id)&&g.connect(trans.id,output.id),"connect transform");
    ok(VideoLane.plainGraph(g.resolve(video.id)),"single video");
    ok(VideoLane.plainGraph(g.resolve(output.id)),"identity transformation");
    trans.rotation=16f;
    ok(!VideoLane.plainGraph(g.resolve(output.id)),"changed transform");
    trans.rotation=0f;
    WindowCheck.media(30,120,false);
    var p=new ProjectSettings(1920,1080,30,ProjectSettings.DurationUnit.FRAMES,"120");
    for(int kind=0;kind<4;kind++){
      boolean graph=kind%2==0;
      var t=graph?null:new Timeline("Movie",1920,1080,30);
      if(t!=null)t.add("video","source",video.uri,0,0,120);
      var settings=new ExportSettings(1920,1080,30,ExportSettings.Codec.H264,kind<2?0:12_000_000,false,5000,true,true,true);
      var program=graph?TopProgram.compile(g,output.id):null;
      try(var adv=new AdvancedExport(ctx,program,settings,p,null,new ExportProgress(120,true),t)){
        adv.considerSurface(graph?g.resolve(output.id):null);
        ok(adv.windowInput(),"window "+kind);
        CountDownLatch ready=new CountDownLatch(1);
        adv.prepare(ready::countDown,err->{System.err.println(err);});
        ok(ready.await(5,TimeUnit.SECONDS),"prepare");
        ok(adv.copyingVideo()==(kind<2),"packet reuse "+kind);
        ok(adv.windowInput()==(kind>=2),"surface "+kind);
        ok(adv.retryWithBitmaps()&&!adv.usesSurface()&&!adv.retryWithBitmaps(),"retry "+kind);
      }
    }
    System.out.println("PASS Graph Movie File In and Timeline decisions, unchanged Transform, edited rotation and explicit bitrate");
  }
}
