package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;
import android.content.Context;
import android.view.Surface;
import androidx.media3.common.Format;
import androidx.media3.transformer.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

final class WindowFeed {
    static void test()throws Exception{
        Timeline doc=new Timeline("Test",320,180,30);
        doc.add("video","a","content://a",0,0,60);
        doc.add("solid","b","",1,20,8);
        doc.add("video","c","content://c",0,60,30);
        ExportSettings settings=new ExportSettings(320,180,30,ExportSettings.Codec.H264,8_000_000,
                false,5000,true,true,true);
        RenderTrace.start();
        ExportProgress progress=new ExportProgress(90,true);
        try(var job=new AdvancedExport(new Context(),null,settings,doc.settings(),null,progress,doc)){
            job.considerSurface(null);
            ok(job.windowInput(),"mixed timeline should opt into direct video");
            CountDownLatch ready=new CountDownLatch(1), done=new CountDownLatch(1);
            AtomicReference<Throwable> failure=new AtomicReference<>();
            job.prepare(ready::countDown,msg->{failure.set(new AssertionError(msg));ready.countDown();});
            ok(ready.await(5,TimeUnit.SECONDS)&&failure.get()==null,"prepare");
            var consumer=new SampleConsumer(){
                int count,pending=3;
                boolean stall=true;
                public void setOnInputSurfaceReadyListener(Runnable r){r.run();}
                public Surface getInputSurface(){return null;}
                public int getPendingVideoFrameCount(){return pending--;}
                public boolean registerVideoFrame(long pts){
                    if(stall){stall=false;return false;}
                    stall=count%11==0;
                    ok(pts==count*1_000_000L/30,"registration timing");
                    count++;
                    return true;
                }
                public void signalEndOfVideoInput(){done.countDown();}
            };
            var listener=new AssetLoader.Listener(){
                public void onDurationUs(long us){ok(us==3_000_000,"duration");}
                public void onTrackCount(int count){ok(count==1,"track count");}
                public boolean onTrackAdded(Format f,int flags){
                    ok(f.width==320 && f.height==180 && f.frameRate==30 && "video/avc".equals(f.sampleMimeType),
                            "registered surface format");
                    return true;
                }
                public SampleConsumer onOutputFormat(Format f){return consumer;}
                public void onError(ExportException error){failure.set(error);done.countDown();}
            };
            var ctor=Class.forName("com.nodeframe.mobile.AdvancedExport$FrameLoader")
                    .getDeclaredConstructor(AdvancedExport.class,AssetLoader.Listener.class);
            ctor.setAccessible(true);
            AssetLoader loader=(AssetLoader)ctor.newInstance(job,listener);
            loader.start();
            ok(done.await(5,TimeUnit.SECONDS),"window EOS");
            if(failure.get()!=null)throw new AssertionError(failure.get());
            ok(consumer.count==90&&WindowBridge.output.size()==90&&progress.snapshot().frame==90,"frame count");
            for(int i=0;i<90;i++){
                ok(WindowBridge.output.get(i)==i*1_000_000L/30,"surface PTS");
                ok(WindowBridge.video.get(i)==(i<20||i>=28),"composition at "+i);
            }
            RenderTrace.stop();
            var log=RenderTrace.session().snapshot();
            ok(log.groups.stream().mapToLong(RenderTrace.Summary::count).sum()==90,"missing trace times");
            ok(log.groups.stream().anyMatch(row->row.name().contains("/direct")&&row.count()==82),"direct group");
            String summary=log.report("test",true);
            ok(summary.contains("export.encoderQueue") && summary.contains("export/compositor") &&
                    !summary.contains("content://"),"export trace incomplete");
            System.out.println("PASS debug direct and composite export, 90 timestamps, encoder waits and safe IDs");
            loader.release();
            ok(job.retryWithBitmaps()&&!job.retryWithBitmaps()&&progress.snapshot().frame==0,"single retry after release");
            System.out.println("PASS regular export loader · 90/90 PTS, 82 direct, 8 overlay, backpressure, EOS and single retry");
        }
    }
}
