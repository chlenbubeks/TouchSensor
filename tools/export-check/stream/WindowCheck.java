package com.nodeframe.mobile;

import static android.media.MediaMetadataRetriever.*;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;
import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import java.io.*;
import org.json.JSONObject;

/** The actual source selection and decode loops with deterministic Android codec test doubles. */
final class WindowCheck {
    static final String KEY="content://media/8";
    static final Context ctx=new Context();
    static int compared;
    static long select(WindowDecoder reader,long[] grid,long at,long shown)throws Exception{
        long expected=grid[IndexedExportVideo.closestIndex(grid,at)];
        long next=reader.select(at,()->false);
        if(next<0)next=shown;
        ok(next==expected,"at "+at+" expected "+expected+" got "+next);
        compared++;
        return next;
    }

    static long[] media(int rate,int length,boolean variable){
        fps=rate;frames=length;
        w=1920;h=1080;
        MediaFormat.fields.clear();
        MediaFormat.fields.put("width",w);
        MediaFormat.fields.put("height",h);
        MediaFormat.duration=frames*1_000_000L/fps;
        long[] grid=new long[length];
        for(int i=0;i<length;i++)grid[i]=1_000_000L*i/rate+(variable&&i%3==1?2117:0);
        MediaExtractor.times=grid;
        MediaExtractor.advances=0;
        return grid;
    }

    static void playback()throws Exception{
        int[] rates={24,25,30,50,60,120};
        for(boolean vfr:new boolean[]{false,true})for(int rate:rates)for(int output:rates){
            long[] grid=media(rate,rate*10,vfr);
            try(WindowDecoder reader=new WindowDecoder(KEY)){
                reader.open(ctx,null);
                ok(MediaExtractor.advances==0,"opening a movie scanned all the samples");
                long shown=-1;
                for(int i=0;i<10*output;i++){
                    long at=i*1000L/output*1000;
                    shown=select(reader,grid,at,shown);
                    long old=reader.frames;
                    shown=select(reader,grid,at,shown);
                    ok(reader.frames==old,"duplicate release");
                }
                ok(reader.seeks==0&&reader.packets==frames&&reader.frames<=Math.min(frames,output*10),
                        "forward playback should never seek or release unused pictures");
                for(long at:new long[]{12_000_000,503_171,750_005,100_000,55_333,8_031_117,0,0})
                    shown=select(reader,grid,at,shown);
                try{reader.select(0,()->true);throw new AssertionError("cancel");}
                catch(InterruptedIOException stop){}
            }
        }
        media(30,30,false);
        MediaExtractor.times[1]=66_666;
        MediaExtractor.times[2]=33_333;
        try(WindowDecoder decoder=new WindowDecoder(KEY)){
            decoder.open(ctx,null);
            decoder.select(0,()->false);
            // The test codec deliberately returns a B frame out of presentation order.
            try{decoder.select(33_333,()->false);throw new AssertionError("invalid reorder");}
            catch(IOException expected){}
        }
        media(30,30,false);
        android.media.MediaCodec.missing=33_333;
        try(WindowDecoder decoder=new WindowDecoder(KEY)){
            decoder.open(ctx,null);
            decoder.select(0,()->false);
            try{decoder.select(33_333,()->false);throw new AssertionError("dropped frame");}
            catch(IOException expected){}
        }finally{android.media.MediaCodec.missing=-1;}
        media(25,100,false);
        MediaFormat.fields.put("rotation-degrees",90);
        try(WindowDecoder reader=new WindowDecoder(KEY)){
            reader.open(ctx,null);
            ok(reader.width==1080&&reader.height==1920&&reader.rotation==90,"rotation");
            reader.select(0,()->false);
            ok(reader.select(20_000,()->false)==40_000,"ties go forward");
        }
    }

    static void plan(){
        Timeline t=new Timeline("Test",1920,1080,30);
        JSONObject video=t.add("video","V",KEY,0,0,120);
        t.add("audio","A","content://audio", -1,0,120);
        ok(KEY.equals(VideoLane.original(t)),"separate audio is compatible");
        ok(!VideoLane.needsAnalysis(t),"unmodified audio");
        put(t.data,"mixer",obj("duck",.1));
        ok(VideoLane.needsAnalysis(t),"ducking");
        t.data.remove("mixer");
        put(video,"bands",obj());
        ok(VideoLane.needsAnalysis(t),"audio-reactive layer");
        video.remove("bands");
        put(video,"in",5);
        ok(VideoLane.original(t)==null,"trimmed movie cannot be copied");
        VideoLane lane=VideoLane.frame(video,1,1080,1080,30,null);
        ok(lane!=null&&lane.timeUs()==200_000,"trimmed clock");
        put(video,"in",0);
        put(video,"opacity",.8);
        ok(VideoLane.original(t)==null&&VideoLane.frame(video,0,100,100,30,null)==null,"opacity");
        video.remove("opacity");
        JSONObject right=t.split(video,60);
        ok(VideoLane.original(t)==null,"edited track");
        TimelineFrames plan=new TimelineFrames(t,t.ordered());
        ok(VideoLane.alone(plan,60)==right&&VideoLane.alone(plan,59)==video,"cut");
        put(right,"transition",obj("frames",8));
        ok(VideoLane.alone(plan,55)==video&&VideoLane.alone(plan,56)==null
                &&VideoLane.alone(plan,63)==null&&VideoLane.alone(plan,64)==right,"transition handles");
        t.add("image","top","content://card",1,25,4);
        plan=new TimelineFrames(t,t.ordered());
        ok(VideoLane.alone(plan,24)==video&&VideoLane.alone(plan,25)==null
                &&VideoLane.alone(plan,28)==null&&VideoLane.alone(plan,29)==video,"overlay");
        for(String key:new String[]{"nodes","masks","colorGrade","plane","mesh","stabilize","parentId"}){
            put(video,key,obj());
            ok(VideoLane.alone(plan,20)==null,key);
            video.remove(key);
        }
        video.optJSONArray("fx").put(obj("name","blur"));
        ok(VideoLane.alone(plan,7)==null,"effect");
    }

    static void packets(){
        var p=new Timeline("Original",1920,1080,30);
        p.add("video","v",KEY,0,0,120);
        var settings=p.settings();
        var auto=new ExportSettings(1920,1080,30,ExportSettings.Codec.H264,0,false,5000);
        var fixed=new ExportSettings(1920,1080,30,ExportSettings.Codec.H264,1_000_000,false,5000);
        var hevc=new ExportSettings(1920,1080,30,ExportSettings.Codec.H265,0,false,5000);
        long[] grid=media(30,120,false);
        ok(SurfaceExport.copyable(ctx,KEY,auto,settings,()->false),"passthrough");
        ok(!SurfaceExport.copyable(ctx,KEY,fixed,settings,()->false),"forced bitrate");
        ok(!SurfaceExport.copyable(ctx,KEY,hevc,settings,()->false),"codec change");
        ok(!SurfaceExport.copyable(ctx,KEY,auto,settings,()->true),"cancel scan");
        grid[40]+=7_000;
        ok(!SurfaceExport.copyable(ctx,KEY,auto,settings,()->false),"variable pts");
        media(30,120,false);
        for(String key:new String[]{"width","height","rotation-degrees","color-transfer","sar-width","crop-left"}){
            MediaFormat.fields.put(key,7);
            ok(!SurfaceExport.copyable(ctx,KEY,auto,settings,()->false),key);
            media(30,120,false);
        }
        MediaFormat.duration+=50_000;
        ok(!SurfaceExport.copyable(ctx,KEY,auto,settings,()->false),"different tail");
    }

    static void transfers()throws Exception{
        media(30,120,false);
        EngineOptions.directVideo=false;
        int scans;
        try(IndexedExportVideo indexed=new IndexedExportVideo(ctx,()->false)){
            indexed.streaming(true);
            for(int i=0;i<frames;i++){
                indexed.beginPicture();
                ok(indexed.frame(KEY,i*1000L/fps,w,h)!=null,"bitmap reference");
            }
            scans=MediaExtractor.advances;
        }
        EngineOptions.directVideo=true;
        long reference=StreamTexture.readbackBytes;
        ok(reference==120L*w*h*4,"reference count "+reference);
        media(30,120,false);
        try(WindowDecoder direct=new WindowDecoder(KEY)){
            direct.open(ctx,null);
            for(int i=0;i<frames;i++)direct.select(i*1000L/fps*1000,()->false);
            ok(direct.frames==frames&&direct.packets==frames&&direct.seeks==0,"direct count");
            ok(StreamTexture.readbackBytes==reference,"full resolution readback");
            System.out.println("PASS 1080p30 x120 simulated movie transfers. Indexed RGBA readback bytes="
                +reference+" direct=0 extractor advances="+scans+" vs "+MediaExtractor.advances);
        }
    }
    public static void main(String[] args)throws Exception{
        android.os.Build.VERSION.SDK_INT=28;
        EngineOptions.current=new EngineOptions(0,0,1,false);
        EngineOptions.directVideo=true;
        ok(EngineOptions.direct(),"automatic");
        playback();plan();packets();
        System.out.println("PASS window frame choices="+compared+" CFR/VFR, seeks, EOS, rotation, copy guards and composition");
        transfers();
        media(30,120,false);
        try(IndexedExportVideo indexed=new IndexedExportVideo(ctx,()->false)){
            ok(indexed.frame(KEY,0,320,180)!=null && MediaExtractor.advances==0,"initial seek");
            indexed.streaming(true);
            for(int i=0;i<frames*2;i++){
                indexed.beginPicture();
                var b=indexed.frame(KEY,i*1000L/60,320,180);
                int expected=IndexedExportVideo.closestIndex(MediaExtractor.times,i*1000L/60*1000L);
                ok((b.getPixel(0,0)&255)==expected,"rolling bitmap "+i);
            }
            ok(MediaExtractor.advances==frames,"rolling movie should not build a redundant index");
            indexed.streaming(false);
            ok(indexed.frame(KEY,500,320,180)!=null,"paused");
        }
        System.out.println("PASS deferred indexing on pause and sequential effect inputs");
        media(30,120,false);
        int opens=android.media.MediaCodec.starts;
        int reads=android.media.MediaCodec.uploads;
        try(IndexedExportVideo reader=new IndexedExportVideo(ctx,()->false)){
            reader.streaming(true);
            for(int i=0;i<60;i++){
                int edge=new int[]{640,320,160,320}[i%4];
                var b=reader.frame(KEY,i*1000L/60,edge,edge*9/16);
                int expected=IndexedExportVideo.closestIndex(MediaExtractor.times,i*1000L/60*1000L);
                ok(b!=null && b.getWidth()==edge && (b.getPixel(0,0)&255)==expected,"resize "+i);
            }
            ok(android.media.MediaCodec.starts-opens==1,"resizing restarted the codec");
            ok(android.media.MediaCodec.uploads-reads==30,"duplicate latches");
            ok(reader.stats().contains("streamFallbacks=0"),"adaptive fallback");
        }
        System.out.println("PASS 60 adaptive requests, 30 latches, one decoder, exact dimensions and PTS");
        WindowFeed.test();
    }
}
