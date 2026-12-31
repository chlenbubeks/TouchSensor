package com.nodeframe.mobile;

import android.graphics.Bitmap;
import java.io.*;
import java.util.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.RasterEffectCheck.*;

/** Optional Linux microbenchmark, excluding decoder, audio, UI, cache and encoder. */
public final class RasterChainMeasure {
    public static void main(String[] args) throws Exception {
        EngineOptions.current = FAST;
        int side=640;
        Bitmap input=source(side,side,true);
        TopProgram.Operation[] stack={
            make(LENS_DISTORT,-.22f,.07f,.5f,.5f,1,1,0,.01f,-.01f,0),
            make(TOP_MOTION_BLUR,2,.45f,0,.5f,.5f,.2f,.2f,13),
            make(TOP_CAMERA_MOVE,1.1f,.45f,.6f,-3,.48f,5,.7f,1),
            make(TOP_CLEANUP,.3f,.5f,.35f,.4f,.5f),
            make(SHARPEN,.8f,2,.04f),
            make(HSV_ADJUST,-32,1.4f,.8f,180,360,0)
        };
        long[] times=new long[21];
        try(var sink=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0])))){
            for(int i=-7;i<times.length;i++){
                Bitmap image=input;
                long start=System.nanoTime();
                for(var op:stack)
                    image=TopRaster.apply(null,op,new Bitmap[]{image},side,side,1000L+i*33);
                if(i>=0){
                    times[i]=System.nanoTime()-start;
                    for(int p:TopRaster.pixels(image))sink.writeInt(p);
                }
            }
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT,"640x640 · 6 FX · 7 warmups + %d frames · median %.2f ms · p95 %.2f ms · native passes %d%n",
                times.length,times[10]/1e6,times[19]/1e6,EngineOptions.nativePasses.get());
    }
}
