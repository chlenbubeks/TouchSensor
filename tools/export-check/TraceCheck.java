package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;
import java.util.concurrent.*;
import java.util.Arrays;

/** No device clock assumptions. Sample and frame counts are deterministic. */
public final class TraceCheck {
    static RenderTrace.Frame frame(int i){
        return RenderTrace.begin("play",i,1920,1080,60);
    }
    static String report(){return RenderTrace.session().snapshot().report("test",true);}
    public static void main(String[] args)throws Exception{
        ok(!RenderTrace.recording() && frame(0)==null && RenderTrace.tick()==0,"opt-in only");
        RenderTrace.threadClock=System::nanoTime;
        RenderTrace.start();
        RenderTrace.event("play");
        RenderTrace.Frame old=frame(0);
        RenderTrace.stop();
        RenderTrace.start();
        RenderTrace.end(old,"late");
        ok(!report().contains("late "),"stopped worker must not cross the boundary");
        RenderTrace.end(frame(815),"cancelled");
        ok(report().contains("play.cancelled #815") && !report().contains("play/error")
                && !report().contains("play/cancelled"),"closing the editor is not a slow frame");
        RenderTrace.Frame inner=frame(1);
        RenderTrace.clear();
        RenderTrace.end(inner,"cleared");
        ok(!report().contains("cleared") && !report().contains("recording.stop"),"clear kept old values");
        for(int i=0;i<4;i++){
            RenderTrace.Frame f=frame(i==3?6:i);
            f.queued(RenderTrace.session().since);
            RenderTrace.span("source",RenderTrace.tick());
            if(i==1 || i==3)RenderTrace.cacheHit();
            try(var parent=RenderTrace.node("BLUR");var child=RenderTrace.node("VIDEO")) {
                RenderTrace.flag("video");
            }
            if(i==2)RenderTrace.effect("BLUR",RenderTrace.tick());
            RenderTrace.end(f,"bitmap");
            RenderTrace.delivery(f,i!=1);
        }
        RenderTrace.playBoundary();
        RenderTrace.Frame next=frame(101);
        RenderTrace.end(next,"direct");
        RenderTrace.delivery(next,true);
        RenderTrace.error("decoder.failed",new RuntimeException("content://private/note.png",
                new Exception("secret 4892")));
        String copy=report();
        ok(copy.contains("@60 · UI ") && copy.contains("accepted=3 direct=0 cached=1 gaps=4")
                && copy.contains("accepted=1 direct=1 cached=0 gaps=0"),"per-play cadence");
        for(String tag:new String[]{"node.BLUR","fx.BLUR","no-FX","play/cached","play/direct","RuntimeException",
                "play.uiInterval","stale 1","play frame gaps 4","requestToUI","play.queue","play.source","workerCPU","UI cadence"})
            ok(copy.contains(tag),"missing "+tag+" in "+copy);
        ok(!copy.contains("secret") && !copy.contains("content:") && !copy.contains("note.png"),"exception leak");
        long[] values=new long[100];
        Arrays.setAll(values,i->100-i);
        ok(new RenderTrace.Summary("test",100,0,0,1,1,values).p95()==95,"95th percentile");
        ok(RenderTrace.ms(16666667).equals("16.67") && RenderTrace.ms(35233).equals("0.04"),"rounding");
        System.out.println("PASS debug recording boundaries, redaction, queue/UI, frame skips, FX, nested nodes and p95");

        RenderTrace.clear();
        ExecutorService pool=Executors.newFixedThreadPool(5);
        try {
            Future<?>[] producers=new Future<?>[4];
            for(int p=0;p<4;p++) {
                int id=p;
                producers[p]=pool.submit(()->{
                    for(int k=0;k<1500;k++){
                        RenderTrace.Frame f=RenderTrace.begin("render"+id,k,1080,1080,30);
                        RenderTrace.event("test."+id+"."+k);
                        RenderTrace.span("decode"+id,RenderTrace.tick());
                        RenderTrace.effect("effect"+id,RenderTrace.tick());
                        RenderTrace.end(f,"bitmap"); RenderTrace.delivery(f,true);
                    }
                });
            }
            Future<?> observer=pool.submit(()->{
                for(int i=0;i<35;i++)ok(report().length()<=RenderTrace.CLIP_LIMIT,"clipboard size");
            });
            for(Future<?> producer:producers)producer.get(30,TimeUnit.SECONDS);
            observer.get(30,TimeUnit.SECONDS);
        } finally {pool.shutdownNow();}
        RenderTrace.stop();
        var result=RenderTrace.session().snapshot();
        ok(result.groups.size()==4 && result.groups.stream().allMatch(s->s.count()==1500 &&
                s.sample().length==256 && s.name().endsWith("effect"+s.name().charAt(6))),"thread isolation");
        ok(result.events.size()==RenderTrace.EVENT_LIMIT,"actions bound");
        ok(result.frameLog(Integer.MAX_VALUE).lines().count()==RenderTrace.FRAME_LIMIT,"frames bound");
        String data=result.report("test",false);
        RenderTrace.event("late action");
        ok(data.equals(RenderTrace.session().snapshot().report("test",false)),"stable after stop");
        RenderTrace.start();
        for(int i=0;i<600;i++) {
            RenderTrace.Frame sample=frame(i);
            for(int k=0;k<75;k++)RenderTrace.span("stage"+i+"."+k,RenderTrace.tick());
            RenderTrace.effect("FX"+i,RenderTrace.tick());
            RenderTrace.event("x".repeat(300));
            RenderTrace.end(sample,"bitmap");
        }
        RenderTrace.stop();
        String small=report();
        String chat=RenderTrace.forChat(small);
        ok(chat.length()<=12000 && chat.contains("Recent events") && chat.contains("#599") && chat.contains("Frame groups"),"short copy");
        ok(small.length()<=RenderTrace.CLIP_LIMIT && small.contains("older frames omitted")
                && small.contains("#599"),"clipboard details");
        ok(RenderTrace.session().snapshot().report("test",false).length()>small.length(),"full text report");
        RenderTrace.clear();
        ok(RenderTrace.session()==null && !RenderTrace.recording(),"clean off");
        System.out.println("PASS debug 6,000 concurrent frames from four workers, snapshot consistency, bounded memory and clipboard");
    }
}
