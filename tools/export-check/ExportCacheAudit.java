package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

public final class ExportCacheAudit {
    public static void main(String[] args) throws Exception {
        Context context = new Context();
        GraphDocument graph = new GraphDocument();
        GraphDocument.Node constant = graph.add(GraphDocument.Type.CONSTANT, 0, 0);
        TopProgram program = TopProgram.compile(graph, constant.id);
        TopProgram.Session export = new TopProgram.Session(context, false, null, true);
        TopProgram.Session preview = new TopProgram.Session(context);
        Bitmap first = export.render(program, 24, 16, 0);
        check(export.render(program, 24, 16, 33) == first, "static graph bitmap reused");
        check(preview.render(program, 24, 16, 0) != preview.render(program, 24, 16, 33), "preview cache opt-in only");
        Bitmap larger = export.render(program, 36, 20, 66);
        check(larger != first && larger.getWidth() == 36 && larger.getHeight() == 20, "changes size without reducing resolution");
        check(export.render(program, 36, 20, 1) == larger, "seek keeps known constant content");

        GraphDocument.Node math = graph.add(GraphDocument.Type.LFO, 0, 0);
        check(graph.bindParameter(constant.id, 0, math.id, "chan1"), "bind oscillator");
        TopProgram bound = TopProgram.compile(graph, constant.id);
        check(!bound.root.frameInvariant, "animated bindings opt out");
        Bitmap a = export.render(bound, 24, 16, 0);
        Bitmap b = export.render(bound, 24, 16, 250);
        check(a != b && a.getPixel(0,0) != b.getPixel(0,0), "animated pixel value updates");

        GraphDocument.Node noise = graph.add(GraphDocument.Type.NOISE, 0, 0);
        noise.setValue(2, 0f);
        GraphDocument.Node slope = graph.add(GraphDocument.Type.SLOPE, 0, 0);
        GraphDocument.Node cache = graph.add(GraphDocument.Type.CACHE, 0, 0);
        check(graph.connect(noise.id, slope.id) && graph.connect(slope.id, cache.id), "build mixed graph");
        TopProgram mixed = TopProgram.compile(graph, cache.id);
        TopProgram.Session mixedExport = new TopProgram.Session(context, false, null, true);
        Bitmap mixedStart = mixedExport.render(mixed, 48, 32, 0);
        check(mixedExport.render(mixed, 48, 32, 33) == mixedStart, "static upstream slope reused in temporal graph");
        Map<?, ?> cached = (Map<?, ?>) field(field(mixedExport, "staticFrames"), "frames");
        check(cached.size() == 1 && ((TopProgram.Operation) cached.keySet().iterator().next()).id.equals(slope.id),
                "only boundary cached, not expensive internal branch image");
        Map<?, ?> histories = (Map<?, ?>) field(mixedExport, "histories");
        check(((List<?>) histories.values().iterator().next()).size() == 2, "temporal state still advances with retained child");

        GraphDocument.Node video = graph.add(GraphDocument.Type.VIDEO, 0, 0);
        video.uri = "content://sample.mp4";
        video.setValue(0, 2);
        check(TopProgram.compile(graph, video.id).root.frameInvariant, "fixed media index qualifies");
        video.setValue(0, 1);
        check(!TopProgram.compile(graph, video.id).root.frameInvariant, "sequential media keeps per-frame state");
        GraphDocument.Node shader = graph.add(GraphDocument.Type.GLSL, 0, 0);
        shader.text = "using uTime";
        check(!TopProgram.compile(graph, shader.id).root.frameInvariant, "time-dependent shader not cached");
        shader.setValue(2, 0);
        check(TopProgram.compile(graph, shader.id).root.frameInvariant, "shader time fixed at zero qualifies");

        int[] reads = {0};
        TopProgram.Session decoder = new TopProgram.Session(context, false, (source, ms, w, h) -> {
            reads[0]++;
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }, true);
        Method read = TopProgram.Session.class.getDeclaredMethod("readVideoFrame", String.class, long.class,
                int.class, int.class, boolean.class);
        read.setAccessible(true);
        decoder.render(program, 24, 16, 0);
        Bitmap before = (Bitmap) read.invoke(decoder, video.uri, 400L, 24, 16, true);
        decoder.render(program, 24, 16, 33);
        check(read.invoke(decoder, video.uri, 400L, 24, 16, true) == before && reads[0] == 1,
                "interpolation/held exact read key survives export frame boundary");
        check(read.invoke(decoder, video.uri, 401L, 24, 16, true) != before && reads[0] == 2,
                "different source time is not conflated");
        decoder.render(program, 26, 18, 66);
        Bitmap resized = (Bitmap) read.invoke(decoder, video.uri, 400L, 26, 18, true);
        check(resized.getWidth() == 26 && reads[0] == 3, "video source dimensions retained");
        EngineOptions original=EngineOptions.current;
        EngineOptions.current=new EngineOptions(EngineOptions.AUTO,EngineOptions.AUTO,2,false);
        try (IndexedExportVideo index = new IndexedExportVideo(context,()->false);
                TopProgram.Session monitor=TopProgram.Session.monitor(context,index);
                TopProgram.Session cards=TopProgram.Session.monitor(context,null)){
            for (TopProgram.Session player : new TopProgram.Session[]{monitor,cards}) {
                Bitmap plate = player.render(program, 64, 48, 0);
                check(plate == player.render(program,64,48,33),"unchanged monitor branch");
                check(player.render(bound,64,48,0).getPixel(0,0)!=player.render(bound,64,48,250).getPixel(0,0),"live monitor binding");
                player.render(mixed,64,48,0);
                player.render(mixed,64,48,33);
                Map<?,?> state=(Map<?,?>)field(player,"histories");
                check(((List<?>)state.values().iterator().next()).size()==2,"monitor history advances");
                check(player.render(program,96,48,66).getWidth()==96,"monitor size");
            }
        } finally {EngineOptions.current=original;}
        System.out.println("PASS Nodes output and card previews retain static branches, update live bindings and advance history");
        System.out.println("PASS export cache boundaries, history, animated bindings, resolution, source key and preview isolation");
    }

    private static Object field(Object host, String name) throws ReflectiveOperationException {
        Field field = host.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(host);
    }

    private static void check(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
