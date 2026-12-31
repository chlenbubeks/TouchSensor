package com.nodeframe.mobile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Per-case frame timings only. There is no composite score or estimated display FPS. */
final class BenchReport {
    static String ms(long nanos) { return RenderTrace.ms(nanos); }
    static String one(double x) { return String.format(Locale.US,"%.1f",x); }
    static String clock(long nanos) {
        long seconds=nanos/1_000_000_000L;
        return String.format(Locale.US,"%d:%02d",seconds/60,seconds%60);
    }

    static final class Row {
        final BenchPlan.Test scene;
        final int number;
        final long[] timings;
        int count, over;
        long setup, first, sum, max, mp4Wall;
        String status="OK", note="";
        Row(BenchPlan.Test scene,int number,int samples) {
            this.scene=scene;
            this.number=number;
            timings=new long[samples];
        }

        void add(long ns,int target) {
            timings[count++]=ns;
            sum+=ns;
            max=Math.max(ns,max);
            if (ns*target>1_000_000_000L) over++;
        }
        long mean(){return count==0?0:sum/count;}
        double fps(){return sum==0?0:1e9*count/sum;}
        long percentile(int p) {
            if (count==0) return 0;
            long[] sorted=Arrays.copyOf(timings,count);
            Arrays.sort(sorted);
            return sorted[(count*p+99)/100-1];
        }

        String samples() {
            StringBuilder out=new StringBuilder();
            for(int i=0;i<count;i++)out.append(i==0?" frames=":",").append(ms(timings[i]));
            return out.toString();
        }

        String line() {
            return "#" + number + " " + scene.key() + (scene.node()==null || scene.group()==BenchPlan.Group.MONTAGE
                    ? " " + scene.name() : "") + " " + status +
                    " n="+count+"/"+timings.length+" setup="+ms(setup)+" first="+(first==0?"-":ms(first))+
                    (count==0?"":" avg="+ms(mean())+" p50="+ms(percentile(50))+" p95="+ms(percentile(95))+
                        " max="+ms(max)+" fps="+one(fps())+" over="+over) + note;
        }
    }

    final BenchPlan plan;
    final String header;
    final List<Row> rows=new ArrayList<>();
    private final StringBuilder details=new StringBuilder();
    private final Set<String> visited=new HashSet<>();
    int failures, limited, frames, over;
    long measured, elapsed;
    String reason="RUNNING";

    BenchReport(BenchPlan plan,String device) {
        this.plan=plan;
        header=device+"\nTouchSensor frame benchmark v2 · "+plan.mode+
                " · "+plan.width+"x"+plan.height+" · budget "+plan.target+" fps ("+one(1000./plan.target)+" ms)\n"+
                "Scenes in cycle="+plan.cases.size()+" · 30 fps scene clock · no audio · "+
                (plan.input==null?"AVC/HEVC source 1024x576\n":
                    "selected video "+plan.input.range()+" "+plan.input.storage+"\n"+
                    "SOURCE = Timeline preview or export frame render. Copy time separate. OS caches may be warm.\n"+
                    (plan.input.codec==null?"":"MP4 rows also encode via the segment encoder. mp4WallMs includes setup, preview updates and drain. Files checked then deleted.\n")+
                    (plan.mode==BenchPlan.Mode.VIDEO?"":"FX reuse up to 7 decoded frames. Video stack reads the clip.\n"))+
                "Wall includes setup, previews and pacing. Render times in ms exclude setup, preview copy and display.\n"+
                "First frame separate. Per-frame values follow frames=. fps = measured render throughput. p50/p95 nearest rank. over = above budget.\n"+
                "GPU/native/cache deltas include other active jobs. GEO uses the app's CPU rasterizer. Thermal = Android status (-1 unavailable).\n"+
                (plan.excluded.isEmpty()?"":"Excluded (external I/O or user plug-ins) "+plan.excluded+
                        "\nVIDEO, IMAGE and OUTPUT are exercised in scenes. No custom graphs or standalone audio/math.\n");
    }

    void add(Row row) {
        rows.add(row);
        visited.add(row.scene.key());
        frames+=row.count;
        over+=row.over;
        measured+=row.sum;
        if (row.status.startsWith("ERROR")) failures++;
        if (row.status.equals("SLOW")) limited++;
        details.append(row.line()).append(row.samples()).append('\n');
    }

    List<Row> worst() {
        List<Row> list=new ArrayList<>();
        for (Row r:rows) if (r.count>0) list.add(r);
        list.sort(Comparator.comparingLong(Row::mean).reversed());
        return list;
    }

    String summary() {
        StringBuilder out=new StringBuilder(header);
        out.append("Result ").append(reason).append(" · wall ").append(clock(elapsed))
                .append(" · visited ").append(visited.size()).append('/').append(plan.cases.size())
                .append(" · runs ").append(rows.size()).append(" · errors ").append(failures)
                .append(" · slow caps ").append(limited).append(" · unvisited ").append(plan.cases.size()-visited.size())
                .append("\nMeasured ").append(frames).append(" frames · over ").append(over)
                .append(" · render time ").append(ms(measured)).append(" ms\n");
        if(plan.input!=null && !plan.input.stats().isEmpty())out.append(plan.input.stats()).append('\n');
        if (failures>0 || limited>0 || rows.size()>0 && !"COMPLETE".equals(reason)) {
            out.append("\n-- Errors / partial --\n");
            int n=0;
            for (Row r:rows) if (!r.status.equals("OK") && n++<12) out.append(r.line()).append('\n');
        }
        out.append("\n-- Video and reference stacks --\n");
        for (Row r:rows) if (r.number<=plan.cases.size() &&
                (r.scene.group()==BenchPlan.Group.SOURCE || r.scene.group()==BenchPlan.Group.VIDEO ||
                 r.scene.group()==BenchPlan.Group.STACK || r.scene.node()==GraphDocument.Type.GEO_GLB)) out.append(r.line()).append('\n');
        out.append("\n-- Slowest by measured mean --\n");
        int n=0;
        for (Row row:worst()) {
            if (n++>=12) break;
            out.append(row.line()).append('\n');
        }
        return out.toString();
    }

    String full() {
        StringBuilder result=new StringBuilder(summary()).append("\n-- All results in order --\n").append(details);
        if (visited.size()!=plan.cases.size()) {
            result.append("\n-- Not reached --\n");
            for(BenchPlan.Test t:plan.cases) if(!visited.contains(t.key()))
                result.append(t.key()).append(" ").append(t.name()).append('\n');
        }
        return result.toString();
    }
}
