package com.nodeframe.mobile;

import static com.nodeframe.mobile.BenchPlan.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.graphics.Bitmap;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Verify the catalog, real effect paths, failure isolation and the recovery journal without a device. */
final class BenchCheck {
    private static BenchPlan all() { return new BenchPlan(Mode.ALL,160,90,30); }

    public static void main(String[] args) throws Exception {
        custom();
        catalog();
        geometry();
        stats();
        checkpoint();
        guard();
    }

    static void custom() throws Exception {
        String privateUri="content://test/secret-private-name.mov";
        byte[] data=new byte[1_300_099];
        new Random(173).nextBytes(data);
        File dir=Files.createTempDirectory("ts-src").toFile();
        android.content.Context ctx=new android.content.Context(){
            public File getCacheDir(){return dir;}
            public android.content.ContentResolver getContentResolver(){
                return new android.content.ContentResolver(privateUri,data);
            }
        };
        try {
            var input=new BenchInput(privateUri,new TemplateRange(1750,7200),BenchInput.Storage.COMPARE);
            var p=new BenchPlan(Mode.VIDEO,1280,720,30,input);
            ok(input.start==53 && input.length==120,"start and cap");
            ok(p.cases.size()==4 && p.cases.get(1).local() && p.cases.get(2).local()
                    && !p.cases.get(0).local() && !p.cases.get(3).local(),"compare order");
            BenchReport report=new BenchReport(p,"phone");
            int i=0;
            for(var t:p.cases){
                ok(t.export()==(i>=2) && p.samples(t)==119,"same clip and sample count");
                var row=new BenchReport.Row(t,++i,p.samples(t));
                row.add(5000000,30);
                report.add(row);
            }
            List<Long> events=new ArrayList<>();
            input.stage(ctx,()->false,events::add);
            input.stage(ctx,()->false,n->{throw new AssertionError("copied twice");});
            ok(input.localReady() && !events.isEmpty(),"no copy progress");
            File copy=BenchMedia.file(ctx,android.net.Uri.parse(BenchMedia.PERSONAL));
            ok(Arrays.equals(data,Files.readAllBytes(copy.toPath())),"copy must be bit-exact");
            ok(!report.full().contains("secret") && report.summary().contains("copyBytes="+data.length)
                && report.summary().contains("SOURCE/3") && report.summary().contains("SOURCE/2")
                && !report.summary().contains("1024x576"),"private report");
            BenchMedia.clean(ctx);
            ok(!copy.exists(),"cache leaked after finish");
            var shortInput=new BenchInput(privateUri,new TemplateRange(3000,3070),BenchInput.Storage.LOCAL);
            p=new BenchPlan(Mode.ALL,320,180,30,shortInput);
            ok(p.cases.size()==all().cases.size() && p.cases.get(0).local() && p.cases.get(1).export(),
                    "single source coverage");
            ok(p.samples(p.cases.get(0))==1 && p.samples(p.cases.get(5))==1,"short video cap");
            var stop=new AtomicBoolean();
            try {
                shortInput.stage(ctx,stop::get,n->{if(n>0)stop.set(true);});
                throw new AssertionError("ignored cancellation");
            } catch(java.util.concurrent.CancellationException expected) {
                ok(!copy.exists() && !shortInput.localReady(),"partial file survived");
            }
            for(var codec:ExportSettings.Codec.values()){
                var encoded=new BenchInput(privateUri,new TemplateRange(100,300),BenchInput.Storage.COMPARE,codec);
                var paired=new BenchPlan(Mode.VIDEO,640,360,30,encoded);
                ok(paired.cases.size()==6 && paired.cases.stream().filter(Test::encoded).count()==2
                      && paired.cases.get(4).export() && !paired.cases.get(4).local() && paired.cases.get(5).local()
                      && paired.samples(paired.cases.get(4))==5,"paired MP4 cases");
            }
            var raw=new BenchInput(privateUri,null,BenchInput.Storage.ORIGINAL);
            p=new BenchPlan(Mode.STRESS,320,180,30,raw);
            ok(p.cases.size()==8 && p.cases.stream().noneMatch(Test::local),"original must not stage");
            var bank=new BenchPattern();
            ok(!bank.ready(),"unexpected pattern fallback");
            Bitmap x=BenchPattern.draw(16,16,0), y=BenchPattern.draw(16,16,2);
            bank.capture(x); bank.capture(y);
            ok(bank.ready() && bank.frames[0]!=x && bank.frames[4].sameAs(x) && bank.other.sameAs(y),
                    "short video frame ownership");
        } finally {BenchMedia.clean(ctx); Files.delete(dir.toPath());}
        System.out.println("PASS selected range, preview/export pairing, private report, exact copy, cancellation, bounded FX frames");
    }

    static void catalog() throws Exception {
        BenchPlan plan=all();
        Set<String> keys=new HashSet<>();
        Set<GraphDocument.Type> nodes=EnumSet.of(IMAGE,VIDEO,OUTPUT);
        Map<Group,Integer> groups=new EnumMap<>(Group.class);
        BenchPattern input=new BenchPattern(plan.width,plan.height);
        ok(!input.frames[0].sameAs(input.frames[1]),"motion test pattern must change");
        int count=0;
        for (Test t:plan.cases) {
            ok(keys.add(t.key()),"duplicate "+t.key());
            ok(!t.label().isEmpty() && !t.name().isEmpty(),t.key());
            groups.merge(t.group(),1,Integer::sum);
            if(t.node()!=null)nodes.add(t.node());
            if(t.media()!=null || t.node()==GLSL || t.node()==TOP_GLSL_MULTI)continue;
            try(BenchScene scene=new BenchScene(FastPathCheck.context,plan,t,input,()->false)) {
                scene.open();
                for(int i=0;i<=t.frames(Mode.ALL);i++){
                    Bitmap image=scene.frame(i);
                    ok(image!=null && image.getWidth()>0 && image.getHeight()>0,t.key()+" frame "+i);
                }
                count++;
            }
        }
        for(GraphDocument.Type type:GraphDocument.Type.values()){
            if(type.category().isNumeric())continue;
            ok(nodes.contains(type)!=plan.excluded.contains(type.name()),"coverage "+type);
        }
        for(Mode mode:Mode.values())
            for(Test t:new BenchPlan(mode,640,360,60).cases)ok(keys.contains(t.key()),"mode coverage "+t.key());
        ok(groups.get(Group.GALLERY)==TimelineGraph.LIBRARY.length &&
           groups.get(Group.COMBO)==CutCombo.ALL.length &&
           groups.get(Group.IMPACT)==CutStyle.ALL.length &&
           groups.get(Group.LOOK)==TimelineLooks.EN.length &&
           groups.get(Group.GRAPHIC)==MotionClip.LIBRARY.length &&
           groups.get(Group.SCENE)==MotionScenes.ALL.length &&
           groups.get(Group.TRANSITION)==TimelineLooks.TRANS_EN.length+1,"incomplete preset collection");
        ok(count==keys.size()-6,"unexpected hardware exclusions");
        System.out.println("PASS benchmark "+keys.size()+" cases, "+count+" host scene paths "+groups);
    }

    static void geometry() throws Exception {
        Path assets=Path.of("../../app/src/main/assets/bench");
        for(String name:new String[]{"avc.mp4","hevc.mp4"})ok(Files.size(assets.resolve(name))>8192,name);
        GlbModel model=Geometry16Check.parse(Files.readAllBytes(assets.resolve("orbit.glb")));
        GraphDocument g=new GraphDocument();
        GraphDocument.Node node=g.add(GEO_GLB,0,0);
        GeoScene geo=model.scene(new GraphDocument.Step(node));
        ok(geo.meshes().get(0).surface.texture!=null && geo.meshes().get(0).triangleCount()==4096,"textured GLB");
        var step=new GraphDocument.Step(g.add(GEO_RENDER,0,0));
        Bitmap a=GeoRenderer.render(geo,step,320,180);
        node.setValue(3,47);
        Bitmap b=GeoRenderer.render(model.scene(new GraphDocument.Step(node)),step,320,180);
        ok(!a.sameAs(b),"rotating material");
        System.out.println("PASS benchmark 4096 textured triangles and both video fixtures");
    }

    static void stats() {
        BenchPlan p=all();
        BenchReport r=new BenchReport(p,"test");
        var row=new BenchReport.Row(p.cases.get(0),1,20);
        row.first=4_000_000_000L;
        for (int i=1;i<=20;i++)row.add(i*2_000_000L,30);
        ok(row.percentile(95)==38_000_000L && row.percentile(50)==20_000_000L,"rank");
        ok(row.over==4 && row.mean()==21_000_000L && Math.abs(row.fps()-47.619)<.01,"exclude first");
        r.add(row);
        var err=new BenchReport.Row(p.cases.get(1),2,5);
        err.status="ERROR sample";
        r.add(err);
        ok(r.failures==1 && r.frames==20 && r.worst().size()==1 && r.full().contains("p95=38.00")
                && r.full().contains("ERROR sample") && r.full().contains("unvisited "+(p.cases.size()-2)),"report");
        System.out.println("PASS first frame, p50, p95, render FPS, over budget, failed and omitted rows");
    }

    static void checkpoint() throws Exception {
        File dir=Files.createTempDirectory("ts-bench").toFile();
        try (BenchJournal log=new BenchJournal(dir)) {
            log.start("device"); log.append("> 1 STACK/0");
        }
        try (BenchJournal recovered=new BenchJournal(dir)) {
            ok(recovered.interrupted() && recovered.previous().contains("> 1 STACK/0"),"checkpoint");
            ok(recovered.finish("complete") && !recovered.interrupted(),"commit journal");
            ok(recovered.previous().equals("complete"),"saved report");
        }
        for(File f:Objects.requireNonNull(dir.listFiles()))Files.delete(f.toPath());
        Files.delete(dir.toPath());
        System.out.println("PASS interrupted scene recovery and report replacement");
    }

    static void guard(){
        BenchPlan plan=all();
        plan.cases.clear();
        plan.cases.add(new Test(Group.LOOK,99999,null,"bad scene"));
        plan.cases.add(new Test(Group.GALLERY,0,BLUR,"Blur"));
        plan.cases.add(new Test(Group.GALLERY,0,BLOOM,"Bloom"));
        AtomicBoolean stop=new AtomicBoolean();
        class Check implements BenchRunner.Monitor {
            int heat,seen;
            public int thermal(){return heat;}
            public void checkpoint(String label){}
            public void update(BenchRunner.Progress p, Bitmap b) {
                if(b!=null){seen++;if(p.frame()>=2)stop.set(true);}
            }
        }
        Check monitor=new Check();
        BenchReport report=new BenchReport(plan,"host");
        RenderTrace.start();
        try {
            new BenchRunner(FastPathCheck.context,report,monitor,stop::get).run();
            ok(RenderTrace.recording(),"must preserve existing debug recording");
        } finally { RenderTrace.stop(); }
        ok(report.failures==1 && report.rows.size()==2 && monitor.seen>=2 && report.reason.equals("STOPPED"),
                report.full());
        stop.set(false);
        monitor.heat=3;
        BenchReport hot=new BenchReport(plan,"host");
        new BenchRunner(FastPathCheck.context,hot,monitor,stop::get).run();
        ok(hot.rows.isEmpty() && hot.reason.equals("THERMAL"),"thermal cutout");
        System.out.println("PASS isolated scene error, warm frame, cancellation, optional diagnostics and thermal cutout");
    }
}
