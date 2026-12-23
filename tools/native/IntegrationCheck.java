package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.EngineCheck.*;

/** Runs the actual Java planner, JNI entry points, shader and C++ code together
 * against host fixtures. No Android runtime or device required. */
public final class IntegrationCheck {
    static void mode(int mode) {
        EngineOptions.current = new EngineOptions(mode, EngineOptions.AUTO, 0, false);
    }
    static Bitmap pixels(int w,int h,boolean alpha) {
        int[] colors=new int[w*h];
        Random rnd=new Random(0xfa5415L);
        for (int i=0;i<colors.length;i++) colors[i]=rnd.nextInt()|(alpha?0:0xff000000);
        return Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888);
    }
    static int[] data(Bitmap bitmap) {
        int w=bitmap.getWidth(), h=bitmap.getHeight();
        int[] dst=new int[w*h];
        bitmap.getPixels(dst,0,w,0,0,w,h);
        return dst;
    }
    static void compare(Bitmap a,Bitmap b,int tolerance,String tag) {
        require(a!=null && b!=null,tag+" missing image");
        require(a.getWidth()==b.getWidth() && a.getHeight()==b.getHeight(),tag+" dimensions");
        int[] av=data(a), bv=data(b);
        for (int j=0;j<av.length;j++) {
            for (int bit=0;bit<32;bit+=8) {
                if (Math.abs(((av[j]>>>bit)&255)-((bv[j]>>>bit)&255))>tolerance) {
                    throw new AssertionError(tag+" @ "+j+" "+Integer.toHexString(av[j])+" vs "+Integer.toHexString(bv[j]));
                }
            }
        }
    }

    private static void blur() {
        int w=263,h=251;
        var g=new GraphDocument();
        var op=g.add(BLUR,0,0);
        for(boolean alpha:new boolean[]{false,true}) {
            int[] reference=data(pixels(w,h,alpha));
            for(int kernel=0;kernel<=2;kernel++) for(int extend=0;extend<4;extend++) {
                op.setValue(0,123.4f);
                op.setValue(1,194.5f);
                op.setValue(2,kernel);
                op.setValue(3,extend);
                int[] java=reference.clone(), cxx=reference.clone();
                var step=new GraphDocument.Step(op);
                mode(EngineOptions.COMPATIBLE);
                TopEffects.apply(java,new int[java.length],w,h,step);
                mode(EngineOptions.AUTO);
                TopEffects.apply(cxx,new int[java.length],w,h,step);
                require(Arrays.equals(java,cxx),"blur alpha="+alpha+" kernel="+kernel+" mode="+extend);
            }
        }
        require(EngineOptions.nativePasses.get()>=42,"C++ blur was not loaded");
        System.out.println("PASS C++ blur · 24 pixel-exact comparisons to Java, including 4 borders and transparency");
    }

    static void grade() throws Exception {
        Bitmap image=pixels(563,541,true);
        for(int size:new int[]{0,2,17}) {
            TimelineGrade.Cube cube=null;
            if(size>0) {
                StringBuilder text=new StringBuilder("LUT_3D_SIZE "+size+"\nDOMAIN_MIN -.1 .04 0\nDOMAIN_MAX .8 1.12 .77\n");
                Random gen=new Random(719);
                for(int i=0;i<size*size*size;i++) {
                    for(int j=0;j<3;j++) text.append(gen.nextFloat()*1.6f-.3f).append(' ');
                    text.append('\n');
                }
                cube=new TimelineGrade.Cube(new StringReader(text.toString()));
            }
            for (float mix:new float[]{0,.45267f,1}) {
                TimelineGrade grade=new TimelineGrade(Timeline.obj("lutMix",mix,"GainX",.1,"Lift",-0.08,
                        "GammaY",.37,"RGB2",.71,"Blue4",.9,"Green3",.61),cube);
                mode(EngineOptions.COMPATIBLE);
                Bitmap expected=grade.apply(image);
                mode(EngineOptions.AUTO);
                long before=EngineOptions.gradeFrames.get();
                compare(expected,grade.apply(image),0,"grade "+size+" mix "+mix);
                require(EngineOptions.gradeFrames.get()==before+1,"grade route unavailable");
            }
        }
        System.out.println("PASS C++ grade · curves and nine pixel-exact grading cases with alpha, odd blocks and 3D LUTs");
    }
    static Bitmap evaluate(TopProgram program,Bitmap src,int mode) throws Exception {
        mode(mode);
        try (TopProgram.Session session = new TopProgram.Session(new Context())) {
            return session.renderClip(program, src, null, Map.of(),3,30);
        }
    }
    static void exact() throws Exception {
        int w=297,h=233;
        var g=new GraphDocument();
        var source=g.add(IMAGE,0,0);
        source.uri="clip:A";
        var level=follow(g,source,LEVEL);
        level.setValue(0,.015f); level.setValue(1,1.08f); level.setValue(2,.914f);
        var invert=follow(g,level,INVERT);
        invert.setValue(0,.73f); invert.setValue(1,0);
        var blur=follow(g,invert,BLUR);
        var pixel=follow(g,blur,PIXELATE);
        pixel.setValue(0,39.2f); pixel.setValue(1,13.3f);
        var flip=follow(g,pixel,FLIP);
        flip.setValue(0,1); flip.setValue(1,1);
        var poster=follow(g,flip,POSTERIZE);
        poster.setValue(0,21); poster.setValue(2,.62f);
        var out=follow(g,poster,OUTPUT);
        Bitmap pic=pixels(w,h,false);
        for (int k=0;k<3;k++) {
            blur.setValue(0,k*18+10);
            blur.setValue(3,k);
            TopProgram program=TopProgram.compile(g,out.id);
            long before=EngineOptions.gpuPasses.get();
            Bitmap java=evaluate(program,pic,EngineOptions.COMPATIBLE);
            Bitmap vk=evaluate(program,pic,EngineOptions.AUTO);
            require(EngineOptions.gpuPasses.get()-before==6,"expected 6 GPU passes after LUT composition, actual "+(EngineOptions.gpuPasses.get()-before));
            compare(java,vk,0,"Auto optimized graph");
        }
        long before=EngineOptions.gpuPasses.get();
        TopProgram p=TopProgram.compile(g,out.id);
        compare(evaluate(p,pixels(w,h,true),EngineOptions.COMPATIBLE),
                evaluate(p,pixels(w,h,true),EngineOptions.AUTO),0,"transparent fallback");
        require(EngineOptions.gpuPasses.get()==before,"transparent fallback");
        System.out.println("PASS Java → Vulkan · complete 6-pass graphs with LUT fusion, color LUTs, odd sizes, padded scanlines, alpha fallback");
    }
    private static void precision() throws Exception {
        Bitmap pic=pixels(57,39,false);
        GraphDocument g=new GraphDocument();
        var source=g.add(IMAGE,0,0);
        source.uri="clip:A";
        for(var type:List.of(LEVEL,INVERT,FLIP,BLUR,MONOCHROME,HSV_ADJUST,EDGE_DETECT,PIXELATE,POSTERIZE,THRESHOLD,ALPHA_LEVELS,CHROMA_KEY,TRANSFORM)) {
            var n=follow(g,source,type);
            switch(type) {
                case LEVEL -> { n.setValue(0,.02f); n.setValue(1,1.27f); n.setValue(2,.89f); }
                case INVERT -> { n.setValue(0,.33f); n.setValue(2,0); }
                case FLIP -> n.setValue(0,1);
                case BLUR -> { n.setValue(0,206f); n.setValue(2,1); n.setValue(3,2); }
                case MONOCHROME -> { n.setValue(0,6); n.setValue(1,.94f); }
                case HSV_ADJUST -> { n.setValue(0,41.1f); n.setValue(1,.87f); }
                case EDGE_DETECT -> n.setValue(0,.55f);
                case PIXELATE -> { n.setValue(0,136); n.setValue(2,.6f); }
                case POSTERIZE -> n.setValue(0,8);
                case THRESHOLD -> { n.setValue(0,.5f); n.setValue(1,1); }
                case ALPHA_LEVELS -> { n.setValue(0,.72f); n.setValue(3,1); }
                case CHROMA_KEY -> { n.setValue(12,1); n.setValue(4,.28f); }
                case TRANSFORM -> {
                    n.offsetX=2f; n.translateUnit=1;
                }
            }
            TopProgram p=TopProgram.compile(g,n.id);
            long before=EngineOptions.gpuPasses.get();
            Bitmap vk=evaluate(p,pic,EngineOptions.PRECISION);
            require(EngineOptions.gpuPasses.get()>before,"missing compute pass "+type);
            // Transform is compared to a closed form translation because Android's Canvas is unavailable here.
            if(type==TRANSFORM) {
                for(int i=0;i<57;i++) require(vk.getPixel(i,0)==(i<2?0:pic.getPixel(i-2,0)),"translation");
            } else {
                Bitmap java=evaluate(p,pic,EngineOptions.COMPATIBLE);
                compare(java,vk,2,"FP16 "+type);
            }
        }
        System.out.println("PASS Java → FP16 · 13 nodes, CPU comparisons and affine mapping");
    }
    private static void generators() throws Exception {
        mode(EngineOptions.PRECISION);
        int w=542,h=109;
        var graph=new GraphDocument();
        for(var type:List.of(NOISE,RAMP,CONSTANT)) {
            var node=graph.add(type,0,0);
            for(int kind=0;kind<4;kind++) {
                switch(type) {
                    case NOISE -> {
                        node.setValue(9,kind); node.setValue(12,1); node.setValue(1,-818782316);
                        node.setValue(2,-.631f); node.setValue(3,4); node.setValue(5,1);
                        node.setValue(7,.1f); node.setValue(8,-.12f);
                    }
                    case RAMP -> {
                        node.setValue(0,kind); node.setValue(1,27); node.setValue(2,2.6f); node.setValue(4,2);
                        node.setValue(7,.87f); node.setValue(8,.04f); node.setValue(9,.57f);
                        node.setValue(10,.92f); node.setValue(11,.65f); node.setValue(12,.15f);
                        node.setValue(15,kind%2);
                    }
                    case CONSTANT -> {
                        node.setValue(0,kind==0?.44f:113f); node.setValue(3,kind==0?1f:255f);
                        node.setValue(4,kind==0?0:1);
                    }
                }
                TopProgram program=TopProgram.compile(graph,node.id);
                Bitmap cpu=TopRaster.apply(null,program.root,new Bitmap[0],w,h,1520);
                long before=EngineOptions.gpuPasses.get();
                try(var session=new TopProgram.Session(new Context())) {
                    Bitmap vk=session.render(program,w,h,1520);
                    require(EngineOptions.gpuPasses.get()==before+1,"missing generator "+type);
                    compare(cpu,vk,2,"generator "+type+" "+kind);
                }
            }
        }
        var solid=graph.add(CONSTANT,0,0);
        solid.setValue(0,.0016f);
        var add=follow(graph,solid,LEVEL);
        add.setValue(0,.0016f);
        long before=EngineOptions.gpuPasses.get();
        try(var session=new TopProgram.Session(new Context())) {
            Bitmap out=session.render(TopProgram.compile(graph,add.id),59,24,0);
            require(EngineOptions.gpuPasses.get()==before+2,"source + effect");
            require((out.getPixel(0,0)>>16 & 255)==1,"precision across source and effect");
        }
        System.out.println("PASS Vulkan sources · 4 noise algorithms, full-size grid, 4 ramps, constant, fractional source → effect");
    }
    static Bitmap layers(TopProgram program,Bitmap a,Bitmap b,int pipeline) throws Exception {
        mode(pipeline);
        try (TopProgram.Session session=new TopProgram.Session(new Context())) {
            return session.renderClip(program,a,b,Map.of(),3,30);
        }
    }
    private static int premultiply(int v) {
        int a=v>>>24, out=a<<24;
        for (int bit=0;bit<24;bit+=8) out|=(((v>>>bit&255)*a+127)/255)<<bit;
        return out;
    }
    static Bitmap coverage(Bitmap image) {
        int[] colors=data(image);
        for(int i=0;i<colors.length;i++) colors[i]=premultiply(colors[i]);
        return Bitmap.createBitmap(colors,image.getWidth(),image.getHeight(),Bitmap.Config.ARGB_8888);
    }
    static Bitmap palette(int w,int h,int off) {
        Random r=new Random(off);
        int[] colors=new int[w*h];
        for(int i=0;i<colors.length;i++) {
            // Values that retain their exact color in premultiplied Android bitmaps.
            int alpha=r.nextInt(4)*85;
            int v=alpha<<24;
            for(int bit=0;bit<24 && alpha!=0;bit+=8) v|=((r.nextInt(43)*6)<<bit);
            colors[i]=v;
        }
        return Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888);
    }
    private static void joins() throws Exception {
        GraphDocument g=new GraphDocument();
        var a=g.add(IMAGE,0,0); a.uri="clip:A";
        var b=g.add(IMAGE,0,0); b.uri="clip:B";
        Bitmap A=palette(19,13,156), B=palette(19,13,42);
        for (var kind: List.of(COMPOSITE,TOP_OVER,TOP_ADD,TOP_SCREEN,TOP_DIFFERENCE,TOP_SUBTRACT,TOP_MULTIPLY)) {
            var blend=follow(g,a,kind);
            require(g.connect(b.id,blend.id,1),"connect "+kind);
            for(int i=0;i<(kind==COMPOSITE?42:1);i++) {
                if(kind==COMPOSITE) {
                    blend.setValue(0,i%21);
                    blend.setValue(1,i<21?.67f:1);
                    blend.setValue(4,i<21?0:1);
                } else blend.setValue(0,.61f);
                TopProgram p=TopProgram.compile(g,blend.id);
                long before=EngineOptions.gpuPasses.get();
                Bitmap vk=layers(p,A,B,EngineOptions.PRECISION);
                require(EngineOptions.gpuPasses.get()==before+1,"missing layer dispatch "+kind);
                Bitmap ref=layers(p,A,B,EngineOptions.COMPATIBLE);
                compare(coverage(ref),coverage(vk),2,"premultiplied "+kind+" "+i);
            }
            if (kind==COMPOSITE) {
                blend.setValue(0,1); blend.setValue(12,1);
                TopProgram p=TopProgram.compile(g,blend.id);
                long before=EngineOptions.gpuPasses.get();
                compare(layers(p,A,B,EngineOptions.COMPATIBLE),layers(p,A,B,EngineOptions.PRECISION),0,"legacy");
                require(EngineOptions.gpuPasses.get()==before,"legacy fallback");
            }
        }
        var ramp=g.add(RAMP,0,0);
        ramp.setValue(7,.05f); ramp.setValue(9,.84f); ramp.setValue(10,.97f); ramp.setValue(12,.31f);
        var table=follow(g,a,LOOKUP);
        require(g.connect(ramp.id,table.id,1),"palette");
        var post=follow(g,table,INVERT);
        post.setValue(0,.73f);
        for(int i=0;i<16;i++) {
            table.setValue(0,i%8); table.setValue(5,i/8);
            table.setValue(6,.94f); table.setValue(8,.2f); table.setValue(11,.9f);
            TopProgram p=TopProgram.compile(g,post.id);
            long before=EngineOptions.gpuPasses.get();
            Bitmap vk=layers(p,A,B,EngineOptions.PRECISION);
            require(EngineOptions.gpuPasses.get()==before+3,"generated palette dispatch");
            compare(coverage(layers(p,A,B,EngineOptions.COMPATIBLE)),coverage(vk),2,"lookup line "+i);
        }
        System.out.println("PASS GPU joins · 21 Composite modes in both layer orders, 6 pair TOPs, 16 Lookup cases, legacy fallback");
    }
    private static void opaqueJoins() throws Exception {
        var graph=new GraphDocument();
        var a=graph.add(IMAGE,0,0); a.uri="clip:A";
        var b=graph.add(IMAGE,0,0); b.uri="clip:B";
        int[] first=new int[65536], second=new int[65536];
        for (int i=0;i<first.length;i++) {
            int x=i>>8, y=i&255;
            first[i]=0xff000000 | x<<16 | (255-x)<<8 | (x+43)&255;
            second[i]=0xff000000 | y<<16 | (255-y)<<8 | (y+67)&255;
        }
        Bitmap A=Bitmap.createBitmap(first,256,256,Bitmap.Config.ARGB_8888);
        Bitmap B=Bitmap.createBitmap(second,256,256,Bitmap.Config.ARGB_8888);
        for (var type:List.of(COMPOSITE,TOP_OVER,TOP_ADD,TOP_SUBTRACT,TOP_DIFFERENCE,TOP_MULTIPLY,TOP_SCREEN)) {
            var n=follow(graph,a,type);
            require(graph.connect(b.id,n.id,1),"second texture");
            for (int i=0;i<(type==COMPOSITE?42:1);i++) {
                if (type==COMPOSITE) {
                    n.setValue(0,i%21); n.setValue(1,i<21?.452f:1f); n.setValue(4,i<21?0f:1f);
                } else n.setValue(0,.753f);
                TopProgram p=TopProgram.compile(graph,n.id);
                Bitmap expected=layers(p,A,B,EngineOptions.COMPATIBLE);
                long before=EngineOptions.gpuPasses.get();
                Bitmap actual=layers(p,A,B,EngineOptions.AUTO);
                int planned=(expected.getPixel(1,1)>>>24)==255 ? 1:0;
                require(EngineOptions.gpuPasses.get()==before+planned,"blend path "+type+" "+i);
                compare(expected,actual,0,"opaque blend "+type+" "+i);
            }
        }
        var start=follow(graph,a,LEVEL);
        start.setValue(0,.115f);
        var blend=follow(graph,start,TOP_SCREEN);
        require(graph.connect(b.id,blend.id,1),"second input with LUTs");
        var post=follow(graph,blend,INVERT);
        post.setValue(0,.62f);
        TopProgram p=TopProgram.compile(graph,post.id);
        long before=EngineOptions.gpuPasses.get();
        compare(layers(p,A,B,EngineOptions.COMPATIBLE),layers(p,A,B,EngineOptions.AUTO),0,"LUT → blend → LUT");
        require(EngineOptions.gpuPasses.get()==before+3,"blend with LUTs");
        second[second.length-1]&=0x7fffffff;
        Bitmap partial=Bitmap.createBitmap(second,256,256,Bitmap.Config.ARGB_8888);
        before=EngineOptions.gpuPasses.get();
        compare(layers(p,A,partial,EngineOptions.COMPATIBLE),layers(p,A,partial,EngineOptions.AUTO),0,"transparent B");
        require(EngineOptions.gpuPasses.get()==before,"nonopaque secondary fallback");
        System.out.println("PASS Auto compositing · all 65,536 byte pairs, 21 modes both orders, 6 pair TOPs, LUT fusion and alpha fallback");
    }
    static Bitmap cards(int mode, Bitmap source, org.json.JSONObject clip, int time) throws Exception {
        mode(mode);
        try (TimelineRenderer renderer=new TimelineRenderer(new Context(),null,true,()->false)) {
            return renderer.frameStack(new Timeline("chain",source.getWidth(),source.getHeight(),30),clip,
                    source,source,time,new float[]{.3f,.2f,.8f},100);
        }
    }
    private static void timeline() throws Exception {
        Bitmap source=pixels(280,244,false);
        var level=TimelineGraph.make(LEVEL,false);
        String levelId;
        try (var graph = new TimelineGraph(new Context(),level)) {
            levelId=graph.doc.nodes().stream().filter(n->n.type==LEVEL).findFirst().get().id;
        }
        String parameter=levelId+".0";
        level.put("bands",Timeline.obj(parameter,Timeline.obj("band",0,"gain",.27)));
        var invert=TimelineGraph.make(INVERT,false);
        var pixel=TimelineGraph.make(PIXELATE,false);
        var clip=Timeline.obj("fx",new org.json.JSONArray().put(level).put(invert).put(pixel));
        long before=EngineOptions.gpuPasses.get();
        Bitmap cpu=cards(EngineOptions.COMPATIBLE,source,clip,10);
        Bitmap gpu=cards(EngineOptions.AUTO,source,clip,10);
        compare(cpu,gpu,0,"batched cards");
        require(EngineOptions.gpuPasses.get()-before==2,"fused three cards");
        invert.put("mix",.53);
        before=EngineOptions.gpuPasses.get();
        compare(cards(EngineOptions.COMPATIBLE,source,clip,10),cards(EngineOptions.AUTO,source,clip,10),0,"partial strength");
        require(EngineOptions.gpuPasses.get()==before,"partial card must split the chain");
        invert.put("off",true);
        compare(cards(EngineOptions.COMPATIBLE,source,clip,15),cards(EngineOptions.AUTO,source,clip,15),0,"disabled");
        System.out.println("PASS Timeline · merged effect cards, audio binding, blend boundaries and disabled cards");
    }
    static void decoder(File dir) throws Exception {
        Method open=SoftwareVideo.class.getDeclaredMethod("openNative",int.class,long.class,long.class,long[].class);
        Constructor<SoftwareVideo> video=SoftwareVideo.class.getDeclaredConstructor(long.class,long[].class);
        Field fd=FileDescriptor.class.getDeclaredField("fd");
        AccessibleObject.setAccessible(new AccessibleObject[]{open,video,fd}, true);
        for(String name:List.of("sample.mov","sample.mp4","sample.avi","sample.mkv","sample.webm")) {
            long[] info=new long[5];
            long pointer;
            try (var src=new FileInputStream(new File(dir,name))) {
                pointer=(Long)open.invoke(null,fd.getInt(src.getFD()),0L,-1L,info);
            }
            require(pointer!=0,"open "+name);
            try (SoftwareVideo reader=video.newInstance(pointer,info)) {
                require(info[1]==12000 && info[2]==160 && info[3]==96,"metadata "+name);
                Bitmap a=reader.frame(0L,127);
                require(a!=null && !a.hasAlpha() && a.getWidth()==127 && a.getHeight()==76,name+" first");
                require(a==reader.frame(21000L,127),name+" repeated picture");
                require(a!=reader.frame(21000L,116),name+" resolution changed");
                Bitmap b=reader.frame(1400000L,127);
                require(b!=null && !a.sameAs(b),name+" seek");
                b=reader.frame(0L,127);
                require(b!=null && a.sameAs(b),name+" rewind");
            }
        }
        Bitmap original=null;
        for(String name:List.of("alpha.mov","sample.mp4","rotated.mp4")) {
            byte[] bytes=java.nio.file.Files.readAllBytes(new File(dir,name).toPath());
            File wrapped = new File(dir,"slice.bin");
            try (FileOutputStream box=new FileOutputStream(wrapped)) {
                box.write(new byte[83]); box.write(bytes); box.write(new byte[17]);
            }
            long[] info=new long[5];
            long pointer;
            try (FileInputStream stream=new FileInputStream(wrapped)) {
                stream.getChannel().position(8);
                int descriptor=fd.getInt(stream.getFD());
                pointer=(Long)open.invoke(null,descriptor,83L,(long)bytes.length,info);
                require(stream.getChannel().position()==8,"provider cursor");
                require((Long)open.invoke(null,descriptor,83L,0L,new long[5])==0,"respect zero-length slice");
                require((Long)open.invoke(null,descriptor,Long.MAX_VALUE,1L,new long[5])==0,"reject invalid slice");
            }
            require(pointer!=0,name+" subrange");
            try(SoftwareVideo reader=video.newInstance(pointer,info)) {
                Bitmap out=reader.frame(0L,160);
                require(out!=null,"decoded "+name);
                if(name.equals("alpha.mov")) {
                    int c=out.getPixel(0,0);
                    require(out.hasAlpha() && Math.abs((c>>>24)-128)<=1 && (c>>16&255)>=252
                            && (c&0xffff)==0,"transparent qtrle "+Integer.toHexString(c));
                } else if(name.equals("sample.mp4")) original=out;
                else {
                    require(out.getWidth()==96 && out.getHeight()==160,"rotated bounds");
                    for(int y=0;y<96;y++) for(int x=0;x<160;x++)
                        require(out.getPixel(y,159-x)==original.getPixel(x,y),"rotation mapping");
                }
            }
        }
        System.out.println("PASS JNI decoder · repeated pictures, bounded file slices, descriptor lifetime, rotation, alpha, seek and scaling");
    }
    public static void main(String[] args) throws Exception {
        EngineCheck.main(args);
        blur();
        grade();
        decoder(new File(args[0]));
        StereoCheck.run(new File(args[0]));
        try {
            exact();
            timeline();
            precision();
            generators();
            joins();
            opaqueJoins();
            ChromaCheck.check(false);
            long before=EngineOptions.gpuPasses.get();
            EngineProbe.Result probe=EngineProbe.compare(true);
            require(probe!=null && probe.delta==0 && probe.gpuMs>0 && probe.cpuMs>0,"device comparison");
            probe=EngineProbe.compare(false);
            require(probe!=null && probe.delta<=2 && probe.gpuMs>0 && probe.cpuMs>0,"FP16 comparison");
            require(EngineOptions.gpuPasses.get()==before,"probe must not count as regular GPU passes");
            System.out.println("PASS built-in comparison · 960x540, Auto pixel-identical and FP16 within two codes");
        } finally {
            GpuChain.trim();
        }
    }
}
