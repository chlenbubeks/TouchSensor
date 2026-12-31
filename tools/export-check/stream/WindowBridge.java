package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Surface;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;

/** Substitute the GL boundary only in the exporter integration test. */
final class WindowBridge implements AutoCloseable {
    static final ArrayList<Long> output=new ArrayList<>();
    static final ArrayList<Boolean> video=new ArrayList<>();
    long direct,uploads;
    IndexedExportVideo videoPolicy;
    boolean source;
    WindowBridge(Context app,Surface surface,BooleanSupplier stop){}
    void start(){output.clear();video.clear();}
    boolean prepare(VideoLane lane,int width,int height,boolean loop){
        return source=lane!=null;
    }
    void image(Bitmap b){
        if(b.hasAlpha()||b.getWidth()!=320||b.getHeight()!=180)throw new IllegalStateException();
        uploads++;
    }
    void present(long pts,ExportProgress progress,long number,long count) {
        output.add(pts);
        video.add(source);
        if(source)direct++;
    }
    public void close(){}
}
