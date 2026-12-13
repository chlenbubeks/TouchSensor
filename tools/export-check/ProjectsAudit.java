package com.nodeframe.mobile;
import android.content.Context;
import android.graphics.Bitmap;
import java.nio.file.*;
import java.util.*;
class ProjectsAudit {
    static TopProgram load(String name)throws Exception {
        TextProject proj=TextProject.read(Files.readString(Path.of("projects/"+name+".touchsensor.json")));
        if(proj.settings.durationFrames()!=60||proj.settings.width!=1280||proj.settings.height!=720||proj.settings.frameRate!=30)throw new AssertionError();
        var out=TopProgram.compile(proj.document,proj.document.previewId());
        if(!out.animated) throw new AssertionError("not animated");
        return out;
    }
    public static void main(String[] args)throws Exception{
        Context context=new Context();
        TopProgram[] p={load("A-mix-zero"),load("B-direct")};
        long[][] times=new long[2][60],alloc=new long[2][60];
        var memory=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        var tid=Thread.currentThread().getId();
        int changed=0;
        try(var a=new TopProgram.Session(context,true,null,true); var b=new TopProgram.Session(context,true,null,true)){
            Bitmap prev=null;
            for(int i=0;i<60;i++){
                Bitmap[] result=new Bitmap[2];
                for(int k=0;k<2;k++){
                    int m=(k+i)&1;
                    long before=memory.getThreadAllocatedBytes(tid);
                    long t=System.nanoTime();
                    result[m]=(m==0?a:b).render(p[m],1280,720,1000L*i/30,i,30);
                    times[m][i]=System.nanoTime()-t;
                    alloc[m][i]=memory.getThreadAllocatedBytes(tid)-before;
                }
                if(!result[0].sameAs(result[1]))throw new AssertionError("different results for frame "+i);
                if (prev!=null && !result[0].sameAs(prev))changed++;
                prev=result[0];
            }
        }
        if(changed==0) throw new AssertionError("unchanged");
        System.out.println("project\tframes\tequalAB\tchangedTransitions\tmedianMs\tallocMiB\ttotalMs");
        for(int m=0;m<2;m++){
            Arrays.sort(times[m]); Arrays.sort(alloc[m]);
            System.out.printf(Locale.US,"%s\t60\t60\t%d\t%.3f\t%.3f\t%.3f%n",m==0?"A-mix-zero":"B-direct",changed,(times[m][29]+times[m][30])/2e6,(alloc[m][29]+alloc[m][30])/2097152d,Arrays.stream(times[m]).sum()/1e6);
        }
    }
}
