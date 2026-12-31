package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.*;

import com.nodeframe.mobile.GraphDocument.Category;
import com.nodeframe.mobile.GraphDocument.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The benchmark enumerates the same built-in catalogs as the gallery and the graph editor. */
final class BenchPlan {
    enum Mode { QUICK, ALL, STRESS, VIDEO }
    enum Group { SOURCE, VIDEO, STACK, GALLERY, LOOK, TRANSITION, IMPACT, COMBO, TOP, GEO, MONTAGE, GRAPHIC, SCENE, LOOP, ENTER, EXIT }

    record Test(Group group, int index, Type node, String name) {
        String key() {
            return group + "/" + (node == null || group == Group.MONTAGE ? index : node.name());
        }
        String label() {
            if (group == Group.MONTAGE) return "Montage · " + Montage.Transition.values()[index].label();
            if (node != null) return node.title();
            return switch (group) {
                case LOOK -> TimelineLooks.name(index);
                case TRANSITION -> index < 0 ? tr("Dissolve", "Наплыв") : TimelineLooks.transitionName(index);
                case IMPACT -> CutStyle.ALL[index].label();
                case COMBO -> CutCombo.ALL[index].label();
                case GRAPHIC -> MotionClip.LIBRARY[index].label();
                case SCENE -> MotionScenes.ALL[index].label();
                case STACK -> switch (index) {
                    case 0 -> tr("Lens + color + bloom", "Линза + цвет + свечение");
                    case 1 -> tr("Impact + motion blur", "Удар + размытие движения");
                    default -> tr("Video + layers + effects", "Видео + слои + эффекты");
                };
                case SOURCE -> (encoded()?name.split(" ")[0]:export()?tr("Export render","Рендер экспорта"):tr("Preview","Просмотр"))
                        +" · "+(local()?tr("Copy","Копия"):tr("Original","Оригинал"));
                case VIDEO -> name + tr(" · no effects", " · без эффектов");
                default -> name;
            };
        }
        boolean local() {return group==Group.SOURCE && (index&1)==1;}
        boolean export() {return group==Group.SOURCE && index>=2;}
        boolean encoded() {return group==Group.SOURCE && index>=4;}
        boolean videoStack(){return group==Group.STACK && index==2;}
        int frames(Mode mode) {
            if (group == Group.VIDEO) return 48;
            if (group == Group.STACK && index == 2) return mode == Mode.ALL ? 8 : 24;
            if (mode == Mode.STRESS) return 60;
            return mode == Mode.QUICK ? 12 : 5;
        }
        BenchMedia media() {
            if (node == GEO_GLB) return BenchMedia.MODEL;
            if (group == Group.VIDEO) return index == 0 ? BenchMedia.AVC : BenchMedia.HEVC;
            if (group == Group.STACK && index == 2) return BenchMedia.AVC;
            return null;
        }
    }

    static final int STRESS_SECONDS = 90;
    final BenchInput input;
    final Mode mode;
    final int width, height, target;
    final List<Test> cases = new ArrayList<>();
    final List<String> excluded = new ArrayList<>();

    BenchPlan(Mode mode, int w, int h, int target) {
        this(mode,w,h,target,null);
    }

    int samples(Test test) {
        if(test.group()==Group.SOURCE)return input.length-1;
        int n=test.frames(mode);
        return test.videoStack() && input!=null?Math.min(input.length-1,n):n;
    }

    BenchPlan(Mode mode, int w, int h, int target, BenchInput input) {
        this.input=input;
        this.mode = mode;
        width = w;
        height = h;
        this.target = target;
        if (input==null) {
            add(Group.VIDEO, 0, "AVC");
            add(Group.VIDEO, 1, "HEVC");
        } else {
            // Reverse the order on the second pass so the copy is not always tested last.
            if(input.storage!=BenchInput.Storage.LOCAL)add(Group.SOURCE,0,"Preview original");
            if(input.storage!=BenchInput.Storage.ORIGINAL) {
                add(Group.SOURCE,1,"Preview local");
                add(Group.SOURCE,3,"Export render local");
            }
            if(input.storage!=BenchInput.Storage.LOCAL)add(Group.SOURCE,2,"Export render original");
            if(input.codec!=null){
                if(input.storage!=BenchInput.Storage.LOCAL)add(Group.SOURCE,4,input.codec.label+" MP4 original");
                if(input.storage!=BenchInput.Storage.ORIGINAL)add(Group.SOURCE,5,input.codec.label+" MP4 local");
            }
        }
        if(mode==Mode.VIDEO)return;
        node(Group.GEO, GEO_GLB);
        add(Group.STACK, 0, "Lens + cleanup + sharpen + HSV + balance + level + bloom");
        add(Group.STACK, 1, "Motion blur + slit + shake + RGB + flash");
        add(Group.STACK, 2, (input==null?"AVC":"Selected video")+" + two graphics + layers + effects");
        if (mode == Mode.STRESS) {
            node(Group.TOP, TOP_PARTICLES);
            node(Group.TOP, GLSL);
            return;
        }
        if (mode == Mode.QUICK) {
            for (Type fx : new Type[]{LEVEL, BLUR, LENS_DISTORT, HSV_ADJUST, SHARPEN, BLOOM})
                node(Group.GALLERY, fx);
            for (Type fx : new Type[]{TOP_MOTION_BLUR, TOP_CAMERA_MOVE, TOP_CLEANUP, TOP_BALANCE, GLSL, TOP_PARTICLES})
                node(Group.TOP, fx);
            add(Group.TRANSITION, -1, "Dissolve");
            add(Group.IMPACT, CutStyle.KICK.ordinal(), CutStyle.KICK.en);
            add(Group.COMBO, 0, CutCombo.ALL[0].en);
            add(Group.SCENE, 0, MotionScenes.ALL[0].english());
            return;
        }
        for (Type type : TimelineGraph.LIBRARY) node(Group.GALLERY, type);
        names(Group.LOOK, TimelineLooks.EN, 0);
        add(Group.TRANSITION, -1, "Dissolve");
        names(Group.TRANSITION, TimelineLooks.TRANS_EN, 0);
        for (int i=0; i<CutStyle.ALL.length; i++) add(Group.IMPACT, i, CutStyle.ALL[i].en);
        for (int i=0; i<CutCombo.ALL.length; i++) add(Group.COMBO, i, CutCombo.ALL[i].en);
        for (Type type : Type.values()) {
            if (type.category() == Category.GEO) {
                if (type != GEO_GLB) node(Group.GEO, type);
            } else if (type.category() == Category.TOP && !Arrays.asList(TimelineGraph.LIBRARY).contains(type)) {
                switch (type) {
                    case DEVICE_IN, SCREEN_IN, TOP_SCREEN_GRAB, TOP_VIDEO_STREAM_IN, TOP_WEB_RENDER,
                         TOP_VIDEO_STREAM_OUT, TOP_MOVIE_FILE_OUT, SCREEN_OUT, PLUGIN -> excluded.add(type.name());
                    // The fixture ports and output are exercised as part of other graphs.
                    case IMAGE, VIDEO, OUTPUT -> { }
                    case TOP_MONTAGE -> {
                        for (Montage.Transition transition : Montage.Transition.values())
                            cases.add(new Test(Group.MONTAGE, transition.ordinal(), type, transition.name()));
                    }
                    default -> node(Group.TOP, type);
                }
            }
        }
        for (int i=0; i<MotionClip.LIBRARY.length; i++) add(Group.GRAPHIC, i, MotionClip.LIBRARY[i].english());
        for (int i=0; i<MotionScenes.ALL.length; i++) add(Group.SCENE, i, MotionScenes.ALL[i].english());
        names(Group.LOOP, MotionRig.STYLES, 1);
        names(Group.ENTER, MotionRig.SIDES, 1);
        names(Group.EXIT, MotionRig.SIDES, 1);
    }

    private void add(Group group, int i, String name) { cases.add(new Test(group, i, null, name)); }
    private void node(Group group, Type type) { cases.add(new Test(group, 0, type, type.name())); }
    private void names(Group group, String[] names, int start) {
        for (int i=start; i<names.length; i++) add(group, i, names[i]);
    }
}
