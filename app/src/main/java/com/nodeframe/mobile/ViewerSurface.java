package com.nodeframe.mobile;

import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;

/** The monitor retains touch, scopes and editing. Only uninterrupted movie playback uses GL. */
final class ViewerSurface implements TextureView.SurfaceTextureListener {
    final FrameLayout layer;
    private final TimelineActivity host;
    private final TimelineMonitor monitor;
    private final TextureView video;
    private volatile Surface target;
    private int bw,bh,pw,ph;
    // Only touched on the serial render worker.
    private WindowBridge bridge;
    private Surface failed;

    ViewerSurface(TimelineActivity a,TimelineMonitor monitor){
        layer=new FrameLayout(a);
        host=a;
        this.monitor=monitor;
        layer.setBackgroundColor(0xff07090c);
        video=new TextureView(a);
        if(EngineOptions.direct()){
            video.setOpaque(false);
            video.setSurfaceTextureListener(this);
            layer.addView(video,new FrameLayout.LayoutParams(-1,-1));
        }
        layer.addView(monitor,new FrameLayout.LayoutParams(-1,-1));
    }

    Surface output(PreviewProfile quality,int edge){
        Surface result=target;
        if(result==null||!result.isValid()||!EngineOptions.direct())return null;
        int w=host.project.data.optInt("width"),h=host.project.data.optInt("height");
        if(w<=0||h<=0||video.getWidth()==0||video.getHeight()==0)return null;
        double scale=Math.min(1d,edge/(double)Math.max(w,h));
        int x=quality.divisor()==0?Math.max(1,(int)Math.round(w*scale)):quality.width();
        int y=quality.divisor()==0?Math.max(1,(int)Math.round(h*scale)):quality.height();
        if(x!=bw||y!=bh||pw!=w||ph!=h){
            SurfaceTexture texture=video.getSurfaceTexture();
            if(texture==null)return null;
            texture.setDefaultBufferSize(x,y);
            bw=x;bh=y;pw=w;ph=h;
            float vw=video.getWidth(),vh=video.getHeight();
            float s=Math.min(vw/w,vh/h);
            Matrix m=new Matrix();
            m.setScale(w*s/vw,h*s/vh,vw*.5f,vh*.5f);
            video.setTransform(m);
        }
        return result;
    }

    boolean current(Surface s){return s!=null && target==s && s.isValid();}

    boolean drawMovie(Surface sink,TimelineRenderer renderer,Timeline doc,int at,int w,int h){
        if(!current(sink)||failed==sink||doc.data.optInt("proxy")>0)return false;
        try{
            VideoLane lane=renderer.videoLane(doc,at,w,h);
            if(lane==null)return false;
            if(bridge==null||bridge.output!=sink){
                closeBridge();
                bridge=new WindowBridge(host.getApplicationContext(),sink,
                        ()->host.destroyed||target!=sink);
                bridge.start();
            }
            bridge.videoPolicy=renderer.video;
            if(!bridge.prepare(lane,w,h,false))return false;
            bridge.present(0,null,0,0);
            return current(sink);
        }catch(Exception unavailable){
            RenderTrace.error("viewer.directFallback",unavailable);
            failed=sink;
            closeBridge();
            return false;
        }
    }

    void closeBridge(){
        updated=0;
        if(bridge!=null)bridge.close();
        bridge=null;
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture tex,int w,int h){
        bw=0;
        target=new Surface(tex);
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture tex,int w,int h){bw=0;}
    private volatile long updated;
    @Override public void onSurfaceTextureUpdated(SurfaceTexture tex){
        if (!RenderTrace.recording() || !host.playing) { updated=0; return; }
        RenderTrace.metric("play.textureInterval",updated,host.frame);
        updated=RenderTrace.tick();
    }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture tex){
        Surface old=target;
        target=null;
        monitor.direct=false;
        monitor.invalidate();
        if(!host.destroyed){
            host.worker.execute(()->{
                if(bridge!=null&&bridge.output==old)closeBridge();
                if(failed==old)failed=null;
                if(old!=null)old.release();
                tex.release();
            });
            return false;
        }
        if(old!=null)old.release();
        return true;
    }
}
