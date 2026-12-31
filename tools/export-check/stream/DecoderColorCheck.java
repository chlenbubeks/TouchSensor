package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;
import android.media.MediaCodec;
import android.media.MediaFormat;
import java.io.IOException;
import java.nio.ByteBuffer;

final class DecoderColorCheck {
    static final String HDR="hdr-static-info", PLUS="hdr10-plus-info";

    private static void reject(MediaFormat output, String reason) throws Exception {
        try {
            VideoStreamReader.checkOutput(output);
            throw new AssertionError("Accepted " + reason);
        } catch (IOException expected) {
            ok(expected.getMessage().contains(reason), "wrong rejection " + expected);
        }
    }

    private static void missingProfile() {
        WindowCheck.media(30,60,false);
        MediaFormat.codec="video/hevc";
        MediaFormat format=new MediaFormat();
        ok(!VideoStreamReader.supports(format),"unknown profile without an SPS");
        // Annex B from the bundled HEVC benchmark, with emulation prevention bytes.
        byte[] sps=java.util.HexFormat.of().parseHex(
                "0000000142010101600000030090000003000003005da00200802416595964932bc05a810100820000030002000003003c10");
        ByteBuffer csd=ByteBuffer.allocateDirect(sps.length+2);
        csd.position(2).put(sps).position(2);
        format.setByteBuffer("csd-0",csd.asReadOnlyBuffer());
        ok(VideoStreamReader.supports(format) && format.getByteBuffer("csd-0").position()==2,
                "Main bitstream, no extractor profile");
        MediaFormat.fields.put("profile",2);
        ok(!VideoStreamReader.supports(format),"explicit Main10 wins");
        MediaFormat.fields.remove("profile");
        MediaFormat.fields.put("bit-depth",10);
        ok(!VideoStreamReader.supports(format),"explicit depth wins");
        MediaFormat.fields.remove("bit-depth");
        format.setByteBuffer("csd-0",ByteBuffer.wrap(sps,0,22));
        ok(!VideoStreamReader.supports(format),"truncated header");
        ByteBuffer mixed=ByteBuffer.allocate(sps.length*2).put(sps);
        sps[7]=2;
        mixed.put(sps).flip();
        format.setByteBuffer("csd-0",mixed);
        ok(!VideoStreamReader.supports(format),"conflicting parameter sets");
        System.out.println("PASS HEVC Main with missing profile, ambiguous and high-depth guards");
    }

    public static void main(String[] args) throws Exception {
        android.os.Build.VERSION.SDK_INT=28;
        missingProfile();
        RenderTrace.start();
        for (String mime : new String[]{"video/avc", "video/hevc"}) {
            WindowCheck.media(30,60,false);
            MediaFormat.codec=mime;
            MediaFormat.fields.put("profile",1);
            MediaFormat empty = new MediaFormat();
            ByteBuffer bytes = ByteBuffer.allocate(29);
            bytes.putInt(0x73001234);
            empty.setByteBuffer(HDR,bytes.asReadOnlyBuffer());
            empty.setByteBuffer(PLUS,ByteBuffer.allocateDirect(0));
            ok(!VideoStreamReader.supports(empty),"strict input HDR guard");
            MediaCodec.output=empty;
            try(WindowDecoder decoder=new WindowDecoder(WindowCheck.KEY)) {
                decoder.open(WindowCheck.ctx,null);
                MediaFormat.fields.put("bit-depth",0);
                ok(decoder.select(0,()->false)==0,"SDR with output placeholders");
                ok(decoder.select(33000,()->false)==33333,"continued direct decode");
                ok(empty.getByteBuffer(HDR).position()==4,"metadata buffer position");
                MediaFormat.fields.remove("bit-depth");
            }
            bytes.put(28,(byte)1);
            try(WindowDecoder decoder=new WindowDecoder(WindowCheck.KEY)) {
                decoder.open(WindowCheck.ctx,null);
                try { decoder.select(0,()->false);throw new AssertionError("changed HDR"); }
                catch(IOException expected){ok(expected.getMessage().contains("staticHDR"),"changed HDR");}
            }
            MediaCodec.output=null;
            MediaFormat dynamic=new MediaFormat();
            dynamic.setByteBuffer(PLUS,ByteBuffer.wrap(new byte[]{0}));
            reject(dynamic,"dynamicHDR");
            dynamic=new MediaFormat();
            dynamic.setByteBuffer(HDR,ByteBuffer.allocate(23));
            reject(dynamic,"staticHDR");
            MediaFormat plain=new MediaFormat();
            for(int transfer:new int[]{6,7,1,99}){
                MediaFormat.fields.put("color-transfer",transfer);
                reject(plain,"transfer");
            }
            MediaFormat.fields.put("color-transfer",3);
            MediaFormat.fields.put("color-standard",6);
            reject(plain,"standard");
            MediaFormat.fields.put("color-standard",1);
            MediaFormat.fields.put("bit-depth",10);
            reject(plain,"depth");
            MediaFormat.fields.put("bit-depth",8);
            MediaFormat.fields.put("color-format",54);
            reject(plain,"p010");
            MediaFormat.fields.remove("color-format");
            MediaFormat.fields.put(HDR,0);
            reject(plain,"staticHDR");
            MediaFormat.fields.remove(HDR);
            VideoStreamReader.checkOutput(plain);
        }
        EngineOptions.directVideo=true;
        EngineOptions.current=new EngineOptions(0,0,1,false);
        WindowCheck.media(30,60,false);
        MediaFormat.codec="video/avc";
        int starts=MediaCodec.starts;
        try(var video=new IndexedExportVideo(WindowCheck.ctx,()->false)) {
            ok(video.frame(WindowCheck.KEY,0,320,180)!=null,"initial paused seek");
            video.rejectColor(WindowCheck.KEY);
            video.streaming(true);
            ok(video.frame(WindowCheck.KEY,33,320,180)!=null,"reject to indexed path");
            ok(MediaCodec.starts==starts && !video.colorRejected("content://other"),"redundant codec open");
        }
        try(var video=new IndexedExportVideo(WindowCheck.ctx,()->false)) {
            ok(!video.colorRejected(WindowCheck.KEY),"rejection leaked to another job");
        }
        String report=TraceCheck.report();
        ok(report.contains("decoder.output ok") && report.contains("hdr=zero") &&
                report.contains("reject=depth") && !report.contains("content://"),"safe diagnostics");
        RenderTrace.stop();
        System.out.println("PASS AVC/HEVC output placeholders, malformed data, actual HDR/10-bit and P010 guards");
    }
}
