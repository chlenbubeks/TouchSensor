package com.nodeframe.mobile;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.view.Surface;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/**
 * Sequential playback in presentation order. Only the winning buffer is released to GL.
 * Hold the first future output for the next request, so there is no full-file index to scan
 * and changing the frame rate does not trigger a keyframe seek for each requested picture.
 */
final class WindowDecoder implements AutoCloseable {
    private final MediaExtractor input=new MediaExtractor();
    private final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    private MediaCodec codec;
    final String uri;
    int width,height,rotation;
    String sourceInfo="";
    long durationUs;
    private long displayed=-1, lastRequest=-1, decoded=-1, pendingPts;
    private int pending=-1;
    // Decoder output must match the smallest submitted PTS, even if the compressed
    // stream uses B frames. Never silently turn a dropped sample into a repeated image.
    private final long[] queued=new long[256];
    private int queuedCount;
    private boolean inputEnd,outputEnd;
    long packets,frames,seeks;

    WindowDecoder(String uri){this.uri=uri;}

    private static int field(MediaFormat f,String key,int d){
        return f.containsKey(key)?f.getInteger(key):d;
    }

    void open(Context context,Surface surface)throws IOException{
        long init=RenderTrace.tick();
        input.setDataSource(context,Uri.parse(uri),null);
        int track=-1;
        for(int i=0;i<input.getTrackCount();i++){
            String mime=input.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if(mime==null||!mime.startsWith("video/"))continue;
            if(track!=-1)throw new IOException("Multiple video tracks");
            track=i;
        }
        if(track<0)throw new IOException("Missing video");
        MediaFormat format=input.getTrackFormat(track);
        String mime=format.getString(MediaFormat.KEY_MIME);
        sourceInfo=" inputCodec="+("video/avc".equals(mime)?"AVC":"video/hevc".equals(mime)?"HEVC":"other");
        try {
            int rate=field(format,MediaFormat.KEY_FRAME_RATE,0);
            if(rate>0)sourceInfo+=" inputFps="+rate;
        }catch(RuntimeException ignored){ /* Some extractors supply a fractional rate. */ }
        if(!VideoStreamReader.supports(format))throw new IOException("Unsupported SDR format");
        rotation=field(format,MediaFormat.KEY_ROTATION,0);
        if(rotation!=0&&rotation!=90&&rotation!=180&&rotation!=270)throw new IOException("Angle");
        int w=format.getInteger(MediaFormat.KEY_WIDTH),h=format.getInteger(MediaFormat.KEY_HEIGHT);
        w=field(format,"crop-right",w-1)-field(format,"crop-left",0)+1;
        h=field(format,"crop-bottom",h-1)-field(format,"crop-top",0)+1;
        if(w<=0||h<=0||(long)w*h>4096L*2160)throw new IOException("Invalid frame");
        width=rotation%180==0?w:h;
        height=rotation%180==0?h:w;
        durationUs=format.containsKey(MediaFormat.KEY_DURATION)?format.getLong(MediaFormat.KEY_DURATION):0;
        input.selectTrack(track);
        if(input.getSampleTime()!=0)throw new IOException("Shifted clock");
        format.setInteger(MediaFormat.KEY_ROTATION,0);
        // Offline decode and closest-frame selection must not drop output to catch up.
        if(Build.VERSION.SDK_INT>=31)format.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP,0);
        codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
        if(Build.VERSION.SDK_INT>=29 && !codec.getCodecInfo().isHardwareAccelerated())
            throw new IOException("No hardware decoder");
        codec.configure(format,surface,null,0);
        codec.start();
        RenderTrace.span("decoderOpen",init);
        if(init!=0)RenderTrace.event("decoder.open "+codec.getName()+" "+width+"x"+height+
                " rotation="+rotation+" openMs="+RenderTrace.ms(System.nanoTime()-init));
    }

    private void feed()throws IOException{
        for(int i=0;i<4&&!inputEnd;i++){
            int slot=codec.dequeueInputBuffer(0);
            if(slot<0)return;
            ByteBuffer bytes=codec.getInputBuffer(slot);
            if(bytes==null)throw new IOException("Decoder input");
            bytes.clear();
            int n=input.readSampleData(bytes,0);
            if(n<0){
                codec.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                inputEnd=true;
            }else{
                long pts=input.getSampleTime();
                if(pts<0||(input.getSampleFlags()&~MediaExtractor.SAMPLE_FLAG_SYNC)!=0)
                    throw new IOException("Invalid packet");
                if(queuedCount==queued.length)throw new IOException("Excess decoder latency");
                queued[queuedCount++]=pts;
                codec.queueInputBuffer(slot,0,n,pts,0);
                packets++;
                input.advance();
            }
        }
    }

    // Return -1 to reuse the latched texture. Ties select the later PTS just like closestIndex.
    long select(long at,BooleanSupplier stop)throws IOException{
        long start=RenderTrace.tick(), inputCount=packets, seeksBefore=seeks;
        try { return selectPicture(at,stop); }
        finally {
            RenderTrace.span("decodeWait",start);
            if(start!=0)RenderTrace.flag("packets="+(packets-inputCount)+(seeks!=seeksBefore?" seek":""));
        }
    }

    private long selectPicture(long at, BooleanSupplier stop)throws IOException{
        if(stop.getAsBoolean())throw new InterruptedIOException();
        if(at<0)throw new IOException("Negative time");
        if(at==lastRequest&&displayed>=0)return -1;
        if(lastRequest<0?at>0:at<lastRequest || at-lastRequest>1_000_000L){
            if(lastRequest>=0)codec.flush();
            input.seekTo(at,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            inputEnd=outputEnd=false;
            pending=-1;
            queuedCount=0;
            displayed=decoded=-1;
            seeks++;
        }
        lastRequest=at;
        long nearest=displayed;
        int slot=-1;
        long limit=SystemClock.elapsedRealtime()+1500;
        while(pending>=0 || !outputEnd){
            if(stop.getAsBoolean())throw new InterruptedIOException();
            if(SystemClock.elapsedRealtime()>limit)throw new IOException("Decoder stalled");
            if(pending<0){
                feed();
                int k=codec.dequeueOutputBuffer(info,1500);
                if(k==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    VideoStreamReader.checkOutput(codec.getOutputFormat());
                    continue;
                }
                if(k<0)continue;
                outputEnd=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                if(info.size<=0||(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)!=0){
                    codec.releaseOutputBuffer(k,false);
                    if(outputEnd&&queuedCount!=0)throw new IOException("Missing final picture");
                    continue;
                }
                int next=0;
                for(int i=1;i<queuedCount;i++)if(queued[i]<queued[next])next=i;
                if(queuedCount==0 || info.presentationTimeUs!=queued[next] || info.presentationTimeUs<=decoded
                        || (outputEnd && queuedCount!=1))throw new IOException("Unexpected video output clock");
                queued[next]=queued[--queuedCount];
                pendingPts=decoded=info.presentationTimeUs;
                pending=k;
            }
            if(nearest>=0 && pendingPts>at && at-nearest<pendingPts-at)break;
            if(slot>=0)codec.releaseOutputBuffer(slot,false);
            slot=pending;
            nearest=pendingPts;
            pending=-1;
            if(nearest>=at)break;
        }
        if(nearest<0)throw new IOException("No decoded video");
        if(slot<0)return -1;
        codec.releaseOutputBuffer(slot,true);
        frames++;
        return displayed=nearest;
    }

    @Override public void close(){
        if(codec!=null){
            try{codec.stop();}catch(RuntimeException ignored){}
            try{codec.release();}catch(RuntimeException ignored){}
            codec=null;
        }
        try{input.release();}catch(RuntimeException ignored){}
    }
}
