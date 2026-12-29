package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Random;

/** Actual timeline compositor and cache, with host implementations of decoding and Bitmap I/O. */
public final class PreviewRunCheck {
    static final long MB = PreviewProfile.MB;
    static File temp;

    static void sizes() {
        for (int[] dims : new int[][] {{1920,1080}, {1080,1920}, {1080,1080}, {854,480}, {2,2}}) {
            Timeline t = new Timeline("Quality", dims[0], dims[1], 60);
            t.add("solid", "layer", "", 0, 0, 120);
            String before = t.data.toString();
            for (int d : PreviewProfile.DIVISORS) {
                var p = PreviewProfile.make(t.settings(), 0, 0, d, 512, 512 * MB);
                double factor = d == 0 ? Math.min(1, 640d / Math.max(dims[0], dims[1])) : 1d / d;
                ok(p.width() == Math.max(1, Math.round(dims[0] * factor)), "width");
                ok(p.height() == Math.max(1, Math.round(dims[1] * factor)), "height");
                ok(p.length() == 120 && !p.limited() && before.equals(t.data.toString()), "document");
            }
        }
        var huge = new Timeline("Limit",8192,8192,30).settings();
        var p = PreviewProfile.make(huge, 0, 0, 1, 1, 128 * MB);
        ok(p.limited() && 64L * p.width() * p.height() <= 129 * MB, "heap limit");
        ok(PreviewProfile.divisor(77) == 0 && p.budget() == 512*MB, "preferences");
        ok(Arrays.equals(PreviewProfile.output(1080,1920,4), new int[]{270,480}), "portrait graph");
        ok(Arrays.equals(PreviewProfile.output(3840,2160,1), new int[]{1920,1080}), "graph guard");
        ok(Arrays.equals(PreviewProfile.output(1080,1080,3), new int[]{360,360}), "square graph");
        System.out.println("PASS Viewer · 30 timeline and 3 graph resolution cases, heap guard and project isolation");
    }

    static Bitmap tile(int width, int height, int color) {
        Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        b.eraseColor(color);
        return b;
    }

    static int hole(BitSet bits,int start,int end) {
        int f=bits.nextClearBit(start);
        return f<end ? f : -1;
    }

    static void seek() {
        Random rng = new Random(67);
        int total=777;
        PreviewProfile key = new PreviewProfile(5,1,16,9,total,2,2*MB,false);
        try (var store = new PreviewStore(temp,0)) {
            store.select(key);
            CutLoop loop=new CutLoop(41,273);
            BitSet cached = new BitSet();
            int[] expected=new int[total];
            while (cached.cardinality()<total) {
                int cursor=rng.nextInt(total);
                int first=loop.contains(cursor)?cursor:loop.first();
                int candidate=hole(cached,first,loop.end());
                if (candidate<0) candidate=hole(cached,loop.first(),first);
                ok(store.next(cursor,loop,true)==candidate, "loop priority");
                if(candidate<0) candidate=hole(cached,cursor,total);
                if(candidate<0) candidate=hole(cached,0,cursor);
                int at=store.next(cursor,loop,false);
                ok(candidate==at, "wrapped work order");
                int end=Math.min(store.boundary(at),at+1+rng.nextInt(7));
                ok(end<=total && cached.get(at,end).isEmpty(),"overlap");
                int color=0xff100000|at;
                store.put(at,end,tile(16,9,color));
                cached.set(at,end);
                Arrays.fill(expected,at,end,color);
                ok(store.status().frames()==cached.cardinality(),"green count");
            }
            ok(store.next(0,null,false)==-1 && store.status().covers(0,total),"completion");
            ok(Arrays.equals(store.status().ranges(),new int[]{0,total}),"coalesced ranges");
            store.trim();
            for(int i=total-1;i>=0;i--)ok(store.get(i).getPixel(4,5)==expected[i],"disk seek "+i);
            ok(store.get(total)==null && store.get(-1)==null,"bounds");
            store.select(key);
            ok(store.get(0)!=null, "same snapshot");
            for (PreviewProfile update : new PreviewProfile[] {
                    new PreviewProfile(6,1,16,9,total,2,2*MB,false),
                    new PreviewProfile(6,2,16,9,total,2,2*MB,false),
                    new PreviewProfile(6,2,8,5,total,4,2*MB,false)}) {
                store.select(update);
                ok(store.get(0)==null && store.status().frames()==0 && store.status().bytes()==0,"stale frame");
                store.put(0,1,tile(update.width(),update.height(),0xffabcd98));
            }
        }
        System.out.println("PASS Viewer · 777 frames, random runs, A–B priority, reverse seeks, edit/audio/quality invalidation");
    }

    static void storage() {
        Bitmap.encodePreviewJpeg = true;
        var small = new PreviewProfile(0,0,96,54,100,1,1100,false);
        try(var store = new PreviewStore(temp,0)) {
            store.select(small);
            store.put(0,1,tile(96,54,0xff878787));
            store.trim();
            ok(Math.abs((store.get(0).getPixel(20,20)&255)-135)<=2, "JPEG seek");
            store.put(1,2,tile(96,54,0xff878787));
            ok(store.problem==PreviewStore.Problem.LIMIT && store.status().frames()==1,"limit");
            ok(store.get(1)==null && store.get(0)!=null && store.next(2,null,false)==-1,"partial");
            store.trim();
            BitmapFactory.simulateLowMemory = true;
            try {
                ok(store.get(0)==null && store.problem==PreviewStore.Problem.MEMORY,"low RAM");
                ok(store.status().frames()==0 && store.status().bytes()==0,"discard unreadable frames");
            } finally {
                BitmapFactory.simulateLowMemory = false;
            }
            ok(store.get(0)==null, "no retry loop");
        }
        try(var store = new PreviewStore(temp,Long.MAX_VALUE)) {
            store.select(small);
            store.put(0,1,tile(96,54,0xff111111));
            ok(store.problem==PreviewStore.Problem.SPACE && store.status().frames()==0,"low storage");
        }
        Bitmap.encodePreviewJpeg = false;
        try(var store = new PreviewStore(temp,0)) {
            store.select(small);
            store.put(0,1,tile(96,54,0xff101010));
            ok(store.problem==PreviewStore.Problem.IO && store.get(0)==null,"failed encode");
        }
        System.out.println("PASS Viewer · JPEG round-trip, partial cache, write failure, low RAM and storage reserve");
    }

    static void stills() throws Exception {
        Timeline t=new Timeline("Plates",384,216,30);
        t.add("solid","A","",0,0,45);
        t.add("solid","B","",0,45,45);
        try(var player=FastPathCheck.renderer(false); var cache=new PreviewStore(temp,0)) {
            var p=PreviewProfile.make(t.settings(),1,0,4,128,256*MB);
            cache.select(p);
            for(int at : new int[]{0,45}) {
                int run=player.runLength(t,at,cache.boundary(at));
                ok(run==45,"static run crosses cut");
                cache.put(at,at+run,player.precompute(t,at,p.width(),p.height()));
            }
            ok(cache.status().covers(0,90) && cache.status().bytes()==2*96*54*4,"one picture per still");
        }
        System.out.println("PASS Viewer · 90 static frames stored as two pictures, exact cut boundary");
    }

    static void replay() throws Exception {
        int n=60;
        Timeline t=new Timeline("Preview",384,216,30);
        var c=t.add("video","Movie","content://test",0,0,n);
        MediaMetadataRetriever.w=384;
        MediaMetadataRetriever.h=216;
        MediaMetadataRetriever.fps=30;
        MediaMetadataRetriever.frames=n;
        put(c,"sourceFrames",n);
        c.optJSONArray("fx").put(CutCue.make(CutStyle.JOLT,c,new int[]{0,20,40},12,CutCue.Shape.HIT));
        String original=t.data.toString();
        try(var player=FastPathCheck.renderer(false); var reference=FastPathCheck.renderer(false);
                var encoder=FastPathCheck.renderer(true); var cache=new PreviewStore(temp,0)) {
            var p=PreviewProfile.make(t.settings(),1,0,4,128,256*MB);
            cache.select(p);
            Bitmap[] compare=new Bitmap[n];
            for(int i=0;i<n;i++)compare[i]=reference.preview(t,i,p.width(),p.height(),null);
            Bitmap full = encoder.render(t,10,384,216);
            int at;
            while((at=cache.next(22,null,false))>=0) {
                int run=player.runLength(t,at,cache.boundary(at));
                cache.put(at,at+run,player.precompute(t,at,p.width(),p.height()));
            }
            cache.trim();
            int calls=MediaMetadataRetriever.returned+MediaMetadataRetriever.scaled;
            for(int i=n-1;i>=0;i--) ok(cache.get(i).sameAs(compare[i]), "preview pixels "+i);
            ok(calls==MediaMetadataRetriever.returned+MediaMetadataRetriever.scaled,"decode on replay");
            ok(full.sameAs(encoder.render(t,10,384,216)) && t.data.toString().equals(original),"export");
            ok(cache.status().frames()==n,"all frames");
        }
        System.out.println("PASS Viewer · 60/60 cached vs live frames with shake, no new source reads, full-size export unchanged");
    }

    public static void main(String[] args) throws Exception {
        temp = Files.createTempDirectory("preview-check").toFile();
        EngineOptions.Frames.setCapacity(2*MB);
        sizes();
        seek();
        storage();
        stills();
        replay();
        ok(EngineOptions.Frames.bytes()==0 && temp.list().length==0, "leaked preview resources");
        Files.delete(temp.toPath());
    }
}
