package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Montage.Transition.*;

import android.content.Context;
import android.graphics.Bitmap;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class MontageCheck {
    private static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    private static void invalid(Runnable operation) {
        try { operation.run(); } catch (IllegalArgumentException accepted) { return; }
        throw new AssertionError("Invalid data was accepted");
    }
    private static Bitmap ink(int color) {
        Bitmap bitmap = Bitmap.createBitmap(24, 35, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    static void timing() throws Exception {
        Montage.Shot a = new Montage.Shot(0, 12, 3, .5, DISSOLVE, 4);
        Montage.Shot b = new Montage.Shot(4, 10, 0, 1, CUT, 0);
        Montage m = new Montage(a, b);
        check(m.frames == 18 && m.start(1) == 8 && m.overlap(0) == 4, "Length and overlap");
        check(m.sample(7, 0, 0).right() == -1 && m.sample(12, 0, 0).left() == 1, "Cut boundaries");
        check(m.sample(8, 0, 0).offsetB() == 0 && m.sample(11, 0, 0).offsetB() == 3, "Incoming time");
        check(m.sample(8, 0, 0).mix() == .2f && m.sample(11, 0, 0).mix() == .8f, "Crossfade weights");
        check(m.sample(100, 0, 0).offset() == 9 && m.sample(18, 1, 0).offset() == 0, "Hold and loop");
        check(m.sample(18, 2, 0) == null && m.sample(-1, 1, 0).offset() == 9, "Clear and wrap");
        check(m.replace(1, b.duration(3)).overlap(0) == 1, "Trim caps overlap");
        check(m.equals(Montage.parse(m.toJson())), "Round trip");
        check(a.reverse().reverse().equals(a) && a.reverse().source(11) == 3, "Reverse range");
        Montage split = m.split(0, 4);
        check(split.frames == 18 && split.shot(1).inFrame() == 5 && split.overlap(1) == 4, "Split continuity");
        check(split.move(0, 2).move(2, 0).equals(split), "Reorder both directions");
        invalid(() -> m.split(0, 11));
        invalid(() -> new Montage(a.duration(Integer.MAX_VALUE), b));
        invalid(() -> new Montage.Shot(0, 10, 0, Double.NaN, CUT, 0));
        invalid(() -> new Montage());
        invalid(() -> Montage.parse(new JSONArray()));
        for (String bad : new String[]{"[{\"port\":6,\"frames\":10}]","[{\"port\":0,\"frames\":1.1}]",
                "[{\"port\":0,\"frames\":3,\"transition\":\"X\"}]","[{\"port\":1,\"frames\":0}]"}) {
            JSONArray arr = new JSONArray(bad);
            invalid(() -> Montage.parse(arr));
        }
    }

    static void pixels() {
        Bitmap a = ink(0xffff0000), b = ink(0xff0000ff);
        for (Montage.Transition t : Montage.Transition.values()) {
            check(MontagePixels.blend(a,b,t,0,.1f) == a, "First frame " + t);
            if (t != CUT) check(MontagePixels.blend(a,b,t,1,.1f) == b, "Last frame " + t);
            Bitmap out = MontagePixels.blend(a,b,t,.5f,0);
            int top = out.getPixel(0,0), bottom = out.getPixel(23,34);
            switch (t) {
                case CUT -> check(top == 0xffff0000, "Cut");
                case DISSOLVE -> check(bottom == 0xff800080, "Purple fade");
                case WHITE -> check(top == -1, "Flash");
                case BLACK -> check(top == 0xff000000, "Black");
                case WIPE -> check(top == 0xff0000ff && bottom == 0xffff0000, "Horizontal wipe");
                case UP, PUSH -> check(top == 0xffff0000 && bottom == 0xff0000ff, "Slide " + t);
                case IRIS -> check(top == 0xffff0000 && out.getPixel(12,17) == 0xff0000ff, "Iris");
            }
        }
        check(MontagePixels.blend(ink(0x00ffffff), b, DISSOLVE,.5f,0).getPixel(1,1) == 0x800000ff, "Alpha fringe");
        check(a.getPixel(23,34) == 0xffff0000 && b.getPixel(12,0) == 0xff0000ff, "Read-only inputs");
    }

    static void editing() throws Exception {
        GraphDocument g = new GraphDocument();
        var a = g.add(CONSTANT, 0,0);
        var b = g.add(TOP_PARTICLES,0,100);
        var node = g.add(TOP_MONTAGE,250,0);
        check(g.connect(a.id,node.id,0), "Connect");
        check(!g.connect(g.add(MATH_CONSTANT,0,0).id,node.id,1), "Reject incompatible signal");
        g.setPreview(node.id);
        GraphHistory history = new GraphHistory(g);
        String before = g.toJson();
        MontageDraft draft = new MontageDraft(g,node.id);
        draft.assign(b.id,true,60);
        draft.seek(177);
        draft.split();
        check(draft.current().inFrame() == 27 && draft.edit().frames == 210,"Split");
        draft.move(-1);
        draft.remove();
        draft.history(false);
        check(draft.edit().size() == 3, "Undo deletion");
        draft.history(true);
        check(draft.edit().size() == 2 && g.toJson().equals(before),"Draft isolation");
        draft.applyTo(g);
        check(node.montage().frames == 177 && b.id.equals(node.input(1)), "Apply with new link");
        ProjectSettings oldLength = ProjectSettings.DEFAULT;
        ProjectSettings newLength = new ProjectSettings(1280,720,30,ProjectSettings.DurationUnit.FRAMES,"177");
        history.record(g.toJson(),null,oldLength,newLength);
        check(history.settingsForStep(false,newLength).equals(oldLength),"Undo duration");
        ProjectSettings unrelated = newLength.withResolution(720,720);
        check(history.settingsForStep(false,unrelated).equals(unrelated),"Preserve later manual changes");
        check(GraphDocument.fromJson(history.undo()).find(node.id).montage().frames == 150,"Undo transaction");
        check(history.settingsForStep(true,oldLength).equals(newLength),"Redo duration");
        check(GraphDocument.fromJson(history.redo()).find(node.id).montage().frames == 177,"Redo transaction");
        MontageDraft trims = new MontageDraft(g, node.id);
        trims.seek(60);
        trims.trim(true);
        check(trims.current().frames() == 90 && trims.current().inFrame() == 60 && trims.cursor == 0,"Trim head");
        trims.seek(14);
        trims.trim(false);
        check(trims.current().frames() == 15 && trims.current().source(14) == 74,"Trim tail inclusive");
        var clone = g.duplicate(node.id,0,0);
        check(node.montage().equals(clone.montage()) && b.id.equals(clone.input(1)), "Duplicate edit");
        clone.resetParameters();
        check(!clone.montage().equals(node.montage()), "Reset clone");
        var built = new MontageProject(List.of(
                new MontageProject.Item("content://files/one","movie.mp4",true,70,1080,1920),
                new MontageProject.Item("content://files/two","image.jpg",false,90,1920,1080)),30);
        String portable = TextProject.write("Test",built.montage.id,built.document,built.settings);
        var imported = TextProject.read(portable);
        check(imported.settings.height == 1920 && imported.settings.width == 1080
                && imported.settings.durationFrames() == 160, "Auto project");
        check(imported.document.resolvePreview().available() && imported.document.find(built.montage.id)
                .montage().equals(built.montage.montage()), "Portable media edit");
        JSONObject broken = new JSONObject(portable);
        broken.getJSONObject("graph").getJSONArray("nodes").getJSONObject(0).put("clips", new JSONArray());
        invalid(() -> TextProject.read(broken.toString()));
    }

    static void clocks() throws Exception {
        GraphDocument g = new GraphDocument();
        var movie = g.add(VIDEO, 1,2);
        movie.uri = "content://test";
        var edit = g.add(TOP_MONTAGE,3,4);
        g.connect(movie.id, edit.id, 5);
        g.connect(g.add(DEVICE_IN,0,0).id,edit.id,1);
        edit.setMontage(new Montage(new Montage.Shot(5,8,2,1,DISSOLVE,2),
                new Montage.Shot(5,8,14,-1,CUT,0)));
        TopProgram p = TopProgram.compile(g,edit.id);
        check(p.animated && !p.root.frameInvariant && !p.liveInput, "Dynamic, skips unused camera");
        List<Long> times = new ArrayList<>();
        try (var session = new TopProgram.Session(new Context(), true,
                (uri,ms,w,h) -> { times.add(ms); return ink(0xff000000 | (int)ms); }, true)) {
            for (int f : new int[]{0,6,7,8,13,5}) session.render(p,24,35,f*1000L/30,f,30);
            check(times.equals(List.of(66L,266L,466L,300L,433L,400L,233L,233L)), "Independent clocks " + times);
            times.clear();
            edit.setValue(3,1);
            session.render(TopProgram.compile(g,edit.id),24,35,200,6,30);
            check(times.equals(List.of(200L)), "Shared project clock " + times);
            times.clear();
            edit.setValue(3,0);
            edit.setMontage(new Montage(new Montage.Shot(5,9,4,0,CUT,0)));
            var frozen = TopProgram.compile(g, edit.id);
            Bitmap first = session.render(frozen,24,35,0,0,30);
            Bitmap last = session.render(frozen,24,35,200,6,30);
            check(first.sameAs(last) && times.equals(List.of(133L)), "Freeze reuses sample " + times);
        }
    }

    static void sixSources() throws Exception {
        GraphDocument graph = new GraphDocument();
        var edit = graph.add(TOP_MONTAGE, 400, 0);
        Montage.Shot[] shots = new Montage.Shot[7];
        for (int i = 0; i < 6; i++) {
            var movie = graph.add(VIDEO, 0, i * 140);
            movie.uri = "content://movies/" + i;
            graph.connect(movie.id,edit.id,i);
            shots[i] = new Montage.Shot(i, 5, i, 1, DISSOLVE, 2);
        }
        shots[6] = Montage.Shot.cut(0,5);
        edit.setMontage(new Montage(shots));
        TopProgram program = TopProgram.compile(graph,edit.id);
        var app = new Context();
        try (var idx = new IndexedExportVideo(app, () -> false);
             var session = new TopProgram.Session(app,true,idx,true)) {
            int calls = 0;
            for (int i = 0; i < edit.montage().frames; i++) {
                session.render(program,64,36,i*1000L/30,i,30);
                check(idx.stats().contains("fallbackSources=0"),"Reader slots exhausted at " + i);
                calls++;
            }
            check(calls == 23, "Six-source retiming");
            for (String source : new String[]{"a","b","c","d","e","f","a"}) {
                idx.beginPicture();
                check(idx.frame("content://movies/" + source, 0, 64,36) != null, "Reopen " + source);
            }
        }
    }
    static void example() throws Exception {
        String file = Files.readString(Path.of("../../examples/prism-cut.touchsensor.json"));
        TextProject project = TextProject.read(file);
        Montage edit = project.document.find("edit").montage();
        check(edit.frames == project.settings.durationFrames() && edit.frames == 240, "Demo length");
        var again = TextProject.read(TextProject.write(project.name,project.selectedNodeId,project.document,project.settings));
        TopProgram a = project.document.resolvePreview().program, b = again.document.resolvePreview().program;
        check(a != null && b != null && a.animated && !b.root.frameInvariant, "Animated demo");
        int[] hashes = new int[edit.frames], pixels = new int[112*112];
        try (var monitor = new TopProgram.Session(new Context());
             var normal = new TopProgram.Session(new Context(), true, null, false);
             var turbo = new TopProgram.Session(new Context(), true, null, true)) {
            for (int f = 0; f < edit.frames; f++) {
                long ms = f * 1000L / 30;
                Bitmap frame = normal.render(a,112,112,ms,f,30);
                check(frame.sameAs(turbo.render(b,112,112,ms,f,30)), "Turbo mismatch " + f);
                check(frame.sameAs(monitor.render(a,112,112,ms,f,30)), "Preview mismatch " + f);
                frame.getPixels(pixels,0,112,0,0,112,112);
                hashes[f] = Arrays.hashCode(pixels);
            }
            check(Arrays.stream(hashes).distinct().count() > 160,"Unexpected frozen scenes");
            for (int f : new int[]{5,75,36,60,178,117,239,4,0}) {
                turbo.render(b,112,112,f*1000L/30,f,30).getPixels(pixels,0,112,0,0,112,112);
                check(hashes[f] == Arrays.hashCode(pixels),"Seek " + f);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        timing(); pixels(); editing(); clocks(); sixSources(); example();
        System.out.println("PASS Montage: edit, clocks, alpha, 8 transitions, portable project and 240/240 preview/normal/Turbo frames");
    }
}
