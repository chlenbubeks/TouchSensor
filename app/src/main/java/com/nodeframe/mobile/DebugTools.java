package com.nodeframe.mobile;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.AtomicFile;
import android.view.MotionEvent;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Android integration is deliberately separate from the frame timers. */
final class DebugTools implements Application.ActivityLifecycleCallbacks {
    private static final ScheduledExecutorService io=Executors.newSingleThreadScheduledExecutor(
            job -> new Thread(job,"TouchSensor-diagnostics"));
    private static ScheduledFuture<?> sampler;
    private static volatile String screen="";
    private static int samples;
    static void install(Application app) {
        RenderTrace.threadClock=android.os.Debug::threadCpuTimeNanos;
        app.registerActivityLifecycleCallbacks(new DebugTools());
    }
    private static AtomicFile log(Context app) {
        return new AtomicFile(new File(app.getNoBackupFilesDir(),"performance-last.txt"));
    }
    static void async(Runnable job) { io.execute(job); }
    static String previous(Context app) {
        try { return new String(log(app).readFully(),StandardCharsets.UTF_8); }
        catch (IOException|RuntimeException unavailable) { return ""; }
    }
    private static void persist(Context app,RenderTrace.Session session) {
        if(session==null || session!=RenderTrace.session())return;
        try {
            byte[] bytes=session.snapshot().report(device(app),true).getBytes(StandardCharsets.UTF_8);
            if(session!=RenderTrace.session())return;
            AtomicFile file=log(app);
            FileOutputStream stream=file.startWrite();
            try {
                stream.write(bytes);
                file.finishWrite(stream);
            } catch(IOException|RuntimeException failure) {
                file.failWrite(stream);
                throw failure;
            }
        } catch(IOException|RuntimeException failed) { RenderTrace.error("diagnostic.persist",failed); }
    }
    static void clear(Context app) {
        boolean running=RenderTrace.recording();
        stop(app,false);
        RenderTrace.clear();
        async(()->log(app).delete());
        if(running)start(app);
    }
    static void start(Context app) {
        if(RenderTrace.recording())return;
        if(RenderTrace.session()==null) async(()->log(app).delete());
        RenderTrace.start();
        RenderTrace.event("environment "+screen+" "+engine());
        samples=0;
        sampler=io.scheduleWithFixedDelay(()->{
            try {
                RenderTrace.event("resources "+resources(app));
                if(++samples%4==0) persist(app,RenderTrace.session());
            } catch(RuntimeException ex) { RenderTrace.error("diagnostic.sample",ex); }
        },0,5,TimeUnit.SECONDS);
    }
    static void stop(Context app,boolean save) {
        if(sampler!=null) { sampler.cancel(false); sampler=null; }
        RenderTrace.Session s=RenderTrace.session();
        RenderTrace.stop();
        if(save)async(()->persist(app,s));
    }
    static String engine() {
        EngineOptions e=EngineOptions.current;
        return "engine="+new String[]{"Auto","FP16","CPU"}[e.mode]+" decoder="+
                new String[]{"Auto","Android","FFmpeg"}[e.decoder]+" directVideo="+EngineOptions.directVideo+
                " surfaceFX="+e.surfaces+" gpu="+(EngineOptions.gpu.isEmpty()?"unknown":EngineOptions.gpu);
    }
    private static String resources(Context app) {
        Runtime j=Runtime.getRuntime();
        String thermal="n/a", power="n/a";
        try {
            PowerManager pm=app.getSystemService(PowerManager.class);
            if(pm!=null){
                power=String.valueOf(pm.isPowerSaveMode());
                if(Build.VERSION.SDK_INT>=29) {
                    int state=pm.getCurrentThermalStatus();
                    String[] levels={"none","light","moderate","severe","critical","emergency","shutdown"};
                    if(state>=0 && state<levels.length)thermal=levels[state];
                }
            }
        }catch(RuntimeException ignored){}
        return "thermal="+thermal+" powerSave="+power+
                " heapMiB="+((j.totalMemory()-j.freeMemory())>>20)+"/"+(j.maxMemory()>>20)+
                " cacheMiB="+(EngineOptions.Frames.bytes()>>20)+"/"+(EngineOptions.Frames.budget()>>20);
    }
    static String device(Context app) {
        String soc=Build.HARDWARE;
        if(Build.VERSION.SDK_INT>=31)soc=Build.SOC_MANUFACTURER+" "+Build.SOC_MODEL+" ("+soc+")";
        String ram="";
        try {
            ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
            app.getSystemService(ActivityManager.class).getMemoryInfo(info);
            ram=" RAM available/total MiB="+(info.availMem>>20)+"/"+(info.totalMem>>20);
        }catch(RuntimeException ignored){}
        return "TouchSensor "+app.getString(R.string.build_version)+" · on-device debug\n"+
                Build.MANUFACTURER+" "+Build.MODEL+" · Android "+Build.VERSION.RELEASE+" API "+Build.VERSION.SDK_INT+
                "\nSoC "+soc+" · cores="+Runtime.getRuntime().availableProcessors()+ram+
                "\n"+screen+"\n"+engine()+"\n"+resources(app)+
                "\nProcess totals · direct="+EngineOptions.directFrames.get()+" gpuPasses="+EngineOptions.gpuPasses.get()+
                " native="+EngineOptions.nativePasses.get()+" software="+EngineOptions.softwareFrames.get()+
                " cacheHits="+EngineOptions.cacheHits.get();
    }
    // No view labels, tap coordinates, key presses or accessibility permissions.
    static final class Gesture {
        float x,y;
        int pointers;
        boolean moved;
        void observe(MotionEvent event) {
            if(!RenderTrace.recording())return;
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN) {
                x=event.getX(); y=event.getY(); pointers=1; moved=false;
            } else {
                pointers=Math.max(pointers,event.getPointerCount());
                moved|=Math.abs(event.getX()-x)+Math.abs(event.getY()-y)>22;
                if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
                    long elapsed=event.getEventTime()-event.getDownTime();
                    RenderTrace.event("input."+(action==MotionEvent.ACTION_CANCEL?"cancel":pointers>1?"multi":
                            moved?"drag":elapsed>500?"hold":"tap")+" "+elapsed+"ms");
                }
            }
        }
    }

    // Call sites identify the tool that opened an inspector, even when the inspector
    // title is a private filename. This is run at discrete actions, never at draw time.
    static void action(String kind) {
        if(!RenderTrace.recording())return;
        StringBuilder out=new StringBuilder(kind);
        int count=0;
        for(StackTraceElement s:new Throwable().getStackTrace()){
            String c=s.getClassName();
            if(!c.startsWith("com.nodeframe.mobile.") || c.equals(DebugTools.class.getName()) ||
                    c.contains("$$") || s.getMethodName().startsWith("access$")) continue;
            out.append(' ').append(c.substring(c.lastIndexOf('.')+1)).append('.')
                    .append(s.getMethodName()).append('#').append(s.getLineNumber());
            if(++count==3)break;
        }
        RenderTrace.event(out.toString());
    }
    private static String page(Activity a){return a instanceof BenchmarkActivity?"benchmark":a instanceof TimelineActivity?"timeline":"studio";}
    @Override public void onActivityCreated(Activity a,Bundle state){RenderTrace.event(page(a)+".created");}
    @Override public void onActivityStarted(Activity a){RenderTrace.event(page(a)+".started");}
    @Override public void onActivityResumed(Activity a){
        try {
            android.util.DisplayMetrics dm=a.getResources().getDisplayMetrics();
            screen="display="+dm.widthPixels+"x"+dm.heightPixels+" "+
                    Math.round(a.getWindowManager().getDefaultDisplay().getRefreshRate())+"Hz";
        }catch(RuntimeException ignored){}
        if(RenderTrace.recording())RenderTrace.event(page(a)+".resumed "+screen);
    }
    @Override public void onActivityPaused(Activity a){RenderTrace.event(page(a)+".paused");}
    @Override public void onActivityStopped(Activity a){
        if(RenderTrace.recording()){
            RenderTrace.event(page(a)+".stopped");
            Context app=a.getApplicationContext();
            RenderTrace.Session s=RenderTrace.session();
            async(()->persist(app,s));
        }
    }
    @Override public void onActivityDestroyed(Activity a){RenderTrace.event(page(a)+".destroyed");}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle state){RenderTrace.event(page(a)+".saveState");}
}
