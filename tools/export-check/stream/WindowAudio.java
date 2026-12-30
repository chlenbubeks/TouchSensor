package com.nodeframe.mobile;

import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static com.nodeframe.mobile.TimelineCheck.ok;

/** Identical input and API also run on the 1.7 classes for a host-only audio comparison. */
final class WindowAudio {
    public static void main(String[] args)throws Exception{
        int seconds=60, fps=30, total=seconds*fps;
        Context host=new Context();
        String uri="content://unit/"+java.util.UUID.randomUUID();
        File src=new TimelineAudio(host).cacheFile(uri);
        byte[] pcm=new byte[seconds*44100*4];
        new Random(23).nextBytes(pcm);
        Timeline doc=new Timeline("Movie",1920,1080,fps);
        doc.add("video","V","content://v",0,0,total);
        doc.add("audio","A",uri,-1,0,total);
        var opts=new ExportSettings(1920,1080,fps,ExportSettings.Codec.H264,12000000,
                true,5000,true,true,true);
        var field=AdvancedExport.class.getDeclaredField("mixedAudio");
        field.setAccessible(true);
        long[] results=new long[5];
        try{
            Files.write(src.toPath(),pcm);
            for(int round=-2;round<results.length;round++){
                CountDownLatch ready=new CountDownLatch(1);
                AtomicReference<String> error=new AtomicReference<>();
                try(var export=new AdvancedExport(host,null,opts,doc.settings(),null,
                        new ExportProgress(total,true),doc)){
                    long begin=System.nanoTime();
                    export.prepare(ready::countDown,msg->{error.set(msg);ready.countDown();});
                    ok(ready.await(8,TimeUnit.SECONDS)&&error.get()==null,"export preparation "+error.get());
                    if(round>=0)results[round]=(System.nanoTime()-begin)/1000;
                    byte[] wav=Files.readAllBytes(((File)field.get(export)).toPath());
                    ok(wav.length==44+pcm.length&&Arrays.equals(pcm,0,pcm.length,wav,44,wav.length),
                            "stereo PCM changed");
                }
            }
        }finally{src.delete();}
        Arrays.sort(results);
        System.out.println("PASS 60s unity stereo WAV 10584000 bytes exact, host prepare microseconds "
                +Arrays.toString(results)+" median="+results[2]);
    }
}
