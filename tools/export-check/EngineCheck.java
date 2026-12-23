package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaMetadataRetriever;
import android.media.MediaFormat;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import java.util.List;

/** Pure JVM coverage of the GPU pass planner and export gates. */
public final class EngineCheck {
    static void require(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }
    static GraphDocument.Node follow(GraphDocument g, GraphDocument.Node source, GraphDocument.Type type) {
        GraphDocument.Node n=g.add(type,0,0);
        require(g.connect(source.id,n.id), "connect " + type);
        return n;
    }
    private static List<TopProgram.Operation> plan(TopProgram p, TopProgram.Operation op, boolean exact) {
        return GpuChain.plan(op, new ExportGraphPlan(p,List.of()), exact);
    }
    private static void graph() {
        GraphDocument g=new GraphDocument();
        var src=g.add(IMAGE,0,0);
        src.uri="clip:A";
        var a=follow(g,src,INVERT);
        var b=follow(g,a,LEVEL);
        var c=follow(g,b,BLUR);
        TopProgram p=TopProgram.compile(g,c.id);
        var chain=plan(p,p.root,true);
        require(chain.size()==3 && chain.get(0).id.equals(a.id) && chain.get(2).id.equals(c.id),"pass order");
        b.setCommon(1,234);
        p=TopProgram.compile(g,c.id);
        require(plan(p,p.root,false).size()==1,"must apply requested resolution");
        b.setCommon(1,0);
        b.setCommon(5,.25f);
        p=TopProgram.compile(g,c.id);
        require(plan(p,p.root,true).size()==1,"common opacity boundary");
        b.setCommon(5,1);
        b.setCommon(0,1);
        p=TopProgram.compile(g,c.id);
        require(plan(p,p.root,false).size()==1,"bypass boundary");
        b.setCommon(0,0);
        var output=follow(g,c,COMPOSITE);
        require(g.connect(b.id,output.id,1),"second input");
        p=TopProgram.compile(g,output.id);
        require(plan(p,p.root.inputs.get(0),true).size()==1,"shared dependency kept");
        var key=follow(g,c,CHROMA_KEY);
        var flip=follow(g,key,FLIP);
        p=TopProgram.compile(g,flip.id);
        require(plan(p,p.root,true).size()==1 && plan(p,p.root,false).size()==5,"precision cut");
        var cur=flip;
        for(int i=0;i<30;i++) cur=follow(g,cur,BLUR);
        p=TopProgram.compile(g,cur.id);
        require(plan(p,p.root,false).size()==24,"bounded command count");
        var commands=new GpuChain(false);
        for(TopProgram.Operation op:plan(p,p.root,false)) {
            require(commands.append(op.step,640,480),"append blur");
        }
        require(commands.commands().length==48*GpuChain.STRIDE,"two passes per blur");
        System.out.println("PASS GPU planner · pass order, bypass, resolution, opacity, shared inputs, mode, dispatch bound");
    }
    private static void cache() {
        EngineOptions.Frames.setCapacity(2*4*3*2);
        var a=new EngineOptions.Frames();
        var b=new EngineOptions.Frames();
        var p=Bitmap.createBitmap(3,2,Bitmap.Config.ARGB_8888);
        var q=Bitmap.createBitmap(3,2,Bitmap.Config.ARGB_8888);
        var r=Bitmap.createBitmap(3,2,Bitmap.Config.ARGB_8888);
        a.put("camera",17,3,2,p);
        a.put("camera",18,3,2,q);
        require(a.get("camera",19,3,2)==null && a.get("camera",17,3,3)==null,"time/size");
        require(a.get("video",17,3,2)==null && b.get("camera",17,3,2)==null,"owner/source");
        require(a.get("camera",17,3,2)==p,"access");
        b.put("camera",17,3,2,r);
        require(a.get("camera",18,3,2)==null && a.get("camera",17,3,2)==p,"LRU");
        require(EngineOptions.Frames.bytes()==48,"budget");
        b.clear();
        require(EngineOptions.Frames.bytes()==24 && a.get("camera",17,3,2)==p,"owner release");
        b.put("camera",29,3,2,p);
        b.put("camera",30,3,2,p);
        require(EngineOptions.Frames.bytes()==24,"shared allocation counted only once");
        b.put("camera",29,3,2,r);
        require(EngineOptions.Frames.bytes()==48 && b.get("camera",29,3,2)==r,"replace an entry");
        b.clear();
        require(EngineOptions.Frames.bytes()==24,"release does not drop another user's pixels");
        for(int i=0;i<300;i++) a.put("hold",i,3,2,p);
        require(a.get("hold",0,3,2)==null && a.get("hold",299,3,2)==p,"bounded number of time keys");
        EngineOptions.Frames.setCapacity(0);
        a.put("camera",20,3,2,r);
        require(EngineOptions.Frames.bytes()==0 && a.get("camera",20,3,2)==null,"off");
        System.out.println("PASS frame cache · byte budget, LRU eviction, distinct owners, source, time, dimensions and off");
    }
    private static void surfaces() {
        GraphDocument g=new GraphDocument();
        var video=g.add(VIDEO,0,0);
        video.uri="content://movie";
        var level=follow(g,video,LEVEL);
        var output=follow(g,level,OUTPUT);
        require(SurfaceExport.supports(g.resolve(output.id)),"simple graph");
        android.content.Context context = new android.content.Context();
        ProjectSettings project = new ProjectSettings(1920,1080,30,ProjectSettings.DurationUnit.FRAMES,"30");
        MediaFormat.fields.put("width",1920); MediaFormat.fields.put("height",1080);
        MediaFormat.fields.put("color-transfer",3); MediaFormat.fields.put("color-standard",1);
        var plan = g.resolve(output.id);
        require(SurfaceExport.matches(context,plan,project,()->false),"matching BT.709 stream");
        MediaFormat.codec="video/hevc";
        require(SurfaceExport.matches(context,plan,project,()->false),"HEVC");
        int releases=MediaExtractor.released;
        for(String key:List.of("width","height","color-transfer","color-standard","hdr-static-info",
                "rotation-degrees","crop-right","crop-top","sar-width")) {
            Integer old=MediaFormat.fields.get(key);
            MediaFormat.fields.put(key,7);
            require(!SurfaceExport.matches(context,plan,project,()->false),"reject "+key);
            if(old==null) MediaFormat.fields.remove(key); else MediaFormat.fields.put(key,old);
        }
        MediaExtractor.encrypted=true;
        require(!SurfaceExport.matches(context,plan,project,()->false),"encrypted");
        MediaExtractor.encrypted=false;
        MediaExtractor.tracks=2;
        require(!SurfaceExport.matches(context,plan,project,()->false),"multiple video tracks");
        MediaExtractor.tracks=1;
        MediaMetadataRetriever.shift=700;
        require(!SurfaceExport.matches(context,plan,project,()->false),"offset");
        MediaMetadataRetriever.shift=0;
        int[] ticks={0};
        require(!SurfaceExport.matches(context,plan,project,()->++ticks[0]>4),"cancel index");
        require(MediaExtractor.released==releases+13,"release probes");
        MediaFormat.codec="video/avc";
        level.setValue(3,.1f);
        require(!SurfaceExport.supports(g.resolve(output.id)),"alpha correction rejected");
        level.setValue(3,1);
        video.setValue(0,2);
        require(!SurfaceExport.supports(g.resolve(output.id)),"edited source rejected");
        video.setValue(0,0);
        var dynamic=follow(g,level,EDGE_DETECT);
        require(!SurfaceExport.supports(g.resolve(dynamic.id)),"ineligible operation");
        SurfaceExport.Clock clock=new SurfaceExport.Clock(30,4);
        for(long us:new long[]{0,66667,33333,100000}) require(clock.accept(us),"display PTS " + us);
        require(clock.complete() && !clock.accept(66666) && !clock.accept(-1) && !clock.accept(133333),"duplicate/extra");
        clock=new SurfaceExport.Clock(60,4);
        require(clock.accept(0) && !clock.accept(16000) && !clock.complete(),"VFR or incomplete samples");
        ExportProgress progress=new ExportProgress(320);
        progress.rendering(71,320);
        progress.restartRendering();
        progress.rendering(1,320);
        var state=progress.snapshot();
        require(state.frame==1 && state.totalFrames==320 && state.previewFrame==0,"restart progress");
        System.out.println("PASS direct export · source edits, alpha, graph eligibility, reordered PTS, VFR, duplicates, retry progress");
    }
    private static void stills() {
        var memory = new TopProgram.Session.BitmapCache<String>(4, 128);
        Bitmap a=Bitmap.createBitmap(4,4,Bitmap.Config.ARGB_8888);
        Bitmap b=Bitmap.createBitmap(4,4,Bitmap.Config.ARGB_8888);
        Bitmap c=Bitmap.createBitmap(4,4,Bitmap.Config.ARGB_8888);
        memory.remember("first",a);
        memory.remember("same",a);
        memory.remember("second",b);
        require(memory.get("first")==a && memory.get("same")==a,"shared memory");
        memory.remember("large",Bitmap.createBitmap(7,7,Bitmap.Config.ARGB_8888));
        require(memory.get("large")==null && memory.get("first")==a,"large photo");
        memory.remember("third",c);
        require(memory.get("first")==a && memory.get("second")==null && memory.get("third")==c,"still LRU");
        memory.clear();
        require(memory.get("first")==null && memory.get("third")==null,"still reset");
        System.out.println("PASS still image budget · alias accounting, oversized input, LRU and clear");
    }
    static void cropDecode() {
        long heap=512L<<20;
        require(DecodeSize.cover(3840,2160,1080,1080,false,heap)==1920,"4K to square");
        require(DecodeSize.cover(1080,1920,1080,1080,false,heap)==1920,"rotated video");
        require(DecodeSize.cover(3840,2160,1080,1920,false,heap)==3414,"4K to portrait");
        require(DecodeSize.cover(1920,2160,1280,720,true,heap)==1440,"packed alpha");
        require(DecodeSize.cover(1920,1080,1280,720,false,heap)==1280,"unchanged aspect");
        require(DecodeSize.cover(768,512,1080,1080,false,heap)==1080,"upscale unchanged");
        require(DecodeSize.cover(0,0,1920,1080,false,heap)==1920,"unknown dimensions");
        int capped=DecodeSize.cover(3840,2160,1080,1920,false,128L<<20);
        require(capped>=1920 && capped<=2731,"memory cap");
        require(DecodeSize.cover(Integer.MAX_VALUE,1,100,100,false,heap)==8192,"panorama cap");
        System.out.println("PASS decode size · square crops, portrait crops, split alpha, unknown size, heap limits");
    }
    private static void pcm() throws Exception {
        for (int rate : new int[]{22050, 32000, 44100, 48000, 96000}) {
            java.nio.ByteBuffer input=java.nio.ByteBuffer.allocate(rate*4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for (int i=0; i<rate; i++) {
                input.putShort((short)Math.round(Math.sin(2*Math.PI*440*i/rate)*17000));
                input.putShort((short)Math.round(Math.sin(2*Math.PI*975*i/rate)*11000));
            }
            java.io.ByteArrayOutputStream raw=new java.io.ByteArrayOutputStream();
            StereoPcm r=new StereoPcm(raw);
            input.flip();
            while(input.hasRemaining()) {
                int take=Math.min(input.remaining(),73*4);
                java.nio.ByteBuffer part=input.slice();
                part.limit(take);
                r.accept(part,rate,2,2);
                input.position(input.position()+take);
            }
            r.finish();
            require(raw.size()==44100*4,"resampled sample count "+rate);
            java.nio.ByteBuffer dst=java.nio.ByteBuffer.wrap(raw.toByteArray()).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for(int i=0;i<44095;i++) {
                require(Math.abs(dst.getShort()-Math.sin(2*Math.PI*440*i/44100)*17000)<38,"left PCM "+rate);
                require(Math.abs(dst.getShort()-Math.sin(2*Math.PI*975*i/44100)*11000)<110,"right PCM "+rate);
            }
        }
        for(int enc:new int[]{3,2,4,21,22}) {
            java.io.ByteArrayOutputStream raw=new java.io.ByteArrayOutputStream();
            StereoPcm r=new StereoPcm(raw);
            var src=java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            switch(enc){
                case 3 -> src.put((byte)192);
                case 2 -> src.putShort((short)16384);
                case 4 -> src.putFloat(.5f);
                case 21 -> src.put(new byte[]{0,0,64});
                case 22 -> src.putInt(1<<30);
            }
            src.flip();
            r.accept(src,44100,1,enc);
            r.finish();
            require(java.util.Arrays.equals(raw.toByteArray(),new byte[]{0,64,0,64}),"mono PCM "+enc);
        }
        System.out.println("PASS Android PCM · 5 rates, block boundaries, 8/16/24/32-bit and float, mono and stereo");
    }
    public static void main(String[] args) throws Exception {
        pcm();
        cropDecode();
        stills();
        graph();
        cache();
        surfaces();
    }
}
