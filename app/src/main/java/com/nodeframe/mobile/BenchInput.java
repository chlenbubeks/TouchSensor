package com.nodeframe.mobile;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** One temporary grant per selection. No paths, names, samples or URIs enter the report. */
final class BenchInput {
    enum Storage { ORIGINAL, LOCAL, COMPARE }
    static final int MAX_FRAMES=4*BenchScene.FPS;
    private static final long RESERVE=64L<<20;
    final Storage storage;
    final ExportSettings.Codec codec;
    final String original;
    final int start, length;
    private boolean attempted;
    private long bytes, elapsed;
    private String failure;

    BenchInput(String uri, TemplateRange range, Storage storage) {
        this(uri,range,storage,null);
    }

    BenchInput(String uri,TemplateRange range,Storage storage,ExportSettings.Codec codec) {
        this.codec=codec;
        this.storage=storage;
        if(uri==null || !uri.startsWith("content://"))throw new IllegalArgumentException("Video URI");
        original=uri;
        start=range==null?0:range.startFrame(BenchScene.FPS);
        length=range==null?MAX_FRAMES:Math.min(MAX_FRAMES,range.frames(BenchScene.FPS));
        if(length<2) throw new IllegalArgumentException("Select at least two frames");
    }

    String range() {
        return TemplateRange.clock(start*1000L/BenchScene.FPS)+" – "+
                TemplateRange.clock((start+length)*1000L/BenchScene.FPS);
    }

    String stats() {
        if(!attempted) return "";
        return "copyBytes="+bytes+" copyMs="+BenchReport.ms(elapsed)+" copyStatus="+
                (failure==null?"OK":failure);
    }

    String copySummary() {
        if(!attempted)return "";
        if("NO_SPACE".equals(failure))
            return AppLanguage.tr("Not enough space for copy","Недостаточно места для копии");
        if(failure!=null)return AppLanguage.tr("Copy incomplete","Копирование прервано");
        return AppLanguage.tr("Copied ","Скопировано ")+BenchReport.one(bytes/1048576.)+
                " MiB  ·  "+BenchReport.ms(elapsed)+AppLanguage.tr(" ms"," мс");
    }

    boolean localReady() {return attempted && failure==null;}

    void stage(Context app, BooleanSupplier stopped, LongConsumer progress) throws IOException {
        if(attempted) {
            if(failure!=null) throw new IOException("Previous copy failed");
            return;
        }
        attempted=true;
        File file=BenchMedia.personal(app);
        long begin=System.nanoTime();
        failure="INTERRUPTED";
        try {
            progress.accept(0);
            try (InputStream in=app.getContentResolver().openInputStream(Uri.parse(original))) {
                if(in==null) throw new IOException("No input");
                bytes=transfer(in,file,stopped,progress);
            }
            failure=null;
        } catch (IOException | RuntimeException e) {
            failure=e instanceof NoSpace?"NO_SPACE":BenchRunner.failure(e);
            throw e;
        } finally {
            elapsed=System.nanoTime()-begin;
            if(failure!=null)file.delete();
        }
    }

    static final class NoSpace extends IOException {}

    // The full compressed stream is required for container indexes, seeking and long GOPs.
    static long transfer(InputStream in,File file,BooleanSupplier stopped,LongConsumer progress) throws IOException {
        boolean complete=false;
        long bytes=0, nextCheck=0, nextUpdate=0;
        byte[] block=new byte[256*1024];
        try {
            try (FileOutputStream sink=new FileOutputStream(file)) {
                while(true) {
                    if(stopped.getAsBoolean())throw new CancellationException();
                    int n=in.read(block);
                    if(n<0)break;
                    if(bytes>=nextCheck) {
                        if(file.getUsableSpace()<RESERVE+(4L<<20)) throw new NoSpace();
                        nextCheck=bytes+(4L<<20);
                    }
                    sink.write(block,0,n);
                    bytes+=n;
                    if(System.nanoTime()>=nextUpdate){
                        progress.accept(bytes);
                        nextUpdate=System.nanoTime()+200_000_000L;
                    }
                }
                if(bytes==0)throw new EOFException("Empty source");
            }
            complete=true;
            return bytes;
        } finally {
            if(!complete)file.delete();
        }
    }
}
