package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** A single renderer worker owns every graph and bitmap until a UI snapshot is requested. */
final class BenchRunner {
    private static final long SECOND=1_000_000_000L;
    private static final long LIMIT=3*SECOND;
    private final BenchReport report;
    private final BenchPlan plan;
    private final Context app;
    private final Monitor monitor;
    private final BooleanSupplier cancelled;
    private long started, deadline, lastPicture, lastThermal;
    private int thermal=-1;
    private BenchPattern patterns;

    record Progress(int number, BenchPlan.Test test, int frame, int total, long last,
                    long mean, int over, int thermal, int failures) {}

    interface Monitor {
        int thermal();
        default void copying(long bytes) {}
        void checkpoint(String line);
        void update(Progress progress, Bitmap borrowed);
    }

    BenchRunner(Context context,BenchReport report,Monitor monitor,BooleanSupplier cancelled) {
        app=context;
        this.report=report;
        plan=report.plan;
        this.monitor=monitor;
        this.cancelled=cancelled;
    }

    static String failure(Throwable cause) {
        StackTraceElement[] at=cause.getStackTrace();
        String origin=at.length==0?"":at[0].getClassName();
        return cause.getClass().getSimpleName()+(at.length==0?"":"@"+
                origin.substring(origin.lastIndexOf('.')+1)+"."+at[0].getMethodName()+"#"+at[0].getLineNumber());
    }

    private boolean stopped() {
        long now=System.nanoTime();
        if (cancelled.getAsBoolean()) report.reason="STOPPED";
        else if (now-started>=deadline) report.reason="TIME_LIMIT";
        else if (lastThermal==0 || now-lastThermal>=350_000_000L) {
            thermal=monitor.thermal();
            lastThermal=now;
            if (thermal>=3) report.reason="THERMAL";
        }
        return !"RUNNING".equals(report.reason);
    }

    void run() {
        started=System.nanoTime();
        boolean stress=plan.mode==BenchPlan.Mode.STRESS;
        deadline=(stress?BenchPlan.STRESS_SECONDS:
                plan.mode==BenchPlan.Mode.QUICK || plan.mode==BenchPlan.Mode.VIDEO?120:1800)*SECOND;
        RenderTrace.event("benchmark.start "+plan.mode);
        try (EngineOptions.Scope ignored=EngineOptions.current.applyToWorker()) {
            if (stopped()) return;
            monitor.checkpoint("> test inputs");
            patterns=plan.input==null?new BenchPattern(plan.width,plan.height):new BenchPattern();
            int pass=0;
            do {
                for (BenchPlan.Test test:plan.cases) {
                    if (stopped()) return;
                    if (plan.input!=null && test.group()!=BenchPlan.Group.SOURCE && !patterns.ready()) {
                        report.reason="SOURCE_FAILED";
                        return;
                    }
                    runOne(new BenchReport.Row(test,++pass,plan.samples(test)));
                }
            } while (stress);
            if ("RUNNING".equals(report.reason))
                report.reason=plan.input!=null && report.frames==0?"SOURCE_FAILED":"COMPLETE";
        } catch (OutOfMemoryError memory) {
            report.reason="MEMORY";
        } catch (RuntimeException | LinkageError unexpected) {
            report.reason="ERROR "+failure(unexpected);
        } finally {
            patterns=null;
            report.elapsed=System.nanoTime()-started;
            RenderTrace.event("benchmark.end "+report.reason+" cases="+report.rows.size());
        }
    }

    // The two bundled charts are known to move across these scan lines. Sample outside timing.
    static int fingerprint(Bitmap bitmap){
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        int[] samples=new int[w*6];
        for(int i=0;i<6;i++) bitmap.getPixels(samples,i*w,w,0,h*(i+1)/7,w,1);
        return java.util.Arrays.hashCode(samples);
    }

    private void runOne(BenchReport.Row row) {
        long begin=System.nanoTime();
        monitor.checkpoint("> "+row.number+" "+row.scene.key()+" "+row.scene.name());
        monitor.update(progress(row,0),null);
        RenderTrace.event("benchmark.case "+row.scene.key());
        long gpu=EngineOptions.gpuPasses.get(), nativeOps=EngineOptions.nativePasses.get(),
                cache=EngineOptions.cacheHits.get(), software=EngineOptions.softwareFrames.get();
        try (BenchScene scene=new BenchScene(app,plan,row.scene,patterns,cancelled)) {
            boolean source=row.scene.group()==BenchPlan.Group.SOURCE;
            if(row.scene.local()) {
                plan.input.stage(app,this::stopped,monitor::copying);
                if(stopped()) throw new CancellationException();
            }
            BenchPattern samples=source && !row.scene.export() && plan.mode!=BenchPlan.Mode.VIDEO
                    && row.number<=plan.cases.size()?new BenchPattern():null;
            long setup=System.nanoTime();
            scene.open();
            row.setup=System.nanoTime()-setup;
            int initial=0;
            for (int i=0;i<=row.timings.length;i++) {
                if (stopped()) {row.status=report.reason;break;}
                RenderTrace.Frame trace=RenderTrace.begin("bench",i,plan.width,plan.height,plan.target);
                Bitmap out=null;
                long ns;
                try {
                    RenderTrace.flag(row.scene.key());
                    long tick=System.nanoTime();
                    out=scene.frame(i);
                    ns=Math.max(1,System.nanoTime()-tick);
                    if (out==null || out.isRecycled() || out.getWidth()<1 || out.getHeight()<1) {
                        out=null;
                        throw new IOException("Empty render");
                    }
                } finally {
                    RenderTrace.end(trace,out==null?"error":"bitmap");
                }
                if (i==0) {
                    row.first=ns;
                    if (out.getWidth()!=plan.width || out.getHeight()!=plan.height)
                        row.note+=" output="+out.getWidth()+"x"+out.getHeight();
                } else row.add(ns,plan.target);
                long now=System.nanoTime();
                boolean last=i==row.timings.length;
                boolean limited=!last && (row.sum>=(source?15*SECOND:LIMIT) || row.first>8*SECOND);
                // Identical capture work on both preview paths. Keep only a bounded set for FX.
                if(samples!=null)samples.capture(out);
                if (row.scene.group()==BenchPlan.Group.VIDEO){
                    if(i==0)initial=fingerprint(out);
                    if(last && initial==fingerprint(out))row.status="ERROR stationaryVideo";
                }
                if (i==0 || last || limited || now-lastPicture>=65_000_000L) {
                    monitor.update(progress(row,ns),out);
                    lastPicture=now;
                }
                if (limited) {row.status="SLOW";break;}
            }
            if(samples!=null && row.count>0 && samples.ready())patterns=samples;
            row.note+=scene.decoderStats();
            if(row.status.equals("OK"))row.note+=scene.finish(row.count+1);
            row.mp4Wall=scene.mp4Wall();
        } catch (OutOfMemoryError memory) {
            patterns=null;
            report.reason=row.status="MEMORY";
        } catch (Exception | LinkageError err) {
            if (cancelled.getAsBoolean() || err instanceof CancellationException) {
                if ("RUNNING".equals(report.reason)) report.reason="STOPPED";
                row.status=report.reason;
            } else {
                row.status="ERROR "+failure(err);
                RenderTrace.error("benchmark.failed "+row.scene.key(),err);
            }
        }
        row.note+=" gpu="+(EngineOptions.gpuPasses.get()-gpu)+" native="+(EngineOptions.nativePasses.get()-nativeOps)+
                " cache="+(EngineOptions.cacheHits.get()-cache)+" software="+(EngineOptions.softwareFrames.get()-software)+
                " thermal="+thermal;
        report.add(row);
        monitor.checkpoint(row.line()+row.samples());
        // Give even very cheap cases a visible dwell. Delays and UI copies are never timed as render work.
        long hold=plan.mode==BenchPlan.Mode.STRESS?150:plan.mode==BenchPlan.Mode.QUICK?580:320;
        while (System.nanoTime()-begin<hold*1_000_000L && !stopped()) {
            try {Thread.sleep(20);}
            catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                report.reason="STOPPED";
                break;
            }
        }
    }

    private Progress progress(BenchReport.Row row,long last) {
        return new Progress(row.number,row.scene,row.count,row.timings.length,last,
                row.mean(),row.over,thermal,report.failures);
    }
}
