package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;
import static android.media.MediaMetadataRetriever.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Hold the speculative native read open until a demand frame from the current block arrives. */
final class BatchCheck {
    static final String PATH="content://fixture";
    static android.graphics.Bitmap read(IndexedExportVideo reader, int i) {
        reader.beginPicture();
        var b=reader.frame(PATH,i*1000L/fps,w,h);
        ok(b!=null && !b.isRecycled() && (b.getPixel(0,0)&255)==i,"incorrect time "+i);
        reader.ahead(PATH,(i+1)*1000L/fps,w,h,false);
        return b;
    }
    public static void main(String[] args)throws Exception{
        w=320;h=180;frames=120;fps=30;
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        AtomicBoolean retry=new AtomicBoolean();
        beforeRead=(start,count)->{
            if(start==13) {
                entered.countDown();
                try {if(!release.await(6,TimeUnit.SECONDS))throw new AssertionError("stuck read");}
                catch(InterruptedException e){throw new AssertionError(e);}
            }
            if(start==25 && retry.compareAndSet(false,true))throw new IllegalArgumentException("short read");
        };
        ExecutorService demand=Executors.newSingleThreadExecutor();
        try(var reader=new IndexedExportVideo(new android.content.Context(),()->false)){
            reader.streaming(true);
            var first=read(reader,0);
            read(reader,1);
            try {
                ok(entered.await(3,TimeUnit.SECONDS),"did not stage a block ahead of exhaustion");
                demand.submit(()->read(reader,2)).get(2,TimeUnit.SECONDS);
            }finally{release.countDown();}
            for(int i=3;i<=37;i++)read(reader,i);
            ok(!first.isRecycled() && retry.get() && scaled==0,"ownership/retry");
            for(int i:new int[]{85,86,87,90,91,63,64,22,23})read(reader,i);
            reader.streaming(false);
            read(reader,95);
            reader.streaming(true);
            for(int i=96;i<120;i++)read(reader,i);
            ok(scaled==0,"indexed fallback unexpectedly abandoned");
        } finally {
            beforeRead=null;
            demand.shutdownNow();
        }
        System.out.println("PASS indexed read-ahead overlap with a blocked retriever, ownership, retry, seek, pause, resume and EOF");
    }
}
