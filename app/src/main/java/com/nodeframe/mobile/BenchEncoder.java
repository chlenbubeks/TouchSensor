package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Optional silent MP4 probe. Keep the encoder's EGL context off the video decoder thread. */
final class BenchEncoder implements AutoCloseable {
    private final ExecutorService lane=Executors.newSingleThreadExecutor(r->new Thread(r,"TouchSensor-bench-codec"));
    private final ExportSettings settings;
    private final File file;
    private final BooleanSupplier stop;
    private LiveRecording.Encoder encoder;
    private long start, submitted;
    long wall;

    BenchEncoder(Context app,int w,int h,ExportSettings.Codec codec,BooleanSupplier stop) {
        this.stop=stop;
        file=output(app);
        settings=new ExportSettings(w,h,BenchScene.FPS,codec,0,false,4000);
    }

    static File output(Context app) {return new File(app.getCacheDir(),"ts-bench-probe.mp4");}

    // One in-flight bitmap. Wait for upload before the renderer may reuse its pixels.
    private void invoke(Callable<Void> task) throws IOException {
        Future<Void> f=lane.submit(task);
        boolean interrupted=false;
        try {
            for(;;)try {
                f.get();
                return;
            } catch(InterruptedException wait) {
                interrupted=true;
            } catch(ExecutionException e) {
                Throwable error=e.getCause();
                if(error instanceof OutOfMemoryError oom) throw oom;
                if(error instanceof IOException io) throw io;
                if(error instanceof RuntimeException runtime) throw runtime;
                throw new IOException("Video encode failed",error);
            }
        } finally {
            if(interrupted)Thread.currentThread().interrupt();
        }
    }

    void open() throws IOException {
        RenderJournal.check(stop);
        if(file.getParentFile().getUsableSpace()<(48L<<20))throw new BenchInput.NoSpace();
        start=System.nanoTime();
        invoke(()->{encoder=LiveRecording.segment(settings,file);return null;});
    }

    void write(Bitmap bitmap,int frame) throws IOException {
        RenderJournal.check(stop);
        long at=System.nanoTime();
        invoke(()->{encoder.encode(bitmap,LiveRecording.frameTimeNs(frame,settings.frameRate));return null;});
        submitted+=System.nanoTime()-at;
    }

    String finish(int frames) throws IOException {
        RenderJournal.check(stop);
        long at=System.nanoTime();
        invoke(()->{
            encoder.finish(stop,frames*1_000_000L/settings.frameRate,frames);
            release();
            return null;
        });
        long done=System.nanoTime();
        wall=done-start;
        RenderJournal.check(stop);
        DeliveryMux.validate(file,settings,frames,stop);
        return " codec="+settings.codec.label+" verifiedFrames="+frames+" mp4Bytes="+file.length()+
                " encodeSubmitMs="+BenchReport.ms(submitted)+" finishMs="+BenchReport.ms(done-at)+
                " mp4WallMs="+BenchReport.ms(wall);
    }

    private void release() {
        LiveRecording.Encoder old=encoder;
        encoder=null;
        if(old!=null)old.close();
    }

    @Override public void close() throws IOException {
        try {
            invoke(()->{release();return null;});
        } finally {
            lane.shutdown();
            file.delete();
        }
    }
}
