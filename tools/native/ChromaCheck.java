package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;
import static com.nodeframe.mobile.EngineCheck.require;

/** Real graph evaluation via the host JVM and Vulkan driver. Optional raw BGRA
 * frames go to stdout for a desktop encoder. The APK never invokes host tools. */
public final class ChromaCheck {
    static void check(boolean stream) throws Exception {
        TextProject scene=TextProject.read(Files.readString(Path.of("examples/chroma-drift.touchsensor.json")));
        ProjectSettings settings=scene.settings;
        require(settings.width==1080 && settings.height==1080 && settings.frameRate==30
                && settings.durationFrames()==180,"demo timing");
        String json=TextProject.write(scene.name,scene.selectedNodeId,scene.document,settings);
        scene=TextProject.read(json);
        IntegrationCheck.mode(EngineOptions.PRECISION);
        TopProgram graph=scene.document.resolvePreview().program;
        require(graph!=null && graph.equals(scene.document.resolve().program),"demo output");
        int side=stream?settings.width:259;
        var bytes=ByteBuffer.allocate(4*side*side).order(ByteOrder.LITTLE_ENDIAN);
        int[] sequence=stream?null:new int[]{0,36,86,179,36,0};
        int count=stream?(int)settings.durationFrames():sequence.length;
        var hashes=new HashMap<Integer,Integer>();
        try(TopProgram.Session session=new TopProgram.Session(new Context(),true,null,true)) {
            for(int i=0;i<count;i++) {
                int f=stream?i:sequence[i];
                long before=EngineOptions.gpuPasses.get();
                Bitmap out=session.render(graph,side,side,f*1000L/settings.frameRate,f,settings.frameRate);
                require(EngineOptions.gpuPasses.get()-before==8,"unexpected CPU fallback at "+f);
                require(out.getWidth()==side && out.getHeight()==side,"wrong size");
                int[] pixels=IntegrationCheck.data(out);
                int hash=Arrays.hashCode(pixels);
                if (hashes.containsKey(f)) require(hashes.get(f)==hash,"seek drift at "+f);
                else require(!hashes.containsValue(hash),"duplicate demo frame "+f);
                hashes.put(f,hash);
                if(stream) {
                    bytes.asIntBuffer().put(pixels);
                    System.out.write(bytes.array());
                    if(System.out.checkError()) throw new IOException("encoder stopped at frame "+f);
                    if(i%15==0) System.err.println("Chroma Drift "+(i+1)+"/"+count);
                }
            }
        } finally { GpuChain.trim(); }
        (stream?System.err:System.out).println("PASS Chroma Drift · "+count+" frames at "+side+" × "+side+
                ", 8 Vulkan passes per frame, "+(stream?"unique pictures":"repeatable seeks"));
    }
    public static void main(String[] args) throws Exception { check(true); }
}
