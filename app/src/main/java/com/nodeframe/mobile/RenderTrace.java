package com.nodeframe.mobile;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Opt-in, process-local sampling. Only pass code-owned labels, enum names and numbers.
 * This class deliberately has no Android dependencies. No IO or report formatting
 * belongs on a render worker. Samples from a stopped or cleared session are ignored.
 */
final class RenderTrace {
    private RenderTrace() {}
    static final int FRAME_LIMIT = 420, EVENT_LIMIT = 480, CLIP_LIMIT = 92000;
    private static final int SERIES_LIMIT = 160, STAGE_LIMIT = 72;
    private static final ThreadLocal<Frame> context = new ThreadLocal<>();
    private static volatile Session active;
    private static volatile Session last;
    static volatile java.util.function.LongSupplier threadClock;
    private static long cpu() {
        java.util.function.LongSupplier clock=threadClock;
        return clock==null?0:clock.getAsLong();
    }

    static boolean recording() { return active != null; }
    static Session session() { return last; }
    static synchronized void start() {
        if (active != null) return;
        Session s = last;
        if (s == null) last = s = new Session();
        synchronized (s) {
            s.generation++;
            s.playEpoch++;
            s.since = System.nanoTime();
            active = s;
            s.add("recording.start");
        }
    }
    static synchronized void stop() {
        Session s = active;
        if (s == null) return;
        synchronized (s) {
            s.add("recording.stop");
            s.recorded += System.nanoTime() - s.since;
            active = null;
        }
    }
    static synchronized void clear() {
        boolean restart = recording();
        stop();
        last = null;
        if (restart) start();
    }

    static void event(String code) {
        Session s = active;
        if (s != null) synchronized (s) {
            if (active == s) s.add(code);
        }
    }
    static void error(String code, Throwable failure) {
        if (!recording()) return;
        StringBuilder line = new StringBuilder(code);
        for (int i=0; i<3 && failure!=null; i++, failure=failure.getCause()) {
            line.append(' ').append(failure.getClass().getSimpleName());
            // Only app code, never source filenames, exception messages, or script text.
            for (StackTraceElement site : failure.getStackTrace()) {
                String c = site.getClassName();
                if (c.startsWith("com.nodeframe.mobile.")) {
                    line.append('@').append(c.substring(c.lastIndexOf('.')+1))
                            .append('.').append(site.getMethodName()).append('#').append(site.getLineNumber());
                    break;
                }
            }
        }
        event(line.toString());
    }
    static void metric(String key,long start,long frame) {
        Session s=active;
        if(s==null || start==0 || start<s.since) return;
        long now=System.nanoTime();
        synchronized(s) {
            if(s==active && start>=s.since) s.series(s.times,key).add(now-start,frame,false);
        }
    }
    static void playBoundary() {
        Session s = active;
        if (s != null) synchronized (s) { s.playEpoch++; }
    }
    static long tick() { return recording() ? System.nanoTime() : 0; }
    static Frame begin(String mode, long index, int width, int height, double fps) {
        Session s = active;
        if (s == null) return null;
        Frame f = new Frame(s, mode, index, width, height, fps, context.get());
        context.set(f);
        return f;
    }
    static void end(Frame f, String path) {
        if (f == null) return;
        f.finish = System.nanoTime();
        if(f.cpuStart>0)f.put("workerCPU",cpu()-f.cpuStart);
        if (f.parent == null) context.remove(); else context.set(f.parent);
        f.parent = null;
        if (path.equals("cancelled")) {
            synchronized (f.owner) {
                if (f.owner.owns(f)) f.owner.add(f.mode + ".cancelled #" + f.index);
            }
            return;
        }
        f.path = f.cached && !path.equals("error")?"cached":path;
        f.owner.accept(f);
    }
    static void delivery(Frame f, boolean accepted) {
        if (f != null) f.owner.deliver(f, accepted);
    }
    static void span(String name, long start) {
        if (start == 0 || active == null) return;
        Frame f = context.get();
        if (f != null) f.put(name, System.nanoTime()-start);
    }
    static void flag(String label) {
        if (active == null) return;
        Frame f = context.get();
        if (f != null && f.flags.length()<140) f.flags.append(' ').append(label);
    }
    static void cacheHit() {
        if (active == null) return;
        Frame f=context.get();
        if(f!=null) f.cached=true;
    }
    static void operator(String name) {
        if(active==null)return;
        Frame f=context.get();
        if(f!=null && (f.mode.startsWith("graph") || f.mode.equals("card"))) f.tag(name);
    }
    static void effect(String name, long start) {
        if (start == 0 || active == null) return;
        Frame f = context.get();
        if (f == null) return;
        f.put("fx."+name, System.nanoTime()-start);
        f.tag(name);
    }

    // A node's own elapsed time excludes recursive picture inputs.
    static Node node(String name) {
        if (active == null) return null;
        Frame f = context.get();
        return f == null ? null : new Node(f, name);
    }
    static final class Node implements AutoCloseable {
        final Frame frame;
        final Node parent;
        final long start;
        String name;
        long inputs;
        Node(Frame f, String id) {
            name=id; frame=f; parent=f.node; f.node=this; start=System.nanoTime();
        }
        @Override public void close() {
            long time=System.nanoTime()-start;
            if (parent!=null) parent.inputs+=time;
            frame.node=parent;
            frame.put("node."+name, time-inputs);
        }
    }

    static final class Frame {
        final Session owner;
        final int generation, epoch;
        final String mode;
        final long index, start = System.nanoTime();
        final long cpuStart=cpu();
        boolean cached;
        final double fps;
        int width, height;
        Frame parent;
        Node node;
        String path;
        long finish, ui=-1, waiting;
        String disposition="";
        final StringBuilder stack = new StringBuilder(), flags = new StringBuilder();
        final Map<String,Long> stages = new LinkedHashMap<>();
        Frame(Session s,String mode,long index,int w,int h,double rate,Frame parent) {
            this.owner=s; this.mode=mode; this.index=index; this.parent=parent;
            generation=s.generation; epoch=s.playEpoch;
            width=w; height=h; fps=rate;
        }
        void size(int w,int h) { width=w; height=h; }
        void queued(long submitted) {
            if (submitted!=0 && submitted>=owner.since) waiting=Math.max(0,start-submitted);
        }
        void put(String key,long elapsed) {
            if (stages.size()>=STAGE_LIMIT && !stages.containsKey(key)) key="other";
            Long old=stages.get(key);
            stages.put(key, Math.max(0,elapsed)+(old==null?0:old));
        }
        void tag(String name) {
            if(stack.length()<100){
                if(stack.length()>0)stack.append('+');
                stack.append(name);
            }else if(stack.charAt(stack.length()-1)!='~')stack.append('~');
        }
        long elapsed() { return finish-start; }
        boolean slow() { return fps>0 && elapsed()*fps>1e9; }
        String group() {
            if (stack.length()>0) return stack.toString();
            if (path.equals("cached") || path.equals("reuse") || path.equals("error")) return "-";
            if (mode.startsWith("graph") || mode.equals("card")) return "graph";
            return "no-FX";
        }
        String descriptor() {
            return mode+"/"+path+" "+width+"x"+height+"@"+Math.round(fps)+" "+group();
        }
        String describe() { return describe(ui,disposition); }
        String describe(long ui, String disposition) {
            StringBuilder b=new StringBuilder().append('+').append((start-owner.origin)/1000000)
                    .append(" #").append(index).append(' ').append(descriptor()).append(" =")
                    .append(ms(elapsed())).append(slow()?"!":"");
            if (waiting>0) b.append(" queue=").append(ms(waiting));
            if (ui>=0) b.append(" ui=").append(ms(ui)).append(disposition);
            b.append(flags);
            for (Map.Entry<String,Long> e:stages.entrySet())
                b.append(' ').append(e.getKey()).append('=').append(ms(e.getValue()));
            return b.toString();
        }
    }

    static String ms(long ns) {
        long units=Math.round(ns/10000d);
        return units/100+"."+(units%100<10?"0":"")+units%100;
    }
    private static final class Series {
        long total, max, at=-1, count, over;
        final long[] sample=new long[256];
        void add(long duration,long frame,boolean late) {
            sample[(int)(count%256)]=duration;
            count++; total+=duration;
            if (duration>=max) { max=duration; at=frame; }
            if (late) over++;
        }
        Summary summary(String name) {
            return new Summary(name,count,total,max,at,over,Arrays.copyOf(sample,(int)Math.min(256,count)));
        }
    }
    record Summary(String name,long count,long total,long max,long at,long over,long[] sample) {
        long p95() {
            Arrays.sort(sample);
            return sample[(sample.length*95-1)/100];
        }
        String line() {
            return name+"  n="+count+" avg="+ms(total/count)+" p95="+ms(p95())
                    +" max="+ms(max)+(at>=0?" #"+at:"")+(over>0?" over="+over:"");
        }
    }
    // Aggregate cadence includes every project in the recording. Keep the last eight
    // Play presses separate, so a 14 fps composition and a 30 fps clip can be compared.
    private static final class Playback {
        final int epoch;
        final long target;
        long frames, direct, cached, gaps, intervals, elapsed;
        Playback(Frame first) {
            epoch = first.epoch;
            target = Math.round(first.fps);
        }
        String describe() {
            String cadence = elapsed > 0 ? Math.round(1e10 * intervals / elapsed) / 10d + " fps" : "pending";
            return "Play " + epoch + " @" + target + " · UI " + cadence + " · accepted=" + frames
                    + " direct=" + direct + " cached=" + cached + " gaps=" + gaps;
        }
    }

    static final class Session {
        final long origin=System.nanoTime();
        volatile long since;
        volatile int generation, playEpoch;
        private long recorded, events, frames, late, stale, gaps, accepted, lastFrame, lastUi;
        private int lastEpoch=-1;
        private Frame worst;
        private final ArrayDeque<String> actions=new ArrayDeque<>();
        private final ArrayDeque<Playback> plays=new ArrayDeque<>();
        private final ArrayDeque<Frame> recent=new ArrayDeque<>();
        private final Map<String,Series> groups=new LinkedHashMap<>(), times=new LinkedHashMap<>();
        void add(String text) {
            if (actions.size()>=EVENT_LIMIT) actions.removeFirst();
            events++;
            actions.addLast("+"+((System.nanoTime()-origin)/1000000)+" "+
                    (text.length()>260?text.substring(0,260):text));
        }
        private Series series(Map<String,Series> table, String key) {
            if (table.size()>=SERIES_LIMIT && !table.containsKey(key)) key="other";
            return table.computeIfAbsent(key,k->new Series());
        }
        boolean owns(Frame f) { return active==this && generation==f.generation; }
        synchronized void accept(Frame f) {
            if (!owns(f)) return;
            frames++;
            if (f.slow()) late++;
            if (recent.size()>=FRAME_LIMIT) recent.removeFirst();
            recent.addLast(f);
            if (worst==null || f.elapsed()>worst.elapsed()) worst=f;
            series(groups,f.descriptor()).add(f.elapsed(),f.index,f.slow());
            if (f.waiting>0) series(times,f.mode+".queue").add(f.waiting,f.index,false);
            for (Map.Entry<String,Long> p:f.stages.entrySet())
                series(times,f.mode+"."+p.getKey()).add(p.getValue(),f.index,false);
        }
        synchronized void deliver(Frame f,boolean used) {
            if (!owns(f) || f.ui>=0) return;
            long now=System.nanoTime();
            f.ui=now-f.finish;
            f.disposition=used?"":" stale";
            if (!used) { stale++; return; }
            accepted++;
            series(times,f.mode+".ui").add(f.ui,f.index,false);
            series(times,f.mode+".requestToUI").add(f.waiting+f.elapsed()+f.ui,f.index,false);
            if (f.mode.equals("play")) {
                if (plays.isEmpty() || plays.getLast().epoch != f.epoch) {
                    if (plays.size() == 8) plays.removeFirst();
                    plays.addLast(new Playback(f));
                }
                Playback play = plays.getLast();
                play.frames++;
                if ("direct".equals(f.path)) play.direct++;
                if ("cached".equals(f.path)) play.cached++;
                if (lastEpoch==f.epoch && f.index>lastFrame) {
                    long gap=f.index-lastFrame-1;
                    gaps+=gap;
                    play.gaps+=gap;
                    play.intervals++;
                    play.elapsed+=now-lastUi;
                    series(times,"play.uiInterval").add(now-lastUi,f.index,false);
                }
                lastFrame=f.index; lastEpoch=f.epoch; lastUi=now;
            }
        }
        synchronized String counts() {
            return frames+" frames · "+events+" events · "+(recorded+
                    (active==this?System.nanoTime()-since:0))/1000000000+"s";
        }
        Snapshot snapshot() {
            Snapshot out=new Snapshot();
            synchronized (this) {
                out.overview=counts()+"\nOver budget "+late+" · UI accepted "+accepted+
                        " · stale "+stale+" · play frame gaps "+gaps;
                Series cadence=times.get("play.uiInterval");
                if(cadence!=null && cadence.total>0)out.overview+="\nTimeline UI cadence "+
                        Math.round(1e10*cadence.count/cadence.total)/10d+" fps";
                for (Playback play : plays) out.overview+="\n"+play.describe();
                if(worst!=null) out.worst=worst.describe();
                groups.forEach((k,v)->out.groups.add(v.summary(k)));
                times.forEach((k,v)->out.stages.add(v.summary(k)));
                out.events.addAll(actions);
                // After accept only delivery mutates a frame. Freeze those two fields.
                for(Frame f:recent) out.frames.add(new Line(f,f.ui,f.disposition));
            }
            out.groups.sort(Comparator.comparingLong(Summary::total).reversed());
            out.stages.sort(Comparator.comparingLong(Summary::total).reversed());
            return out;
        }
    }
    private record Line(Frame frame,long ui,String label) {}
    /** Keep the report structure and newest records when pasting into a small chat box. */
    static String forChat(String raw) {
        if(raw.length()<=12000)return raw;
        String[] parts=raw.split("(?m)(?=^-- (?:Longest|Frame groups|Stages, FX|Recent events|Recent frames))",6);
        int[] budget={1400,1250,2100,3250,1500,2100};
        StringBuilder compact=new StringBuilder();
        for(int i=0;i<parts.length;i++) {
            String part=parts[i];
            if(part.startsWith("-- Recent events") && part.length()>budget[i]){
                int skip=part.indexOf('\n',part.length()-budget[i]+60);
                if(skip>=0)part="-- Recent events --\n...\n"+part.substring(skip+1);
            }
            compact.append(Snapshot.limit(part,budget[i]));
        }
        return compact.toString();
    }
    static final class Snapshot {
        String overview="",worst="";
        final List<Summary> groups=new ArrayList<>(),stages=new ArrayList<>();
        final List<String> events=new ArrayList<>();
        private final List<Line> frames=new ArrayList<>();
        String breakdown(boolean effects) {
            StringBuilder b=new StringBuilder();
            for (Summary s:(effects?stages:groups)) b.append(s.line()).append('\n');
            return b.toString();
        }
        String frameLog(int limit) {
            StringBuilder b=new StringBuilder();
            for (int i=frames.size()-1;i>=0;i--) {
                Line l=frames.get(i);
                String line=l.frame.describe(l.ui,l.label);
                if (b.length()+line.length()+1>limit) { b.append("... older frames omitted\n"); break; }
                b.append(line).append('\n');
            }
            return b.toString();
        }
        String actionLog(int limit) {
            int start=events.size(),size=0;
            while(start>0 && (size+=events.get(start-1).length()+1)<=limit) start--;
            StringBuilder b=new StringBuilder(start==0?"":"... older events omitted\n");
            for(int i=start;i<events.size();i++) b.append(events.get(i)).append('\n');
            return b.toString();
        }
        private static String limit(String s,int cap) {
            if(s.length()<=cap)return s;
            int cut=s.lastIndexOf('\n',cap);
            return s.substring(0,cut<cap/3?cap:cut)+"\n... omitted\n";
        }
        String report(String device,boolean compact) {
            String header=device+"\n"+overview+"\nms wall time · ! > 1000/fps · p95 last 256 per row"
                    +"\nFrame # = project index. Time +ms from start. FX, nodes and stages overlap."
                    +"\nUI handoff, not screen scanout. GPU batches measured together. Gaps exclude seeks/loops."
                    +"\nworkerCPU = current thread only. No-FX = no timed effect executed. Cached frames and repeated output are separate."
                    +"\n-- Longest --\n"+worst+"\n-- Frame groups --\n";
            String groups=breakdown(false), stages=breakdown(true);
            if(compact) {groups=limit(groups,12000); stages=limit(stages,17500);}
            String first=header+groups+"\n-- Stages, FX and nodes --\n"+stages+
                    "\n-- Recent events --\n"+actionLog(compact?20000:Integer.MAX_VALUE)+
                    "\n-- Recent frames, newest first --\n";
            return first+frameLog(compact?Math.max(0,CLIP_LIMIT-first.length()-64):Integer.MAX_VALUE);
        }
    }
}
