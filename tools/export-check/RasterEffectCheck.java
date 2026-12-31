package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.TimelineCheck.ok;
import android.graphics.Bitmap;
import java.util.*;
import java.util.concurrent.*;

/** Run the JNI implementation and the original Java compositor on the same straight ARGB pixels. */
final class RasterEffectCheck {
    static final EngineOptions REF = new EngineOptions(EngineOptions.COMPATIBLE, 1, 0, false);
    static final EngineOptions FAST = new EngineOptions(EngineOptions.AUTO, 1, 0, false);

    static TopProgram.Operation make(GraphDocument.Type type, float... values) {
        var node = new GraphDocument().add(type, 0, 0);
        for (int i=0;i<values.length;i++) node.setValue(i,values[i]);
        return new TopProgram.Operation(node,List.of(),Map.of());
    }

    static TopProgram.Operation[] cases() {
        var tests = new ArrayList<TopProgram.Operation>();
        for (int mode=0;mode<3;mode++) {
            for (int inv=0;inv<2;inv++)
                tests.add(make(LENS_DISTORT,-.5f,.18f,.37f,.6f,.87f,mode,-.019f,.08f,-.21f,inv));
            for (int samples:new int[]{2,13,24})
                tests.add(make(TOP_MOTION_BLUR,mode,.71f,-67,.28f,.9f,.3f,.4f,samples));
        }
        for(int fill=0;fill<2;fill++)
            tests.add(make(TOP_CAMERA_MOVE,1.21f,.9f,.1f,-28,.65f,3,.8f,fill));
        for(int radius:new int[]{1,3,7,17,40,120,1280})
            tests.add(make(BLUR,radius,radius*1.7f,0,0));
        tests.add(make(TOP_MOTION_BLUR,0,.42f,0,.5f,.5f,.24f,.24f,9));
        tests.add(make(TOP_BALANCE,.2f,-.2f,.75f,.91f,-.6f,.37f,.8f,.3f,4f));
        tests.add(make(TOP_BALANCE,-1.7f,.5f,-.12f,0,.2f,-.66f,0,0,0));
        for (int mode:new int[]{0,1,2,5}) {
            tests.add(make(BLOOM,.44f,.13f,0,1.3f,mode,0,1,1,.2f,.8f,.72f,.06f,1.1f));
            tests.add(make(BLOOM,.55f,.08f,12,.87f,mode));
        }
        for (CutStyle style:new CutStyle[]{CutStyle.SLITS,CutStyle.KICK,CutStyle.PUNCH,CutStyle.SNAP,
                CutStyle.ROLL,CutStyle.JOLT,CutStyle.STRETCH,CutStyle.HANDHELD,CutStyle.SPIN,CutStyle.BASS,
                CutStyle.JITTER,CutStyle.SWIPE,CutStyle.RGB,CutStyle.LIGHT,CutStyle.INVERSE})
            for (float angle:new float[]{0, -117.8f})
                tests.add(make(TOP_IMPACT,style.ordinal(),.86f,.67f,.42f,.08f,.75f,angle,1.22f,197,.3f,.6f,.74f));
        tests.add(make(TOP_CLEANUP,.7f,.2f,.12f,.5f,.54f));
        tests.add(make(TOP_CLEANUP,.2f,.9f,.75f,0,1));
        tests.add(make(TOP_CLEANUP,0,0,1,-.9f,0));
        tests.add(make(SHARPEN,.8f,2,.13f));
        tests.add(make(SHARPEN,3.1f,21,0));
        tests.add(make(HSV_ADJUST,-32,1.4f,.8f,180,360,0));
        tests.add(make(HSV_ADJUST,87,.78f,1.1f,210,112,74));
        tests.add(make(HSV_ADJUST,-180,0,1,90,80,0));
        tests.add(make(TOP_EMBOSS,-47.8f,1.38f,3.75f));
        tests.add(make(EDGE_DETECT, .92f,0,2,0,.87f,.51f,.1f));
        tests.add(make(EDGE_DETECT, 2.4f,4,15,0,1f,.9f,.4f));
        for(int mode=0;mode<4;mode++){
            tests.add(make(TILE, -1.25f, 2.06f, -.146f, .27f, mode, .07f, .08f, .1f, .2f));
            tests.add(make(DISPLACE,.5f,-.4f,mode,mode,.45f,.5f,1,.02f,-.01f,4,0,1));
            tests.add(make(NOISE, 9,-13,2.3f,2,1,1,1,.01f,-.31f,mode,.55f,1,1));
        }
        for(int ch=1;ch<=6;ch++){
            tests.add(make(LOOKUP,ch,.3f,.02f,1.3f,1,0));
            tests.add(make(LOOKUP,ch,.7f,-.4f,.67f,.55f,1,.07f,.28f,.86f,.91f,.2f,.9f));
        }
        return tests.toArray(new TopProgram.Operation[0]);
    }

    static Bitmap source(int w,int h,boolean opaque) {
        int[] pixels = new int[w*h];
        Random random=new Random(53);
        for (int i=0;i<pixels.length;i++) {
            int c=i%13==0 ? 0x11333333 : i%17==0 ? 0x007a5a20 : random.nextInt();
            pixels[i]=opaque ? c|0xff000000 : c;
        }
        return TopRaster.bitmap(pixels,w,h);
    }

    static int[] apply(Bitmap b,TopProgram.Operation op, EngineOptions engine)throws Exception {
        try(var ignored=engine.applyToWorker()) {
            return TopRaster.pixels(TopRaster.apply(null,op,new Bitmap[]{b,b},b.getWidth(),b.getHeight(),1107));
        }
    }

    static long compare(Bitmap b,TopProgram.Operation op)throws Exception{
        int[] expected=apply(b,op,REF);
        long before=EngineOptions.nativePasses.get();
        int[] actual=apply(b,op,FAST);
        ok(EngineOptions.nativePasses.get()>before,"native path not exercised "+op.step.type);
        if(!Arrays.equals(actual,expected)){
            int at=Arrays.mismatch(actual,expected);
            throw new AssertionError(op.step.type+" #"+at+" expected "+Integer.toHexString(expected[at])
                    +" got "+Integer.toHexString(actual[at]));
        }
        return actual.length;
    }

    static Bitmap split(Bitmap input,EngineOptions options) throws Exception {
        try(var scope=options.applyToWorker();
            var graph=new TimelineGraph(new android.content.Context(),TimelineLooks.make(32,0,50))) {
            return graph.render(input,null,0,14,30,null,null);
        }
    }

    static void splitCheck() throws Exception {
        for(int w:new int[]{157,339,720})for(boolean opaque:new boolean[]{false,true}){
            Bitmap input=source(w,171,opaque);
            Bitmap expected=split(input,REF);
            long old=EngineOptions.nativePasses.get();
            Bitmap fast=split(input,FAST);
            ok(fast.sameAs(expected),"RGB split "+w+" opaque="+opaque);
            ok(EngineOptions.nativePasses.get()-old==(opaque?1:2),"RGB split fusion guard "+w+" "+opaque);
        }
        System.out.println("PASS split-color graph, one opaque pass and transparent fallback");
    }

    public static void main(String[] args)throws Exception {
        splitCheck();
        var cases=cases();
        long pixels=0;
        for(boolean opaque:new boolean[]{false,true})
            for(int[] size:new int[][]{{157,113},{337,229},{683,151}}) {
                Bitmap b=source(size[0],size[1],opaque);
                int[] snapshot=TopRaster.pixels(b);
                for(var op:cases) pixels+=compare(b,op);
                ok(Arrays.equals(snapshot,TopRaster.pixels(b)),"shared input mutated");
            }
        ExecutorService pool=Executors.newFixedThreadPool(3);
        try {
            Bitmap shared=source(401,185,false);
            var work=new ArrayList<Future<Long>>();
            for(var op:cases) work.add(pool.submit(()->compare(shared,op)));
            for(var f:work) pixels+=f.get();
        }finally{pool.shutdownNow();}
        System.out.println("PASS native raster vs Java reference · "+(cases.length*7)+" renders, "+pixels+
                " identical ARGB pixels, opaque/alpha, concurrent readers and odd dimensions");
    }
}
