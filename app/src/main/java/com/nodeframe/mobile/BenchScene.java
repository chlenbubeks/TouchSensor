package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.obj;
import static com.nodeframe.mobile.Timeline.put;

import android.content.Context;
import android.graphics.Bitmap;
import com.nodeframe.mobile.GraphDocument.Node;
import com.nodeframe.mobile.GraphDocument.Type;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/** One independent scene. Build its private project before starting the frame timer. */
final class BenchScene implements AutoCloseable {
    static final int FPS = 30;
    private final Context app;
    private final BenchPlan.Test test;
    private final BenchInput input;
    private final BenchPattern pattern;
    private final int w,h;
    private final BooleanSupplier stop;
    private final Map<String,float[]> controls = new HashMap<>();
    private final float[] bands = {.6f,.35f,.7f,.4f};
    private BenchEncoder encoder;
    private TimelineRenderer renderer;
    private TopProgram.Session session;
    private TopProgram program;
    private Timeline project;
    private JSONArray fx;
    private JSONObject transition, clip;
    private float[] rotation;

    BenchScene(Context app, BenchPlan plan, BenchPlan.Test test, BenchPattern inputs, BooleanSupplier stop) {
        this.app=app;
        this.test=test;
        input=test.group()==BenchPlan.Group.SOURCE || test.videoStack()?plan.input:null;
        this.pattern=inputs;
        this.stop=stop;
        w=plan.width;
        h=plan.height;
    }

    void open() throws IOException {
        if (input==null && test.media()!=null) test.media().stage(app);
        int i=test.index();
        if (test.group()==BenchPlan.Group.TOP || test.group()==BenchPlan.Group.GEO
                || test.group()==BenchPlan.Group.MONTAGE) {
            buildGraph(test.node());
            session=new TopProgram.Session(app);
            return;
        }
        boolean video=input!=null || test.media()!=null;
        renderer=TimelineRenderer.benchmark(app,video && !test.export(),stop);
        project=new Timeline("TouchSensor benchmark",w,h,FPS);
        if (video) {
            renderer.video.streaming(renderer.options.mode!=EngineOptions.COMPATIBLE);
            if (input!=null) {
                boolean local=test.local() || (test.videoStack() && input.localReady());
                if(local && !input.localReady()) throw new IOException("Copy unavailable");
                clip=project.add("video","Test clip",local?BenchMedia.PERSONAL:input.original,0,0,input.length);
                put(clip,"in",input.start);
                put(clip,"sourceFrames",input.start+input.length);
            } else clip=project.add("video","Test chart",test.media().uri,0,0,60);
            if (test.group()==BenchPlan.Group.STACK) {
                clip.optJSONArray("fx").put(TimelineGraph.make(TOP_CAMERA_MOVE,false))
                        .put(TimelineGraph.make(HSV_ADJUST,false));
                MotionClip.add(project,MotionClip.LIBRARY[0],0,60);
                MotionClip.add(project,MotionClip.LIBRARY[3],0,60);
            }
            if(test.encoded()) {
                encoder=new BenchEncoder(app,w,h,input.codec,stop);
                encoder.open();
            }
            renderer.prepare(project);
            return;
        }
        fx=new JSONArray();
        switch (test.group()) {
            case STACK -> {
                if (i==0) {
                    for (Type type : new Type[]{LENS_DISTORT, TOP_CLEANUP, SHARPEN, HSV_ADJUST,
                            TOP_BALANCE, LEVEL, BLOOM}) fx.put(TimelineGraph.make(type,false));
                } else {
                    fx.put(TimelineGraph.make(TOP_MOTION_BLUR,false));
                    for (CutStyle style : new CutStyle[]{CutStyle.SLITS,CutStyle.KICK,CutStyle.RGB,CutStyle.LIGHT})
                        fx.put(hit(style));
                }
            }
            case GALLERY -> fx.put(TimelineGraph.make(test.node(),false));
            case LOOK -> fx.put(TimelineLooks.make(i,0,31));
            case TRANSITION -> transition=i<0?TimelineGraph.make(null,true):TimelineLooks.transition(i,31);
            case IMPACT -> fx.put(hit(CutStyle.ALL[i]));
            case COMBO -> fx=CutCombo.ALL[i].build(dummyClip(),new int[]{10},FPS);
            case GRAPHIC -> MotionClip.add(project,MotionClip.LIBRARY[i],0,90);
            case SCENE -> project=new MotionScenes.Draft(MotionScenes.ALL[i],90,true).build(w,h,FPS);
            case LOOP, ENTER, EXIT -> {
                clip=dummyClip();
                String key=test.group()==BenchPlan.Group.LOOP?"loop":test.group()==BenchPlan.Group.ENTER?"enter":"exit";
                put(clip,key,obj("style",test.name(),"frames",30));
                put(clip,"zoom",.75);
            }
            default -> throw new IOException("Unknown benchmark");
        }
    }

    private JSONObject dummyClip() {
        if (clip==null) clip=project.add("solid","Input","",0,0,60);
        return clip;
    }

    private JSONObject hit(CutStyle style) {
        return CutCue.make(style,dummyClip(),new int[]{10},16,CutCue.Shape.HIT);
    }

    private static void connect(GraphDocument g,Node from,Node to,int port) {
        if (!g.connect(from.id,to.id,port)) throw new IllegalStateException("port " + port);
    }

    private void buildGraph(Type type) {
        GraphDocument graph=new GraphDocument();
        Node a=graph.add(IMAGE,0,0), b=graph.add(IMAGE,0,170);
        a.uri="clip:A"; b.uri="clip:B";
        Node node=graph.add(type,220,0);
        if (type==SELECT || type==FEEDBACK) graph.setReference(node.id,a.name());
        if (type==GEO_GLB) node.uri=BenchMedia.MODEL.uri;
        tune(node);
        int ports=(type.category()==GraphDocument.Category.GEO)?Math.min(2,node.inputCount()):node.inputCount();
        for (int port=0; port<ports; port++) {
            Node src=switch (node.inputCategory(port)) {
                case GEO -> graph.add(port==0?GEO_TORUS:GEO_BOX,0,0);
                case TOP -> port%2==0?a:b;
                default -> graph.add(LFO,0,0);
            };
            if (type==GEO_RENDER || type==TOP_DEPTH) src=spin(graph,src);
            connect(graph,src,node,port);
        }
        if (type.category()==GraphDocument.Category.GEO) {
            Node render=graph.add(GEO_RENDER,450,0);
            connect(graph,spin(graph,node),render,0);
            node=render;
        }
        Node output=graph.add(OUTPUT,700,0);
        connect(graph,node,output,0);
        program=TopProgram.compile(graph,output.id);
        if (program==null) throw new IllegalStateException("Unconnected output");
    }

    private Node spin(GraphDocument graph,Node src) {
        Node angle=graph.add(GEO_TRANSFORM,300,0);
        connect(graph,src,angle,0);
        GraphDocument.Step step=new GraphDocument.Step(angle);
        rotation=new float[step.valueCount()];
        for (int i=0;i<rotation.length;i++) rotation[i]=step.value(i);
        controls.put(angle.id,rotation);
        return angle;
    }

    /** Avoid identity defaults in effects whose normal UI starts neutral. */
    private void tune(Node n) {
        switch (n.type) {
            case ALPHA_LEVELS -> n.setValue(0,.6f);
            case TOP_MONTAGE -> n.setMontage(new Montage(
                    Montage.Shot.cut(0,20).effect(Montage.Transition.values()[test.index()],10),
                    Montage.Shot.cut(1,20)));
            case TRANSFORM -> {n.rotation=12; n.scale=.86f;}
            case CORNER_PIN -> {n.setValue(0,.16f); n.setValue(3,.14f); n.setValue(4,.84f); n.setValue(7,.86f);}
            case TOP_MATH -> {n.setValue(1,.72f); n.setValue(2,1.14f);}
            case TOP_CONVOLVE -> {n.setValue(4,3); for(int k:new int[]{1,3,5,7}) n.setValue(k,-.5f);}
            case TOP_CHANNEL_MIX -> {n.setValue(0,.5f); n.setValue(2,.52f);}
            case CHANNEL_SHUFFLE, TOP_REORDER -> {n.setValue(0,2); n.setValue(2,0);}
            case TOP_LIMIT -> {n.setValue(0,.17f); n.setValue(1,.82f);}
            case TOP_LUMA_LEVEL -> {n.setValue(0,.06f); n.setValue(1,1.21f);}
            case TOP_HUE_RANGE -> n.setValue(3,61);
            case TOP_TABLE -> n.text="frame,level\n0,6\n1,19\n2,13\n3,24\n4,8\n5,12";
            case CROP -> {n.setValue(0,.08f);n.setValue(1,.09f);}
            case RESOLUTION -> {n.setValue(0,w*.75f);n.setValue(1,h*.75f);}
            case FIT -> {n.setValue(3,.83f);n.setValue(4,w);n.setValue(5,h);}
            case GEO_COLOR -> {n.setValue(0,1); n.setValue(1,.38f); n.setValue(2,.19f);}
            case GEO_TRANSFORM -> n.setValue(4,22);
            case SWITCH -> n.setValue(0,1);
            case TEXTURE_3D -> {n.setValue(0,5); n.setValue(1,.5f);}
            case GLSL, TOP_GLSL_MULTI -> n.text=
                    "precision mediump float;\nuniform sampler2D uTexture;\n" +
                    (n.type==GLSL?"":"uniform sampler2D uTexture1;\n") +
                    "uniform float uTime;\nvarying vec2 vUv;\nvoid main() {\n" +
                    " vec2 uv = vUv + 0.027 * sin(vUv.yx*28.0+uTime*4.0);\n" +
                    " vec4 a = texture2D(uTexture,uv);\n" +
                    " gl_FragColor = " + (n.type==GLSL?"a;":"mix(a,texture2D(uTexture1,1.0-uv),0.42);") + "\n}";
            default -> { }
        }
    }

    Bitmap frame(int k) throws IOException {
        Bitmap a=pattern.frames[k%pattern.frames.length], b=pattern.other;
        int tick=10+k%12;
        bands[0]=.48f+.38f*(float)Math.sin(k*.36);
        return switch (test.group()) {
            case TOP, GEO, MONTAGE -> {
                if (rotation!=null) {
                    rotation[3]=28+k*1.35f;
                    rotation[4]=12+k*5;
                }
                int at=test.group()==BenchPlan.Group.MONTAGE?(test.index()==0?18:11)+k:k;
                yield session.renderClip(program,a,b,controls,at,FPS,bands);
            }
            case TRANSITION -> renderer.effect(transition,a,b,tick/30f,tick,FPS,bands);
            case SCENE, GRAPHIC -> renderer.render(project,10+k%65,w,h);
            case LOOP, ENTER, EXIT -> MotionRig.render(clip,a,null,false,
                    test.group()==BenchPlan.Group.EXIT?38+k%18:4+k%18,FPS,bands,renderer.paint);
            case SOURCE -> {
                Bitmap picture=test.export()?renderer.render(project,k,w,h):renderer.precompute(project,k,w,h);
                if(encoder!=null) encoder.write(picture,k);
                yield picture;
            }
            case VIDEO -> renderer.precompute(project,k,w,h);
            case STACK -> test.media()!=null?renderer.precompute(project,input==null?k+5:k,w,h)
                    :renderer.effectRange(fx,0,fx.length(),a,tick,FPS,bands);
            case COMBO -> renderer.effectRange(fx,0,fx.length(),a,10+k%4,FPS,bands);
            default -> renderer.effectRange(fx,0,fx.length(),a,tick,FPS,bands);
        };
    }

    String finish(int frames) throws IOException {
        return encoder==null?"":encoder.finish(frames);
    }

    long mp4Wall() {return encoder==null?0:encoder.wall;}

    String decoderStats() {
        return renderer!=null && (test.media()!=null || input!=null) ?
                (input!=null && test.videoStack()?" storage="+(input.localReady()?"local":"original"):"")
                +renderer.video.stats()+" videoLoadMs="+BenchReport.ms(renderer.videoLoadNanos) : "";
    }

    @Override public void close() throws IOException {
        try {
            if (renderer!=null) renderer.close();
            if (session!=null) session.close();
        } finally {
            if(encoder!=null)encoder.close();
        }
    }
}
