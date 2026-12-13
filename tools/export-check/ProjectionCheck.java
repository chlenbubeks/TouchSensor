package com.nodeframe.mobile;
import android.graphics.Bitmap;
import static com.nodeframe.mobile.GraphDocument.Type.*;
final class ProjectionCheck {
    public static void main(String[] args) {
        var g=new GraphDocument();
        var node=g.add(TOP_PROJECTION,0,0);
        var map=new TopProjectionOperators.FisheyeMap();
        int count=0;
        for(int[] size:new int[][]{{1,1},{5,1},{1,6},{31,31},{12,22},{321,180},{22,65},{57,34},{8,10}}){
            for(float fov:new float[]{1,80,170,180,359,360}){
                for(float yaw:new float[]{0f,90f,-120.753f,359.7f,486f}){
                    node.setValue(2,fov); node.setValue(1,yaw);
                    var step=new GraphDocument.Step(node);
                    for(boolean alpha:new boolean[]{false,true}){
                        var bitmap=ExportRegression.pattern(73,119,alpha);
                        Bitmap expected=TopProjectionOperators.project(step,bitmap,size[0],size[1],null);
                        Bitmap actual=TopProjectionOperators.project(step,bitmap,size[0],size[1],map);
                        if(!actual.sameAs(expected))throw new AssertionError(size[0]+" "+size[1]+" "+fov+" "+yaw);
                        count++;
                    }
                }
            }
        }
        System.out.println("PASS "+count+" fisheye pictures incl. odd sizes and animated yaw");
    }
}
