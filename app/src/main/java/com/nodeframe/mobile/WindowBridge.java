package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.*;
import android.view.Surface;

import java.io.*;
import java.nio.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * One output EGL window per worker. The movie stays in an external texture through crop,
 * rotation and presentation. A composited picture can be substituted at any project PTS.
 */
final class WindowBridge implements AutoCloseable {
    private static final int OES=GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
    private static final String VERTEX="""
            attribute vec2 point;
            uniform vec4 box;
            uniform vec4 basis;
            uniform mat4 st;
            uniform float flip;
            varying highp vec2 uv;
            void main() {
                gl_Position = vec4(box.xy * point + box.zw,0.0,1.0);
                vec2 xy = point * vec2(1.0,flip);
                vec2 p = vec2(dot(basis.xy,xy), dot(basis.zw,xy));
                uv = (st * vec4(.5+.5*p.x,.5-.5*p.y,0.,1.)).xy;
            }
            """;
    private static final String FRAGMENT="""
            precision highp float;
            uniform sampler2D frame;
            varying highp vec2 uv;
            void main() {gl_FragColor=vec4(texture2D(frame,uv).rgb,1.0);}
            """;
    // Bitmap row zero is at the top. Match the producer transform after rotation.
    private static final float[] BITMAP_ST={1,0,0,0, 0,-1,0,0, 0,0,1,0, 0,1,0,1};
    private static final float[][] AXES={StreamTexture.basis(0),StreamTexture.basis(90),
            StreamTexture.basis(180),StreamTexture.basis(270)};
    private final FloatBuffer points=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final float[] matrix=new float[16];
    private final int[] v=new int[2];
    private final Context app;
    final Surface output;
    private final BooleanSupplier stop;
    private HandlerThread thread;
    private Semaphore ready;
    private SurfaceTexture source;
    private Surface decoderSurface;
    private WindowDecoder reader;
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLSurface surface=EGL14.EGL_NO_SURFACE;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private record Program(int name,int st,int basis,int flip,int box) {
        Program(int p){
            this(p,GLES20.glGetUniformLocation(p,"st"),GLES20.glGetUniformLocation(p,"basis"),
                    GLES20.glGetUniformLocation(p,"flip"),GLES20.glGetUniformLocation(p,"box"));
        }
    }
    private Program video,image;
    private int external,texture,tw,th;
    private int width,height;
    private long lastThumb=-1;
    // Share only deterministic color rejections with this renderer. GL or surface
    // errors must not disable decoding into a different target.
    IndexedExportVideo videoPolicy;
    private final java.util.HashSet<String> rejected=new java.util.HashSet<>();
    long direct,uploads;
    private CutFraming box;
    private boolean fromVideo;
    private int angle;

    WindowBridge(Context app,Surface target,BooleanSupplier stop) {
        this.app=app;
        this.output=target;
        this.stop=stop;
        points.put(new float[]{-1,-1,1,-1,-1,1,1,1}).position(0);
    }

    private static void require(boolean test)throws IOException{
        if(!test)throw new IOException("Video surface unavailable");
    }

    private int shader(int kind,String code)throws IOException{
        int s=GLES20.glCreateShader(kind);
        GLES20.glShaderSource(s,code);
        GLES20.glCompileShader(s);
        GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,v,0);
        require(v[0]==GLES20.GL_TRUE);
        return s;
    }

    private Program program(boolean movie)throws IOException{
        int p=GLES20.glCreateProgram();
        String fragment=movie?"#extension GL_OES_EGL_image_external : require\n"+
                FRAGMENT.replace("sampler2D","samplerExternalOES"):FRAGMENT;
        int vs=shader(GLES20.GL_VERTEX_SHADER,VERTEX),fs=shader(GLES20.GL_FRAGMENT_SHADER,fragment);
        GLES20.glAttachShader(p,vs);GLES20.glAttachShader(p,fs);
        GLES20.glBindAttribLocation(p,0,"point");
        GLES20.glLinkProgram(p);
        GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,v,0);
        require(v[0]!=0);
        GLES20.glDeleteShader(vs);GLES20.glDeleteShader(fs);
        GLES20.glUseProgram(p);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(p,"frame"),0);
        return new Program(p);
    }

    void start()throws IOException{
        display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        require(!EGL14.EGL_NO_DISPLAY.equals(display)&&EGL14.eglInitialize(display,v,0,v,1));
        int[] attrs={EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,
                EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE};
        EGLConfig[] c=new EGLConfig[1];
        require(EGL14.eglChooseConfig(display,attrs,0,c,0,1,v,0)&&v[0]>0);
        context=EGL14.eglCreateContext(display,c[0],EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);
        require(!EGL14.EGL_NO_CONTEXT.equals(context));
        surface=EGL14.eglCreateWindowSurface(display,c[0],output,new int[]{EGL14.EGL_NONE},0);
        require(!EGL14.EGL_NO_SURFACE.equals(surface));
        try(Binding ignored=new Binding()){
            GLES20.glDisable(GLES20.GL_DITHER);
            GLES20.glClearColor(0,0,0,1);
            video=program(true);
            image=program(false);
            GLES20.glEnableVertexAttribArray(0);
            GLES20.glVertexAttribPointer(0,2,GLES20.GL_FLOAT,false,0,points);
            texture=texture(GLES20.GL_TEXTURE_2D);
        }
    }

    private int texture(int kind){
        GLES20.glGenTextures(1,v,0);
        GLES20.glBindTexture(kind,v[0]);
        GLES20.glTexParameteri(kind,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(kind,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(kind,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(kind,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
        return v[0];
    }

    private void releaseInput(){
        if(reader!=null)reader.close();
        reader=null;
        if(decoderSurface!=null)decoderSurface.release();
        decoderSurface=null;
        if(source!=null)source.release();
        source=null;
    }

    private void open(String uri)throws IOException{
        if(reader!=null && uri.equals(reader.uri))return;
        releaseInput();
        if(external!=0){v[0]=external;GLES20.glDeleteTextures(1,v,0);}
        external=texture(OES);
        if(thread==null){
            thread=new HandlerThread("TouchSensor picture");
            thread.start();
        }
        Semaphore gate=ready=new Semaphore(0);
        source=new SurfaceTexture(external);
        source.setOnFrameAvailableListener(tex->gate.release(),new Handler(thread.getLooper()));
        decoderSurface=new Surface(source);
        reader=new WindowDecoder(uri);
        reader.open(app,decoderSurface);
    }

    /** If this decoder or media is unsupported, keep the previous renderer for the entire clip. */
    boolean prepare(VideoLane frame,int w,int h,boolean loop)throws IOException{
        if(frame==null || rejected.contains(frame.uri()))return false;
        if (videoPolicy != null && videoPolicy.colorRejected(frame.uri())) return false;
        if(stop.getAsBoolean())throw new InterruptedIOException();
        try(Binding ignored=new Binding()){
            try{
                open(frame.uri());
                long at=frame.timeUs();
                if(loop){
                    if(reader.durationUs<1000)throw new IOException("No movie duration");
                    at%=Math.max(1,Math.round(reader.durationUs/1000d))*1000L;
                }
                long pts=reader.select(at,stop);
                if(pts>=0){
                    long latch=RenderTrace.tick();
                    for(int i=0;!ready.tryAcquire(10,TimeUnit.MILLISECONDS);i++)
                        require(i<49&&!stop.getAsBoolean());
                    source.updateTexImage();
                    require(source.getTimestamp()==pts*1000L);
                    source.getTransformMatrix(matrix);
                    RenderTrace.span("textureWait",latch);
                }
                fromVideo=true;
                angle=reader.rotation;
                width=w;height=h;
                box=CutFraming.place(reader.width,reader.height,w,h,frame.fit(),frame.cropX(),frame.cropY());
                return true;
            }catch(InterruptedException interrupted){
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            }catch(IOException|RuntimeException unsupported){
                RenderTrace.error("decoder.directFallback",unsupported);
                releaseInput();
                if(stop.getAsBoolean())throw new InterruptedIOException();
                rejected.add(frame.uri());
                if (videoPolicy != null && unsupported instanceof VideoStreamReader.UnsupportedOutput)
                    videoPolicy.rejectColor(frame.uri());
                android.util.Log.w("TouchSensorExport","SDR texture path unavailable, using compositor");
                return false;
            }
        }
    }

    void image(Bitmap bitmap)throws IOException{
        require(bitmap!=null&&!bitmap.isRecycled()&&!bitmap.hasAlpha());
        try(Binding ignored=new Binding()){
            fromVideo=false;
            angle=0;
            width=bitmap.getWidth();height=bitmap.getHeight();
            box=new CutFraming(0,0,width,height);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
            if(tw!=width||th!=height){
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,bitmap,0);
                tw=width;th=height;
            }else GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D,0,0,0,bitmap);
            require(GLES20.glGetError()==GLES20.GL_NO_ERROR);
            uploads++;
        }
    }

    private void draw(int w,int h,boolean capture)throws IOException{
        if(stop.getAsBoolean())throw new InterruptedIOException();
        GLES20.glViewport(0,0,w,h);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        Program p=fromVideo?video:image;
        GLES20.glUseProgram(p.name);
        GLES20.glBindTexture(fromVideo?OES:GLES20.GL_TEXTURE_2D,fromVideo?external:texture);
        GLES20.glUniformMatrix4fv(p.st,1,false,fromVideo?matrix:BITMAP_ST,0);
        GLES20.glUniform4fv(p.basis,1,AXES[angle/90],0);
        float sign=capture?-1:1;
        GLES20.glUniform1f(p.flip,-sign);
        GLES20.glUniform4f(p.box,box.width()/width,box.height()/height,
                box.glX(width),sign*box.glY(height));
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        require(GLES20.glGetError()==GLES20.GL_NO_ERROR);
    }

    /** Keep full frames GPU-resident. Only an occasional small progress picture is read back. */
    void present(long ptsUs,ExportProgress report,long number,long count)throws IOException{
        try(Binding ignored=new Binding()){
            if(report!=null && (lastThumb<0||number==count||SystemClock.elapsedRealtime()-lastThumb>=1500)){
                lastThumb=SystemClock.elapsedRealtime();
                long thumb=RenderTrace.tick();
                float scale=Math.min(1,192f/Math.max(width,height));
                int w=Math.max(1,Math.round(width*scale)),h=Math.max(1,Math.round(height*scale));
                draw(w,h,true);
                ByteBuffer rgba=ByteBuffer.allocateDirect(w*h*4);
                GLES20.glReadPixels(0,0,w,h,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,rgba);
                Bitmap preview=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                rgba.rewind();preview.copyPixelsFromBuffer(rgba);
                report.rendered(number,preview);
                preview.recycle();
                RenderTrace.span("thumbnail",thumb);
            }
            require(EGL14.eglQuerySurface(display,surface,EGL14.EGL_WIDTH,v,0));
            require(EGL14.eglQuerySurface(display,surface,EGL14.EGL_HEIGHT,v,1));
            require(v[0]>0&&v[1]>0);
            if(report!=null)require(v[0]==width&&v[1]==height);
            long drawAt=RenderTrace.tick();
            draw(v[0],v[1],false);
            RenderTrace.span("glDraw",drawAt);
            if(report!=null)require(EGLExt.eglPresentationTimeANDROID(display,surface,ptsUs*1000L));
            long swap=RenderTrace.tick();
            require(EGL14.eglSwapBuffers(display,surface));
            RenderTrace.span("swap",swap);
            if(fromVideo){
                direct++;
                EngineOptions.directFrames.incrementAndGet();
            }
        }
    }

    private final class Binding implements AutoCloseable{
        final EGLDisplay old=EGL14.eglGetCurrentDisplay();
        final EGLContext previous=EGL14.eglGetCurrentContext();
        final EGLSurface draw=EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW),read=EGL14.eglGetCurrentSurface(EGL14.EGL_READ);
        Binding()throws IOException{
            require(output.isValid()&&EGL14.eglMakeCurrent(display,surface,surface,context));
        }
        @Override public void close(){
            if(EGL14.EGL_NO_CONTEXT.equals(previous)||!EGL14.eglMakeCurrent(old,draw,read,previous))
                EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
        }
    }

    @Override public void close(){
        releaseInput();
        if(thread!=null)thread.quitSafely();
        if(!EGL14.EGL_NO_SURFACE.equals(surface))EGL14.eglDestroySurface(display,surface);
        if(!EGL14.EGL_NO_CONTEXT.equals(context))EGL14.eglDestroyContext(display,context);
        surface=EGL14.EGL_NO_SURFACE;context=EGL14.EGL_NO_CONTEXT;
    }
}
