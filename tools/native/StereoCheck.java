package com.nodeframe.mobile;

import java.io.*;
import java.lang.reflect.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.*;
import static com.nodeframe.mobile.EngineCheck.require;

/** Exercise the same native pull reader and fallback PCM converter as Timeline. */
public final class StereoCheck {
    private static double energy(byte[] data, int channel, int hz) {
        var samples=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int n=TimelineAudio.RATE/2;
        double a=0, b=0;
        for (int i=0;i<n;i++) {
            double x=samples.getShort((i+8000)*4+channel*2)/32768.;
            double angle=2*Math.PI*hz*i/TimelineAudio.RATE;
            a+=Math.cos(angle)*x;
            b+=Math.sin(angle)*x;
        }
        return 2*Math.hypot(a,b)/n;
    }
    private static void verify(byte[] data,String tag) {
        require(data.length%4==0 && Math.abs(data.length/4-TimelineAudio.RATE)<2560,
                tag+" wrong duration "+data.length/4);
        double left=energy(data,0,440), right=energy(data,1,1200);
        require(left>.32 && right>.23,tag+" low level "+left+" "+right);
        require(energy(data,0,1200)<.03 && energy(data,1,440)<.03,tag+" channel crossover");
    }
    static void run(File directory) throws Exception {
        require(SoftwareVideo.available(),"FFmpeg not loaded");
        Method open=SoftwareAudio.class.getDeclaredMethod("openNative",int.class,long.class,long.class,long[].class);
        Constructor<SoftwareAudio> audio=SoftwareAudio.class.getDeclaredConstructor(long.class,long.class);
        Field fd=FileDescriptor.class.getDeclaredField("fd");
        AccessibleObject.setAccessible(new AccessibleObject[]{open,audio,fd},true);
        File result=File.createTempFile("decoded",".s16",directory);
        try {
            for(String name:List.of("stereo.wav","audio.aiff","audio.m4a","audio.flac","audio.mp3","audio.opus",
                    "audio.ogg","audio.aac","audio.mp4","audio.mov","mono.wav","sample.mp4")) {
                long[] info=new long[1];
                long pointer;
                try(var file=new FileInputStream(new File(directory,name))) {
                    pointer=(Long)open.invoke(null,fd.getInt(file.getFD()),0L,-1L,info);
                }
                if (name.equals("sample.mp4")) {
                    require(pointer==0,"video-only container");
                    continue;
                }
                require(pointer!=0,"audio open "+name);
                try(SoftwareAudio reader=audio.newInstance(pointer,info[0])) {
                    require(reader.decode(result,()->false),"audio decode "+name);
                }
                byte[] data=Files.readAllBytes(result.toPath());
                if(name.equals("mono.wav")) {
                    require(data.length==176400 && Math.abs(energy(data,0,1000)-.51)<.001,"mono gain");
                    for(int i=0;i<data.length;i+=4)
                        require(data[i]==data[i+2]&&data[i+1]==data[i+3],"mono pair");
                } else {
                    verify(data,name);
                    if (name.equals("stereo.wav")||name.equals("audio.flac")||name.equals("audio.mov")
                            ||name.equals("audio.mp4")||name.equals("audio.m4a"))
                        require(data.length==176400,name+" resample or padding "+data.length/4);
                }
            }
            try(var file=new FileInputStream(new File(directory,"stereo.wav"))) {
                long h=(Long)open.invoke(null,fd.getInt(file.getFD()),0L,-1L,new long[1]);
                try(SoftwareAudio reader=audio.newInstance(h,1000L)) {
                    boolean stopped=false;
                    try { reader.decode(result,()->true); } catch(InterruptedIOException expected) { stopped=true; }
                    require(stopped && result.length()==0,"cancellation");
                }
            }
        } finally { result.delete(); }
        System.out.println("PASS Timeline stereo · 10 stereo containers, 48 → 44.1 kHz, distinct tones, mono, cancellation and absent track");
    }
    public static void main(String[] args) throws Exception { run(new File(args[0])); }
}
