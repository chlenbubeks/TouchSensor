package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.*;
import java.util.zip.CRC32;
import static com.nodeframe.mobile.GraphDocument.Type.*;

final class ExportRegression {
    static final Context context=new Context();
    static final Random random=new Random(386);
    static final CRC32 digest=new CRC32();
    static int pictures;
    static Bitmap pattern(int w,int h,boolean alpha) {
        int[] pixels =new int[w*h];
        for(int i=0;i<pixels.length;i++) pixels[i]=random.nextInt() | (alpha?0:0xff000000);
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
    }
    static void record(Bitmap bmp) {
        for(int y=0;y<bmp.getHeight();y++) for(int x=0;x<bmp.getWidth();x++) {
            int p=bmp.getPixel(x,y);
            for(int i=0;i<32;i+=8)digest.update(p>>>i);
        }
        pictures++;
    }
    static void compare(GraphDocument.Node output, GraphDocument g,String label)throws Exception{
        var program=TopProgram.compile(g,output.id);
        try(var normal=new TopProgram.Session(context,true,null,false);
            var fast=new TopProgram.Session(context,true,null,true)) {
            for(int i=0;i<5;i++){
                long ms=1000L*i/30;
                Bitmap a=normal.render(program,96,60,ms,i,30);
                Bitmap b=fast.render(program,96,60,ms,i,30);
                if(!a.sameAs(b)) throw new AssertionError(label+" #"+i);
                record(b);
            }
        }
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        var g=new GraphDocument();
        var blur=g.add(BLUR,0,0);
        for(int[] shape:new int[][]{{1,59},{77,1},{96,41},{67,84},{174,119}}){
            for(boolean alpha:new boolean[]{false,true}){
                Bitmap img=pattern(shape[0],shape[1],alpha);
                for(float r:new float[]{0f,1f,6f,55f,127.6f,241.5f,1280f}){
                    for(int kernel=0;kernel<3;kernel++)for(int border=0;border<=3;border++){
                        blur.setValue(0,r);blur.setValue(1,-1);blur.setValue(2,kernel);blur.setValue(3,border);
                        record(TopEffects.renderStep(img,new GraphDocument.Step(blur),shape[0],shape[1]));
                    }
                }
            }
        }
        for(boolean alpha:new boolean[]{false,true}) {
            VideoPreview.fixture=pattern(96,60,alpha);
            for(int i=0;i<50;i++){
                g=new GraphDocument();
                var input=g.add(IMAGE,0,0);
                input.uri="content://pattern";
                var node=input;
                var types=new GraphDocument.Type[]{LEVEL,BLUR,EDGE_DETECT,THRESHOLD,CHROMA_KEY,PIXELATE,HSV_ADJUST,INVERT,MIRROR};
                for(int n=0;n<6;n++){
                    var next=g.add(types[random.nextInt(types.length)],0,0);
                    if(next.type==BLUR) next.setValue(0,100);
                    if(n==3 && i%4==0) next.setCommon(1,48);
                    if(n==3 && i%4==1) next.setCommon(0,1);
                    if(n==3 && i%4==2) check(g.bindParameter(next.id,0,g.add(LFO,0,0).id,"chan1"));
                    check(g.connect(node.id,next.id));
                    node=next;
                }
                compare(node,g,"random chain "+i);
            }
        }
        VideoPreview.fixture=pattern(54,22,false);
        for(var type:new GraphDocument.Type[]{TOP_ADD,TOP_OVER,TOP_MULTIPLY,TOP_SCREEN,TOP_SUBTRACT,TOP_DIFFERENCE,TOP_REMAP,TOP_LAYER_MIX}){
            for(int mode=0;mode<7;mode++){
                g=new GraphDocument();
                var a=g.add(NOISE,0,0);
                var b=g.add(BLUR,0,0);
                var c=g.add(IMAGE,0,0);
                c.uri="content://wide";
                var d=g.add(type,0,0);
                check(g.connect(a.id,b.id));
                check(g.connect(b.id,d.id,0));
                if(mode!=6)check(g.connect(c.id,d.id,1));
                d.setValue(0,0);
                if(mode==1 || mode==2)d.setValue(1,mode);
                if(mode==3) b.setCommon(1,47);
                if(mode==4) check(g.bindParameter(d.id,0,g.add(LFO,0,0).id,"chan1"));
                if(mode==5) d.setCommon(0,1);
                if(type==TOP_LAYER_MIX)d.setValue(1,0);
                compare(d,g,type+" "+mode);
            }
        }
        System.out.printf("PASS %d pictures CRC32 %08x%n",pictures,digest.getValue());
    }
}
