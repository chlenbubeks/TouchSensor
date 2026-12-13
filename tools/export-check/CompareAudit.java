package com.nodeframe.mobile;
import android.content.Context;
import android.graphics.Bitmap;
import java.util.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;
final class CompareAudit {
    static final Context context=new Context();
    static final java.lang.management.ThreadMXBean raw=java.lang.management.ManagementFactory.getThreadMXBean();
    static final com.sun.management.ThreadMXBean memory=(com.sun.management.ThreadMXBean)raw;
    static final long tid=Thread.currentThread().getId();
    static void timings(String effect,int size) throws Exception {
        var g=new GraphDocument();
        var movie=g.add(VIDEO,0,0);
        movie.uri="content://probe";
        var cur=movie;
        for(String name:effect.split("\\+")){
            var next=g.add(GraphDocument.Type.valueOf(name),0,0);
            ExportRegression.check(g.connect(cur.id,next.id));
            cur=next;
        }
        var prog=TopProgram.compile(g,cur.id);
        int[] index={0};
        Bitmap[] patterns={ExportRegression.pattern(size,size,false),ExportRegression.pattern(size,size,false)};
        try(var session=new TopProgram.Session(context,true,(src,ms,w,h)->patterns[index[0]++%2],true)){
            long[] times=new long[13],bytes=new long[13];
            for(int i=-5;i<13;i++){
                Bitmap.reset();
                long before=memory.getThreadAllocatedBytes(tid);
                long t=System.nanoTime();
                Bitmap output=session.render(prog,size,size,(i+5)*1000L/30,i+5,30);
                long delta=System.nanoTime()-t;
                if(i>=0){
                    times[i]=delta;
                    bytes[i]=memory.getThreadAllocatedBytes(tid)-before;
                    ExportRegression.record(output);
                }
            }
            Arrays.sort(times);
            Arrays.sort(bytes);
            System.out.printf(Locale.US,"%s\t%d\t%.3f\t%.3f\t%d\t%d\t%08x%n",effect,size,times[6]/1e6,bytes[6]/1048576d,Bitmap.reads,Bitmap.writes,ExportRegression.digest.getValue());
        }
    }
    public static void main(String[] args)throws Exception{
        System.out.println("effect\tedge\tmedian_ms\tallocMiB\tgetPixels\tsetPixels\tcumulativeCRC32");
        for(int size:new int[]{240,1080})for(String name:new String[]{"LEVEL+INVERT+THRESHOLD","BLUR","TOP_PROJECTION"})timings(name,size);
    }
}
