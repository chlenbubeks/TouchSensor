package com.nodeframe.mobile;

import android.graphics.*;
import java.util.Locale;

/** The graph card shows the same signals the binding evaluator consumed. */
final class ScriptScope {
    static final int[] COLORS = {0xff79ecc7,0xffa8c7ff,0xffffac80,0xffeb99d3,0xffc9bcfb,0xffe2dd80};
    static Bitmap draw(String id,float[] values,int w,int h,boolean baked) {
        Python.Trace trace=Python.trace(id);
        if(baked)trace.add(values,"",0);
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas cv=new Canvas(b);
        b.eraseColor(0xff121820);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(Math.max(1,Math.min(w/20f,h/10f)));
        p.setStrokeWidth(Math.max(1,w/320f));
        synchronized(trace) {
            for(int k=0;k<6;k++) {
                float y=h*(k+.5f)/6f;
                p.setColor(0xff2a3644);
                cv.drawLine(0,y,w,y,p);
                p.setColor(COLORS[k]);
                cv.drawText(String.format(Locale.ROOT,"%d  %.3f",k+1,values[k]),w*.02f,y+Math.max(1,Math.min(w/20f,h/10f))*.34f,p);
                float range=1;
                for(int i=0;i<trace.count;i++)range=Math.max(range,Math.abs(trace.samples[i][k]));
                float last=y,dx=w*.66f/(trace.samples.length-1);
                for(int j=0;j<trace.count;j++){
                    int i=(trace.cursor-1-j+trace.samples.length)%trace.samples.length;
                    float v=y-trace.samples[i][k]/range*h*.07f;
                    if(j>0)cv.drawLine(w-dx*(j-1),last,w-dx*j,v,p);
                    last=v;
                }
            }
        }
        return b;
    }
}
